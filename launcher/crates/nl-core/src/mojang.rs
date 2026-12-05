use nl_net::{DownloadItem, ExpectedHash, NetClient, NetError};
use nl_platform::{CpuArch, LauncherPaths, MojangOs, current_arch, current_mojang_os};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Component, Path, PathBuf};
use std::sync::OnceLock;
use std::sync::atomic::{AtomicU64, Ordering};
use tokio_util::sync::CancellationToken;

pub const MOJANG_MANIFEST_URL: &str =
    "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct MojangVersionManifest {
    pub latest: LatestVersions,
    pub versions: Vec<ManifestVersionEntry>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct LatestVersions {
    pub release: String,
    pub snapshot: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ManifestVersionEntry {
    pub id: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub url: String,
    pub sha1: Option<String>,
    #[serde(rename = "releaseTime")]
    pub release_time: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct VersionProfile {
    pub id: String,
    #[serde(rename = "inheritsFrom", default)]
    pub inherits_from: Option<String>,
    #[serde(rename = "type", default)]
    pub kind: Option<String>,
    #[serde(rename = "mainClass", default)]
    pub main_class: Option<String>,
    #[serde(rename = "minecraftArguments", default)]
    pub minecraft_arguments: Option<String>,
    #[serde(default)]
    pub arguments: Option<ArgumentsSection>,
    #[serde(rename = "assetIndex", default)]
    pub asset_index: Option<AssetIndexInfo>,
    #[serde(default)]
    pub assets: Option<String>,
    #[serde(default)]
    pub downloads: Option<DownloadsSection>,
    #[serde(rename = "javaVersion", default)]
    pub java_version: Option<JavaVersionInfo>,
    #[serde(default)]
    pub libraries: Vec<LibraryEntry>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct ArgumentsSection {
    #[serde(default)]
    pub game: Vec<ArgumentSpec>,
    #[serde(default)]
    pub jvm: Vec<ArgumentSpec>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(untagged)]
pub enum ArgumentSpec {
    Simple(String),
    Conditional {
        #[serde(default)]
        rules: Vec<Rule>,
        value: StringOrVec,
    },
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(untagged)]
pub enum StringOrVec {
    One(String),
    Many(Vec<String>),
}

impl StringOrVec {
    pub fn push_into(&self, out: &mut Vec<String>) {
        match self {
            StringOrVec::One(s) => out.push(s.clone()),
            StringOrVec::Many(v) => out.extend(v.iter().cloned()),
        }
    }
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct AssetIndexInfo {
    pub id: String,
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub url: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct DownloadsSection {
    pub client: Option<ArtifactInfo>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ArtifactInfo {
    pub path: Option<String>,
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub url: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct JavaVersionInfo {
    pub component: Option<String>,
    #[serde(rename = "majorVersion")]
    pub major_version: u32,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct LibraryEntry {
    pub name: String,
    #[serde(default)]
    pub url: Option<String>,
    #[serde(default)]
    pub downloads: Option<LibraryDownloads>,
    #[serde(default)]
    pub natives: Option<BTreeMap<String, String>>,
    #[serde(default)]
    pub rules: Vec<Rule>,
    #[serde(default)]
    pub extract: Option<ExtractRule>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct LibraryDownloads {
    pub artifact: Option<ArtifactInfo>,
    #[serde(default)]
    pub classifiers: BTreeMap<String, ArtifactInfo>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct ExtractRule {
    #[serde(default)]
    pub exclude: Vec<String>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct Rule {
    pub action: String,
    #[serde(default)]
    pub os: Option<OsRule>,
    #[serde(default)]
    pub features: Option<BTreeMap<String, bool>>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
pub struct OsRule {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub version: Option<String>,
    #[serde(default)]
    pub arch: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AssetIndexFile {
    pub objects: BTreeMap<String, AssetObject>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AssetObject {
    pub hash: String,
    pub size: u64,
}

pub async fn fetch_version_manifest(
    net: &NetClient,
    paths: &LauncherPaths,
    cancel: &CancellationToken,
) -> Result<MojangVersionManifest, NetError> {
    net.fetch_json_cached(MOJANG_MANIFEST_URL, &paths.http_cache_dir(), cancel)
        .await
}

pub async fn ensure_vanilla_profile(
    net: &NetClient,
    paths: &LauncherPaths,
    mc_version: &str,
    cancel: &CancellationToken,
) -> Result<VersionProfile, NetError> {
    if !is_safe_path_segment(mc_version) {
        return Err(NetError::NoUrls(format!(
            "Invalid Minecraft version {mc_version}"
        )));
    }
    let local = paths
        .versions_dir()
        .join(mc_version)
        .join(format!("{mc_version}.json"));
    if let Ok(raw) = fs::read(&local)
        && let Ok(parsed) = serde_json::from_slice::<VersionProfile>(&raw)
    {
        return Ok(parsed);
    }

    let manifest = fetch_version_manifest(net, paths, cancel).await?;
    let entry = manifest
        .versions
        .into_iter()
        .find(|v| v.id == mc_version)
        .ok_or_else(|| NetError::NoUrls(format!("Minecraft version {mc_version}")))?;

    let item = DownloadItem {
        urls: vec![entry.url],
        dest: local.clone(),
        expected_hash: entry.sha1.map(ExpectedHash::Sha1),
        expected_size: None,
        label: format!("{mc_version}.json"),
    };
    net.download_file(&item, cancel, |_| {}).await?;
    let bytes = fs::read(&local)?;
    Ok(serde_json::from_slice(&bytes)?)
}

pub fn required_java_for_profile(profile: &VersionProfile) -> u32 {
    if let Some(ref jv) = profile.java_version {
        return jv.major_version;
    }
    if profile.id.starts_with("26.") {
        25
    } else if profile.id.starts_with("1.21") || profile.id == "1.20.5" || profile.id == "1.20.6" {
        21
    } else if profile.id.starts_with("1.18")
        || profile.id.starts_with("1.19")
        || profile.id.starts_with("1.20")
    {
        17
    } else {
        8
    }
}

pub fn merge_profiles(base: VersionProfile, child: VersionProfile) -> VersionProfile {
    let mut merged = base;
    merged.id = child.id;
    if child.main_class.is_some() {
        merged.main_class = child.main_class;
    }
    if child.minecraft_arguments.is_some() {
        merged.minecraft_arguments = child.minecraft_arguments;
    }
    if child.java_version.is_some() {
        merged.java_version = child.java_version;
    }
    if child.asset_index.is_some() {
        merged.asset_index = child.asset_index;
    }
    if child.assets.is_some() {
        merged.assets = child.assets;
    }

    if let Some(child_args) = child.arguments {
        let base_args = merged.arguments.get_or_insert_with(ArgumentsSection::default);
        base_args.jvm.extend(child_args.jvm);
        base_args.game.extend(child_args.game);
    }

    let mut child_coords = std::collections::HashSet::new();
    for lib in &child.libraries {
        if let Some(ga) = maven_group_artifact(&lib.name) {
            child_coords.insert(ga);
        }
    }
    let mut combined = child.libraries;
    for lib in merged.libraries {
        let shadowed = maven_group_artifact(&lib.name)
            .map(|ga| child_coords.contains(&ga))
            .unwrap_or(false);
        if !shadowed {
            combined.push(lib);
        }
    }
    merged.libraries = combined;
    merged
}

fn current_os_version() -> Option<&'static str> {
    static OS_VERSION: OnceLock<Option<String>> = OnceLock::new();
    OS_VERSION.get_or_init(detect_os_version).as_deref()
}

#[cfg(target_os = "linux")]
fn detect_os_version() -> Option<String> {
    let raw = fs::read_to_string("/proc/sys/kernel/osrelease").ok()?;
    let trimmed = raw.trim();
    (!trimmed.is_empty()).then(|| trimmed.to_string())
}

#[cfg(target_os = "macos")]
fn detect_os_version() -> Option<String> {
    let out = std::process::Command::new("sw_vers")
        .arg("-productVersion")
        .output()
        .ok()?;
    if !out.status.success() {
        return None;
    }
    let ver = String::from_utf8(out.stdout).ok()?;
    let trimmed = ver.trim();
    (!trimmed.is_empty()).then(|| trimmed.to_string())
}

#[cfg(target_os = "windows")]
fn detect_os_version() -> Option<String> {
    #[repr(C)]
    #[allow(dead_code)]
    struct OsVersionInfoW {
        dw_os_version_info_size: u32,
        dw_major_version: u32,
        dw_minor_version: u32,
        dw_build_number: u32,
        dw_platform_id: u32,
        sz_csd_version: [u16; 128],
    }
    #[link(name = "ntdll")]
    unsafe extern "system" {
        fn RtlGetVersion(lp_version_information: *mut OsVersionInfoW) -> i32;
    }
    let mut info = OsVersionInfoW {
        dw_os_version_info_size: std::mem::size_of::<OsVersionInfoW>() as u32,
        dw_major_version: 0,
        dw_minor_version: 0,
        dw_build_number: 0,
        dw_platform_id: 0,
        sz_csd_version: [0; 128],
    };
    let status = unsafe { RtlGetVersion(&mut info) };
    if status == 0 && info.dw_major_version > 0 {
        Some(format!("{}.{}", info.dw_major_version, info.dw_minor_version))
    } else {
        None
    }
}

#[cfg(not(any(target_os = "linux", target_os = "macos", target_os = "windows")))]
fn detect_os_version() -> Option<String> {
    None
}

pub fn rules_allow(rules: &[Rule], os: MojangOs, arch: CpuArch) -> bool {
    let os_version = if os == current_mojang_os() {
        current_os_version()
    } else {
        None
    };
    rules_allow_with_os_version(rules, os, arch, os_version)
}

fn rules_allow_with_os_version(
    rules: &[Rule],
    os: MojangOs,
    arch: CpuArch,
    os_version: Option<&str>,
) -> bool {
    if rules.is_empty() {
        return true;
    }
    let mut allowed = false;
    for rule in rules {
        if let Some(ref features) = rule.features
            && features.values().any(|&v| v)
        {
            continue;
        }
        let os_matches = match &rule.os {
            None => true,
            Some(cond) => {
                let name_ok = cond
                    .name
                    .as_deref()
                    .map(|n| n == os.as_mojang_str())
                    .unwrap_or(true);
                let arch_ok = cond
                    .arch
                    .as_deref()
                    .map(|a| {
                        a == arch.as_mojang_arch()
                            || (a == "aarch64" && arch == CpuArch::Aarch64)
                            || (a == "x86_64" && arch == CpuArch::X86_64)
                    })
                    .unwrap_or(true);
                name_ok
                    && arch_ok
                    && match cond.version.as_deref() {
                        None => true,
                        Some(pattern) => os_version.is_some_and(|ver| {
                            regex::RegexBuilder::new(pattern)
                                .size_limit(64 * 1024)
                                .build()
                                .is_ok_and(|re| re.is_match(ver))
                        }),
                    }
            }
        };
        if os_matches {
            allowed = rule.action == "allow";
        }
    }
    allowed
}

fn is_safe_path_segment(seg: &str) -> bool {
    !seg.is_empty()
        && seg != "."
        && seg != ".."
        && !seg.contains('/')
        && !seg.contains('\\')
        && !seg.contains(':')
        && !seg.contains('\0')
        && !seg.chars().any(char::is_control)
}

fn sanitize_relative_library_path(rel: &str) -> Option<PathBuf> {
    if rel.is_empty() || rel.starts_with('/') || rel.contains('\\') || rel.contains('\0') {
        return None;
    }
    let mut clean = PathBuf::new();
    for seg in rel.split('/') {
        if !is_safe_path_segment(seg) {
            return None;
        }
        clean.push(seg);
    }
    if clean.as_os_str().is_empty()
        || !clean
            .components()
            .all(|c| matches!(c, Component::Normal(_)))
    {
        return None;
    }
    Some(clean)
}

pub fn maven_coord_to_rel_path(coord: &str) -> Option<String> {
    let (main, ext) = match coord.split_once('@') {
        Some((m, e)) => (m, e),
        None => (coord, "jar"),
    };
    if !is_safe_path_segment(ext) {
        return None;
    }
    let parts: Vec<&str> = main.split(':').collect();
    if parts.len() < 3 || parts.len() > 4 {
        return None;
    }
    let group = parts[0];
    let artifact = parts[1];
    let version = parts[2];
    if group.is_empty()
        || !group.split('.').all(is_safe_path_segment)
        || !is_safe_path_segment(artifact)
        || artifact.starts_with('.')
        || !is_safe_path_segment(version)
    {
        return None;
    }
    let group_path = group.replace('.', "/");
    let file = if let Some(&classifier) = parts.get(3)
        && !classifier.is_empty()
    {
        if !is_safe_path_segment(classifier) {
            return None;
        }
        format!("{artifact}-{version}-{classifier}.{ext}")
    } else {
        format!("{artifact}-{version}.{ext}")
    };
    let rel = format!("{group_path}/{artifact}/{version}/{file}");
    sanitize_relative_library_path(&rel)?;
    Some(rel)
}

fn maven_group_artifact(coord: &str) -> Option<String> {
    let mut parts = coord.split(':');
    let g = parts.next()?;
    let a = parts.next()?;
    let classifier = parts.nth(1).unwrap_or("");
    Some(format!("{g}:{a}:{classifier}"))
}

#[derive(Debug, Clone)]
pub struct ResolvedLibrary {
    pub local_path: PathBuf,
    pub download: Option<DownloadItem>,
    pub extract_to_natives: bool,
}

pub fn resolve_libraries(
    profile: &VersionProfile,
    libraries_dir: &Path,
) -> Vec<ResolvedLibrary> {
    let os = current_mojang_os();
    let arch = current_arch();
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();

    for lib in &profile.libraries {
        if !rules_allow(&lib.rules, os, arch) {
            continue;
        }

        match lib.downloads {
            Some(ref dl) => {
                if let Some(ref art) = dl.artifact {
                    let rel_path = match art.path.as_deref() {
                        Some(p) => match sanitize_relative_library_path(p) {
                            Some(safe) => Some(safe),
                            None => {
                                tracing::warn!(
                                    "Skipping library '{}' with unsafe artifact path: {:?}",
                                    lib.name,
                                    p
                                );
                                None
                            }
                        },
                        None => maven_coord_to_rel_path(&lib.name)
                            .and_then(|p| sanitize_relative_library_path(&p)),
                    };
                    if let Some(rel_path) = rel_path {
                        let dest = libraries_dir.join(&rel_path);
                        if seen.insert(dest.clone()) {
                            let download = if !art.url.is_empty() {
                                Some(DownloadItem {
                                    urls: vec![art.url.clone()],
                                    dest: dest.clone(),
                                    expected_hash: art.sha1.clone().map(ExpectedHash::Sha1),
                                    expected_size: art.size,
                                    label: lib.name.clone(),
                                })
                            } else {
                                None
                            };
                            out.push(ResolvedLibrary {
                                local_path: dest,
                                download,
                                extract_to_natives: false,
                            });
                        }
                    }
                }
            }
            None if lib.natives.is_none() => {
                if let Some(rel) = maven_coord_to_rel_path(&lib.name)
                    && let Some(rel_path) = sanitize_relative_library_path(&rel)
                {
                    let dest = libraries_dir.join(&rel_path);
                    if seen.insert(dest.clone()) {
                        let base_url = lib
                            .url
                            .as_deref()
                            .unwrap_or("https://libraries.minecraft.net/");
                        let url = format!("{}/{}", base_url.trim_end_matches('/'), rel);
                        out.push(ResolvedLibrary {
                            local_path: dest.clone(),
                            download: Some(DownloadItem {
                                urls: vec![url],
                                dest,
                                expected_hash: None,
                                expected_size: None,
                                label: lib.name.clone(),
                            }),
                            extract_to_natives: false,
                        });
                    }
                }
            }
            None => {}
        }

        if let Some(ref natives_map) = lib.natives
            && let Some(raw_classifier) = natives_map.get(os.as_mojang_str())
        {
            let arch_bits = if arch == CpuArch::X86 { "32" } else { "64" };
            let classifier = raw_classifier.replace("${arch}", arch_bits);
            if !is_safe_path_segment(&classifier) {
                tracing::warn!(
                    "Skipping library '{}' with unsafe native classifier: {:?}",
                    lib.name,
                    classifier
                );
                continue;
            }
            if let Some(ref dl) = lib.downloads {
                if let Some(art) = dl.classifiers.get(&classifier) {
                    let rel_path = match art.path.as_deref() {
                        Some(p) => match sanitize_relative_library_path(p) {
                            Some(safe) => Some(safe),
                            None => {
                                tracing::warn!(
                                    "Skipping native classifier '{}:{}' with unsafe path: {:?}",
                                    lib.name,
                                    classifier,
                                    p
                                );
                                None
                            }
                        },
                        None => {
                            sanitize_relative_library_path(&format!("natives/{classifier}.jar"))
                        }
                    };
                    if let Some(rel_path) = rel_path {
                        let dest = libraries_dir.join(&rel_path);
                        if seen.insert(dest.clone()) {
                            let download = if !art.url.is_empty() {
                                Some(DownloadItem {
                                    urls: vec![art.url.clone()],
                                    dest: dest.clone(),
                                    expected_hash: art.sha1.clone().map(ExpectedHash::Sha1),
                                    expected_size: art.size,
                                    label: format!("{}:{classifier}", lib.name),
                                })
                            } else {
                                None
                            };
                            out.push(ResolvedLibrary {
                                local_path: dest,
                                download,
                                extract_to_natives: true,
                            });
                        }
                    }
                }
            } else {
                let native_coord = match lib.name.split_once('@') {
                    Some((main, ext)) => format!("{main}:{classifier}@{ext}"),
                    None => format!("{}:{classifier}", lib.name),
                };
                if let Some(rel) = maven_coord_to_rel_path(&native_coord)
                    && let Some(rel_path) = sanitize_relative_library_path(&rel)
                {
                    let dest = libraries_dir.join(&rel_path);
                    if seen.insert(dest.clone()) {
                        let base_url = lib
                            .url
                            .as_deref()
                            .unwrap_or("https://libraries.minecraft.net/");
                        let url = format!("{}/{}", base_url.trim_end_matches('/'), rel);
                        out.push(ResolvedLibrary {
                            local_path: dest.clone(),
                            download: Some(DownloadItem {
                                urls: vec![url],
                                dest,
                                expected_hash: None,
                                expected_size: None,
                                label: format!("{}:{classifier}", lib.name),
                            }),
                            extract_to_natives: true,
                        });
                    }
                }
            }
        }
    }

    out
}

static NATIVE_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

pub fn extract_native_jar(jar_path: &Path, natives_dir: &Path) -> std::io::Result<()> {
    let file = fs::File::open(jar_path)?;
    let mut zip = zip::ZipArchive::new(file)
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
    fs::create_dir_all(natives_dir)?;
    for idx in 0..zip.len() {
        let mut entry = zip
            .by_index(idx)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
        let name = entry.name().to_string();
        if entry.is_dir() || name.starts_with("META-INF/") {
            continue;
        }
        let lower = name.to_ascii_lowercase();
        if !(lower.ends_with(".so")
            || lower.ends_with(".dll")
            || lower.ends_with(".dylib")
            || lower.ends_with(".jnilib"))
        {
            continue;
        }
        if let Some(fname) = Path::new(&name).file_name() {
            let out_path = natives_dir.join(fname);
            let expected_size = entry.size();
            if out_path.is_file()
                && fs::metadata(&out_path).is_ok_and(|m| m.len() == expected_size)
            {
                continue;
            }
            let seq = NATIVE_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
            let nonce = uuid::Uuid::new_v4().as_u128() as u64;
            let tmp_path = natives_dir.join(format!(
                ".{}.{}.{}.{nonce:016x}.tmp",
                fname.to_string_lossy(),
                std::process::id(),
                seq
            ));
            let write_res = (|| -> std::io::Result<()> {
                let mut out = fs::OpenOptions::new()
                    .write(true)
                    .create_new(true)
                    .open(&tmp_path)?;
                let written = std::io::copy(&mut entry, &mut out)?;
                if written != expected_size {
                    return Err(std::io::Error::new(
                        std::io::ErrorKind::UnexpectedEof,
                        format!(
                            "short native extraction for {}: expected {expected_size} bytes, wrote {written}",
                            fname.to_string_lossy(),
                        ),
                    ));
                }
                out.sync_all()?;
                Ok(())
            })();
            if let Err(err) = write_res {
                let _ = fs::remove_file(&tmp_path);
                return Err(err);
            }
            if let Err(err) = fs::rename(&tmp_path, &out_path) {
                let _ = fs::remove_file(&tmp_path);
                let already_present = out_path.is_file()
                    && fs::metadata(&out_path).is_ok_and(|m| m.len() == expected_size);
                if !already_present {
                    return Err(err);
                }
            }
        }
    }
    Ok(())
}

pub fn expand_profile_arguments(
    profile: &VersionProfile,
    vars: &HashMap<&str, String>,
) -> (Vec<String>, Vec<String>) {
    let os = current_mojang_os();
    let arch = current_arch();
    let mut jvm_args = Vec::new();
    let mut game_args = Vec::new();

    if let Some(ref section) = profile.arguments {
        for spec in &section.jvm {
            collect_spec(spec, os, arch, vars, &mut jvm_args);
        }
        for spec in &section.game {
            collect_spec(spec, os, arch, vars, &mut game_args);
        }
    } else if let Some(ref legacy) = profile.minecraft_arguments {
        for tok in legacy.split_whitespace() {
            game_args.push(substitute_vars(tok, vars));
        }
    }

    if !jvm_args.iter().any(|a| a == "-cp" || a == "-classpath") {
        if let Some(natives) = vars.get("natives_directory") {
            jvm_args.push(format!("-Djava.library.path={natives}"));
        }
        if let Some(cp) = vars.get("classpath") {
            jvm_args.push("-cp".to_string());
            jvm_args.push(cp.clone());
        }
    }

    (jvm_args, game_args)
}

fn collect_spec(
    spec: &ArgumentSpec,
    os: MojangOs,
    arch: CpuArch,
    vars: &HashMap<&str, String>,
    out: &mut Vec<String>,
) {
    match spec {
        ArgumentSpec::Simple(s) => out.push(substitute_vars(s, vars)),
        ArgumentSpec::Conditional { rules, value } => {
            if rules_allow(rules, os, arch) {
                let mut tmp = Vec::new();
                value.push_into(&mut tmp);
                for s in tmp {
                    out.push(substitute_vars(&s, vars));
                }
            }
        }
    }
}

fn substitute_vars(template: &str, vars: &HashMap<&str, String>) -> String {
    let mut out = String::with_capacity(template.len());
    let mut rest = template;
    while let Some(start) = rest.find("${") {
        out.push_str(&rest[..start]);
        let after_open = &rest[start + 2..];
        let Some(close) = after_open.find('}') else {
            out.push_str(&rest[start..]);
            return out;
        };
        let key = &after_open[..close];
        if let Some(val) = vars.get(key) {
            out.push_str(val);
            rest = &after_open[close + 1..];
        } else {
            out.push_str("${");
            rest = after_open;
        }
    }
    out.push_str(rest);
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resolves_three_representative_mc_versions_correctly() {
        let p120: VersionProfile = serde_json::from_str(
            r#"{
                "id": "1.20.4",
                "mainClass": "net.minecraft.client.main.Main",
                "javaVersion": { "majorVersion": 17 },
                "libraries": [
                    { "name": "org.lwjgl:lwjgl:3.3.2" },
                    { "name": "org.lwjgl:lwjgl-macos:3.3.2", "rules": [{"action":"allow","os":{"name":"osx"}}] }
                ],
                "arguments": {
                    "jvm": ["-Djava.library.path=${natives_directory}", "-cp", "${classpath}"],
                    "game": ["--username", "${auth_player_name}", "--version", "${version_name}"]
                }
            }"#,
        )
        .unwrap();
        assert_eq!(required_java_for_profile(&p120), 17);

        let p121: VersionProfile = serde_json::from_str(
            r#"{
                "id": "1.21.4",
                "mainClass": "net.minecraft.client.main.Main",
                "javaVersion": { "majorVersion": 21 },
                "libraries": [{ "name": "org.ow2.asm:asm:9.6" }]
            }"#,
        )
        .unwrap();
        let fabric: VersionProfile = serde_json::from_str(
            r#"{
                "id": "fabric-loader-0.19.5-1.21.4",
                "inheritsFrom": "1.21.4",
                "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
                "libraries": [
                    { "name": "org.ow2.asm:asm:9.7.1", "url": "https://maven.fabricmc.net/" },
                    { "name": "net.fabricmc:fabric-loader:0.19.5", "url": "https://maven.fabricmc.net/" }
                ]
            }"#,
        )
        .unwrap();
        let merged = merge_profiles(p121, fabric);
        assert_eq!(required_java_for_profile(&merged), 21);
        assert_eq!(
            merged.main_class.as_deref(),
            Some("net.fabricmc.loader.impl.launch.knot.KnotClient")
        );
        assert!(merged.libraries.iter().any(|l| l.name == "org.ow2.asm:asm:9.7.1"));
        assert!(!merged.libraries.iter().any(|l| l.name == "org.ow2.asm:asm:9.6"));

        let p26: VersionProfile = serde_json::from_str(
            r#"{
                "id": "26.2",
                "mainClass": "net.minecraft.client.main.Main",
                "javaVersion": { "majorVersion": 25 }
            }"#,
        )
        .unwrap();
        assert_eq!(required_java_for_profile(&p26), 25);
        assert_eq!(
            maven_coord_to_rel_path("net.fabricmc:fabric-loader:0.19.5").as_deref(),
            Some("net/fabricmc/fabric-loader/0.19.5/fabric-loader-0.19.5.jar")
        );
    }

    #[test]
    fn evaluates_os_version_regex_rules_correctly() {
        let legacy_lwjgl_rules: Vec<Rule> = serde_json::from_str(
            r#"[
                { "action": "allow" },
                { "action": "disallow", "os": { "name": "osx", "version": "^10\\.5\\.\\d$" } }
            ]"#,
        )
        .unwrap();
        assert!(rules_allow_with_os_version(
            &legacy_lwjgl_rules,
            MojangOs::Osx,
            CpuArch::Aarch64,
            Some("14.5")
        ));
        assert!(!rules_allow_with_os_version(
            &legacy_lwjgl_rules,
            MojangOs::Osx,
            CpuArch::X86_64,
            Some("10.5.8")
        ));

        let osx105_only: Vec<Rule> = serde_json::from_str(
            r#"[{ "action": "allow", "os": { "name": "osx", "version": "^10\\.5\\.\\d$" } }]"#,
        )
        .unwrap();
        assert!(!rules_allow_with_os_version(
            &osx105_only,
            MojangOs::Osx,
            CpuArch::Aarch64,
            Some("15.1")
        ));
        assert!(!rules_allow_with_os_version(
            &osx105_only,
            MojangOs::Osx,
            CpuArch::Aarch64,
            None
        ));
        assert!(rules_allow_with_os_version(
            &osx105_only,
            MojangOs::Osx,
            CpuArch::X86_64,
            Some("10.5.8")
        ));

        let win10_rule: Vec<Rule> = serde_json::from_str(
            r#"[{ "action": "allow", "os": { "name": "windows", "version": "^10\\." } }]"#,
        )
        .unwrap();
        assert!(rules_allow_with_os_version(
            &win10_rule,
            MojangOs::Windows,
            CpuArch::X86_64,
            Some("10.0")
        ));
        assert!(!rules_allow_with_os_version(
            &win10_rule,
            MojangOs::Windows,
            CpuArch::X86_64,
            Some("6.3")
        ));
    }

    #[test]
    fn classifier_only_native_library_does_not_synthesize_base_jar() {
        let os_key = current_mojang_os().as_mojang_str();
        let classifier = format!("natives-{os_key}");
        let profile: VersionProfile = serde_json::from_str(&format!(
            r#"{{
                "id": "1.8.9",
                "libraries": [{{
                    "name": "org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209",
                    "natives": {{ "{os_key}": "{classifier}" }},
                    "downloads": {{
                        "classifiers": {{
                            "{classifier}": {{
                                "path": "org/lwjgl/lwjgl/lwjgl-platform/2.9.4/lwjgl-platform-2.9.4-{classifier}.jar",
                                "url": "https://libraries.minecraft.net/org/lwjgl/lwjgl/lwjgl-platform/2.9.4/lwjgl-platform-2.9.4-{classifier}.jar"
                            }}
                        }}
                    }}
                }}]
            }}"#
        ))
        .unwrap();

        let libs_dir = Path::new("/tmp/test-libraries");
        let resolved = resolve_libraries(&profile, libs_dir);
        assert_eq!(resolved.len(), 1);
        assert!(resolved[0].extract_to_natives);
        assert!(resolved[0].local_path.starts_with(libs_dir));
        assert!(
            resolved[0]
                .local_path
                .to_string_lossy()
                .contains(&classifier)
        );
    }

    #[test]
    fn rejects_path_traversal_in_maven_coords_and_artifact_paths() {
        assert!(maven_coord_to_rel_path(".etc:passwd:1.0").is_none());
        assert!(maven_coord_to_rel_path("com.foo:../evil:1.0").is_none());
        assert!(maven_coord_to_rel_path("com.foo:art:..").is_none());
        assert!(maven_coord_to_rel_path("com.foo:art:1.0:../../pwn").is_none());
        assert!(maven_coord_to_rel_path("com.foo:art:1.0@jar/../../pwn").is_none());
        assert!(maven_coord_to_rel_path("C:.foo:art:1.0").is_none());

        let os_key = current_mojang_os().as_mojang_str();
        let profile: VersionProfile = serde_json::from_str(&format!(
            r#"{{
                "id": "evil",
                "libraries": [
                    {{
                        "name": "com.example:abs:1.0",
                        "downloads": {{ "artifact": {{ "path": "/etc/cron.d/pwn", "url": "https://example.com/a.jar" }} }}
                    }},
                    {{
                        "name": "com.example:dotdot:1.0",
                        "downloads": {{ "artifact": {{ "path": "../../escape.jar", "url": "https://example.com/b.jar" }} }}
                    }},
                    {{
                        "name": "com.example:winbs:1.0",
                        "downloads": {{ "artifact": {{ "path": "a\\..\\..\\escape.jar", "url": "https://example.com/c.jar" }} }}
                    }},
                    {{
                        "name": ".evil:coord:1.0"
                    }},
                    {{
                        "name": "com.example:evil-native:1.0",
                        "natives": {{ "{os_key}": "../../escape" }},
                        "downloads": {{
                            "classifiers": {{
                                "../../escape": {{ "url": "https://example.com/n.jar" }}
                            }}
                        }}
                    }},
                    {{
                        "name": "com.example:good:1.0",
                        "downloads": {{ "artifact": {{ "path": "com/example/good/1.0/good-1.0.jar", "url": "https://example.com/good.jar" }} }}
                    }}
                ]
            }}"#
        ))
        .unwrap();

        let libs_dir = Path::new("/tmp/test-libraries");
        let resolved = resolve_libraries(&profile, libs_dir);
        assert_eq!(resolved.len(), 1);
        assert_eq!(
            resolved[0].local_path,
            libs_dir.join("com/example/good/1.0/good-1.0.jar")
        );
    }

    #[test]
    fn substitute_vars_is_single_pass_and_deterministic() {
        let mut vars = HashMap::new();
        vars.insert(
            "game_directory",
            "/home/user/${auth_access_token}/${version_name}".to_string(),
        );
        vars.insert("auth_access_token", "SUPER_SECRET".to_string());
        vars.insert("version_name", "1.21.4".to_string());

        let expanded = substitute_vars("--gameDir=${game_directory}", &vars);
        assert_eq!(
            expanded,
            "--gameDir=/home/user/${auth_access_token}/${version_name}"
        );
        assert!(!expanded.contains("SUPER_SECRET"));
        assert_eq!(
            substitute_vars("${unknown}${version_name}", &vars),
            "${unknown}1.21.4"
        );
        assert_eq!(
            substitute_vars("${unclosed${version_name}", &vars),
            "${unclosed1.21.4"
        );
    }

    #[test]
    fn extract_native_jar_handles_concurrency_and_reports_corrupt_jar() {
        use std::io::Write;

        let dir = tempfile::tempdir().unwrap();
        let jar_path = dir.path().join("natives.jar");
        let payload = vec![0xABu8; 64 * 1024];
        {
            let f = fs::File::create(&jar_path).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("libtest.so", zip::write::SimpleFileOptions::default())
                .unwrap();
            zw.write_all(&payload).unwrap();
            zw.finish().unwrap();
        }

        let natives_dir = dir.path().join("natives");
        let handles: Vec<_> = (0..4)
            .map(|_| {
                let jp = jar_path.clone();
                let nd = natives_dir.clone();
                std::thread::spawn(move || extract_native_jar(&jp, &nd))
            })
            .collect();
        for h in handles {
            h.join().unwrap().unwrap();
        }
        assert_eq!(fs::read(natives_dir.join("libtest.so")).unwrap(), payload);

        let bad_jar = dir.path().join("corrupt.jar");
        fs::write(&bad_jar, b"not a zip archive").unwrap();
        assert!(extract_native_jar(&bad_jar, &natives_dir).is_err());
    }
}
