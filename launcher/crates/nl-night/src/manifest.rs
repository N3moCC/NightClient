use crate::github::{SemVer, extract_version_from_jar_filename, is_full_nightclient_variant};
use ed25519_dalek::{Signature, Verifier, VerifyingKey};
use nl_net::{DownloadItem, ExpectedHash, NetClient, NetError};
use nl_platform::{LauncherPaths, read_json_with_backup, write_json_atomic};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use thiserror::Error;
use tokio_util::sync::CancellationToken;

pub const DEFAULT_MANIFEST_URL: &str = "";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum NightClientChannel {
    #[default]
    Stable,
    Beta,
}

impl NightClientChannel {
    pub fn key(self) -> &'static str {
        match self {
            NightClientChannel::Stable => "stable",
            NightClientChannel::Beta => "beta",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NightClientRelease {
    pub version: String,
    pub jar_url: String,
    #[serde(default)]
    pub mirror_urls: Vec<String>,
    #[serde(default)]
    pub sha256: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    #[serde(default)]
    pub signature_ed25519: Option<String>,
    pub min_fabric_loader: String,
    pub supported_mc: Vec<String>,
    #[serde(default)]
    pub known_conflicts: Vec<String>,
    #[serde(default)]
    pub changelog: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NightClientManifest {
    pub schema_version: u32,
    pub channels: BTreeMap<String, NightClientRelease>,
}

impl NightClientManifest {
    pub fn release(&self, channel: NightClientChannel) -> Option<&NightClientRelease> {
        self.channels
            .get(channel.key())
            .or_else(|| self.channels.get("stable"))
    }

    pub fn supported_range_label(&self, channel: NightClientChannel) -> String {
        let Some(rel) = self.release(channel) else {
            return "1.21.4 – 26.3".to_string();
        };
        match (rel.supported_mc.first(), rel.supported_mc.last()) {
            (Some(a), Some(b)) if a != b => format!("{a} – {b}"),
            (Some(a), _) => a.clone(),
            _ => "1.21.4 – 26.3".to_string(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum VisualsCompatibility {
    Ready,
    NeedsFabricUpgrade { current: String, required: String },
    NeedsSwitchToFabric { required_loader: String },
    IncompatibleLoader { loader: String },
    UnsupportedMcVersion { mc_version: String, supported_range: String },
}

impl VisualsCompatibility {
    pub fn is_mc_supported(&self) -> bool {
        !matches!(self, VisualsCompatibility::UnsupportedMcVersion { .. })
    }
}

#[derive(Debug, Error)]
pub enum NightManifestError {
    #[error("network error: {0}")]
    Net(#[from] NetError),
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("no NightClient release found for selected channel")]
    MissingRelease,
    #[error("invalid ed25519 signature for NightClient artifact")]
    InvalidSignature,
    #[error("NightClient JAR for Minecraft {mc_version} was not found on GitHub Releases (https://github.com/N3moCC/NightClient/releases). Check your internet connection or try again later.")]
    JarUnavailable { mc_version: String },
}

pub fn default_embedded_manifest() -> NightClientManifest {
    let supported = vec![
        "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11",
        "26.1", "26.1.1", "26.1.2", "26.2", "26.3",
    ]
    .into_iter()
    .map(str::to_string)
    .collect();

    let stable = NightClientRelease {
        version: "1.7.0".to_string(),
        jar_url: String::new(),
        mirror_urls: Vec::new(),
        sha256: None,
        size: None,
        signature_ed25519: None,
        min_fabric_loader: "0.19.5".to_string(),
        supported_mc: supported,
        known_conflicts: Vec::new(),
        changelog: "Universal JAR for Minecraft 1.21.4 – 26.3 (OpenGL & Vulkan)".to_string(),
    };

    let mut channels = BTreeMap::new();
    channels.insert("stable".to_string(), stable);
    NightClientManifest {
        schema_version: 1,
        channels,
    }
}

pub fn evaluate_compatibility(
    manifest: &NightClientManifest,
    channel: NightClientChannel,
    mc_version: &str,
    loader_id: &str,
    loader_version: Option<&str>,
) -> VisualsCompatibility {
    let Some(rel) = manifest.release(channel) else {
        return VisualsCompatibility::UnsupportedMcVersion {
            mc_version: mc_version.to_string(),
            supported_range: "1.21.4 – 26.3".to_string(),
        };
    };

    if !rel.supported_mc.iter().any(|v| v == mc_version) {
        return VisualsCompatibility::UnsupportedMcVersion {
            mc_version: mc_version.to_string(),
            supported_range: manifest.supported_range_label(channel),
        };
    }

    match loader_id.to_ascii_lowercase().as_str() {
        "fabric" => match loader_version.map(str::trim).filter(|s| !s.is_empty()) {
            None => VisualsCompatibility::Ready,
            Some(cur) if version_gte(cur, &rel.min_fabric_loader) => VisualsCompatibility::Ready,
            Some(cur) => VisualsCompatibility::NeedsFabricUpgrade {
                current: cur.to_string(),
                required: rel.min_fabric_loader.clone(),
            },
        },
        "vanilla" => VisualsCompatibility::NeedsSwitchToFabric {
            required_loader: rel.min_fabric_loader.clone(),
        },
        other => VisualsCompatibility::IncompatibleLoader {
            loader: other.to_string(),
        },
    }
}

pub async fn fetch_or_cached_manifest(
    net: &NetClient,
    paths: &LauncherPaths,
    manifest_url: Option<&str>,
    cancel: &CancellationToken,
) -> NightClientManifest {
    if let Some(url) = manifest_url.map(str::trim).filter(|s| !s.is_empty())
        && let Ok(remote) = net
            .fetch_json_cached::<NightClientManifest>(url, &paths.http_cache_dir(), cancel)
            .await
    {
        let _ = write_json_atomic(&paths.nightclient_manifest_cache(), &remote);
        return remote;
    }

    if let Some(cached) =
        read_json_with_backup::<NightClientManifest>(&paths.nightclient_manifest_cache())
    {
        return cached;
    }

    default_embedded_manifest()
}

pub struct JarResolveRequest<'a> {
    pub manifest: &'a NightClientManifest,
    pub channel: NightClientChannel,
    pub mc_version: &'a str,
    pub local_override: Option<&'a Path>,
    pub public_key_hex: Option<&'a str>,
}

pub fn find_cached_jar(
    paths: &LauncherPaths,
    manifest: &NightClientManifest,
    channel: NightClientChannel,
    mc_version: &str,
    local_override: Option<&Path>,
) -> Option<PathBuf> {
    if let Some(local) = local_override {
        if local.is_file() {
            return Some(local.to_path_buf());
        }
        if local.is_dir()
            && let Some(found) = find_matching_jar_in_dir(local, mc_version)
        {
            return Some(found);
        }
    }
    if let Some(dev_jar) = discover_local_workspace_jar(mc_version) {
        return Some(dev_jar);
    }
    if let Some(rel) = manifest.release(channel) {
        let safe_version = sanitize_version_for_filename(&rel.version);
        let cache_dir = paths.nightclient_cache_dir();
        let canonical = cache_dir.join(format!("NightClient-{safe_version}.jar"));
        if canonical.is_file() {
            return Some(canonical);
        }
        let legacy = cache_dir.join(format!("nightclient-{safe_version}.jar"));
        if legacy.is_file() {
            return Some(legacy);
        }
    }
    find_matching_jar_in_dir(&paths.nightclient_cache_dir(), mc_version)
}

pub async fn resolve_or_download_jar(
    net: &NetClient,
    paths: &LauncherPaths,
    req: &JarResolveRequest<'_>,
    cancel: &CancellationToken,
) -> Result<PathBuf, NightManifestError> {
    let mc_version = req.mc_version;
    if let Some(local) = req.local_override {
        if local.is_file() {
            return Ok(local.to_path_buf());
        }
        if local.is_dir()
            && let Some(found) = find_matching_jar_in_dir(local, mc_version)
        {
            return Ok(found);
        }
    }

    if let Some(dev_jar) = discover_local_workspace_jar(mc_version) {
        return Ok(dev_jar);
    }

    let rel = req
        .manifest
        .release(req.channel)
        .ok_or(NightManifestError::MissingRelease)?;

    let safe_version = sanitize_version_for_filename(&rel.version);
    let cache_dir = paths.nightclient_cache_dir();
    let dest = cache_dir.join(format!("NightClient-{safe_version}.jar"));

    if rel.jar_url.trim().is_empty() {
        if dest.is_file() {
            return Ok(dest);
        }
        let legacy = cache_dir.join(format!("nightclient-{safe_version}.jar"));
        if legacy.is_file() {
            return Ok(legacy);
        }
        if let Some(cached_match) = find_matching_jar_in_dir(&cache_dir, mc_version) {
            return Ok(cached_match);
        }
        return Err(NightManifestError::JarUnavailable {
            mc_version: mc_version.to_string(),
        });
    }

    let mut urls = vec![rel.jar_url.clone()];
    urls.extend(rel.mirror_urls.clone());

    let item = DownloadItem {
        urls,
        dest: dest.clone(),
        expected_hash: rel.sha256.clone().map(ExpectedHash::Sha256),
        expected_size: rel.size,
        label: format!("NightClient {}", rel.version),
    };

    net.download_file(&item, cancel, |_| {}).await?;

    if let (Some(sig_hex), Some(pk_hex)) = (&rel.signature_ed25519, req.public_key_hex) {
        let bytes = std::fs::read(&dest)?;
        if !verify_ed25519_signature(&bytes, sig_hex, pk_hex) {
            let _ = std::fs::remove_file(&dest);
            return Err(NightManifestError::InvalidSignature);
        }
    }

    Ok(dest)
}

pub fn verify_ed25519_signature(payload: &[u8], sig_hex: &str, pubkey_hex: &str) -> bool {
    let Ok(pk_bytes) = hex::decode(pubkey_hex.trim()) else {
        return false;
    };
    let Ok(sig_bytes) = hex::decode(sig_hex.trim()) else {
        return false;
    };
    let Ok(pk_arr): Result<[u8; 32], _> = pk_bytes.try_into() else {
        return false;
    };
    let Ok(sig_arr): Result<[u8; 64], _> = sig_bytes.try_into() else {
        return false;
    };
    let Ok(vk) = VerifyingKey::from_bytes(&pk_arr) else {
        return false;
    };
    let sig = Signature::from_bytes(&sig_arr);
    vk.verify(payload, &sig).is_ok()
}

fn sanitize_version_for_filename(version: &str) -> String {
    let mut out = String::with_capacity(version.len());
    for ch in version.trim().chars() {
        let forbidden = matches!(
            ch,
            '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|' | '\0'
        ) || ch.is_control();
        if forbidden {
            out.push('_');
        } else {
            out.push(ch);
        }
    }
    while out.contains("..") {
        out = out.replace("..", "_");
    }
    let cleaned = out.trim().trim_matches(['.', '_']);
    if cleaned.is_empty() {
        "unknown".to_string()
    } else {
        cleaned.to_string()
    }
}

#[cfg(all(debug_assertions, not(test)))]
fn discover_local_workspace_jar(mc_version: &str) -> Option<PathBuf> {
    let mut roots: Vec<PathBuf> = Vec::new();
    let mut push_ancestors = |start: PathBuf| {
        let mut cur = Some(start.as_path());
        for _ in 0..6 {
            let Some(p) = cur else { break };
            let owned = p.to_path_buf();
            if !roots.contains(&owned) {
                roots.push(owned);
            }
            cur = p.parent();
        }
    };

    if let Ok(exe) = std::env::current_exe()
        && let Some(parent) = exe.parent()
    {
        push_ancestors(parent.to_path_buf());
    }
    if let Ok(cwd) = std::env::current_dir() {
        push_ancestors(cwd);
    }

    discover_workspace_jar_in_roots(&roots, mc_version)
}

#[cfg(any(not(debug_assertions), test))]
fn discover_local_workspace_jar(_mc_version: &str) -> Option<PathBuf> {
    None
}

#[cfg(any(debug_assertions, test))]
fn is_nightclient_workspace_root(dir: &Path) -> bool {
    dir.join("settings.gradle").is_file()
        && dir.join("launcher").join("Cargo.toml").is_file()
        && dir.join("modules").join("universal").is_dir()
}

#[cfg(any(debug_assertions, test))]
fn discover_workspace_jar_in_roots(roots: &[PathBuf], mc_version: &str) -> Option<PathBuf> {
    for root in roots {
        if !is_nightclient_workspace_root(root) {
            continue;
        }
        for sub in [
            "build/distributions",
            "build/universal",
            "dist",
            "modules/universal/build/libs",
            "build/adapters",
        ] {
            let dir = root.join(sub);
            if let Some(found) = find_matching_jar_in_dir(&dir, mc_version) {
                return Some(found);
            }
        }
    }
    None
}

fn candidate_jar_key(path: &Path, name: &str, is_exact_adapter: bool) -> impl Ord + use<> {
    let version = extract_version_from_jar_filename(name);
    let has_versioned_name = version.is_some();
    (
        version,
        is_full_nightclient_variant(name),
        is_exact_adapter,
        has_versioned_name,
        name.starts_with("NightClient"),
        name.to_ascii_lowercase(),
        path.to_path_buf(),
    )
}

fn find_matching_jar_in_dir(dir: &Path, mc_version: &str) -> Option<PathBuf> {
    let entries = std::fs::read_dir(dir).ok()?;
    let mc_suffix = format!("+mc{}.jar", mc_version.to_ascii_lowercase());
    let mut candidates: Vec<(PathBuf, String, bool)> = Vec::new();

    for entry in entries.flatten() {
        let p = entry.path();
        if !p.is_file() {
            continue;
        }
        let Some(name) = p.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        let lower = name.to_ascii_lowercase();
        if !lower.contains("nightclient")
            || !lower.ends_with(".jar")
            || lower.contains("sources")
            || lower.contains("javadoc")
        {
            continue;
        }
        let is_exact_adapter = if lower.ends_with(&mc_suffix) {
            true
        } else if !lower.contains("+mc") {
            false
        } else {
            continue;
        };

        let name = name.to_string();
        candidates.push((p, name, is_exact_adapter));
    }

    candidates
        .into_iter()
        .max_by_key(|(p, name, is_exact_adapter)| candidate_jar_key(p, name, *is_exact_adapter))
        .map(|(p, _, _)| p)
}

pub fn version_gte(a: &str, b: &str) -> bool {
    let (Some(va), Some(vb)) = (SemVer::parse(a), SemVer::parse(b)) else {
        return false;
    };
    va >= vb
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn evaluates_visuals_compatibility_cases() {
        let m = default_embedded_manifest();
        assert_eq!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.4", "fabric", Some("0.19.5")),
            VisualsCompatibility::Ready
        );
        assert_eq!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "26.3", "fabric", Some("0.20.1")),
            VisualsCompatibility::Ready
        );
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.4", "fabric", Some("0.16.10")),
            VisualsCompatibility::NeedsFabricUpgrade { .. }
        ));
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.4", "vanilla", None),
            VisualsCompatibility::NeedsSwitchToFabric { .. }
        ));
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.4", "neoforge", Some("21.4.0")),
            VisualsCompatibility::IncompatibleLoader { .. }
        ));
        assert_eq!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.4", "fabric", None),
            VisualsCompatibility::Ready
        );
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.16.5", "fabric", Some("0.19.5")),
            VisualsCompatibility::UnsupportedMcVersion { .. }
        ));
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.20.1", "fabric", Some("0.19.5")),
            VisualsCompatibility::UnsupportedMcVersion { .. }
        ));
        assert!(matches!(
            evaluate_compatibility(&m, NightClientChannel::Stable, "1.21.3", "fabric", Some("0.19.5")),
            VisualsCompatibility::UnsupportedMcVersion { .. }
        ));

        let dir = tempfile::tempdir().unwrap();
        std::fs::write(dir.path().join("NightClient-1.4+mc1.21.1.jar"), b"a").unwrap();
        std::fs::write(dir.path().join("NightClient-1.4+mc1.21.11.jar"), b"b").unwrap();
        let found = find_matching_jar_in_dir(dir.path(), "1.21.1").unwrap();
        assert!(found.ends_with("NightClient-1.4+mc1.21.1.jar"));
        assert!(find_matching_jar_in_dir(dir.path(), "1.21.4").is_none());
    }

    #[test]
    fn version_gte_handles_prereleases_and_build_metadata() {
        assert!(!version_gte("0.19.5-beta.1", "0.19.5"));
        assert!(!version_gte("0.19.5-beta", "0.19.5"));
        assert!(version_gte("0.19.5", "0.19.5-beta.1"));
        assert!(version_gte("0.19.5-beta.10", "0.19.5-beta.2"));
        assert!(!version_gte("0.19.5-beta.2", "0.19.5-beta.10"));
        assert!(version_gte("0.19.5+build.1", "0.19.5"));
        assert!(version_gte("0.19.6-beta.1", "0.19.5"));

        let m = default_embedded_manifest();
        assert!(matches!(
            evaluate_compatibility(
                &m,
                NightClientChannel::Stable,
                "1.21.4",
                "fabric",
                Some("0.19.5-beta.1")
            ),
            VisualsCompatibility::NeedsFabricUpgrade { .. }
        ));
    }

    #[test]
    fn find_matching_jar_prefers_newest_full_jar_and_skips_javadoc() {
        let dir = tempfile::tempdir().unwrap();
        std::fs::write(dir.path().join("nightclient-1.4.0.jar"), b"a").unwrap();
        std::fs::write(dir.path().join("NightClient-1.9.0.jar"), b"b").unwrap();
        std::fs::write(dir.path().join("NightClient-1.10.0.jar"), b"c").unwrap();
        std::fs::write(dir.path().join("NightClient-1.10.0-javadoc.jar"), b"d").unwrap();
        std::fs::write(dir.path().join("NightClient-1.10.0-sources.jar"), b"e").unwrap();
        let found = find_matching_jar_in_dir(dir.path(), "1.21.4").unwrap();
        assert!(found.ends_with("NightClient-1.10.0.jar"));

        let dir2 = tempfile::tempdir().unwrap();
        std::fs::write(dir2.path().join("NightClient-store-1.5.0+mc1.21.4.jar"), b"a").unwrap();
        std::fs::write(dir2.path().join("NightClient-1.5.0+mc1.21.4.jar"), b"b").unwrap();
        let found2 = find_matching_jar_in_dir(dir2.path(), "1.21.4").unwrap();
        assert!(found2.ends_with("NightClient-1.5.0+mc1.21.4.jar"));

        let dir3 = tempfile::tempdir().unwrap();
        std::fs::write(dir3.path().join("NightClient-1.4.0+mc1.21.4.jar"), b"a").unwrap();
        std::fs::write(dir3.path().join("NightClient-1.5.0.jar"), b"b").unwrap();
        let found3 = find_matching_jar_in_dir(dir3.path(), "1.21.4").unwrap();
        assert!(found3.ends_with("NightClient-1.5.0.jar"));
    }

    #[test]
    fn sanitizes_version_strings_for_cache_filenames() {
        assert_eq!(sanitize_version_for_filename("1.5.0"), "1.5.0");
        assert_eq!(sanitize_version_for_filename("1.5.0-beta.1"), "1.5.0-beta.1");
        assert_eq!(sanitize_version_for_filename("release/1.5.0"), "release_1.5.0");
        assert_eq!(sanitize_version_for_filename("/../../../evil"), "evil");
        assert_eq!(sanitize_version_for_filename(r"\..\..\..\evil"), "evil");
        assert_eq!(sanitize_version_for_filename("..."), "unknown");
    }

    #[test]
    fn workspace_discovery_requires_nightclient_repo_markers() {
        let dir = tempfile::tempdir().unwrap();
        let untrusted = dir.path().join("untrusted");
        std::fs::create_dir_all(untrusted.join("dist")).unwrap();
        std::fs::write(untrusted.join("dist/NightClient-9.9.9.jar"), b"hijack").unwrap();
        assert!(discover_workspace_jar_in_roots(std::slice::from_ref(&untrusted), "1.21.4").is_none());

        let repo = dir.path().join("repo");
        std::fs::create_dir_all(repo.join("launcher")).unwrap();
        std::fs::create_dir_all(repo.join("modules/universal")).unwrap();
        std::fs::create_dir_all(repo.join("build/distributions")).unwrap();
        std::fs::write(repo.join("settings.gradle"), b"rootProject.name = 'NightClient'").unwrap();
        std::fs::write(repo.join("launcher/Cargo.toml"), b"[workspace]").unwrap();
        let expected = repo.join("build/distributions/NightClient-1.5.0.jar");
        std::fs::write(&expected, b"dev").unwrap();
        assert_eq!(
            discover_workspace_jar_in_roots(&[untrusted, repo], "1.21.4"),
            Some(expected)
        );
    }

    #[tokio::test]
    async fn resolve_or_download_prefers_exact_manifest_version_when_offline() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        paths.ensure_all().unwrap();
        let cache = paths.nightclient_cache_dir();
        std::fs::write(cache.join("NightClient-1.4.0+mc1.21.4.jar"), b"old-adapter").unwrap();
        std::fs::write(cache.join("nightclient-1.4.0.jar"), b"old-lower").unwrap();
        let exact = cache.join("NightClient-1.7.0.jar");
        std::fs::write(&exact, b"exact").unwrap();

        let manifest = default_embedded_manifest();
        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        let resolved = resolve_or_download_jar(
            &net,
            &paths,
            &JarResolveRequest {
                manifest: &manifest,
                channel: NightClientChannel::Stable,
                mc_version: "1.21.4",
                local_override: None,
                public_key_hex: None,
            },
            &cancel,
        )
        .await
        .unwrap();
        assert_eq!(resolved, exact);
    }
}
