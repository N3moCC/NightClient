use crate::instance::LoaderKind;
use crate::mojang::{
    ArgumentSpec, StringOrVec, VersionProfile, ensure_vanilla_profile, merge_profiles,
};
use nl_net::{DownloadItem, NetClient, NetError};
use nl_platform::LauncherPaths;
use serde::Deserialize;
use std::collections::{BTreeMap, BTreeSet, HashMap};
use std::fs;
use std::path::{Component, Path, PathBuf};
use std::sync::{Arc, Mutex as StdMutex, OnceLock, Weak};
use std::time::SystemTime;
use thiserror::Error;
use tokio::sync::{Mutex as AsyncMutex, OwnedMutexGuard};
use tokio_util::sync::CancellationToken;

const MAX_VERSION_TOKEN_LEN: usize = 96;
const MAX_PATH_SEGMENT_LEN: usize = 240;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LoaderVersionOption {
    pub version: String,
    pub stable: bool,
    pub recommended: bool,
}

#[derive(Debug, Error)]
pub enum LoaderError {
    #[error("network error: {0}")]
    Net(#[from] NetError),
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("json error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("no {loader} version available for Minecraft {mc_version}")]
    NoLoaderVersion { loader: String, mc_version: String },
    #[error("{loader} headless installer failed: {detail}")]
    InstallerFailed { loader: String, detail: String },
    #[error("invalid {kind} identifier: {value:?}")]
    InvalidVersion { kind: &'static str, value: String },
}

#[derive(Deserialize)]
struct ForgePromoResp {
    promos: BTreeMap<String, String>,
}

struct InstallerSpec<'a> {
    loader: LoaderKind,
    mc_version: &'a str,
    chosen_version: &'a str,
    preferred_ids: &'a [String],
    installer_url: &'a str,
    filename: &'a str,
}

fn is_windows_reserved_name(name: &str) -> bool {
    let base = name.split('.').next().unwrap_or(name);
    matches!(
        base.to_ascii_lowercase().as_str(),
        "con"
            | "prn"
            | "aux"
            | "nul"
            | "com1"
            | "com2"
            | "com3"
            | "com4"
            | "com5"
            | "com6"
            | "com7"
            | "com8"
            | "com9"
            | "lpt1"
            | "lpt2"
            | "lpt3"
            | "lpt4"
            | "lpt5"
            | "lpt6"
            | "lpt7"
            | "lpt8"
            | "lpt9"
    )
}

fn is_safe_single_path_segment(raw: &str) -> bool {
    if raw.is_empty() || raw.len() > MAX_PATH_SEGMENT_LEN {
        return false;
    }
    if !raw.as_bytes()[0].is_ascii_alphanumeric() || raw.ends_with('.') || raw.contains("..") {
        return false;
    }
    if !raw
        .bytes()
        .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b'_' | b'+'))
    {
        return false;
    }
    if is_windows_reserved_name(raw) {
        return false;
    }
    let mut comps = Path::new(raw).components();
    matches!(comps.next(), Some(Component::Normal(_))) && comps.next().is_none()
}

fn is_safe_version_token(raw: &str) -> bool {
    raw.len() <= MAX_VERSION_TOKEN_LEN && is_safe_single_path_segment(raw)
}

fn validate_version_token(kind: &'static str, raw: &str) -> Result<(), LoaderError> {
    if is_safe_version_token(raw) {
        Ok(())
    } else {
        Err(LoaderError::InvalidVersion {
            kind,
            value: raw.to_string(),
        })
    }
}

pub async fn fetch_loader_versions(
    net: &NetClient,
    paths: &LauncherPaths,
    loader: LoaderKind,
    mc_version: &str,
    cancel: &CancellationToken,
) -> Result<Vec<LoaderVersionOption>, LoaderError> {
    if loader == LoaderKind::Vanilla {
        return Ok(Vec::new());
    }
    validate_version_token("Minecraft version", mc_version)?;
    if cancel.is_cancelled() {
        return Err(LoaderError::Net(NetError::Cancelled));
    }

    match loader {
        LoaderKind::Vanilla => Ok(Vec::new()),
        LoaderKind::Fabric => {
            #[derive(Deserialize)]
            struct FabricEntry {
                loader: FabricLoaderMeta,
            }
            #[derive(Deserialize)]
            struct FabricLoaderMeta {
                version: String,
                stable: bool,
            }
            let url = format!("https://meta.fabricmc.net/v2/versions/loader/{mc_version}");
            let list: Vec<FabricEntry> = net
                .fetch_json_cached(&url, &paths.http_cache_dir(), cancel)
                .await?;
            let mut marked_rec = false;
            Ok(list
                .into_iter()
                .filter(|e| is_safe_version_token(&e.loader.version))
                .map(|e| {
                    let rec = if !marked_rec && e.loader.stable {
                        marked_rec = true;
                        true
                    } else {
                        false
                    };
                    LoaderVersionOption {
                        version: e.loader.version,
                        stable: e.loader.stable,
                        recommended: rec,
                    }
                })
                .collect())
        }
        LoaderKind::Quilt => {
            #[derive(Deserialize)]
            struct QuiltEntry {
                loader: QuiltLoaderMeta,
            }
            #[derive(Deserialize)]
            struct QuiltLoaderMeta {
                version: String,
            }
            let url = format!("https://meta.quiltmc.org/v3/versions/loader/{mc_version}");
            let mut list: Vec<QuiltEntry> = net
                .fetch_json_cached(&url, &paths.http_cache_dir(), cancel)
                .await?;
            list.retain(|e| is_safe_version_token(&e.loader.version));
            list.sort_by(|a, b| compare_version_desc(&a.loader.version, &b.loader.version));
            let mut marked_rec = false;
            Ok(list
                .into_iter()
                .map(|e| {
                    let stable = !e.loader.version.contains("beta")
                        && !e.loader.version.contains("alpha");
                    let rec = if !marked_rec && stable {
                        marked_rec = true;
                        true
                    } else {
                        false
                    };
                    LoaderVersionOption {
                        version: e.loader.version,
                        stable,
                        recommended: rec,
                    }
                })
                .collect())
        }
        LoaderKind::NeoForge => {
            #[derive(Deserialize)]
            struct NeoResp {
                versions: Vec<String>,
            }
            let mut raw_versions: Vec<String> = if mc_version == "1.20.1" {
                let url =
                    "https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/forge";
                let resp: NeoResp = net
                    .fetch_json_cached(url, &paths.http_cache_dir(), cancel)
                    .await?;
                resp.versions
                    .into_iter()
                    .filter_map(|v| v.strip_prefix("1.20.1-").map(str::to_string))
                    .filter(|v| is_safe_version_token(v))
                    .collect()
            } else {
                let url =
                    "https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge";
                let resp: NeoResp = net
                    .fetch_json_cached(url, &paths.http_cache_dir(), cancel)
                    .await?;
                let prefix = neoforge_prefix_for_mc(mc_version);
                resp.versions
                    .into_iter()
                    .filter(|v| !prefix.is_empty() && v.starts_with(&prefix))
                    .filter(|v| is_safe_version_token(v))
                    .collect()
            };
            raw_versions.sort_by(|a, b| compare_version_desc(a, b));
            let mut marked_rec = false;
            Ok(raw_versions
                .into_iter()
                .map(|v| {
                    let stable = !v.contains("beta") && !v.contains("alpha");
                    let rec = if !marked_rec && stable {
                        marked_rec = true;
                        true
                    } else {
                        false
                    };
                    LoaderVersionOption {
                        version: v,
                        stable,
                        recommended: rec,
                    }
                })
                .collect())
        }
        LoaderKind::Forge => {
            let promo_url =
                "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json";
            let promo_res: Result<ForgePromoResp, NetError> = net
                .fetch_json_cached(promo_url, &paths.http_cache_dir(), cancel)
                .await;
            if matches!(promo_res, Err(NetError::Cancelled)) || cancel.is_cancelled() {
                return Err(LoaderError::Net(NetError::Cancelled));
            }
            let meta_url =
                "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml";
            let meta_res = net.fetch_bytes(meta_url, cancel).await;
            assemble_forge_versions(mc_version, promo_res, meta_res, cancel.is_cancelled())
        }
    }
}

fn assemble_forge_versions(
    mc_version: &str,
    promo_res: Result<ForgePromoResp, NetError>,
    meta_res: Result<Vec<u8>, NetError>,
    cancelled: bool,
) -> Result<Vec<LoaderVersionOption>, LoaderError> {
    if cancelled {
        return Err(LoaderError::Net(NetError::Cancelled));
    }
    let mut promo_err: Option<NetError> = None;
    let promo = match promo_res {
        Ok(p) => Some(p),
        Err(NetError::Cancelled) => return Err(LoaderError::Net(NetError::Cancelled)),
        Err(err) => {
            tracing::warn!("Failed to fetch Forge promotions JSON: {err}");
            promo_err = Some(err);
            None
        }
    };

    let recommended = promo
        .as_ref()
        .and_then(|p| p.promos.get(&format!("{mc_version}-recommended")))
        .filter(|v| is_safe_version_token(v))
        .cloned();
    let latest = promo
        .as_ref()
        .and_then(|p| p.promos.get(&format!("{mc_version}-latest")))
        .filter(|v| is_safe_version_token(v))
        .cloned();

    let mut out = Vec::new();
    let mut seen = BTreeSet::new();

    if let Some(ref rec) = recommended
        && seen.insert(rec.clone())
    {
        out.push(LoaderVersionOption {
            version: rec.clone(),
            stable: true,
            recommended: true,
        });
    }
    if let Some(ref lat) = latest
        && seen.insert(lat.clone())
    {
        out.push(LoaderVersionOption {
            version: lat.clone(),
            stable: false,
            recommended: recommended.is_none(),
        });
    }

    let mut meta_err: Option<NetError> = None;
    match meta_res {
        Ok(bytes) => {
            let xml = String::from_utf8_lossy(&bytes);
            for ver in parse_forge_maven_xml(&xml, mc_version) {
                if seen.insert(ver.clone()) {
                    out.push(LoaderVersionOption {
                        version: ver,
                        stable: true,
                        recommended: false,
                    });
                }
            }
        }
        Err(NetError::Cancelled) => return Err(LoaderError::Net(NetError::Cancelled)),
        Err(err) => {
            tracing::warn!("Failed to fetch Forge maven metadata: {err}");
            meta_err = Some(err);
        }
    }

    if out.is_empty()
        && let Some(err) = promo_err.or(meta_err)
    {
        return Err(LoaderError::Net(err));
    }
    Ok(out)
}

pub fn parse_forge_maven_xml(xml: &str, mc_version: &str) -> Vec<String> {
    let prefix = format!("{mc_version}-");
    let mut versions = Vec::new();
    let mut rest = xml;
    while let Some(start) = rest.find("<version>") {
        let after = &rest[start + 9..];
        let Some(end) = after.find("</version>") else {
            break;
        };
        let raw = after[..end].trim();
        if let Some(forge_ver) = raw.strip_prefix(&prefix)
            && is_safe_version_token(forge_ver)
        {
            versions.push(forge_ver.to_string());
        }
        rest = &after[end + 10..];
    }
    versions.reverse();
    versions
}

fn compare_version_desc(a: &str, b: &str) -> std::cmp::Ordering {
    let split = |s: &str| -> (Vec<u32>, bool, Vec<u32>) {
        let (base, pre) = match s.split_once('-') {
            Some((l, r)) => (l, Some(r)),
            None => (s, None),
        };
        let parse_nums = |part: &str| -> Vec<u32> {
            part.split(|c: char| !c.is_ascii_digit())
                .filter(|p| !p.is_empty())
                .filter_map(|p| p.parse::<u32>().ok())
                .collect()
        };
        (
            parse_nums(base),
            pre.is_none(),
            pre.map(parse_nums).unwrap_or_default(),
        )
    };
    let (ba, sa, pa) = split(a);
    let (bb, sb, pb) = split(b);
    bb.cmp(&ba)
        .then_with(|| sb.cmp(&sa))
        .then_with(|| pb.cmp(&pa))
        .then_with(|| b.cmp(a))
}

fn dir_matches_version_token(name: &str, version_token: &str) -> bool {
    name == version_token
        || name.ends_with(&format!("-{version_token}"))
        || name.contains(&format!("-{version_token}-"))
}

fn collect_argument_strings(profile: &VersionProfile) -> Vec<&str> {
    let mut out = Vec::new();
    if let Some(ref args) = profile.arguments {
        for spec in args.game.iter().chain(args.jvm.iter()) {
            match spec {
                ArgumentSpec::Simple(s) => out.push(s.as_str()),
                ArgumentSpec::Conditional { value, .. } => match value {
                    StringOrVec::One(s) => out.push(s.as_str()),
                    StringOrVec::Many(list) => out.extend(list.iter().map(String::as_str)),
                },
            }
        }
    }
    if let Some(ref legacy) = profile.minecraft_arguments {
        out.extend(legacy.split_whitespace());
    }
    out
}

fn profile_matches_loader(
    dir_name: &str,
    profile: &VersionProfile,
    loader: LoaderKind,
    mc_version: &str,
    version_token: &str,
) -> bool {
    if profile.id.trim().is_empty() || !dir_matches_version_token(&profile.id, version_token) {
        return false;
    }
    if profile.inherits_from.as_deref() != Some(mc_version) {
        return false;
    }

    let arg_tokens = collect_argument_strings(profile);
    let has_neoforge_marker = profile.libraries.iter().any(|lib| {
        lib.name.starts_with("net.neoforged:") || lib.name.starts_with("net.neoforged.")
    }) || arg_tokens.iter().any(|tok| {
        *tok == "--fml.neoForgeVersion"
            || *tok == "--fml.neoFormVersion"
            || tok.contains("net.neoforged")
    }) || profile
        .main_class
        .as_deref()
        .is_some_and(|mc| mc.contains("neoforged"));

    let has_forge_marker = !has_neoforge_marker
        && (profile
            .libraries
            .iter()
            .any(|lib| lib.name.starts_with("net.minecraftforge:"))
            || profile
                .main_class
                .as_deref()
                .is_some_and(|mc| mc.contains("minecraftforge"))
            || arg_tokens
                .iter()
                .any(|tok| tok.contains("net.minecraftforge")));

    let has_other_loader_marker = profile.libraries.iter().any(|lib| {
        lib.name.starts_with("net.fabricmc:") || lib.name.starts_with("org.quiltmc:")
    }) || profile
        .main_class
        .as_deref()
        .is_some_and(|mc| mc.contains("fabricmc") || mc.contains("quiltmc"));

    if has_other_loader_marker {
        return false;
    }

    let dir_lower = dir_name.to_ascii_lowercase();
    let id_lower = profile.id.to_ascii_lowercase();

    match loader {
        LoaderKind::NeoForge => {
            if has_neoforge_marker {
                return true;
            }
            if has_forge_marker {
                return false;
            }
            let neo_1201_prefix = format!("forge-{mc_version}-").to_ascii_lowercase();
            let is_neo_name = |s: &str| {
                s.starts_with("neoforge-")
                    || (mc_version == "1.20.1" && s.starts_with(&neo_1201_prefix))
            };
            is_neo_name(&dir_lower) && is_neo_name(&id_lower)
        }
        LoaderKind::Forge => {
            if has_neoforge_marker {
                return false;
            }
            if has_forge_marker {
                return true;
            }
            let forge_prefix = format!("{mc_version}-forge").to_ascii_lowercase();
            let is_forge_name = |s: &str| !s.starts_with("neoforge-") && s.starts_with(&forge_prefix);
            is_forge_name(&dir_lower) && is_forge_name(&id_lower)
        }
        _ => false,
    }
}

fn load_installed_profile(
    versions_dir: &Path,
    preferred_ids: &[String],
    loader: LoaderKind,
    mc_version: &str,
    version_token: &str,
) -> Option<(PathBuf, VersionProfile)> {
    let try_load = |dir_name: &str, path: PathBuf| -> Option<(PathBuf, VersionProfile)> {
        if !path.is_file() {
            return None;
        }
        let bytes = fs::read(&path).ok()?;
        let profile = match serde_json::from_slice::<VersionProfile>(&bytes) {
            Ok(p) => p,
            Err(err) => {
                tracing::warn!(
                    "Ignoring corrupted loader profile JSON {}: {err}",
                    path.display()
                );
                return None;
            }
        };
        if profile_matches_loader(dir_name, &profile, loader, mc_version, version_token) {
            Some((path, profile))
        } else {
            None
        }
    };

    for id in preferred_ids {
        if !is_safe_single_path_segment(id) {
            continue;
        }
        let candidate = versions_dir.join(id).join(format!("{id}.json"));
        if let Some(found) = try_load(id, candidate) {
            return Some(found);
        }
    }

    let entries = fs::read_dir(versions_dir).ok()?;
    for entry in entries.flatten() {
        let dir = entry.path();
        if !dir.is_dir() {
            continue;
        }
        let Some(name) = dir.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if !is_safe_single_path_segment(name) || !dir_matches_version_token(name, version_token) {
            continue;
        }
        let json = dir.join(format!("{name}.json"));
        if let Some(found) = try_load(name, json) {
            return Some(found);
        }
    }
    None
}

pub async fn resolve_loader_profile(
    net: &NetClient,
    paths: &LauncherPaths,
    mc_version: &str,
    loader: LoaderKind,
    requested_loader_version: Option<&str>,
    java_executable_for_installer: Option<&Path>,
    cancel: &CancellationToken,
) -> Result<(VersionProfile, Option<String>), LoaderError> {
    validate_version_token("Minecraft version", mc_version)?;
    let explicit_requested = match requested_loader_version {
        Some(v) if v.bytes().all(|b| b == b' ') => None,
        Some(v) => {
            if loader != LoaderKind::Vanilla {
                validate_version_token("loader version", v)?;
            }
            Some(v)
        }
        None => None,
    };

    let vanilla = ensure_vanilla_profile(net, paths, mc_version, cancel).await?;
    if loader == LoaderKind::Vanilla {
        return Ok((vanilla, None));
    }

    let chosen_version = match explicit_requested {
        Some(v) => v.to_string(),
        None => {
            let available = fetch_loader_versions(net, paths, loader, mc_version, cancel).await?;
            available
                .iter()
                .find(|v| v.recommended)
                .or_else(|| available.iter().find(|v| v.stable))
                .or_else(|| available.first())
                .map(|v| v.version.clone())
                .ok_or_else(|| LoaderError::NoLoaderVersion {
                    loader: loader.display_name().to_string(),
                    mc_version: mc_version.to_string(),
                })?
        }
    };
    validate_version_token("loader version", &chosen_version)?;

    match loader {
        LoaderKind::Vanilla => Ok((vanilla, None)),
        LoaderKind::Fabric => {
            let profile_id = format!("fabric-loader-{chosen_version}-{mc_version}");
            if !is_safe_single_path_segment(&profile_id) {
                return Err(LoaderError::InvalidVersion {
                    kind: "profile",
                    value: profile_id,
                });
            }
            let local = paths
                .versions_dir()
                .join(&profile_id)
                .join(format!("{profile_id}.json"));
            let child = if let Ok(raw) = fs::read(&local)
                && let Ok(parsed) = serde_json::from_slice::<VersionProfile>(&raw)
                && parsed.inherits_from.as_deref() == Some(mc_version)
            {
                parsed
            } else {
                let url = format!(
                    "https://meta.fabricmc.net/v2/versions/loader/{mc_version}/{chosen_version}/profile/json"
                );
                let parsed: VersionProfile = net.fetch_json(&url, cancel).await?;
                let _ = nl_platform::write_json_atomic(&local, &parsed);
                parsed
            };
            Ok((merge_profiles(vanilla, child), Some(chosen_version)))
        }
        LoaderKind::Quilt => {
            let profile_id = format!("quilt-loader-{chosen_version}-{mc_version}");
            if !is_safe_single_path_segment(&profile_id) {
                return Err(LoaderError::InvalidVersion {
                    kind: "profile",
                    value: profile_id,
                });
            }
            let local = paths
                .versions_dir()
                .join(&profile_id)
                .join(format!("{profile_id}.json"));
            let child = if let Ok(raw) = fs::read(&local)
                && let Ok(parsed) = serde_json::from_slice::<VersionProfile>(&raw)
                && parsed.inherits_from.as_deref() == Some(mc_version)
            {
                parsed
            } else {
                let url = format!(
                    "https://meta.quiltmc.org/v3/versions/loader/{mc_version}/{chosen_version}/profile/json"
                );
                let parsed: VersionProfile = net.fetch_json(&url, cancel).await?;
                let _ = nl_platform::write_json_atomic(&local, &parsed);
                parsed
            };
            Ok((merge_profiles(vanilla, child), Some(chosen_version)))
        }
        LoaderKind::NeoForge => {
            let preferred_ids = if mc_version == "1.20.1" {
                vec![
                    format!("forge-1.20.1-{chosen_version}"),
                    format!("neoforge-1.20.1-{chosen_version}"),
                    format!("neoforge-{chosen_version}"),
                ]
            } else {
                vec![format!("neoforge-{chosen_version}")]
            };
            let (installer_url, filename) = if mc_version == "1.20.1" {
                (
                    format!(
                        "https://maven.neoforged.net/releases/net/neoforged/forge/1.20.1-{chosen_version}/forge-1.20.1-{chosen_version}-installer.jar"
                    ),
                    format!("neoforge-1.20.1-{chosen_version}-installer.jar"),
                )
            } else {
                (
                    format!(
                        "https://maven.neoforged.net/releases/net/neoforged/neoforge/{chosen_version}/neoforge-{chosen_version}-installer.jar"
                    ),
                    format!("neoforge-{chosen_version}-installer.jar"),
                )
            };
            let spec = InstallerSpec {
                loader: LoaderKind::NeoForge,
                mc_version,
                chosen_version: &chosen_version,
                preferred_ids: &preferred_ids,
                installer_url: &installer_url,
                filename: &filename,
            };
            let child = resolve_installer_loader_profile(
                net,
                paths,
                &spec,
                java_executable_for_installer,
                cancel,
            )
            .await?;
            Ok((merge_profiles(vanilla, child), Some(chosen_version)))
        }
        LoaderKind::Forge => {
            let preferred_ids = vec![format!("{mc_version}-forge-{chosen_version}")];
            let installer_url = format!(
                "https://maven.minecraftforge.net/net/minecraftforge/forge/{mc_version}-{chosen_version}/forge-{mc_version}-{chosen_version}-installer.jar"
            );
            let filename = format!("forge-{mc_version}-{chosen_version}-installer.jar");
            let spec = InstallerSpec {
                loader: LoaderKind::Forge,
                mc_version,
                chosen_version: &chosen_version,
                preferred_ids: &preferred_ids,
                installer_url: &installer_url,
                filename: &filename,
            };
            let child = resolve_installer_loader_profile(
                net,
                paths,
                &spec,
                java_executable_for_installer,
                cancel,
            )
            .await?;
            Ok((merge_profiles(vanilla, child), Some(chosen_version)))
        }
    }
}

fn installer_mutex_for_root(root_key: &Path) -> Arc<AsyncMutex<()>> {
    static LOCKS: OnceLock<StdMutex<HashMap<PathBuf, Weak<AsyncMutex<()>>>>> = OnceLock::new();
    let map = LOCKS.get_or_init(|| StdMutex::new(HashMap::new()));
    let mut guard = map
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner);
    guard.retain(|_, v| v.strong_count() > 0);
    if let Some(existing) = guard.get(root_key).and_then(Weak::upgrade) {
        return existing;
    }
    let created = Arc::new(AsyncMutex::new(()));
    guard.insert(root_key.to_path_buf(), Arc::downgrade(&created));
    created
}

async fn acquire_installer_lock(
    lock_key: &Path,
    cancel: &CancellationToken,
) -> Result<OwnedMutexGuard<()>, LoaderError> {
    if cancel.is_cancelled() {
        return Err(LoaderError::Net(NetError::Cancelled));
    }
    let mutex = installer_mutex_for_root(lock_key);
    tokio::select! {
        biased;
        _ = cancel.cancelled() => Err(LoaderError::Net(NetError::Cancelled)),
        guard = mutex.lock_owned() => Ok(guard),
    }
}

fn is_parseable_profile_json(path: &Path) -> bool {
    fs::read(path)
        .ok()
        .and_then(|b| serde_json::from_slice::<VersionProfile>(&b).ok())
        .is_some_and(|p| !p.id.trim().is_empty())
}

fn remove_corrupt_preferred_profiles(versions_dir: &Path, preferred_ids: &[String]) {
    for id in preferred_ids {
        if !is_safe_single_path_segment(id) {
            continue;
        }
        let json = versions_dir.join(id).join(format!("{id}.json"));
        if json.is_file() && !is_parseable_profile_json(&json) {
            tracing::warn!("Removing corrupted loader profile JSON: {}", json.display());
            let _ = fs::remove_file(&json);
        }
    }
}

fn snapshot_version_profile_mtimes(versions_dir: &Path) -> HashMap<String, Option<SystemTime>> {
    let mut out = HashMap::new();
    let Ok(entries) = fs::read_dir(versions_dir) else {
        return out;
    };
    for entry in entries.flatten() {
        let dir = entry.path();
        if !dir.is_dir() {
            continue;
        }
        let Some(name) = dir.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        let json = dir.join(format!("{name}.json"));
        let mtime = fs::metadata(&json).ok().and_then(|m| m.modified().ok());
        out.insert(name.to_string(), mtime);
    }
    out
}

fn cleanup_partial_installer_outputs(
    versions_dir: &Path,
    pre_existing: &HashMap<String, Option<SystemTime>>,
    spec: &InstallerSpec<'_>,
) {
    remove_corrupt_preferred_profiles(versions_dir, spec.preferred_ids);
    let Ok(entries) = fs::read_dir(versions_dir) else {
        return;
    };
    for entry in entries.flatten() {
        let dir = entry.path();
        if !dir.is_dir() {
            continue;
        }
        let Some(name) = dir.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        let lower = name.to_ascii_lowercase();
        if lower.starts_with("fabric-loader-") || lower.starts_with("quilt-loader-") {
            continue;
        }
        let relevant = spec.preferred_ids.iter().any(|id| id == name)
            || dir_matches_version_token(name, spec.chosen_version);
        if !relevant {
            continue;
        }
        let json = dir.join(format!("{name}.json"));
        match pre_existing.get(name) {
            None => {
                let belongs_to_other_loader = json.is_file()
                    && fs::read(&json)
                        .ok()
                        .and_then(|b| serde_json::from_slice::<VersionProfile>(&b).ok())
                        .is_some_and(|p| {
                            !profile_matches_loader(
                                name,
                                &p,
                                spec.loader,
                                spec.mc_version,
                                spec.chosen_version,
                            )
                        });
                if !belongs_to_other_loader {
                    tracing::warn!(
                        "Cleaning up partial loader profile directory after failed/cancelled install: {}",
                        dir.display()
                    );
                    let _ = fs::remove_dir_all(&dir);
                }
            }
            Some(None) => {
                if json.is_file() {
                    let _ = fs::remove_file(&json);
                }
            }
            Some(Some(prev_mtime)) => {
                let cur_mtime = fs::metadata(&json).ok().and_then(|m| m.modified().ok());
                if json.is_file()
                    && cur_mtime.as_ref() != Some(prev_mtime)
                    && !is_parseable_profile_json(&json)
                {
                    let _ = fs::remove_file(&json);
                }
            }
        }
    }
}

async fn resolve_installer_loader_profile(
    net: &NetClient,
    paths: &LauncherPaths,
    spec: &InstallerSpec<'_>,
    java_executable_for_installer: Option<&Path>,
    cancel: &CancellationToken,
) -> Result<VersionProfile, LoaderError> {
    if !is_safe_single_path_segment(spec.filename) {
        return Err(LoaderError::InvalidVersion {
            kind: "installer filename",
            value: spec.filename.to_string(),
        });
    }

    let root_abs = std::path::absolute(&paths.root)?;
    fs::create_dir_all(&root_abs)?;
    let lock_key = fs::canonicalize(&root_abs).unwrap_or_else(|_| root_abs.clone());
    let _lock_guard = acquire_installer_lock(&lock_key, cancel).await?;

    let versions_dir = root_abs.join("versions");
    if let Some((_path, profile)) = load_installed_profile(
        &versions_dir,
        spec.preferred_ids,
        spec.loader,
        spec.mc_version,
        spec.chosen_version,
    ) {
        return Ok(profile);
    }

    remove_corrupt_preferred_profiles(&versions_dir, spec.preferred_ids);
    let pre_existing = snapshot_version_profile_mtimes(&versions_dir);

    if let Err(err) = run_headless_installer_locked(
        net,
        &root_abs,
        spec,
        java_executable_for_installer,
        cancel,
    )
    .await
    {
        cleanup_partial_installer_outputs(&versions_dir, &pre_existing, spec);
        return Err(err);
    }

    if let Some((_path, profile)) = load_installed_profile(
        &versions_dir,
        spec.preferred_ids,
        spec.loader,
        spec.mc_version,
        spec.chosen_version,
    ) {
        return Ok(profile);
    }

    cleanup_partial_installer_outputs(&versions_dir, &pre_existing, spec);
    let installer_dir = root_abs.join("cache").join("installers");
    let _ = fs::remove_file(installer_dir.join(spec.filename));
    let _ = fs::remove_file(installer_dir.join(format!("{}.part", spec.filename)));
    Err(LoaderError::InstallerFailed {
        loader: spec.loader.display_name().to_string(),
        detail: format!(
            "profile JSON for {} {} not found or invalid after install",
            spec.loader.display_name(),
            spec.chosen_version
        ),
    })
}

fn console_java_exe(java: &Path) -> PathBuf {
    #[cfg(target_os = "windows")]
    {
        if java
            .file_name()
            .and_then(|n| n.to_str())
            .is_some_and(|n| n.eq_ignore_ascii_case("javaw.exe"))
        {
            let candidate = java.with_file_name("java.exe");
            if candidate.is_file() {
                return candidate;
            }
        }
    }
    java.to_path_buf()
}

fn resolve_java_command_path(java: &Path) -> std::io::Result<PathBuf> {
    if java.parent().is_some_and(|p| !p.as_os_str().is_empty()) {
        std::path::absolute(java)
    } else {
        Ok(java.to_path_buf())
    }
}

fn is_valid_installer_jar(path: &Path) -> bool {
    let Ok(file) = fs::File::open(path) else {
        return false;
    };
    let Ok(mut archive) = zip::ZipArchive::new(file) else {
        return false;
    };
    let Ok(mut manifest) = archive.by_name("META-INF/MANIFEST.MF") else {
        return false;
    };
    std::io::copy(&mut manifest, &mut std::io::sink()).is_ok()
}

fn ensure_launcher_profiles_stub(root_abs: &Path) -> std::io::Result<()> {
    let stub = root_abs.join("launcher_profiles.json");
    let needs_stub = match fs::read(&stub) {
        Ok(bytes) => serde_json::from_slice::<serde_json::Value>(&bytes).is_err(),
        Err(_) => true,
    };
    if needs_stub {
        nl_platform::atomic_write(&stub, br#"{"profiles":{}}"#)?;
    }
    Ok(())
}

fn build_installer_command(
    java_exe: &Path,
    installer_dir: &Path,
    installer_path: &Path,
    root_abs: &Path,
) -> tokio::process::Command {
    let mut cmd = tokio::process::Command::new(java_exe);
    #[cfg(target_os = "windows")]
    {
        cmd.creation_flags(0x0800_0000);
    }
    cmd.current_dir(installer_dir)
        .arg("-jar")
        .arg(installer_path)
        .arg("--installClient")
        .arg(root_abs)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::piped())
        .kill_on_drop(true);
    cmd
}

async fn download_and_verify_installer(
    net: &NetClient,
    installer_url: &str,
    installer_path: &Path,
    part_path: &Path,
    loader_name: &str,
    cancel: &CancellationToken,
) -> Result<(), LoaderError> {
    for attempt in 0..2u8 {
        if cancel.is_cancelled() {
            return Err(LoaderError::Net(NetError::Cancelled));
        }
        let item = DownloadItem::single(installer_url, installer_path.to_path_buf());
        net.download_file(&item, cancel, |_| {}).await?;
        if is_valid_installer_jar(installer_path) {
            return Ok(());
        }
        tracing::warn!(
            "Downloaded {loader_name} installer JAR failed integrity check (attempt {}): {}",
            attempt + 1,
            installer_path.display()
        );
        let _ = fs::remove_file(installer_path);
        let _ = fs::remove_file(part_path);
    }
    Err(LoaderError::InstallerFailed {
        loader: loader_name.to_string(),
        detail: format!(
            "downloaded {loader_name} installer JAR is corrupted or not a valid JAR archive"
        ),
    })
}

async fn spawn_and_wait_installer(
    java_exe: &Path,
    installer_dir: &Path,
    installer_path: &Path,
    root_abs: &Path,
    loader_name: &str,
    cancel: &CancellationToken,
) -> Result<(), LoaderError> {
    if cancel.is_cancelled() {
        return Err(LoaderError::Net(NetError::Cancelled));
    }

    let mut cmd = build_installer_command(java_exe, installer_dir, installer_path, root_abs);
    let mut child = cmd.spawn()?;
    let mut out_pipe = child.stdout.take();
    let mut err_pipe = child.stderr.take();
    let out_task = tokio::spawn(async move {
        let mut buf = Vec::new();
        if let Some(ref mut r) = out_pipe {
            let _ = tokio::io::AsyncReadExt::read_to_end(r, &mut buf).await;
        }
        buf
    });
    let err_task = tokio::spawn(async move {
        let mut buf = Vec::new();
        if let Some(ref mut r) = err_pipe {
            let _ = tokio::io::AsyncReadExt::read_to_end(r, &mut buf).await;
        }
        buf
    });

    let status = tokio::select! {
        biased;
        _ = cancel.cancelled() => {
            let _ = child.kill().await;
            let _ = child.wait().await;
            out_task.abort();
            err_task.abort();
            return Err(LoaderError::Net(NetError::Cancelled));
        }
        res = child.wait() => res?,
    };
    let stdout_bytes = out_task.await.unwrap_or_default();
    let stderr_bytes = err_task.await.unwrap_or_default();
    if !status.success() {
        let stderr = String::from_utf8_lossy(&stderr_bytes);
        let stdout = String::from_utf8_lossy(&stdout_bytes);
        return Err(LoaderError::InstallerFailed {
            loader: loader_name.to_string(),
            detail: format!("{stdout}\n{stderr}").trim().to_string(),
        });
    }
    Ok(())
}

async fn run_headless_installer_locked(
    net: &NetClient,
    root_abs: &Path,
    spec: &InstallerSpec<'_>,
    java_exe: Option<&Path>,
    cancel: &CancellationToken,
) -> Result<(), LoaderError> {
    let loader_name = spec.loader.display_name();
    if !is_safe_single_path_segment(spec.filename) {
        return Err(LoaderError::InvalidVersion {
            kind: "installer filename",
            value: spec.filename.to_string(),
        });
    }
    let java = java_exe.ok_or_else(|| LoaderError::InstallerFailed {
        loader: loader_name.to_string(),
        detail: "Java runtime is required to run the loader installer".to_string(),
    })?;

    let installer_dir = root_abs.join("cache").join("installers");
    fs::create_dir_all(&installer_dir)?;
    let installer_path = installer_dir.join(spec.filename);
    if installer_path.parent() != Some(installer_dir.as_path()) {
        return Err(LoaderError::InvalidVersion {
            kind: "installer filename",
            value: spec.filename.to_string(),
        });
    }
    let part_path = installer_dir.join(format!("{}.part", spec.filename));

    let mut was_cached = false;
    if installer_path.exists() {
        if is_valid_installer_jar(&installer_path) {
            was_cached = true;
        } else {
            tracing::warn!(
                "Removing corrupted cached {loader_name} installer JAR: {}",
                installer_path.display()
            );
            let _ = fs::remove_file(&installer_path);
            let _ = fs::remove_file(&part_path);
        }
    }

    if !was_cached {
        download_and_verify_installer(
            net,
            spec.installer_url,
            &installer_path,
            &part_path,
            loader_name,
            cancel,
        )
        .await?;
    }

    ensure_launcher_profiles_stub(root_abs)?;

    let java_owned = resolve_java_command_path(&console_java_exe(java))?;
    match spawn_and_wait_installer(
        &java_owned,
        &installer_dir,
        &installer_path,
        root_abs,
        loader_name,
        cancel,
    )
    .await
    {
        Ok(()) => Ok(()),
        Err(first_err) if matches!(first_err, LoaderError::InstallerFailed { .. }) => {
            let _ = fs::remove_file(&installer_path);
            let _ = fs::remove_file(&part_path);
            if was_cached && !cancel.is_cancelled() {
                tracing::warn!(
                    "Cached {loader_name} installer failed; re-downloading fresh copy and retrying once"
                );
                download_and_verify_installer(
                    net,
                    spec.installer_url,
                    &installer_path,
                    &part_path,
                    loader_name,
                    cancel,
                )
                .await?;
                match spawn_and_wait_installer(
                    &java_owned,
                    &installer_dir,
                    &installer_path,
                    root_abs,
                    loader_name,
                    cancel,
                )
                .await
                {
                    Ok(()) => Ok(()),
                    Err(retry_err) => {
                        if matches!(retry_err, LoaderError::InstallerFailed { .. }) {
                            let _ = fs::remove_file(&installer_path);
                            let _ = fs::remove_file(&part_path);
                        }
                        Err(retry_err)
                    }
                }
            } else {
                Err(first_err)
            }
        }
        Err(other_err) => Err(other_err),
    }
}

fn neoforge_prefix_for_mc(mc_version: &str) -> String {
    if let Some(rest) = mc_version.strip_prefix("1.") {
        let mut parts = rest.split('.');
        let Some(minor) = parts.next().filter(|s| !s.is_empty()) else {
            return String::new();
        };
        let patch = parts.next().filter(|s| !s.is_empty()).unwrap_or("0");
        format!("{minor}.{patch}.")
    } else {
        let is_digits = |s: &str| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit());
        let parts: Vec<&str> = mc_version.split('.').collect();
        match parts.as_slice() {
            [major, minor] if is_digits(major) && is_digits(minor) => {
                format!("{major}.{minor}.0.")
            }
            [major, minor, patch]
                if is_digits(major) && is_digits(minor) && is_digits(patch) =>
            {
                format!("{major}.{minor}.{patch}.")
            }
            _ => format!("{mc_version}."),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::sync::atomic::{AtomicUsize, Ordering};

    fn write_profile_json(versions_dir: &Path, id: &str, body: &[u8]) -> PathBuf {
        let dir = versions_dir.join(id);
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join(format!("{id}.json"));
        fs::write(&path, body).unwrap();
        path
    }

    fn write_valid_jar(path: &Path) {
        let f = fs::File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        zw.start_file("META-INF/MANIFEST.MF", zip::write::SimpleFileOptions::default())
            .unwrap();
        zw.write_all(b"Manifest-Version: 1.0\r\nMain-Class: Example\r\n")
            .unwrap();
        zw.finish().unwrap();
    }

    #[test]
    fn maps_mc_versions_to_neoforge_prefixes() {
        assert_eq!(neoforge_prefix_for_mc("1.21.4"), "21.4.");
        assert_eq!(neoforge_prefix_for_mc("1.21"), "21.0.");
        assert_eq!(neoforge_prefix_for_mc("1.20.4"), "20.4.");
        assert_eq!(neoforge_prefix_for_mc("26.1"), "26.1.0.");
        assert_eq!(neoforge_prefix_for_mc("26.1.1"), "26.1.1.");
        assert_eq!(neoforge_prefix_for_mc("26.1.2"), "26.1.2.");
        assert_eq!(neoforge_prefix_for_mc("26.2"), "26.2.0.");
    }

    #[test]
    fn profile_lookup_requires_exact_version_boundary() {
        let dir = tempfile::tempdir().unwrap();
        let vdir = dir.path();
        write_profile_json(
            vdir,
            "neoforge-21.4.161",
            br#"{"id":"neoforge-21.4.161","inheritsFrom":"1.21.4","libraries":[{"name":"net.neoforged:neoforge:21.4.161"}]}"#,
        );
        assert!(
            load_installed_profile(vdir, &[], LoaderKind::NeoForge, "1.21.4", "21.4.1").is_none()
        );
        let exact_path = write_profile_json(
            vdir,
            "neoforge-21.4.1",
            br#"{"id":"neoforge-21.4.1","inheritsFrom":"1.21.4","libraries":[{"name":"net.neoforged:neoforge:21.4.1"}]}"#,
        );
        let found =
            load_installed_profile(vdir, &[], LoaderKind::NeoForge, "1.21.4", "21.4.1").unwrap();
        assert_eq!(found.0, exact_path);
        assert_eq!(found.1.id, "neoforge-21.4.1");
    }

    #[test]
    fn profile_lookup_prevents_forge_and_neoforge_cross_loader_mismatch() {
        let dir = tempfile::tempdir().unwrap();
        let vdir = dir.path();

        let forge_path = write_profile_json(
            vdir,
            "1.20.1-forge-47.1.47",
            br#"{
                "id": "1.20.1-forge-47.1.47",
                "inheritsFrom": "1.20.1",
                "arguments": {"game": ["--fml.forgeGroup", "net.minecraftforge"]},
                "libraries": [{"name": "net.minecraftforge:fmlloader:1.20.1-47.1.47"}]
            }"#,
        );

        let neo_preferred = vec![
            "forge-1.20.1-47.1.47".to_string(),
            "neoforge-1.20.1-47.1.47".to_string(),
            "neoforge-47.1.47".to_string(),
        ];
        let forge_preferred = vec!["1.20.1-forge-47.1.47".to_string()];

        assert!(
            load_installed_profile(vdir, &neo_preferred, LoaderKind::NeoForge, "1.20.1", "47.1.47")
                .is_none()
        );
        assert!(
            load_installed_profile(vdir, &forge_preferred, LoaderKind::Forge, "1.20.4", "47.1.47")
                .is_none()
        );
        assert_eq!(
            load_installed_profile(vdir, &forge_preferred, LoaderKind::Forge, "1.20.1", "47.1.47")
                .map(|(p, _)| p),
            Some(forge_path.clone())
        );

        let shared_neo_path = write_profile_json(
            vdir,
            "forge-1.20.1-47.1.47",
            br#"{
                "id": "forge-1.20.1-47.1.47",
                "inheritsFrom": "1.20.1",
                "arguments": {"game": ["--fml.forgeGroup", "net.neoforged"]},
                "libraries": [
                    {"name": "net.minecraftforge:bootstraplauncher:1.1.2"},
                    {"name": "net.neoforged:forge:1.20.1-47.1.47"}
                ]
            }"#,
        );
        assert_eq!(
            load_installed_profile(vdir, &forge_preferred, LoaderKind::Forge, "1.20.1", "47.1.47")
                .map(|(p, _)| p),
            Some(forge_path)
        );
        assert_eq!(
            load_installed_profile(vdir, &neo_preferred, LoaderKind::NeoForge, "1.20.1", "47.1.47")
                .map(|(p, _)| p),
            Some(shared_neo_path)
        );

        let neo_dir = tempfile::tempdir().unwrap();
        let neo_path = write_profile_json(
            neo_dir.path(),
            "forge-1.20.1-47.1.47",
            br#"{
                "id": "forge-1.20.1-47.1.47",
                "inheritsFrom": "1.20.1",
                "arguments": {"game": ["--fml.forgeGroup", "net.neoforged"]},
                "libraries": [
                    {"name": "net.minecraftforge:bootstraplauncher:1.1.2"},
                    {"name": "net.neoforged:forge:1.20.1-47.1.47"}
                ]
            }"#,
        );
        assert!(
            load_installed_profile(
                neo_dir.path(),
                &forge_preferred,
                LoaderKind::Forge,
                "1.20.1",
                "47.1.47"
            )
            .is_none()
        );
        assert_eq!(
            load_installed_profile(
                neo_dir.path(),
                &neo_preferred,
                LoaderKind::NeoForge,
                "1.20.1",
                "47.1.47"
            )
            .map(|(p, _)| p),
            Some(neo_path)
        );
    }

    #[test]
    fn parses_forge_maven_metadata_for_target_mc() {
        let xml = r#"
            <metadata><versioning><versions>
                <version>1.20.1-47.2.0</version>
                <version>1.20.1-47.3.0</version>
                <version>1.20.1-../evil</version>
                <version>1.21.4-54.0.10</version>
            </versions></versioning></metadata>
        "#;
        assert_eq!(
            parse_forge_maven_xml(xml, "1.20.1"),
            vec!["47.3.0".to_string(), "47.2.0".to_string()]
        );
    }

    #[test]
    fn sorts_quilt_and_neoforge_versions_descending_with_stable_first() {
        let mut versions = vec![
            "0.20.0-beta.9",
            "0.24.0",
            "0.30.2-beta.1",
            "0.30.2",
            "0.31.0-beta.6",
            "0.17.3",
        ];
        versions.sort_by(|a, b| compare_version_desc(a, b));
        assert_eq!(
            versions,
            vec![
                "0.31.0-beta.6",
                "0.30.2",
                "0.30.2-beta.1",
                "0.24.0",
                "0.20.0-beta.9",
                "0.17.3",
            ]
        );
    }

    #[test]
    fn forge_version_assembly_propagates_errors_and_cancellation() {
        let http_err = || NetError::HttpStatus {
            status: 503,
            url: "https://example.invalid".to_string(),
        };

        assert!(matches!(
            assemble_forge_versions("1.20.1", Err(http_err()), Err(http_err()), false),
            Err(LoaderError::Net(NetError::HttpStatus { status: 503, .. }))
        ));

        let empty_promos = ForgePromoResp {
            promos: BTreeMap::new(),
        };
        assert!(matches!(
            assemble_forge_versions("1.20.1", Ok(empty_promos), Err(http_err()), false),
            Err(LoaderError::Net(NetError::HttpStatus { status: 503, .. }))
        ));

        assert!(matches!(
            assemble_forge_versions(
                "1.20.1",
                Ok(ForgePromoResp {
                    promos: BTreeMap::new()
                }),
                Ok(b"<metadata><versioning><versions/></versioning></metadata>".to_vec()),
                false
            ),
            Ok(list) if list.is_empty()
        ));

        assert!(matches!(
            assemble_forge_versions(
                "1.20.1",
                Err(http_err()),
                Ok(b"<metadata><versioning><versions><version>1.20.1-47.3.0</version></versions></versioning></metadata>".to_vec()),
                false
            ),
            Ok(list) if list.len() == 1 && list[0].version == "47.3.0"
        ));

        assert!(matches!(
            assemble_forge_versions(
                "1.20.1",
                Err(NetError::Cancelled),
                Ok(Vec::new()),
                false
            ),
            Err(LoaderError::Net(NetError::Cancelled))
        ));
        assert!(matches!(
            assemble_forge_versions(
                "1.20.1",
                Ok(ForgePromoResp {
                    promos: BTreeMap::new()
                }),
                Ok(Vec::new()),
                true
            ),
            Err(LoaderError::Net(NetError::Cancelled))
        ));
    }

    #[tokio::test]
    async fn fetch_loader_versions_forge_honors_cancellation() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        cancel.cancel();

        let res = fetch_loader_versions(&net, &paths, LoaderKind::Forge, "1.20.1", &cancel).await;
        assert!(matches!(res, Err(LoaderError::Net(NetError::Cancelled))));
    }

    #[test]
    fn version_token_validation_rejects_traversal_and_url_injection() {
        for valid in [
            "1.21.4",
            "26.1",
            "26.1.1",
            "0.16.10",
            "0.16.10+build.1",
            "21.4.161-beta",
            "10.13.4.1614-1.7.10",
            "23w13a_or_b",
        ] {
            assert!(is_safe_version_token(valid), "expected valid: {valid}");
        }

        for invalid in [
            "",
            ".",
            "..",
            "../evil",
            "0.16.10/profile/json#/../../../../../../target",
            r"neoforge-x\..\..\..\instances\Pack\payload",
            "0.16.10#frag",
            "0.16.10?query=1",
            "0.16.10%2f..",
            "0.16.10\0",
            "0.16.10\n",
            " 0.16.10",
            "0.16.10.",
            ".hidden",
            "-flag",
            "CON",
            "C:evil",
        ] {
            assert!(!is_safe_version_token(invalid), "expected invalid: {invalid:?}");
        }
    }

    #[tokio::test]
    async fn resolve_loader_profile_rejects_malicious_versions_before_io() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();

        let err_mc = resolve_loader_profile(
            &net,
            &paths,
            "../escape",
            LoaderKind::Vanilla,
            None,
            None,
            &cancel,
        )
        .await;
        assert!(matches!(err_mc, Err(LoaderError::InvalidVersion { .. })));

        let err_loader = resolve_loader_profile(
            &net,
            &paths,
            "1.21.4",
            LoaderKind::Fabric,
            Some("0.16.10/profile/json#/../../../../../../target"),
            None,
            &cancel,
        )
        .await;
        assert!(matches!(err_loader, Err(LoaderError::InvalidVersion { .. })));

        let err_win = resolve_loader_profile(
            &net,
            &paths,
            "1.21.4",
            LoaderKind::NeoForge,
            Some(r"x\..\..\..\instances\Pack\payload"),
            None,
            &cancel,
        )
        .await;
        assert!(matches!(err_win, Err(LoaderError::InvalidVersion { .. })));
    }

    #[test]
    fn corrupted_profile_and_installer_jar_are_detected_and_cleaned() {
        let dir = tempfile::tempdir().unwrap();
        let vdir = dir.path().join("versions");
        fs::create_dir_all(&vdir).unwrap();

        let corrupt_json = write_profile_json(&vdir, "1.20.1-forge-47.3.0", b"{truncated");
        let preferred = vec!["1.20.1-forge-47.3.0".to_string()];
        assert!(
            load_installed_profile(&vdir, &preferred, LoaderKind::Forge, "1.20.1", "47.3.0")
                .is_none()
        );
        remove_corrupt_preferred_profiles(&vdir, &preferred);
        assert!(!corrupt_json.exists());

        let fabric_path = write_profile_json(
            &vdir,
            "fabric-loader-0.16.10-1.20.1",
            br#"{"id":"fabric-loader-0.16.10-1.20.1","inheritsFrom":"1.20.1","libraries":[{"name":"net.fabricmc:fabric-loader:0.16.10"}]}"#,
        );
        let pre = snapshot_version_profile_mtimes(&vdir);
        let partial_dir = vdir.join("1.20.1-forge-47.3.0-partial");
        fs::create_dir_all(&partial_dir).unwrap();
        fs::write(partial_dir.join("1.20.1-forge-47.3.0-partial.json"), b"{bad").unwrap();

        let spec = InstallerSpec {
            loader: LoaderKind::Forge,
            mc_version: "1.20.1",
            chosen_version: "47.3.0",
            preferred_ids: &preferred,
            installer_url: "https://example.invalid/installer.jar",
            filename: "forge-1.20.1-47.3.0-installer.jar",
        };
        cleanup_partial_installer_outputs(&vdir, &pre, &spec);
        assert!(!partial_dir.exists());
        assert!(fabric_path.is_file());

        let bad_jar = dir.path().join("corrupt-installer.jar");
        fs::write(&bad_jar, b"<html>502 Bad Gateway</html>").unwrap();
        assert!(!is_valid_installer_jar(&bad_jar));

        let good_jar = dir.path().join("valid-installer.jar");
        write_valid_jar(&good_jar);
        assert!(is_valid_installer_jar(&good_jar));
    }

    #[test]
    fn installer_command_absolutizes_relative_paths_and_preserves_bare_java() {
        assert_eq!(
            resolve_java_command_path(Path::new("java")).unwrap(),
            PathBuf::from("java")
        );
        let rel_java = resolve_java_command_path(Path::new("./runtimes/21/bin/java")).unwrap();
        assert!(rel_java.is_absolute());

        let root_abs = std::path::absolute(Path::new("./portable-root")).unwrap();
        let installer_dir = root_abs.join("cache").join("installers");
        let installer_path = installer_dir.join("forge-1.20.1-47.3.0-installer.jar");
        let cmd = build_installer_command(&rel_java, &installer_dir, &installer_path, &root_abs);
        let std_cmd = cmd.as_std();
        assert_eq!(std_cmd.get_current_dir(), Some(installer_dir.as_path()));
        let args: Vec<String> = std_cmd
            .get_args()
            .map(|a| a.to_string_lossy().into_owned())
            .collect();
        assert_eq!(
            args,
            vec![
                "-jar".to_string(),
                installer_path.to_string_lossy().into_owned(),
                "--installClient".to_string(),
                root_abs.to_string_lossy().into_owned(),
            ]
        );
        assert!(installer_path.is_absolute());
        assert!(root_abs.is_absolute());
    }

    #[tokio::test]
    async fn installer_lock_serializes_same_root_and_honors_cancellation() {
        let dir = tempfile::tempdir().unwrap();
        let root_key = fs::canonicalize(dir.path()).unwrap();
        let cancel_a = CancellationToken::new();
        let cancel_b = CancellationToken::new();

        let active = Arc::new(AtomicUsize::new(0));
        let max_active = Arc::new(AtomicUsize::new(0));

        let guard = acquire_installer_lock(&root_key, &cancel_a).await.unwrap();
        active.fetch_add(1, Ordering::SeqCst);
        max_active.fetch_max(1, Ordering::SeqCst);

        let key_cancel = root_key.clone();
        let tok_cancel = cancel_b.clone();
        let cancelled_waiter = tokio::spawn(async move {
            acquire_installer_lock(&key_cancel, &tok_cancel).await
        });
        tokio::task::yield_now().await;
        cancel_b.cancel();
        let cancel_res = cancelled_waiter.await.unwrap();
        assert!(matches!(cancel_res, Err(LoaderError::Net(NetError::Cancelled))));

        let key_next = root_key.clone();
        let active_next = Arc::clone(&active);
        let max_next = Arc::clone(&max_active);
        let waiter = tokio::spawn(async move {
            let tok = CancellationToken::new();
            let _g = acquire_installer_lock(&key_next, &tok).await.unwrap();
            let cur = active_next.fetch_add(1, Ordering::SeqCst) + 1;
            max_next.fetch_max(cur, Ordering::SeqCst);
            active_next.fetch_sub(1, Ordering::SeqCst);
        });
        tokio::task::yield_now().await;
        active.fetch_sub(1, Ordering::SeqCst);
        drop(guard);
        waiter.await.unwrap();
        assert_eq!(max_active.load(Ordering::SeqCst), 1);

        ensure_launcher_profiles_stub(dir.path()).unwrap();
        let stub_path = dir.path().join("launcher_profiles.json");
        let parsed: serde_json::Value =
            serde_json::from_slice(&fs::read(&stub_path).unwrap()).unwrap();
        assert_eq!(parsed, serde_json::json!({ "profiles": {} }));

        fs::write(&stub_path, b"{\"profiles\":{\"keep\":{}}}").unwrap();
        ensure_launcher_profiles_stub(dir.path()).unwrap();
        let preserved: serde_json::Value =
            serde_json::from_slice(&fs::read(&stub_path).unwrap()).unwrap();
        assert!(preserved["profiles"]["keep"].is_object());

        fs::write(&stub_path, b"{corrupt").unwrap();
        ensure_launcher_profiles_stub(dir.path()).unwrap();
        let recovered: serde_json::Value =
            serde_json::from_slice(&fs::read(&stub_path).unwrap()).unwrap();
        assert_eq!(recovered, serde_json::json!({ "profiles": {} }));
    }
}
