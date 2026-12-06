use crate::manifest::{
    NightClientChannel, NightClientManifest, NightClientRelease, default_embedded_manifest,
};
use nl_net::{DownloadItem, ExpectedHash, NetClient, NetError};
use nl_platform::{LauncherPaths, write_json_atomic};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::cmp::Ordering;
use std::collections::{BTreeMap, HashMap};
use std::path::{Path, PathBuf};
use std::time::Duration;
use thiserror::Error;
use tokio_util::sync::CancellationToken;

pub const GITHUB_REPO: &str = "N3moCC/NightClient";
pub const GITHUB_RELEASES_API: &str =
    "https://api.github.com/repos/N3moCC/NightClient/releases?per_page=15";
pub const GITHUB_RELEASES_PAGE: &str = "https://github.com/N3moCC/NightClient/releases";
pub const GITHUB_LATEST_RELEASE_URL: &str =
    "https://github.com/N3moCC/NightClient/releases/latest";

#[derive(Debug, Clone, Deserialize)]
pub struct GitHubRelease {
    pub tag_name: String,
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub body: Option<String>,
    pub html_url: String,
    #[serde(default)]
    pub draft: bool,
    #[serde(default)]
    pub prerelease: bool,
    #[serde(default)]
    pub published_at: Option<String>,
    #[serde(default)]
    pub assets: Vec<GitHubAsset>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct GitHubAsset {
    pub name: String,
    pub browser_download_url: String,
    #[serde(default)]
    pub size: u64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LauncherUpdateInfo {
    pub current_version: String,
    pub latest_version: String,
    pub tag_name: String,
    pub title: String,
    pub changelog: String,
    pub published_at: String,
    pub html_url: String,
    pub prerelease: bool,
    pub download_url: Option<String>,
    pub asset_name: Option<String>,
    pub asset_size: Option<u64>,
    pub asset_sha256: Option<String>,
    pub is_update_available: bool,
}

#[derive(Debug, Clone)]
pub struct GitHubReleaseBundle {
    pub manifest: NightClientManifest,
    pub launcher_update: Option<LauncherUpdateInfo>,
    pub fetched_online: bool,
}

#[derive(Debug, Error)]
pub enum LauncherUpdateError {
    #[error("network error: {0}")]
    Net(#[from] NetError),
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("no downloadable binary for this platform in release {tag}")]
    MissingPlatformAsset { tag: String },
    #[error("missing SHA-256 checksum for release {tag}; download manually from GitHub")]
    MissingChecksum { tag: String },
    #[error("cannot write update next to executable ({path}); download manually from GitHub")]
    NotWritable { path: String },
}

pub async fn fetch_github_releases_bundle(
    net: &NetClient,
    paths: &LauncherPaths,
    channel: NightClientChannel,
    current_launcher_version: &str,
    cancel: &CancellationToken,
) -> GitHubReleaseBundle {
    let offline_fallback = || {
        let manifest = nl_platform::read_json_with_backup::<NightClientManifest>(
            &paths.nightclient_manifest_cache(),
        )
        .unwrap_or_else(default_embedded_manifest);
        GitHubReleaseBundle {
            manifest,
            launcher_update: None,
            fetched_online: false,
        }
    };

    match fetch_releases_online(net, GITHUB_RELEASES_API, &paths.http_cache_dir(), cancel).await {
        Ok(releases) if !releases.is_empty() => {
            let mut checksums_by_tag: HashMap<String, HashMap<String, String>> = HashMap::new();
            let stable_rel = select_release(&releases, NightClientChannel::Stable);
            let beta_rel = select_release(&releases, NightClientChannel::Beta);
            let stable_mod_rel = select_mod_release(&releases, NightClientChannel::Stable);
            let beta_mod_rel = select_mod_release(&releases, NightClientChannel::Beta);

            let mut tags_to_hash: Vec<&GitHubRelease> = Vec::new();
            for rel in [stable_rel, beta_rel, stable_mod_rel, beta_mod_rel]
                .into_iter()
                .flatten()
            {
                if tags_to_hash.iter().all(|x| x.tag_name != rel.tag_name) {
                    tags_to_hash.push(rel);
                }
            }

            for rel in tags_to_hash {
                if cancel.is_cancelled() {
                    return offline_fallback();
                }
                if let Some(sums_asset) = rel
                    .assets
                    .iter()
                    .find(|a| a.name.eq_ignore_ascii_case("SHA256SUMS.txt"))
                    && let Some(parsed) = fetch_sha256sums_with_cache(
                        net,
                        &sums_asset.browser_download_url,
                        &paths.http_cache_dir(),
                        cancel,
                    )
                    .await
                {
                    checksums_by_tag.insert(rel.tag_name.clone(), parsed);
                }
            }

            if cancel.is_cancelled() {
                return offline_fallback();
            }

            build_bundle_from_releases(
                &releases,
                &checksums_by_tag,
                paths,
                channel,
                current_launcher_version,
            )
        }
        Err(NetError::Cancelled) => offline_fallback(),
        other => {
            match other {
                Ok(_) => tracing::warn!("GitHub releases API returned an empty release list"),
                Err(err) => tracing::warn!("GitHub releases API check failed: {err}"),
            }
            if cancel.is_cancelled() {
                return offline_fallback();
            }
            if let Some((rel, hashes)) =
                fetch_latest_release_via_redirect(net, &paths.http_cache_dir(), cancel).await
            {
                if cancel.is_cancelled() {
                    return offline_fallback();
                }
                let mut checksums_by_tag = HashMap::new();
                checksums_by_tag.insert(rel.tag_name.clone(), hashes);
                build_bundle_from_releases(
                    &[rel],
                    &checksums_by_tag,
                    paths,
                    channel,
                    current_launcher_version,
                )
            } else {
                offline_fallback()
            }
        }
    }
}

fn build_bundle_from_releases(
    releases: &[GitHubRelease],
    checksums_by_tag: &HashMap<String, HashMap<String, String>>,
    paths: &LauncherPaths,
    channel: NightClientChannel,
    current_launcher_version: &str,
) -> GitHubReleaseBundle {
    let existing_manifest = nl_platform::read_json_with_backup::<NightClientManifest>(
        &paths.nightclient_manifest_cache(),
    );
    let mut manifest = build_manifest_from_releases(releases, checksums_by_tag);
    let has_mod_release = manifest
        .channels
        .values()
        .any(|r| !r.jar_url.trim().is_empty());
    if has_mod_release {
        if let Some(ref prev) = existing_manifest {
            preserve_cached_checksums(&mut manifest, prev);
        }
        let _ = write_json_atomic(&paths.nightclient_manifest_cache(), &manifest);
    } else if let Some(prev) = existing_manifest {
        manifest = prev;
    }

    let stable_rel = select_release(releases, NightClientChannel::Stable);
    let beta_rel = select_release(releases, NightClientChannel::Beta);
    let active_rel = select_release(releases, channel).or(stable_rel).or(beta_rel);
    let launcher_update = active_rel.map(|rel| {
        let hashes = checksums_by_tag.get(&rel.tag_name);
        build_launcher_update_info(rel, hashes, current_launcher_version)
    });

    GitHubReleaseBundle {
        manifest,
        launcher_update,
        fetched_online: true,
    }
}

async fn fetch_releases_online(
    net: &NetClient,
    url: &str,
    cache_dir: &Path,
    cancel: &CancellationToken,
) -> Result<Vec<GitHubRelease>, NetError> {
    if cancel.is_cancelled() {
        return Err(NetError::Cancelled);
    }

    let key = short_sha256(url.as_bytes());
    let body_path = cache_dir.join(format!("{key}.json"));
    let etag_path = cache_dir.join(format!("{key}.etag"));

    let cached_value = std::fs::read(&body_path)
        .ok()
        .and_then(|raw| serde_json::from_slice::<Vec<GitHubRelease>>(&raw).ok());
    let mut existing_etag = if cached_value.is_some() {
        std::fs::read_to_string(&etag_path)
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
    } else {
        if etag_path.exists() {
            let _ = std::fs::remove_file(&etag_path);
        }
        None
    };

    let mut last_err = None;
    for attempt in 0..3u32 {
        if cancel.is_cancelled() {
            return Err(NetError::Cancelled);
        }

        let mut req = net
            .inner()
            .get(url)
            .header("Accept", "application/vnd.github+json");
        if let Some(etag) = existing_etag.as_deref() {
            req = req.header("If-None-Match", etag);
        }

        let send_res = tokio::select! {
            _ = cancel.cancelled() => return Err(NetError::Cancelled),
            r = req.send() => r,
        };

        let resp = match send_res {
            Ok(resp) => resp,
            Err(err) => {
                tracing::warn!(
                    "GitHub releases API request failed (attempt {}/3): {err}",
                    attempt + 1
                );
                last_err = Some(NetError::Http(err));
                if attempt < 2 {
                    let backoff = Duration::from_millis(if attempt == 0 { 300 } else { 700 });
                    tokio::select! {
                        _ = cancel.cancelled() => return Err(NetError::Cancelled),
                        _ = tokio::time::sleep(backoff) => {}
                    }
                }
                continue;
            }
        };

        let status = resp.status();
        if status.as_u16() == 304 {
            if let Some(parsed) = cached_value {
                return Ok(parsed);
            }
            let _ = std::fs::remove_file(&etag_path);
            existing_etag = None;
            continue;
        }

        if !status.is_success() {
            let code = status.as_u16();
            tracing::warn!(
                "GitHub releases API returned HTTP {code} (attempt {}/3)",
                attempt + 1
            );
            last_err = Some(NetError::HttpStatus {
                status: code,
                url: url.to_string(),
            });
            if (400..500).contains(&code) && code != 408 && code != 429 {
                break;
            }
            if attempt < 2 {
                let backoff = Duration::from_millis(if attempt == 0 { 300 } else { 700 });
                tokio::select! {
                    _ = cancel.cancelled() => return Err(NetError::Cancelled),
                    _ = tokio::time::sleep(backoff) => {}
                }
            }
            continue;
        }

        let new_etag = resp
            .headers()
            .get("etag")
            .and_then(|v| v.to_str().ok())
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());

        let bytes = tokio::select! {
            _ = cancel.cancelled() => return Err(NetError::Cancelled),
            b = resp.bytes() => b,
        };
        let bytes = match bytes {
            Ok(bytes) => bytes,
            Err(err) => {
                tracing::warn!(
                    "Failed to read GitHub releases API body (attempt {}/3): {err}",
                    attempt + 1
                );
                last_err = Some(NetError::Http(err));
                if attempt < 2 {
                    let backoff = Duration::from_millis(if attempt == 0 { 300 } else { 700 });
                    tokio::select! {
                        _ = cancel.cancelled() => return Err(NetError::Cancelled),
                        _ = tokio::time::sleep(backoff) => {}
                    }
                }
                continue;
            }
        };

        let parsed: Vec<GitHubRelease> = serde_json::from_slice(&bytes)?;

        let _ = std::fs::create_dir_all(cache_dir);
        if nl_platform::atomic_write(&body_path, &bytes).is_ok() {
            if let Some(etag) = new_etag {
                let _ = nl_platform::atomic_write(&etag_path, etag.as_bytes());
            } else if etag_path.exists() {
                let _ = std::fs::remove_file(&etag_path);
            }
        } else if etag_path.exists() {
            let _ = std::fs::remove_file(&etag_path);
        }

        return Ok(parsed);
    }

    Err(last_err.unwrap_or(NetError::Cancelled))
}

async fn resolve_latest_release_tag(
    net: &NetClient,
    cancel: &CancellationToken,
) -> Option<String> {
    for use_head in [true, false] {
        if cancel.is_cancelled() {
            return None;
        }
        let req = if use_head {
            net.inner().head(GITHUB_LATEST_RELEASE_URL)
        } else {
            net.inner().get(GITHUB_LATEST_RELEASE_URL)
        };
        let res = tokio::select! {
            _ = cancel.cancelled() => return None,
            r = req.send() => r,
        };
        match res {
            Ok(resp) => {
                if let Some(tag) = extract_tag_from_release_url(resp.url().as_str()) {
                    return Some(tag);
                }
            }
            Err(err) => {
                let method = if use_head { "HEAD" } else { "GET" };
                tracing::warn!(
                    "GitHub latest release redirect {method} failed: {err}"
                );
            }
        }
    }
    None
}

async fn fetch_latest_release_via_redirect(
    net: &NetClient,
    cache_dir: &Path,
    cancel: &CancellationToken,
) -> Option<(GitHubRelease, HashMap<String, String>)> {
    let tag = resolve_latest_release_tag(net, cancel).await?;
    let sums_url = format!("https://github.com/{GITHUB_REPO}/releases/download/{tag}/SHA256SUMS.txt");
    let checksums = fetch_sha256sums_with_cache(net, &sums_url, cache_dir, cancel).await?;
    let release = synthesize_release_from_sha256sums(&tag, &checksums);
    Some((release, checksums))
}

fn extract_tag_from_release_url(url: &str) -> Option<String> {
    let without_fragment = url.split('#').next().unwrap_or(url);
    let without_query = without_fragment.split('?').next().unwrap_or(without_fragment);
    let (_, tail) = without_query.split_once("/releases/tag/")?;
    let tag = tail.trim_matches('/');
    if tag.is_empty() || tag.contains('/') || tag.chars().any(char::is_whitespace) {
        return None;
    }
    Some(tag.to_string())
}

fn synthesize_release_from_sha256sums(
    tag: &str,
    checksums: &HashMap<String, String>,
) -> GitHubRelease {
    let mut names: Vec<&String> = checksums.keys().collect();
    names.sort();
    let mut assets: Vec<GitHubAsset> = names
        .into_iter()
        .map(|name| GitHubAsset {
            name: name.clone(),
            browser_download_url: format!(
                "https://github.com/{GITHUB_REPO}/releases/download/{tag}/{name}"
            ),
            size: 0,
        })
        .collect();
    if !assets
        .iter()
        .any(|a| a.name.eq_ignore_ascii_case("SHA256SUMS.txt"))
    {
        assets.push(GitHubAsset {
            name: "SHA256SUMS.txt".to_string(),
            browser_download_url: format!(
                "https://github.com/{GITHUB_REPO}/releases/download/{tag}/SHA256SUMS.txt"
            ),
            size: 0,
        });
    }

    let version = strip_v_prefix(tag);
    GitHubRelease {
        tag_name: tag.to_string(),
        name: Some(format!("NightClient {version}")),
        body: None,
        html_url: format!("https://github.com/{GITHUB_REPO}/releases/tag/{tag}"),
        draft: false,
        prerelease: version.contains('-'),
        published_at: None,
        assets,
    }
}

async fn fetch_sha256sums_with_cache(
    net: &NetClient,
    url: &str,
    cache_dir: &Path,
    cancel: &CancellationToken,
) -> Option<HashMap<String, String>> {
    let key = short_sha256(url.as_bytes());
    let cache_path = cache_dir.join(format!("{key}.sha256sums"));

    match net.fetch_bytes(url, cancel).await {
        Ok(bytes) => {
            if let Ok(text) = std::str::from_utf8(&bytes) {
                let parsed = parse_sha256sums(text);
                if !parsed.is_empty() {
                    let _ = std::fs::create_dir_all(cache_dir);
                    let _ = nl_platform::atomic_write(&cache_path, &bytes);
                    return Some(parsed);
                }
            }
        }
        Err(NetError::Cancelled) => return None,
        Err(err) => {
            tracing::warn!("Failed to fetch SHA256SUMS.txt from {url}: {err}");
        }
    }

    if cancel.is_cancelled() {
        return None;
    }
    let cached = std::fs::read_to_string(&cache_path).ok()?;
    let parsed = parse_sha256sums(&cached);
    (!parsed.is_empty()).then_some(parsed)
}

fn preserve_cached_checksums(
    manifest: &mut NightClientManifest,
    previous: &NightClientManifest,
) {
    for (channel, rel) in &mut manifest.channels {
        if rel.sha256.is_some() {
            continue;
        }
        let preserved = previous
            .channels
            .get(channel)
            .filter(|prev| prev.version == rel.version && prev.jar_url == rel.jar_url)
            .and_then(|prev| prev.sha256.as_ref())
            .or_else(|| {
                previous
                    .channels
                    .values()
                    .find(|prev| prev.version == rel.version && prev.jar_url == rel.jar_url)
                    .and_then(|prev| prev.sha256.as_ref())
            });
        if let Some(hash) = preserved {
            rel.sha256 = Some(hash.clone());
        }
    }
}

fn short_sha256(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    hex::encode(&digest[..12])
}

fn pick_latest_matching<F>(
    releases: &[GitHubRelease],
    predicate: F,
) -> Option<&GitHubRelease>
where
    F: Fn(&GitHubRelease) -> bool,
{
    releases
        .iter()
        .enumerate()
        .filter(|(_, r)| predicate(r))
        .max_by(|(idx_a, a), (idx_b, b)| {
            SemVer::parse(&a.tag_name)
                .cmp(&SemVer::parse(&b.tag_name))
                .then_with(|| idx_b.cmp(idx_a))
        })
        .map(|(_, r)| r)
}

pub fn select_release(
    releases: &[GitHubRelease],
    channel: NightClientChannel,
) -> Option<&GitHubRelease> {
    match channel {
        NightClientChannel::Stable => pick_latest_matching(releases, |r| !r.draft && !r.prerelease),
        NightClientChannel::Beta => pick_latest_matching(releases, |r| !r.draft),
    }
}

fn select_mod_release(
    releases: &[GitHubRelease],
    channel: NightClientChannel,
) -> Option<&GitHubRelease> {
    pick_latest_matching(releases, |r| {
        !r.draft
            && (channel == NightClientChannel::Beta || !r.prerelease)
            && pick_mod_jar_asset(&r.assets)
                .is_some_and(|a| !a.browser_download_url.trim().is_empty())
    })
}

pub fn build_manifest_from_releases(
    releases: &[GitHubRelease],
    checksums_by_tag: &HashMap<String, HashMap<String, String>>,
) -> NightClientManifest {
    let base = default_embedded_manifest();
    let template = base.release(NightClientChannel::Stable).cloned();
    let mut channels: BTreeMap<String, NightClientRelease> = BTreeMap::new();

    if let Some(rel) = select_mod_release(releases, NightClientChannel::Stable)
        && let Some(entry) = release_to_mod_entry(
            rel,
            checksums_by_tag.get(&rel.tag_name),
            template.as_ref(),
        )
    {
        channels.insert("stable".to_string(), entry);
    }

    if let Some(rel) = select_mod_release(releases, NightClientChannel::Beta)
        && let Some(entry) = release_to_mod_entry(
            rel,
            checksums_by_tag.get(&rel.tag_name),
            template.as_ref(),
        )
    {
        channels.insert("beta".to_string(), entry);
    }

    if channels.is_empty() {
        return base;
    }

    if !channels.contains_key("stable")
        && let Some(beta) = channels.get("beta").cloned()
    {
        channels.insert("stable".to_string(), beta);
    }

    NightClientManifest {
        schema_version: 1,
        channels,
    }
}

fn lookup_checksum(
    checksums: Option<&HashMap<String, String>>,
    asset_name: &str,
) -> Option<String> {
    let map = checksums?;
    map.get(asset_name)
        .or_else(|| {
            map.iter()
                .find(|(k, _)| k.eq_ignore_ascii_case(asset_name))
                .map(|(_, v)| v)
        })
        .cloned()
}

fn release_to_mod_entry(
    rel: &GitHubRelease,
    checksums: Option<&HashMap<String, String>>,
    template: Option<&NightClientRelease>,
) -> Option<NightClientRelease> {
    let asset = pick_mod_jar_asset(&rel.assets)?;
    if asset.browser_download_url.trim().is_empty() {
        return None;
    }

    let version = strip_v_prefix(&rel.tag_name).to_string();
    let jar_url = asset.browser_download_url.clone();
    let sha256 = lookup_checksum(checksums, &asset.name);
    let size = (asset.size > 0).then_some(asset.size);

    let default_mc = template
        .map(|t| t.supported_mc.clone())
        .unwrap_or_else(|| {
            default_embedded_manifest()
                .release(NightClientChannel::Stable)
                .map(|r| r.supported_mc.clone())
                .unwrap_or_default()
        });
    let min_fabric = template
        .map(|t| t.min_fabric_loader.clone())
        .unwrap_or_else(|| "0.19.5".to_string());

    Some(NightClientRelease {
        version,
        jar_url,
        mirror_urls: Vec::new(),
        sha256,
        size,
        signature_ed25519: None,
        min_fabric_loader: min_fabric,
        supported_mc: default_mc,
        known_conflicts: Vec::new(),
        changelog: rel.body.clone().unwrap_or_default(),
    })
}

pub fn pick_mod_jar_asset(assets: &[GitHubAsset]) -> Option<&GitHubAsset> {
    let candidates: Vec<&GitHubAsset> = assets
        .iter()
        .filter(|a| {
            let lower = a.name.to_ascii_lowercase();
            lower.ends_with(".jar")
                && lower.contains("nightclient")
                && !lower.contains("sources")
                && !lower.contains("javadoc")
                && !lower.contains("+mc")
        })
        .collect();

    if let Some(full) = candidates.iter().find(|a| {
        let lower = a.name.to_ascii_lowercase();
        !lower.contains("no-native")
            && !lower.contains("nonative")
            && !lower.contains("pure-java")
            && !lower.contains("modrinth")
            && !lower.contains("store")
    }) {
        return Some(*full);
    }

    candidates.first().copied()
}

pub fn current_launcher_asset_name() -> &'static str {
    #[cfg(all(target_os = "linux", target_arch = "x86_64"))]
    {
        "nightclient-launcher-linux-x64"
    }
    #[cfg(all(target_os = "windows", target_arch = "x86_64"))]
    {
        "nightclient-launcher-windows-x64.exe"
    }
    #[cfg(all(target_os = "macos", target_arch = "aarch64"))]
    {
        "nightclient-launcher-macos-arm64"
    }
    #[cfg(all(target_os = "macos", target_arch = "x86_64"))]
    {
        "nightclient-launcher-macos-x64"
    }
    #[cfg(not(any(
        all(target_os = "linux", target_arch = "x86_64"),
        all(target_os = "windows", target_arch = "x86_64"),
        all(target_os = "macos", target_arch = "aarch64"),
        all(target_os = "macos", target_arch = "x86_64"),
    )))]
    {
        ""
    }
}

pub fn pick_launcher_asset<'a>(
    assets: &'a [GitHubAsset],
    target_name: &str,
) -> Option<&'a GitHubAsset> {
    if target_name.is_empty() {
        return None;
    }
    assets
        .iter()
        .find(|a| a.name.eq_ignore_ascii_case(target_name))
}

pub fn build_launcher_update_info(
    rel: &GitHubRelease,
    checksums: Option<&HashMap<String, String>>,
    current_launcher_version: &str,
) -> LauncherUpdateInfo {
    let latest_version = strip_v_prefix(&rel.tag_name).to_string();
    let title = rel
        .name
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(&rel.tag_name)
        .to_string();
    let published_at = rel
        .published_at
        .as_deref()
        .and_then(|s| s.split('T').next())
        .unwrap_or("")
        .to_string();
    let asset = pick_launcher_asset(&rel.assets, current_launcher_asset_name());
    let (download_url, asset_name, asset_size, asset_sha256) = match asset {
        Some(a) => (
            Some(a.browser_download_url.clone()),
            Some(a.name.clone()),
            (a.size > 0).then_some(a.size),
            lookup_checksum(checksums, &a.name),
        ),
        None => (None, None, None, None),
    };
    let is_update_available = version_gt(&latest_version, current_launcher_version);

    LauncherUpdateInfo {
        current_version: current_launcher_version.to_string(),
        latest_version,
        tag_name: rel.tag_name.clone(),
        title,
        changelog: rel.body.clone().unwrap_or_default(),
        published_at,
        html_url: rel.html_url.clone(),
        prerelease: rel.prerelease,
        download_url,
        asset_name,
        asset_size,
        asset_sha256,
        is_update_available,
    }
}

pub fn parse_sha256sums(content: &str) -> HashMap<String, String> {
    let mut map = HashMap::new();
    for line in content.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() || trimmed.starts_with('#') {
            continue;
        }
        let mut parts = trimmed.splitn(2, |c: char| c.is_ascii_whitespace());
        let Some(hash) = parts.next() else {
            continue;
        };
        let Some(rest) = parts.next() else {
            continue;
        };
        if hash.len() != 64 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
            continue;
        }
        let file = rest.trim().trim_start_matches('*');
        let basename = Path::new(file)
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or(file);
        if !basename.is_empty() {
            map.insert(basename.to_string(), hash.to_ascii_lowercase());
        }
    }
    map
}

pub fn strip_v_prefix(tag: &str) -> &str {
    let trimmed = tag.trim();
    trimmed
        .strip_prefix('v')
        .or_else(|| trimmed.strip_prefix('V'))
        .unwrap_or(trimmed)
}

#[derive(Debug, Clone, PartialEq, Eq)]
enum PreIdent {
    Numeric(String),
    Alpha(String),
}

impl Ord for PreIdent {
    fn cmp(&self, other: &Self) -> Ordering {
        match (self, other) {
            (PreIdent::Numeric(a), PreIdent::Numeric(b)) => {
                a.len().cmp(&b.len()).then_with(|| a.cmp(b))
            }
            (PreIdent::Numeric(_), PreIdent::Alpha(_)) => Ordering::Less,
            (PreIdent::Alpha(_), PreIdent::Numeric(_)) => Ordering::Greater,
            (PreIdent::Alpha(a), PreIdent::Alpha(b)) => a.cmp(b),
        }
    }
}

impl PartialOrd for PreIdent {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord)]
enum ReleaseStage {
    Pre(Vec<PreIdent>),
    Final,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord)]
pub(crate) struct SemVer {
    core: Vec<u64>,
    stage: ReleaseStage,
}

impl SemVer {
    pub(crate) fn parse(raw: &str) -> Option<Self> {
        let cleaned = strip_v_prefix(raw);
        let without_build = cleaned
            .split_once('+')
            .map_or(cleaned, |(ver, _)| ver)
            .trim();
        let (core_str, stage) = match without_build.split_once('-') {
            Some((c, p)) => {
                let pre = p.trim();
                if pre.is_empty() {
                    return None;
                }
                let idents = pre
                    .split('.')
                    .map(|ident| {
                        if !ident.is_empty() && ident.bytes().all(|b| b.is_ascii_digit()) {
                            PreIdent::Numeric(ident.trim_start_matches('0').to_string())
                        } else {
                            PreIdent::Alpha(ident.to_ascii_lowercase())
                        }
                    })
                    .collect();
                (c.trim(), ReleaseStage::Pre(idents))
            }
            None => (without_build, ReleaseStage::Final),
        };

        if core_str.is_empty() {
            return None;
        }
        let mut core = Vec::new();
        for part in core_str.split('.') {
            let p = part.trim();
            if p.is_empty() || !p.bytes().all(|b| b.is_ascii_digit()) {
                return None;
            }
            core.push(p.parse::<u64>().ok()?);
        }
        while core.last() == Some(&0) {
            core.pop();
        }
        Some(Self { core, stage })
    }
}

pub(crate) fn is_full_nightclient_variant(file_name: &str) -> bool {
    let lower = file_name.to_ascii_lowercase();
    !lower.contains("no-native")
        && !lower.contains("nonative")
        && !lower.contains("pure-java")
        && !lower.contains("modrinth")
        && !lower.contains("store")
        && !lower.ends_with("-dev.jar")
        && !lower.contains("-dev-")
        && !lower.contains("-dev+")
}

pub(crate) fn extract_version_from_jar_filename(file_name: &str) -> Option<SemVer> {
    let lower = file_name.to_ascii_lowercase();
    let stem = lower.strip_suffix(".jar").unwrap_or(&lower);
    let without_build = stem.split_once('+').map_or(stem, |(head, _)| head);

    let mut trimmed = without_build;
    while let Some(s) = trimmed
        .strip_suffix("-no-native")
        .or_else(|| trimmed.strip_suffix("-nonative"))
        .or_else(|| trimmed.strip_suffix("-pure-java"))
        .or_else(|| trimmed.strip_suffix("-modrinth"))
        .or_else(|| trimmed.strip_suffix("-store"))
        .or_else(|| trimmed.strip_suffix("-dev"))
    {
        trimmed = s;
    }

    let idx = trimmed.find("nightclient")?;
    let mut candidate = trimmed[idx + "nightclient".len()..].trim_start_matches(['-', '_']);
    while let Some(s) = candidate
        .strip_prefix("store-")
        .or_else(|| candidate.strip_prefix("dev-"))
        .or_else(|| candidate.strip_prefix("modrinth-"))
        .or_else(|| candidate.strip_prefix("pure-java-"))
        .or_else(|| candidate.strip_prefix("no-native-"))
        .or_else(|| candidate.strip_prefix("nonative-"))
    {
        candidate = s;
    }

    SemVer::parse(candidate)
}

pub fn version_gt(candidate: &str, current: &str) -> bool {
    let (Some(va), Some(vb)) = (SemVer::parse(candidate), SemVer::parse(current)) else {
        return false;
    };
    va > vb
}

pub async fn download_and_apply_launcher_update<F>(
    net: &NetClient,
    update: &LauncherUpdateInfo,
    cancel: &CancellationToken,
    mut on_progress: F,
) -> Result<PathBuf, LauncherUpdateError>
where
    F: FnMut(u64, u64),
{
    let Some(url) = update
        .download_url
        .as_deref()
        .filter(|s| !s.trim().is_empty())
    else {
        return Err(LauncherUpdateError::MissingPlatformAsset {
            tag: update.tag_name.clone(),
        });
    };

    let Some(expected_sha256) = update
        .asset_sha256
        .as_deref()
        .map(str::trim)
        .filter(|h| h.len() == 64 && h.bytes().all(|b| b.is_ascii_hexdigit()))
        .map(str::to_ascii_lowercase)
    else {
        return Err(LauncherUpdateError::MissingChecksum {
            tag: update.tag_name.clone(),
        });
    };

    let current_exe = std::env::current_exe()?;
    let exe_dir = current_exe
        .parent()
        .ok_or_else(|| LauncherUpdateError::NotWritable {
            path: current_exe.display().to_string(),
        })?;

    let probe = exe_dir.join(".nightclient-update-probe.tmp");
    match std::fs::File::create(&probe) {
        Ok(_) => {
            let _ = std::fs::remove_file(&probe);
        }
        Err(_) => {
            return Err(LauncherUpdateError::NotWritable {
                path: exe_dir.display().to_string(),
            });
        }
    }

    let staged = exe_dir.join(".nightclient-launcher-update.bin");
    let _ = std::fs::remove_file(&staged);
    let _ = std::fs::remove_file(staged.with_file_name(".nightclient-launcher-update.bin.part"));

    let total = update.asset_size.unwrap_or(0);
    let mut downloaded = 0u64;
    let item = DownloadItem {
        urls: vec![url.to_string()],
        dest: staged.clone(),
        expected_hash: Some(ExpectedHash::Sha256(expected_sha256)),
        expected_size: update.asset_size,
        label: update
            .asset_name
            .clone()
            .unwrap_or_else(|| "nightclient-launcher".to_string()),
    };

    net.download_file(&item, cancel, |delta| {
        downloaded = downloaded.saturating_add(delta);
        on_progress(downloaded, total.max(downloaded));
    })
    .await?;

    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let mut perms = std::fs::metadata(&staged)?.permissions();
        perms.set_mode(0o755);
        std::fs::set_permissions(&staged, perms)?;
        std::fs::rename(&staged, &current_exe)?;
    }

    #[cfg(windows)]
    {
        let backup = old_binary_path(&current_exe);
        let _ = std::fs::remove_file(&backup);
        std::fs::rename(&current_exe, &backup)?;
        if let Err(err) = std::fs::rename(&staged, &current_exe) {
            let _ = std::fs::rename(&backup, &current_exe);
            return Err(LauncherUpdateError::Io(err));
        }
    }

    Ok(current_exe)
}

pub fn cleanup_stale_old_binary() {
    if let Ok(exe) = std::env::current_exe() {
        let backup = old_binary_path(&exe);
        if backup.is_file() {
            let _ = remove_file_with_retry(&backup, 5, Duration::from_millis(50));
        }
    }
}

fn is_retryable_remove_error(err: &std::io::Error) -> bool {
    let retryable = matches!(
        err.kind(),
        std::io::ErrorKind::PermissionDenied | std::io::ErrorKind::WouldBlock
    );
    #[cfg(windows)]
    {
        retryable || matches!(err.raw_os_error(), Some(5 | 32 | 33))
    }
    #[cfg(not(windows))]
    {
        retryable
    }
}

fn remove_file_with_retry(path: &Path, max_retries: usize, delay: Duration) -> bool {
    for attempt in 0..=max_retries {
        match std::fs::remove_file(path) {
            Ok(()) => return true,
            Err(err) if err.kind() == std::io::ErrorKind::NotFound => return true,
            Err(err) if attempt < max_retries && is_retryable_remove_error(&err) => {
                std::thread::sleep(delay);
            }
            Err(err) => {
                tracing::debug!(
                    "Could not remove stale backup binary {}: {err}",
                    path.display()
                );
                return false;
            }
        }
    }
    false
}

fn old_binary_path(exe: &Path) -> PathBuf {
    let name = exe
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("nightclient-launcher");
    exe.with_file_name(format!("{name}.old"))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_releases() -> Vec<GitHubRelease> {
        vec![
            GitHubRelease {
                tag_name: "v1.5.0-beta.1".to_string(),
                name: Some("NightClient 1.5.0 Beta 1".to_string()),
                body: Some("## Beta\n- New Vulkan pass".to_string()),
                html_url: "https://github.com/N3moCC/NightClient/releases/tag/v1.5.0-beta.1"
                    .to_string(),
                draft: false,
                prerelease: true,
                published_at: Some("2026-11-25T18:00:00Z".to_string()),
                assets: vec![
                    GitHubAsset {
                        name: "NightClient-1.5.0-beta.1.jar".to_string(),
                        browser_download_url: "https://example.invalid/beta.jar".to_string(),
                        size: 12_000_000,
                    },
                    GitHubAsset {
                        name: "NightClient-1.5.0-beta.1-no-native.jar".to_string(),
                        browser_download_url: "https://example.invalid/beta-nonative.jar"
                            .to_string(),
                        size: 10_000_000,
                    },
                ],
            },
            GitHubRelease {
                tag_name: "v1.4.2".to_string(),
                name: Some("NightClient 1.4.2".to_string()),
                body: Some("## Changes\n- Added LiteAPI".to_string()),
                html_url: "https://github.com/N3moCC/NightClient/releases/tag/v1.4.2".to_string(),
                draft: false,
                prerelease: false,
                published_at: Some("2026-11-24T12:00:00Z".to_string()),
                assets: vec![
                    GitHubAsset {
                        name: "NightClient-1.4.2-no-native.jar".to_string(),
                        browser_download_url: "https://example.invalid/stable-nonative.jar"
                            .to_string(),
                        size: 10_000_000,
                    },
                    GitHubAsset {
                        name: "NightClient-1.4.2.jar".to_string(),
                        browser_download_url: "https://example.invalid/stable.jar".to_string(),
                        size: 11_500_000,
                    },
                    GitHubAsset {
                        name: "nightclient-launcher-linux-x64".to_string(),
                        browser_download_url: "https://example.invalid/launcher-linux".to_string(),
                        size: 18_000_000,
                    },
                ],
            },
        ]
    }

    #[test]
    fn parses_github_releases_for_stable_and_beta_channels() {
        let releases = sample_releases();
        let mut sums_map = HashMap::new();
        let hash_stable = "a".repeat(64);
        let mut stable_hashes = HashMap::new();
        stable_hashes.insert("NightClient-1.4.2.jar".to_string(), hash_stable.clone());
        sums_map.insert("v1.4.2".to_string(), stable_hashes);

        let manifest = build_manifest_from_releases(&releases, &sums_map);
        let stable = manifest.release(NightClientChannel::Stable).unwrap();
        assert_eq!(stable.version, "1.4.2");
        assert_eq!(stable.jar_url, "https://example.invalid/stable.jar");
        assert_eq!(stable.sha256.as_deref(), Some(hash_stable.as_str()));

        let beta = manifest.release(NightClientChannel::Beta).unwrap();
        assert_eq!(beta.version, "1.5.0-beta.1");
        assert_eq!(beta.jar_url, "https://example.invalid/beta.jar");
    }

    #[test]
    fn parses_sha256sums_correctly() {
        let h1 = "0123456789abcdef".repeat(4);
        let h2 = "fedcba9876543210".repeat(4);
        let text = format!("{h1}  NightClient-1.4.2.jar\n{h2} *nightclient-launcher-linux-x64\ninvalid line\n");
        let parsed = parse_sha256sums(&text);
        assert_eq!(parsed.get("NightClient-1.4.2.jar").map(String::as_str), Some(h1.as_str()));
        assert_eq!(
            parsed.get("nightclient-launcher-linux-x64").map(String::as_str),
            Some(h2.as_str())
        );
        assert_eq!(parsed.len(), 2);
    }

    #[test]
    fn compares_semver_and_prerelease_versions_correctly() {
        assert!(version_gt("1.0.0", "0.1.0"));
        assert!(version_gt("v0.2.0", "0.1.9"));
        assert!(version_gt("1.0.0", "1.0.0-beta.1"));
        assert!(!version_gt("1.0.0-beta.1", "1.0.0"));
        assert!(version_gt("1.0.0-beta.2", "1.0.0-beta.1"));
        assert!(version_gt("1.5.0-beta.10", "1.5.0-beta.2"));
        assert!(!version_gt("1.5.0-beta.2", "1.5.0-beta.10"));
        assert!(!version_gt("1.5.0-beta.9", "1.5.0-beta.10"));
        assert!(version_gt("1.5.0-alpha.1", "1.5.0-alpha"));
        assert!(version_gt("1.5.0-alpha.beta", "1.5.0-alpha.1"));
        assert!(version_gt("1.5.1+build1", "1.5.0"));
        assert!(!version_gt("1.5.0+build2", "1.5.0+build1"));
        assert!(version_gt("1.5.0-beta.10+build1", "1.5.0-beta.2+build9"));
        assert!(!version_gt("0.1.0", "0.1.0"));
        assert!(!version_gt("0.0.9", "0.1.0"));
    }

    #[test]
    fn skips_launcher_only_releases_without_mod_jar() {
        let mut releases = sample_releases();
        releases.insert(
            0,
            GitHubRelease {
                tag_name: "v1.4.3".to_string(),
                name: Some("Launcher Hotfix 1.4.3".to_string()),
                body: Some("Launcher-only update".to_string()),
                html_url: "https://github.com/N3moCC/NightClient/releases/tag/v1.4.3".to_string(),
                draft: false,
                prerelease: false,
                published_at: Some("2026-11-26T12:00:00Z".to_string()),
                assets: vec![GitHubAsset {
                    name: "nightclient-launcher-linux-x64".to_string(),
                    browser_download_url: "https://example.invalid/launcher-1.4.3".to_string(),
                    size: 18_500_000,
                }],
            },
        );

        assert_eq!(
            select_release(&releases, NightClientChannel::Stable).map(|r| r.tag_name.as_str()),
            Some("v1.4.3")
        );
        assert!(release_to_mod_entry(&releases[0], None, None).is_none());

        let manifest = build_manifest_from_releases(&releases, &HashMap::new());
        let stable = manifest.release(NightClientChannel::Stable).unwrap();
        assert_eq!(stable.version, "1.4.2");
        assert_eq!(stable.jar_url, "https://example.invalid/stable.jar");
    }

    #[test]
    fn preserves_cached_checksums_when_missing_in_new_manifest() {
        let hash = "a".repeat(64);
        let mut previous = default_embedded_manifest();
        if let Some(rel) = previous.channels.get_mut("stable") {
            rel.jar_url = "https://example.invalid/NightClient-1.5.0.jar".to_string();
            rel.sha256 = Some(hash.clone());
        }

        let mut next = default_embedded_manifest();
        if let Some(rel) = next.channels.get_mut("stable") {
            rel.jar_url = "https://example.invalid/NightClient-1.5.0.jar".to_string();
            rel.sha256 = None;
        }

        preserve_cached_checksums(&mut next, &previous);
        assert_eq!(
            next.release(NightClientChannel::Stable)
                .and_then(|r| r.sha256.as_deref()),
            Some(hash.as_str())
        );
    }

    #[tokio::test]
    async fn launcher_self_updater_rejects_missing_or_invalid_checksum() {
        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        let update = LauncherUpdateInfo {
            current_version: "1.4.0".to_string(),
            latest_version: "1.5.0".to_string(),
            tag_name: "v1.5.0".to_string(),
            title: "v1.5.0".to_string(),
            changelog: String::new(),
            published_at: String::new(),
            html_url: GITHUB_RELEASES_PAGE.to_string(),
            prerelease: false,
            download_url: Some("https://example.invalid/nightclient-launcher".to_string()),
            asset_name: Some("nightclient-launcher".to_string()),
            asset_size: Some(1234),
            asset_sha256: None,
            is_update_available: true,
        };

        let err = download_and_apply_launcher_update(&net, &update, &cancel, |_, _| {})
            .await
            .unwrap_err();
        assert!(matches!(
            err,
            LauncherUpdateError::MissingChecksum { ref tag } if tag == "v1.5.0"
        ));

        let mut bad_hex = update;
        bad_hex.asset_sha256 = Some("not-a-sha256".to_string());
        let err = download_and_apply_launcher_update(&net, &bad_hex, &cancel, |_, _| {})
            .await
            .unwrap_err();
        assert!(matches!(err, LauncherUpdateError::MissingChecksum { .. }));
    }

    #[test]
    fn remove_file_with_retry_cleans_up_existing_and_missing_files() {
        let dir = tempfile::tempdir().unwrap();
        let backup = dir.path().join("nightclient-launcher.exe.old");
        std::fs::write(&backup, b"old-binary").unwrap();
        assert!(remove_file_with_retry(&backup, 2, Duration::from_millis(1)));
        assert!(!backup.exists());
        assert!(remove_file_with_retry(&backup, 2, Duration::from_millis(1)));
    }

    #[test]
    fn extracts_tag_from_github_release_redirect_url() {
        assert_eq!(
            extract_tag_from_release_url(
                "https://github.com/N3moCC/NightClient/releases/tag/v1.6.5"
            )
            .as_deref(),
            Some("v1.6.5")
        );
        assert_eq!(
            extract_tag_from_release_url(
                "https://github.com/N3moCC/NightClient/releases/tag/v1.6.5/?ref=test#top"
            )
            .as_deref(),
            Some("v1.6.5")
        );
        assert!(
            extract_tag_from_release_url("https://github.com/N3moCC/NightClient/releases/latest")
                .is_none()
        );
        assert!(
            extract_tag_from_release_url(
                "https://github.com/N3moCC/NightClient/releases/tag/v1.6.5/extra"
            )
            .is_none()
        );
    }

    #[test]
    fn selects_highest_semver_even_when_releases_are_out_of_order() {
        let mut releases = vec![
            GitHubRelease {
                tag_name: "v1.6.4".to_string(),
                name: Some("NightClient 1.6.4".to_string()),
                body: None,
                html_url: "https://github.com/N3moCC/NightClient/releases/tag/v1.6.4".to_string(),
                draft: false,
                prerelease: false,
                published_at: None,
                assets: vec![GitHubAsset {
                    name: "NightClient-1.6.4.jar".to_string(),
                    browser_download_url: "https://example.invalid/1.6.4.jar".to_string(),
                    size: 10_000_000,
                }],
            },
            GitHubRelease {
                tag_name: "v1.6.5".to_string(),
                name: Some("NightClient 1.6.5".to_string()),
                body: None,
                html_url: "https://github.com/N3moCC/NightClient/releases/tag/v1.6.5".to_string(),
                draft: false,
                prerelease: false,
                published_at: None,
                assets: vec![GitHubAsset {
                    name: "NightClient-1.6.5.jar".to_string(),
                    browser_download_url: "https://example.invalid/1.6.5.jar".to_string(),
                    size: 10_500_000,
                }],
            },
        ];

        assert_eq!(
            select_release(&releases, NightClientChannel::Stable).map(|r| r.tag_name.as_str()),
            Some("v1.6.5")
        );
        assert_eq!(
            select_mod_release(&releases, NightClientChannel::Stable).map(|r| r.tag_name.as_str()),
            Some("v1.6.5")
        );

        releases.reverse();
        assert_eq!(
            select_release(&releases, NightClientChannel::Stable).map(|r| r.tag_name.as_str()),
            Some("v1.6.5")
        );
    }

    #[test]
    fn synthesizes_release_manifest_and_update_from_sha256sums() {
        let jar_hash = "1".repeat(64);
        let launcher_hash = "2".repeat(64);
        let nonative_hash = "3".repeat(64);
        let mut checksums = HashMap::new();
        checksums.insert("NightClient-1.6.5.jar".to_string(), jar_hash.clone());
        checksums.insert(
            "NightClient-1.6.5-no-native.jar".to_string(),
            nonative_hash,
        );
        let platform_asset = current_launcher_asset_name();
        if !platform_asset.is_empty() {
            checksums.insert(platform_asset.to_string(), launcher_hash.clone());
        }

        let rel = synthesize_release_from_sha256sums("v1.6.5", &checksums);
        assert!(!rel.draft);
        assert!(!rel.prerelease);
        assert_eq!(
            rel.html_url,
            "https://github.com/N3moCC/NightClient/releases/tag/v1.6.5"
        );

        let mut sums_by_tag = HashMap::new();
        sums_by_tag.insert("v1.6.5".to_string(), checksums.clone());
        let manifest = build_manifest_from_releases(std::slice::from_ref(&rel), &sums_by_tag);
        let stable = manifest.release(NightClientChannel::Stable).unwrap();
        assert_eq!(stable.version, "1.6.5");
        assert_eq!(
            stable.jar_url,
            "https://github.com/N3moCC/NightClient/releases/download/v1.6.5/NightClient-1.6.5.jar"
        );
        assert_eq!(stable.sha256.as_deref(), Some(jar_hash.as_str()));

        let update = build_launcher_update_info(&rel, Some(&checksums), "1.6.4");
        assert!(update.is_update_available);
        assert_eq!(update.latest_version, "1.6.5");
        if !platform_asset.is_empty() {
            assert_eq!(update.asset_name.as_deref(), Some(platform_asset));
            assert_eq!(update.asset_sha256.as_deref(), Some(launcher_hash.as_str()));
            assert_eq!(
                update.download_url.as_deref(),
                Some(
                    format!(
                        "https://github.com/N3moCC/NightClient/releases/download/v1.6.5/{platform_asset}"
                    )
                    .as_str()
                )
            );
        }
    }
}
