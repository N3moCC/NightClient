use nl_net::{DownloadItem, ExpectedHash, NetClient, NetError};
use nl_platform::{
    configure_background_command, current_arch, current_mojang_os, read_json_with_backup,
    sanitize_filename, write_json_atomic, MojangOs,
};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet, HashMap};
use std::fs;
use std::path::{Component, Path, PathBuf};
use std::process::Command;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, OnceLock, Weak};
use std::time::UNIX_EPOCH;
use thiserror::Error;
use tokio_util::sync::CancellationToken;

type InstallLockMap = HashMap<(PathBuf, u32), Weak<tokio::sync::Mutex<()>>>;

static INSTALL_STAGE_SEQ: AtomicU64 = AtomicU64::new(0);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
pub enum PerformanceProfile {
    #[default]
    Smooth,
    ZeroPause,
    PeakFps,
    Stock,
}

impl PerformanceProfile {
    pub const ALL: [PerformanceProfile; 4] = [
        PerformanceProfile::Smooth,
        PerformanceProfile::ZeroPause,
        PerformanceProfile::PeakFps,
        PerformanceProfile::Stock,
    ];
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JavaRuntime {
    pub path: PathBuf,
    pub major: u32,
    pub version_label: String,
    pub supports_shenandoah: bool,
    pub supports_gen_shenandoah: bool,
    pub supports_gen_zgc: bool,
    pub supports_compact_headers: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct CachedProbe {
    mtime_secs: u64,
    file_size: u64,
    runtime: JavaRuntime,
}

#[derive(Debug, Default, Serialize, Deserialize)]
struct ProbeCache {
    entries: BTreeMap<String, CachedProbe>,
}

#[derive(Debug, Error)]
pub enum JavaError {
    #[error("network error while installing Java: {0}")]
    Net(#[from] NetError),
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("no Adoptium release found for Java {major} on {os}/{arch}")]
    NoRelease { major: u32, os: String, arch: String },
    #[error("failed to extract Java archive: {0}")]
    Extract(String),
}

pub fn scan_java_runtimes(runtimes_dir: &Path, probe_cache_path: &Path) -> Vec<JavaRuntime> {
    let mut cache: ProbeCache = read_json_with_backup(probe_cache_path).unwrap_or_default();
    let mut candidates: BTreeSet<PathBuf> = BTreeSet::new();

    collect_managed_runtimes(runtimes_dir, &mut candidates);
    collect_system_runtimes(&mut candidates);

    let mut result = Vec::new();
    let mut seen_canonical: BTreeSet<PathBuf> = BTreeSet::new();
    let mut cache_dirty = false;

    #[cfg(target_os = "macos")]
    {
        let before = cache.entries.len();
        cache
            .entries
            .retain(|k, _| !is_macos_java_stub_path(Path::new(k)));
        if cache.entries.len() != before {
            cache_dirty = true;
        }
    }

    #[cfg(target_os = "windows")]
    {
        let before = cache.entries.len();
        cache.entries.retain(|k, v| {
            strip_windows_verbatim_str(k).is_none()
                && v.runtime
                    .path
                    .to_str()
                    .and_then(strip_windows_verbatim_str)
                    .is_none()
        });
        if cache.entries.len() != before {
            cache_dirty = true;
        }
    }

    for exe in candidates {
        let canonical = normalize_runtime_path(fs::canonicalize(&exe).unwrap_or(exe));
        if is_macos_java_stub(&canonical) {
            continue;
        }
        if !seen_canonical.insert(canonical.clone()) {
            continue;
        }
        let Ok(meta) = fs::metadata(&canonical) else {
            continue;
        };
        if !meta.is_file() {
            continue;
        }
        let mtime_secs = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let file_size = meta.len();
        let key = canonical.to_string_lossy().to_string();

        if let Some(mut rt) = cache
            .entries
            .get(&key)
            .filter(|c| c.mtime_secs == mtime_secs && c.file_size == file_size)
            .map(|c| c.runtime.clone())
        {
            let normalized = normalize_runtime_path(rt.path.clone());
            if normalized != rt.path {
                rt.path = normalized;
                cache.entries.insert(
                    key,
                    CachedProbe {
                        mtime_secs,
                        file_size,
                        runtime: rt.clone(),
                    },
                );
                cache_dirty = true;
            }
            result.push(rt);
            continue;
        }

        if let Some(probed) = probe_java_runtime(&canonical) {
            cache.entries.insert(
                key,
                CachedProbe {
                    mtime_secs,
                    file_size,
                    runtime: probed.clone(),
                },
            );
            cache_dirty = true;
            result.push(probed);
        }
    }

    if cache_dirty {
        let _ = write_json_atomic(probe_cache_path, &cache);
    }

    result.sort_by(|a, b| b.major.cmp(&a.major).then_with(|| a.path.cmp(&b.path)));
    result
}

pub fn select_best_runtime(runtimes: &[JavaRuntime], required_major: u32) -> Option<&JavaRuntime> {
    if let Some(exact) = runtimes.iter().find(|r| r.major == required_major) {
        return Some(exact);
    }
    if required_major <= 8 {
        return None;
    }
    runtimes
        .iter()
        .filter(|r| r.major > required_major)
        .min_by_key(|r| r.major)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MemoryWarning {
    HighSystemRatio { requested_mb: u32, system_mb: u64 },
    ExcessiveHeap { requested_mb: u32 },
    LowHeapForZeroPause { requested_mb: u32, recommended_mb: u32 },
}

#[derive(Debug, Clone)]
pub struct MemoryAdvice {
    pub clamped_mb: u32,
    pub warning: Option<MemoryWarning>,
}

pub fn evaluate_memory_mb(requested_mb: u32, system_ram_mb: u64) -> MemoryAdvice {
    let clamped = requested_mb.max(1024);
    let warning = if u64::from(clamped) > (system_ram_mb * 3 / 4) && system_ram_mb >= 4096 {
        Some(MemoryWarning::HighSystemRatio {
            requested_mb: clamped,
            system_mb: system_ram_mb,
        })
    } else if clamped > 12288 {
        Some(MemoryWarning::ExcessiveHeap {
            requested_mb: clamped,
        })
    } else {
        None
    };
    MemoryAdvice {
        clamped_mb: clamped,
        warning,
    }
}

pub fn evaluate_profile_memory_warning(
    profile: PerformanceProfile,
    requested_mb: u32,
) -> Option<MemoryWarning> {
    let clamped = requested_mb.max(1024);
    if profile == PerformanceProfile::ZeroPause && clamped <= 4096 {
        Some(MemoryWarning::LowHeapForZeroPause {
            requested_mb: clamped,
            recommended_mb: 6144,
        })
    } else {
        None
    }
}

pub fn evaluate_memory_for_profile(
    requested_mb: u32,
    system_ram_mb: u64,
    profile: PerformanceProfile,
) -> MemoryAdvice {
    let mut advice = evaluate_memory_mb(requested_mb, system_ram_mb);
    if advice.warning.is_none() {
        advice.warning = evaluate_profile_memory_warning(profile, advice.clamped_mb);
    }
    advice
}

pub fn build_jvm_args(
    runtime: &JavaRuntime,
    profile: PerformanceProfile,
    memory_mb: u32,
    extra_jvm_args: &str,
) -> Vec<String> {
    build_jvm_args_for_launch(runtime, profile, memory_mb, extra_jvm_args, None).0
}

pub fn build_jvm_args_for_launch(
    runtime: &JavaRuntime,
    profile: PerformanceProfile,
    memory_mb: u32,
    extra_jvm_args: &str,
    available_mb: Option<u64>,
) -> (Vec<String>, Option<u32>) {
    let extra_args = split_shell_args(extra_jvm_args);
    let mem = memory_mb.max(1024);
    let initial = match profile {
        PerformanceProfile::Stock => (mem / 2).clamp(512, 2048).min(mem),
        PerformanceProfile::Smooth
        | PerformanceProfile::PeakFps
        | PerformanceProfile::ZeroPause => mem.min(8192),
    };
    let reserve_mb = u64::from((mem / 4).clamp(768, 2048));
    let adjusted = available_mb
        .filter(|_| !extra_args.iter().any(|arg| {
            arg.starts_with("-Xms") || arg.starts_with("-Xmx")
                || arg.starts_with("-XX:InitialHeapSize=")
                || arg.starts_with("-XX:MinHeapSize=")
                || arg.starts_with("-XX:MaxHeapSize=")
                || arg.starts_with("-XX:InitialRAMPercentage=")
                || arg.starts_with("-XX:MinRAMPercentage=")
                || arg.starts_with("-XX:MaxRAMPercentage=")
        }))
        .map(|available| available.saturating_sub(reserve_mb) / 256 * 256)
        .map(|budget| budget.max(512).min(u64::from(initial)) as u32)
        .filter(|budget| *budget < initial);
    let xms = adjusted.unwrap_or(initial);

    let mut args = vec![
        format!("-Xms{xms}M"),
        format!("-Xmx{mem}M"),
        "-Dfile.encoding=UTF-8".to_string(),
    ];

    if current_mojang_os() == MojangOs::Osx {
        args.push("-XstartOnFirstThread".to_string());
    }

    if profile != PerformanceProfile::Stock {
        args.extend([
            "-XX:+UnlockExperimentalVMOptions".to_string(),
            "-XX:+DisableExplicitGC".to_string(),
            "-XX:+PerfDisableSharedMem".to_string(),
        ]);
        if adjusted.is_none() {
            args.push("-XX:+AlwaysPreTouch".to_string());
        }
        #[cfg(target_os = "linux")]
        args.push("-XX:+UseTransparentHugePages".to_string());
    }

    let use_compact_headers = runtime.major >= 25 && runtime.supports_compact_headers;

    match profile {
        PerformanceProfile::Stock => {}
        PerformanceProfile::Smooth => {
            append_tuned_g1(&mut args, mem, 30, 30, 40);
            if use_compact_headers {
                args.push("-XX:+UseCompactObjectHeaders".to_string());
            }
        }
        PerformanceProfile::PeakFps => {
            append_tuned_g1(&mut args, mem, 45, 35, 45);
            if use_compact_headers {
                args.push("-XX:+UseCompactObjectHeaders".to_string());
            }
        }
        PerformanceProfile::ZeroPause => {
            if runtime.major >= 21 && runtime.supports_gen_zgc {
                args.push("-XX:+UseZGC".to_string());
                if runtime.major < 24 {
                    args.push("-XX:+ZGenerational".to_string());
                }
                if adjusted.is_none() {
                    args.push("-XX:-ZUncommit".to_string());
                }
            } else if runtime.supports_shenandoah {
                args.push("-XX:+UseShenandoahGC".to_string());
                if runtime.supports_gen_shenandoah {
                    args.push("-XX:ShenandoahGCMode=generational".to_string());
                }
            } else {
                append_tuned_g1(&mut args, mem, 25, 30, 40);
            }
            if use_compact_headers {
                args.push("-XX:+UseCompactObjectHeaders".to_string());
            }
        }
    }

    args.extend(extra_args);
    (args, adjusted)
}

fn append_tuned_g1(
    args: &mut Vec<String>,
    memory_mb: u32,
    max_gc_pause_ms: u32,
    new_size_pct: u32,
    max_new_size_pct: u32,
) {
    let region_mb = if memory_mb >= 8192 { 16 } else { 8 };
    args.extend([
        "-XX:+UseG1GC".to_string(),
        "-XX:+ParallelRefProcEnabled".to_string(),
        format!("-XX:MaxGCPauseMillis={max_gc_pause_ms}"),
        format!("-XX:G1NewSizePercent={new_size_pct}"),
        format!("-XX:G1MaxNewSizePercent={max_new_size_pct}"),
        format!("-XX:G1HeapRegionSize={region_mb}M"),
        "-XX:G1ReservePercent=15".to_string(),
        "-XX:InitiatingHeapOccupancyPercent=20".to_string(),
        "-XX:G1MixedGCCountTarget=4".to_string(),
        "-XX:SoftRefLRUPolicyMSPerMB=50".to_string(),
    ]);
}

pub fn split_shell_args(raw: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut quote: Option<char> = None;
    for ch in raw.chars() {
        match quote {
            Some(q) if ch == q => quote = None,
            Some(_) => cur.push(ch),
            None if ch == '"' || ch == '\'' => quote = Some(ch),
            None if ch.is_whitespace() => {
                if !cur.is_empty() {
                    out.push(std::mem::take(&mut cur));
                }
            }
            None => cur.push(ch),
        }
    }
    if !cur.is_empty() {
        out.push(cur);
    }
    out
}

#[derive(Debug, Deserialize)]
struct AdoptiumAsset {
    binary: AdoptiumBinary,
}

#[derive(Debug, Deserialize)]
struct AdoptiumBinary {
    package: AdoptiumPackage,
}

#[derive(Debug, Deserialize)]
struct AdoptiumPackage {
    link: String,
    name: String,
    checksum: Option<String>,
    size: Option<u64>,
}

pub async fn install_java_runtime<F>(
    net: &NetClient,
    runtimes_dir: &Path,
    major: u32,
    cancel: &CancellationToken,
    on_progress: F,
) -> Result<JavaRuntime, JavaError>
where
    F: Fn(u64, u64) + Send + Sync + 'static,
{
    if cancel.is_cancelled() {
        return Err(JavaError::Net(NetError::Cancelled));
    }

    fs::create_dir_all(runtimes_dir)?;
    let install_lock = install_mutex_for(runtimes_dir, major);
    let _install_guard = tokio::select! {
        _ = cancel.cancelled() => return Err(JavaError::Net(NetError::Cancelled)),
        guard = install_lock.lock() => guard,
    };

    let os = current_mojang_os().as_adoptium_str();
    let arch = current_arch().as_adoptium_str();

    let pkg =
        fetch_adoptium_package(net, "https://api.adoptium.net", major, os, arch, cancel).await?;

    let archive_name = validate_archive_filename(&pkg.name)?;
    let archive_path = runtimes_dir.join(&archive_name);
    let total = pkg.size.unwrap_or(0);
    let mut downloaded = 0u64;

    let item = DownloadItem {
        urls: vec![pkg.link],
        dest: archive_path.clone(),
        expected_hash: pkg.checksum.map(ExpectedHash::Sha256),
        expected_size: pkg.size,
        label: archive_name,
    };

    net.download_file(&item, cancel, |delta| {
        downloaded = downloaded.saturating_add(delta);
        on_progress(downloaded, total.max(downloaded));
    })
    .await?;

    let _archive_cleanup = RemoveFileOnDrop(archive_path.clone());

    if cancel.is_cancelled() {
        return Err(JavaError::Net(NetError::Cancelled));
    }

    let seq = INSTALL_STAGE_SEQ.fetch_add(1, Ordering::Relaxed);
    let pid = std::process::id();
    let stage_dir = runtimes_dir.join(format!(".java-{major}.staging-{pid}-{seq}"));
    if stage_dir.exists() {
        fs::remove_dir_all(&stage_dir)?;
    }
    fs::create_dir_all(&stage_dir)?;
    let mut stage_cleanup = RemoveDirOnDrop(Some(stage_dir.clone()));

    let archive_clone = archive_path.clone();
    let stage_clone = stage_dir.clone();
    let extract_res = tokio::task::spawn_blocking(move || {
        extract_archive_strip_root(&archive_clone, &stage_clone)
    })
    .await
    .map_err(|e| JavaError::Extract(e.to_string()))?;
    let _ = fs::remove_file(&archive_path);
    extract_res?;

    if cancel.is_cancelled() {
        return Err(JavaError::Net(NetError::Cancelled));
    }

    let staged_exe = find_java_executable_in(&stage_dir)
        .ok_or_else(|| JavaError::Extract("java executable missing after extraction".into()))?;

    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(&staged_exe, fs::Permissions::from_mode(0o755));
    }

    let mut runtime = tokio::task::spawn_blocking(move || probe_java_runtime(&staged_exe))
        .await
        .map_err(|e| JavaError::Extract(e.to_string()))?
        .ok_or_else(|| {
            JavaError::Extract("installed Java runtime failed version probe".into())
        })?;

    if cancel.is_cancelled() {
        return Err(JavaError::Net(NetError::Cancelled));
    }

    let target_dir = runtimes_dir.join(format!("java-{major}"));
    swap_staged_runtime_dir(runtimes_dir, &stage_dir, &target_dir, major, pid, seq)?;
    stage_cleanup.disarm();

    let final_exe = find_java_executable_in(&target_dir)
        .ok_or_else(|| JavaError::Extract("java executable missing after installation".into()))?;
    let final_exe = normalize_runtime_path(fs::canonicalize(&final_exe).unwrap_or(final_exe));
    runtime.path = final_exe;
    Ok(runtime)
}

async fn fetch_adoptium_package(
    net: &NetClient,
    api_base: &str,
    major: u32,
    os: &str,
    arch: &str,
    cancel: &CancellationToken,
) -> Result<AdoptiumPackage, JavaError> {
    let image_type = if major >= 17 { "jre" } else { "jdk" };
    let api_url = format!(
        "{api_base}/v3/assets/latest/{major}/hotspot?architecture={arch}&image_type={image_type}&os={os}&vendor=eclipse"
    );

    let mut assets: Vec<AdoptiumAsset> = match net.fetch_json(&api_url, cancel).await {
        Ok(list) => list,
        Err(NetError::HttpStatus { status: 404, .. }) => Vec::new(),
        Err(err) => return Err(JavaError::Net(err)),
    };
    if assets.is_empty() && image_type == "jre" {
        let jdk_url = format!(
            "{api_base}/v3/assets/latest/{major}/hotspot?architecture={arch}&image_type=jdk&os={os}&vendor=eclipse"
        );
        assets = match net.fetch_json(&jdk_url, cancel).await {
            Ok(list) => list,
            Err(NetError::HttpStatus { status: 404, .. }) => Vec::new(),
            Err(err) => return Err(JavaError::Net(err)),
        };
    }

    assets
        .into_iter()
        .next()
        .map(|a| a.binary.package)
        .ok_or_else(|| JavaError::NoRelease {
            major,
            os: os.to_string(),
            arch: arch.to_string(),
        })
}

fn install_mutex_for(runtimes_dir: &Path, major: u32) -> Arc<tokio::sync::Mutex<()>> {
    static LOCKS: OnceLock<std::sync::Mutex<InstallLockMap>> = OnceLock::new();
    let map = LOCKS.get_or_init(|| std::sync::Mutex::new(HashMap::new()));
    let canonical_dir =
        normalize_runtime_path(fs::canonicalize(runtimes_dir).unwrap_or_else(|_| runtimes_dir.to_path_buf()));
    #[cfg(target_os = "windows")]
    let key = (
        PathBuf::from(canonical_dir.to_string_lossy().to_ascii_lowercase()),
        major,
    );
    #[cfg(not(target_os = "windows"))]
    let key = (canonical_dir, major);

    let mut guard = map.lock().unwrap_or_else(|e| e.into_inner());
    guard.retain(|_, w| w.strong_count() > 0);
    if let Some(existing) = guard.get(&key).and_then(Weak::upgrade) {
        return existing;
    }
    let lock = Arc::new(tokio::sync::Mutex::new(()));
    guard.insert(key, Arc::downgrade(&lock));
    lock
}

struct RemoveFileOnDrop(PathBuf);

impl Drop for RemoveFileOnDrop {
    fn drop(&mut self) {
        let _ = fs::remove_file(&self.0);
    }
}

struct RemoveDirOnDrop(Option<PathBuf>);

impl RemoveDirOnDrop {
    fn disarm(&mut self) {
        self.0 = None;
    }
}

impl Drop for RemoveDirOnDrop {
    fn drop(&mut self) {
        if let Some(dir) = self.0.take() {
            let _ = fs::remove_dir_all(dir);
        }
    }
}

fn validate_archive_filename(raw: &str) -> Result<String, JavaError> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed == "."
        || trimmed == ".."
        || trimmed.contains('/')
        || trimmed.contains('\\')
        || trimmed.contains('\0')
        || trimmed.contains(':')
    {
        return Err(JavaError::Extract(format!(
            "unsafe Java archive filename: {raw}"
        )));
    }
    let sanitized = sanitize_filename(trimmed);
    if sanitized != trimmed {
        return Err(JavaError::Extract(format!(
            "unsafe Java archive filename: {raw}"
        )));
    }
    let mut comps = Path::new(&sanitized).components();
    match (comps.next(), comps.next()) {
        (Some(Component::Normal(_)), None) => {}
        _ => {
            return Err(JavaError::Extract(format!(
                "unsafe Java archive filename: {raw}"
            )));
        }
    }
    let lower = sanitized.to_ascii_lowercase();
    if !(lower.ends_with(".zip") || lower.ends_with(".tar.gz") || lower.ends_with(".tgz")) {
        return Err(JavaError::Extract(format!(
            "unsupported archive format: {sanitized}"
        )));
    }
    Ok(sanitized)
}

fn swap_staged_runtime_dir(
    runtimes_dir: &Path,
    stage_dir: &Path,
    target_dir: &Path,
    major: u32,
    pid: u32,
    seq: u64,
) -> Result<(), JavaError> {
    let backup_dir = runtimes_dir.join(format!(".java-{major}.old-{pid}-{seq}"));
    if backup_dir.exists() {
        let _ = fs::remove_dir_all(&backup_dir);
    }

    let had_existing = target_dir.exists();
    if had_existing && let Err(err) = fs::rename(target_dir, &backup_dir) {
        return Err(JavaError::Extract(format!(
            "cannot replace existing Java {major} runtime (it may be in use by a running game): {err}"
        )));
    }

    if let Err(err) = fs::rename(stage_dir, target_dir) {
        if had_existing {
            let _ = fs::rename(&backup_dir, target_dir);
        }
        return Err(JavaError::Io(err));
    }

    if had_existing {
        let _ = fs::remove_dir_all(&backup_dir);
    }

    Ok(())
}

fn extract_archive_strip_root(archive_path: &Path, dest_dir: &Path) -> Result<(), JavaError> {
    let name = archive_path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();

    if name.ends_with(".zip") {
        let file = fs::File::open(archive_path)?;
        let mut zip =
            zip::ZipArchive::new(file).map_err(|e| JavaError::Extract(e.to_string()))?;
        for idx in 0..zip.len() {
            let mut entry = zip
                .by_index(idx)
                .map_err(|e| JavaError::Extract(e.to_string()))?;
            let Some(enclosed) = entry.enclosed_name() else {
                return Err(JavaError::Extract(format!(
                    "unsafe zip entry path: {}",
                    entry.name()
                )));
            };
            let rel = match strip_first_component_safe(&enclosed) {
                StrippedEntry::Skip => continue,
                StrippedEntry::Path(rel) => rel,
                StrippedEntry::Unsafe => {
                    return Err(JavaError::Extract(format!(
                        "unsafe zip entry path: {}",
                        entry.name()
                    )));
                }
            };
            let out_path = dest_dir.join(&rel);
            if entry.is_dir() {
                fs::create_dir_all(&out_path)?;
            } else {
                if let Some(parent) = out_path.parent() {
                    fs::create_dir_all(parent)?;
                }
                let mut out = fs::File::create(&out_path)?;
                std::io::copy(&mut entry, &mut out)?;
                #[cfg(unix)]
                if let Some(mode) = entry.unix_mode() {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = fs::set_permissions(&out_path, fs::Permissions::from_mode(mode));
                }
            }
        }
        Ok(())
    } else if name.ends_with(".tar.gz") || name.ends_with(".tgz") {
        let file = fs::File::open(archive_path)?;
        let gz = flate2::read::GzDecoder::new(file);
        let mut tar = tar::Archive::new(gz);
        for entry_res in tar.entries()? {
            let mut entry = entry_res?;
            let path = entry.path()?.into_owned();
            let rel = match strip_first_component_safe(&path) {
                StrippedEntry::Skip => continue,
                StrippedEntry::Path(rel) => rel,
                StrippedEntry::Unsafe => {
                    return Err(JavaError::Extract(format!(
                        "unsafe tar entry path: {}",
                        path.display()
                    )));
                }
            };
            let out_path = dest_dir.join(&rel);
            if entry.header().entry_type().is_dir() {
                fs::create_dir_all(&out_path)?;
            } else if entry.header().entry_type().is_file() {
                if let Some(parent) = out_path.parent() {
                    fs::create_dir_all(parent)?;
                }
                entry.unpack(&out_path)?;
            }
        }
        Ok(())
    } else {
        Err(JavaError::Extract(format!(
            "unsupported archive format: {name}"
        )))
    }
}

enum StrippedEntry {
    Skip,
    Path(PathBuf),
    Unsafe,
}

fn strip_first_component_safe(path: &Path) -> StrippedEntry {
    let mut normal_segments = Vec::new();
    for comp in path.components() {
        match comp {
            Component::CurDir => {}
            Component::Normal(seg) => normal_segments.push(seg),
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return StrippedEntry::Unsafe;
            }
        }
    }
    if normal_segments.len() <= 1 {
        return StrippedEntry::Skip;
    }
    let mut rel = PathBuf::new();
    for seg in &normal_segments[1..] {
        let Some(s) = seg.to_str() else {
            return StrippedEntry::Unsafe;
        };
        if s.is_empty()
            || s == "."
            || s == ".."
            || s.contains('/')
            || s.contains('\\')
            || s.contains('\0')
            || has_windows_drive_prefix(s)
        {
            return StrippedEntry::Unsafe;
        }
        rel.push(seg);
    }
    if rel.as_os_str().is_empty() {
        return StrippedEntry::Skip;
    }
    if rel.is_absolute()
        || rel.has_root()
        || !rel.components().all(|c| matches!(c, Component::Normal(_)))
    {
        return StrippedEntry::Unsafe;
    }
    StrippedEntry::Path(rel)
}

fn has_windows_drive_prefix(segment: &str) -> bool {
    let bytes = segment.as_bytes();
    bytes.len() >= 2 && bytes[0].is_ascii_alphabetic() && bytes[1] == b':'
}

fn java_binary_name() -> &'static str {
    #[cfg(target_os = "windows")]
    {
        "javaw.exe"
    }
    #[cfg(not(target_os = "windows"))]
    {
        "java"
    }
}

fn find_java_executable_in(dir: &Path) -> Option<PathBuf> {
    let candidates = [
        dir.join("bin").join(java_binary_name()),
        dir.join("bin").join("java"),
        dir.join("bin").join("java.exe"),
        dir.join("Contents/Home/bin/java"),
    ];
    candidates.into_iter().find(|p| p.is_file())
}

fn is_macos_java_stub(path: &Path) -> bool {
    #[cfg(target_os = "macos")]
    {
        is_macos_java_stub_path(path)
    }
    #[cfg(not(target_os = "macos"))]
    {
        let _ = path;
        false
    }
}

#[cfg(any(target_os = "macos", test))]
fn is_macos_java_stub_path(path: &Path) -> bool {
    path == Path::new("/usr/bin/java")
        || path.starts_with("/System/Library/Frameworks/JavaVM.framework")
}

fn normalize_runtime_path(path: PathBuf) -> PathBuf {
    #[cfg(target_os = "windows")]
    {
        if let Some(stripped) = path.to_str().and_then(strip_windows_verbatim_str) {
            return PathBuf::from(stripped);
        }
    }
    path
}

#[cfg(any(target_os = "windows", test))]
fn strip_windows_verbatim_str(raw: &str) -> Option<String> {
    if let Some(rest) = raw
        .strip_prefix(r"\\?\UNC\")
        .or_else(|| raw.strip_prefix(r"\\?\unc\"))
    {
        return Some(format!(r"\\{rest}"));
    }
    if let Some(rest) = raw.strip_prefix(r"\\?\") {
        let bytes = rest.as_bytes();
        if bytes.len() >= 3
            && bytes[0].is_ascii_alphabetic()
            && bytes[1] == b':'
            && (bytes[2] == b'\\' || bytes[2] == b'/')
        {
            return Some(rest.to_string());
        }
    }
    None
}

fn collect_managed_runtimes(runtimes_dir: &Path, out: &mut BTreeSet<PathBuf>) {
    let Ok(entries) = fs::read_dir(runtimes_dir) else {
        return;
    };
    for entry in entries.flatten() {
        if entry
            .file_name()
            .to_str()
            .is_some_and(|name| name.starts_with('.'))
        {
            continue;
        }
        let p = entry.path();
        if p.is_dir()
            && let Some(exe) = find_java_executable_in(&p)
        {
            out.insert(exe);
        }
    }
}

fn collect_system_runtimes(out: &mut BTreeSet<PathBuf>) {
    if let Ok(java_home) = std::env::var("JAVA_HOME")
        && let Some(exe) = find_java_executable_in(Path::new(&java_home))
    {
        out.insert(exe);
    }

    if let Ok(path_var) = std::env::var("PATH") {
        for dir in std::env::split_paths(&path_var) {
            let exe = dir.join(java_binary_name());
            if exe.is_file() && !is_macos_java_stub(&exe) {
                out.insert(exe);
            }
        }
    }

    #[cfg(target_os = "linux")]
    {
        for base in ["/usr/lib/jvm", "/usr/lib64/jvm", "/opt"] {
            if let Ok(entries) = fs::read_dir(base) {
                for entry in entries.flatten() {
                    if let Some(exe) = find_java_executable_in(&entry.path()) {
                        out.insert(exe);
                    }
                }
            }
        }
    }

    #[cfg(target_os = "macos")]
    {
        let mut jvm_dirs = vec![PathBuf::from("/Library/Java/JavaVirtualMachines")];
        if let Ok(home) = std::env::var("HOME") {
            jvm_dirs.push(PathBuf::from(home).join("Library/Java/JavaVirtualMachines"));
        }
        for base in jvm_dirs {
            if let Ok(entries) = fs::read_dir(base) {
                for entry in entries.flatten() {
                    if let Some(exe) = find_java_executable_in(&entry.path()) {
                        out.insert(exe);
                    }
                }
            }
        }
    }

    #[cfg(target_os = "windows")]
    {
        for base in [
            "C:\\Program Files\\Eclipse Adoptium",
            "C:\\Program Files\\Java",
            "C:\\Program Files\\Microsoft",
            "C:\\Program Files\\Zulu",
        ] {
            if let Ok(entries) = fs::read_dir(base) {
                for entry in entries.flatten() {
                    if let Some(exe) = find_java_executable_in(&entry.path()) {
                        out.insert(exe);
                    }
                }
            }
        }
    }
}

pub fn probe_java_runtime(exe: &Path) -> Option<JavaRuntime> {
    let probe_exe = {
        #[cfg(target_os = "windows")]
        {
            let java_console = exe.with_file_name("java.exe");
            if java_console.is_file() {
                java_console
            } else {
                exe.to_path_buf()
            }
        }
        #[cfg(not(target_os = "windows"))]
        {
            exe.to_path_buf()
        }
    };

    let mut cmd = Command::new(&probe_exe);
    configure_probe_command(&mut cmd);
    let output = cmd.arg("-version").output().ok()?;
    if !output.status.success() {
        return None;
    }
    let combined = format!(
        "{}\n{}",
        String::from_utf8_lossy(&output.stderr),
        String::from_utf8_lossy(&output.stdout)
    );
    let (major, version_label) = parse_java_version_output(&combined)?;

    let supports_shenandoah =
        major >= 17 && probe_flag(&probe_exe, &["-XX:+UseShenandoahGC", "-version"]);
    let supports_gen_shenandoah = major >= 24
        && supports_shenandoah
        && probe_flag(
            &probe_exe,
            &[
                "-XX:+UnlockExperimentalVMOptions",
                "-XX:+UseShenandoahGC",
                "-XX:ShenandoahGCMode=generational",
                "-version",
            ],
        );
    let supports_gen_zgc = major >= 21
        && probe_flag(
            &probe_exe,
            if major >= 24 {
                &["-XX:+UseZGC", "-XX:-ZUncommit", "-version"]
            } else {
                &["-XX:+UseZGC", "-XX:+ZGenerational", "-XX:-ZUncommit", "-version"]
            },
        );
    let supports_compact_headers = major >= 25
        && probe_flag(&probe_exe, &["-XX:+UseCompactObjectHeaders", "-version"]);

    Some(JavaRuntime {
        path: normalize_runtime_path(exe.to_path_buf()),
        major,
        version_label,
        supports_shenandoah,
        supports_gen_shenandoah,
        supports_gen_zgc,
        supports_compact_headers,
    })
}

fn configure_probe_command(cmd: &mut Command) {
    configure_background_command(cmd);
    cmd.env_remove("JAVA_TOOL_OPTIONS")
        .env_remove("_JAVA_OPTIONS")
        .env_remove("JDK_JAVA_OPTIONS");
}

fn probe_flag(exe: &Path, args: &[&str]) -> bool {
    let mut cmd = Command::new(exe);
    configure_probe_command(&mut cmd);
    cmd.args(args)
        .output()
        .map(|o| o.status.success())
        .unwrap_or(false)
}

pub fn parse_java_version_output(text: &str) -> Option<(u32, String)> {
    for line in text.lines() {
        let Some(ver) = extract_version_token(line) else {
            continue;
        };
        let Some(major) = parse_java_major(ver) else {
            continue;
        };
        return Some((major, format!("Java {major} ({ver})")));
    }
    None
}

fn extract_version_token(line: &str) -> Option<&str> {
    let trimmed = line.trim();
    let lower = trimmed.to_ascii_lowercase();
    if lower.starts_with("picked up ") || lower.starts_with("note: picked up ") {
        return None;
    }
    for (idx, _) in lower.match_indices("version") {
        let boundary_before = idx == 0 || trimmed.as_bytes()[idx - 1].is_ascii_whitespace();
        if !boundary_before {
            continue;
        }
        let after = &trimmed[idx + "version".len()..];
        if !after.starts_with(char::is_whitespace) {
            continue;
        }
        let after_ws = after.trim_start();
        if let Some(rest) = after_ws.strip_prefix('"')
            && let Some(end) = rest.find('"')
        {
            return Some(&rest[..end]);
        }
    }
    None
}

fn parse_java_major(ver: &str) -> Option<u32> {
    let vnum = ver.split(['-', '+', '_']).next()?;
    if vnum.is_empty() {
        return None;
    }
    let mut parts = vnum.split('.');
    let first = parts.next()?.parse::<u32>().ok()?;
    let major = if first == 1 {
        parts.next()?.parse::<u32>().ok()?
    } else {
        first
    };
    if major == 0 {
        return None;
    }
    if !parts.all(|p| p.parse::<u32>().is_ok()) {
        return None;
    }
    Some(major)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn runtime_fixture(
        major: u32,
        shenandoah: bool,
        gen_shenandoah: bool,
        gen_zgc: bool,
        compact_headers: bool,
    ) -> JavaRuntime {
        JavaRuntime {
            path: PathBuf::from(format!("/usr/lib/jvm/java-{major}/bin/java")),
            major,
            version_label: format!("Java {major}"),
            supports_shenandoah: shenandoah,
            supports_gen_shenandoah: gen_shenandoah,
            supports_gen_zgc: gen_zgc,
            supports_compact_headers: compact_headers,
        }
    }

    fn has(args: &[String], flag: &str) -> bool {
        args.iter().any(|a| a == flag)
    }

    fn count_prefix(args: &[String], prefix: &str) -> usize {
        args.iter().filter(|a| a.starts_with(prefix)).count()
    }

    #[test]
    fn parses_legacy_and_modern_java_versions() {
        assert_eq!(
            parse_java_version_output("openjdk version \"1.8.0_402\""),
            Some((8, "Java 8 (1.8.0_402)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"21.0.5\" 2024-10-15"),
            Some((21, "Java 21 (21.0.5)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"25.0.1\""),
            Some((25, "Java 25 (25.0.1)".into()))
        );
        assert_eq!(
            parse_java_version_output(
                "Picked up JAVA_TOOL_OPTIONS: \"-Dfile.encoding=UTF-8\"\nopenjdk version \"21.0.5\" 2024-10-15"
            ),
            Some((21, "Java 21 (21.0.5)".into()))
        );
    }

    #[test]
    fn parses_ea_internal_and_ignores_tool_options_in_java_version_output() {
        assert_eq!(
            parse_java_version_output("openjdk version \"25-ea\" 2025-09-16"),
            Some((25, "Java 25 (25-ea)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"26-ea\""),
            Some((26, "Java 26 (26-ea)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"21-internal\""),
            Some((21, "Java 21 (21-internal)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"25-beta\""),
            Some((25, "Java 25 (25-beta)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"25+36\""),
            Some((25, "Java 25 (25+36)".into()))
        );
        assert_eq!(
            parse_java_version_output("openjdk version \"1.8-ea\""),
            Some((8, "Java 8 (1.8-ea)".into()))
        );
        assert_eq!(
            parse_java_version_output(
                "Picked up JAVA_TOOL_OPTIONS: -Dsun.java2d.uiScale=\"2\"\nopenjdk version \"21.0.5\" 2024-10-15"
            ),
            Some((21, "Java 21 (21.0.5)".into()))
        );
        assert_eq!(
            parse_java_version_output(
                "Picked up _JAVA_OPTIONS: -Dversion=\"9\"\njava version \"25-ea\" 2025-09-16"
            ),
            Some((25, "Java 25 (25-ea)".into()))
        );
        assert_eq!(parse_java_version_output("openjdk version \"0\""), None);
        assert_eq!(parse_java_version_output("openjdk version \"25foo\""), None);
    }

    #[test]
    fn identifies_macos_stub_and_strips_windows_verbatim_paths() {
        assert!(is_macos_java_stub_path(Path::new("/usr/bin/java")));
        assert!(is_macos_java_stub_path(Path::new(
            "/System/Library/Frameworks/JavaVM.framework/Versions/Current/Commands/java"
        )));
        assert!(!is_macos_java_stub_path(Path::new(
            "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java"
        )));

        assert_eq!(
            strip_windows_verbatim_str(r"\\?\C:\Users\Alice\runtimes\java-21\bin\javaw.exe"),
            Some(r"C:\Users\Alice\runtimes\java-21\bin\javaw.exe".to_string())
        );
        assert_eq!(
            strip_windows_verbatim_str(r"\\?\UNC\server\share\jdk\bin\javaw.exe"),
            Some(r"\\server\share\jdk\bin\javaw.exe".to_string())
        );
        assert_eq!(
            strip_windows_verbatim_str(r"\\?\Volume{1234}\java.exe"),
            None
        );
        assert_eq!(
            strip_windows_verbatim_str(r"C:\Program Files\Java\bin\javaw.exe"),
            None
        );
    }

    #[test]
    fn validates_adoptium_archive_filenames() {
        assert_eq!(
            validate_archive_filename("OpenJDK21U-jre_x64_linux_hotspot_21.0.5_11.tar.gz")
                .unwrap(),
            "OpenJDK21U-jre_x64_linux_hotspot_21.0.5_11.tar.gz"
        );
        assert_eq!(
            validate_archive_filename("OpenJDK21U-jre_x64_windows_hotspot_21.0.5_11.zip").unwrap(),
            "OpenJDK21U-jre_x64_windows_hotspot_21.0.5_11.zip"
        );
        assert!(validate_archive_filename("../evil.zip").is_err());
        assert!(validate_archive_filename("/tmp/evil.zip").is_err());
        assert!(validate_archive_filename(r"C:\Windows\evil.zip").is_err());
        assert!(validate_archive_filename("sub/evil.tar.gz").is_err());
        assert!(validate_archive_filename("not-an-archive.txt").is_err());
        assert!(validate_archive_filename("").is_err());
    }

    #[test]
    fn extract_archive_rejects_zip_slip_and_windows_drive_after_strip() {
        use std::io::Write;

        let dir = tempfile::tempdir().unwrap();
        let dest = dir.path().join("java-21");
        fs::create_dir_all(&dest).unwrap();

        // 1. Zip entry escaping dest after stripping first component: `root/../escaped.txt`
        let zip_parent_escape = dir.path().join("escape.zip");
        {
            let f = fs::File::create(&zip_parent_escape).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("root/../escaped.txt", zip::write::SimpleFileOptions::default())
                .unwrap();
            zw.write_all(b"evil").unwrap();
            zw.finish().unwrap();
        }
        assert!(extract_archive_strip_root(&zip_parent_escape, &dest).is_err());
        assert!(!dir.path().join("escaped.txt").exists());

        // 2. Zip entry becoming a Windows drive path after stripping first component
        let zip_drive = dir.path().join("drive.zip");
        {
            let f = fs::File::create(&zip_drive).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file(
                "root/C:/Users/Victim/evil.exe",
                zip::write::SimpleFileOptions::default(),
            )
            .unwrap();
            zw.write_all(b"evil").unwrap();
            zw.finish().unwrap();
        }
        assert!(extract_archive_strip_root(&zip_drive, &dest).is_err());

        // 3. Tar.gz entry becoming a Windows drive path after stripping first component
        let tar_drive = dir.path().join("drive.tar.gz");
        {
            let f = fs::File::create(&tar_drive).unwrap();
            let enc = flate2::write::GzEncoder::new(f, flate2::Compression::default());
            let mut tb = tar::Builder::new(enc);
            let data = b"evil";
            let mut header = tar::Header::new_gnu();
            header.set_size(data.len() as u64);
            header.set_mode(0o644);
            header.set_cksum();
            tb.append_data(&mut header, "root/C:/Users/Victim/evil.exe", &data[..])
                .unwrap();
            tb.into_inner().unwrap().finish().unwrap();
        }
        assert!(extract_archive_strip_root(&tar_drive, &dest).is_err());

        // 4. Valid archive strips root directory cleanly
        let zip_ok = dir.path().join("valid.zip");
        {
            let f = fs::File::create(&zip_ok).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("jdk-21/bin/java", zip::write::SimpleFileOptions::default())
                .unwrap();
            zw.write_all(b"binary").unwrap();
            zw.finish().unwrap();
        }
        extract_archive_strip_root(&zip_ok, &dest).unwrap();
        assert_eq!(fs::read(dest.join("bin/java")).unwrap(), b"binary");
    }

    #[test]
    fn swap_staged_runtime_dir_replaces_and_collect_skips_hidden_staging() {
        let dir = tempfile::tempdir().unwrap();
        let target = dir.path().join("java-21");
        fs::create_dir_all(target.join("bin")).unwrap();
        fs::write(target.join("old-marker.txt"), b"old").unwrap();

        let stage = dir.path().join(".java-21.staging-1-0");
        fs::create_dir_all(stage.join("bin")).unwrap();
        fs::write(stage.join("bin").join(java_binary_name()), b"new-java").unwrap();

        let mut managed = BTreeSet::new();
        collect_managed_runtimes(dir.path(), &mut managed);
        assert!(managed.is_empty());

        swap_staged_runtime_dir(dir.path(), &stage, &target, 21, 1, 0).unwrap();
        assert!(!stage.exists());
        assert!(!target.join("old-marker.txt").exists());
        assert!(target.join("bin").join(java_binary_name()).is_file());

        collect_managed_runtimes(dir.path(), &mut managed);
        assert_eq!(managed.len(), 1);
    }

    #[tokio::test]
    async fn fetch_adoptium_package_preserves_errors_for_java_8_and_avoids_redundant_fallback() {
        use std::sync::atomic::AtomicUsize;
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let hits = Arc::new(AtomicUsize::new(0));
        let hits_srv = Arc::clone(&hits);

        let srv = tokio::spawn(async move {
            let ok_body = r#"[{"binary":{"package":{"link":"https://example.com/j.tar.gz","name":"j.tar.gz"}}}]"#;
            let ok_resp = format!(
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{ok_body}",
                ok_body.len()
            );
            loop {
                let Ok((mut sock, _)) = listener.accept().await else {
                    break;
                };
                hits_srv.fetch_add(1, Ordering::SeqCst);
                let mut buf = [0u8; 2048];
                let n = sock.read(&mut buf).await.unwrap_or(0);
                let req = String::from_utf8_lossy(&buf[..n]);
                let resp: &str = if req.contains("/latest/8/") {
                    "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                } else if req.contains("/latest/21/") && req.contains("image_type=jre") {
                    "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                } else if req.contains("/latest/21/") && req.contains("image_type=jdk") {
                    &ok_resp
                } else {
                    "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                };
                let _ = sock.write_all(resp.as_bytes()).await;
                let _ = sock.shutdown().await;
            }
        });

        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        let base = format!("http://{addr}");

        // Cancelled Java 8 install must return Cancelled, NOT NoRelease.
        let cancelled = CancellationToken::new();
        cancelled.cancel();
        let err_cancel = fetch_adoptium_package(&net, &base, 8, "linux", "x64", &cancelled)
            .await
            .unwrap_err();
        assert!(matches!(err_cancel, JavaError::Net(NetError::Cancelled)));

        // Java 8 (< 17) must surface HTTP 500 as JavaError::Net, NOT JavaError::NoRelease.
        let err8 = fetch_adoptium_package(&net, &base, 8, "linux", "x64", &cancel)
            .await
            .unwrap_err();
        assert!(matches!(
            err8,
            JavaError::Net(NetError::HttpStatus { status: 500, .. })
        ));

        // Java 21 (>= 17) falls back from JRE 404 to JDK cleanly.
        let pkg21 = fetch_adoptium_package(&net, &base, 21, "linux", "x64", &cancel)
            .await
            .unwrap();
        assert_eq!(pkg21.name, "j.tar.gz");

        // Java 17 (>= 17) with HTTP 500 must NOT redundantly query image_type=jdk.
        let hits_before = hits.load(Ordering::SeqCst);
        let err17 = fetch_adoptium_package(&net, &base, 17, "linux", "x64", &cancel)
            .await
            .unwrap_err();
        assert!(matches!(
            err17,
            JavaError::Net(NetError::HttpStatus { status: 500, .. })
        ));
        // fetch_bytes retries 500 three times for jre, and does NOT add 3 more for jdk.
        assert_eq!(hits.load(Ordering::SeqCst) - hits_before, 3);

        srv.abort();
    }

    #[test]
    fn stock_profile_emits_minimal_flags_only() {
        let rt25 = runtime_fixture(25, true, true, true, true);
        let args = build_jvm_args(&rt25, PerformanceProfile::Stock, 4096, "-Dfoo=bar");
        assert!(has(&args, "-Xms2048M"));
        assert!(has(&args, "-Xmx4096M"));
        assert!(has(&args, "-Dfile.encoding=UTF-8"));
        assert!(has(&args, "-Dfoo=bar"));
        assert!(!has(&args, "-XX:+UnlockExperimentalVMOptions"));
        assert!(!has(&args, "-XX:+AlwaysPreTouch"));
        assert!(!has(&args, "-XX:+UseG1GC"));
        assert!(!has(&args, "-XX:+UseZGC"));
        assert!(!has(&args, "-XX:+UseCompactObjectHeaders"));
    }

    #[test]
    fn tuned_profiles_match_xms_to_xmx_up_to_8gb() {
        let rt25 = runtime_fixture(25, true, true, true, true);
        for profile in [
            PerformanceProfile::Smooth,
            PerformanceProfile::PeakFps,
            PerformanceProfile::ZeroPause,
        ] {
            let args_4g = build_jvm_args(&rt25, profile, 4096, "");
            assert!(has(&args_4g, "-Xms4096M"));
            assert!(has(&args_4g, "-Xmx4096M"));

            let args_6g = build_jvm_args(&rt25, profile, 6144, "");
            assert!(has(&args_6g, "-Xms6144M"));
            assert!(has(&args_6g, "-Xmx6144M"));

            let args_8g = build_jvm_args(&rt25, profile, 8192, "");
            assert!(has(&args_8g, "-Xms8192M"));
            assert!(has(&args_8g, "-Xmx8192M"));

            let args_12g = build_jvm_args(&rt25, profile, 12288, "");
            assert!(has(&args_12g, "-Xms8192M"));
            assert!(has(&args_12g, "-Xmx12288M"));
        }
    }

    #[test]
    fn available_memory_reduces_initial_heap_under_pressure() {
        let rt = runtime_fixture(25, true, true, true, true);
        let (args, adjusted) = build_jvm_args_for_launch(
            &rt, PerformanceProfile::ZeroPause, 6144, "", Some(3400),
        );
        assert_eq!(adjusted, Some(1792));
        assert!(has(&args, "-Xms1792M"));
        assert!(has(&args, "-Xmx6144M"));
        assert!(has(&args, "-XX:+UseZGC"));
        assert!(!has(&args, "-XX:+AlwaysPreTouch"));
        assert!(!has(&args, "-XX:-ZUncommit"));

        let (args, adjusted) = build_jvm_args_for_launch(
            &rt, PerformanceProfile::Stock, 2048, "", Some(0),
        );
        assert_eq!(adjusted, Some(512));
        assert!(has(&args, "-Xms512M"));
        assert!(has(&args, "-Xmx2048M"));
    }

    #[test]
    fn launch_headroom_preserves_explicit_heap_and_flags() {
        let rt = runtime_fixture(25, true, true, true, true);
        let normal = build_jvm_args(&rt, PerformanceProfile::Smooth, 4096, "");
        let (plenty, adjusted) = build_jvm_args_for_launch(
            &rt, PerformanceProfile::Smooth, 4096, "", Some(16384),
        );
        assert_eq!(adjusted, None);
        assert_eq!(plenty, normal);

        let explicit = "-Xms2500M -XX:MaxHeapSize=4g -XX:-AlwaysPreTouch";
        let (args, adjusted) = build_jvm_args_for_launch(
            &rt, PerformanceProfile::Smooth, 4096, explicit, Some(700),
        );
        assert_eq!(adjusted, None);
        assert!(args.ends_with(&split_shell_args(explicit)));

        let (args, adjusted) = build_jvm_args_for_launch(
            &rt, PerformanceProfile::Smooth, 4096, "-XX:+AlwaysPreTouch", Some(2048),
        );
        assert_eq!(adjusted, Some(1024));
        assert_eq!(count_prefix(&args, "-XX:+AlwaysPreTouch"), 1);
        assert_eq!(args.last().map(String::as_str), Some("-XX:+AlwaysPreTouch"));
    }

    #[test]
    fn smooth_profile_uses_tuned_g1_across_java_17_21_25() {
        let rt17 = runtime_fixture(17, true, false, false, false);
        let rt21 = runtime_fixture(21, true, false, true, false);
        let rt25 = runtime_fixture(25, true, true, true, true);

        for rt in [&rt17, &rt21, &rt25] {
            let args = build_jvm_args(rt, PerformanceProfile::Smooth, 4096, "-Dfoo=bar");
            assert!(has(&args, "-Xms4096M"));
            assert!(has(&args, "-Xmx4096M"));
            assert!(has(&args, "-XX:+UnlockExperimentalVMOptions"));
            assert!(has(&args, "-XX:+DisableExplicitGC"));
            assert!(has(&args, "-XX:+AlwaysPreTouch"));
            assert!(has(&args, "-XX:+PerfDisableSharedMem"));
            #[cfg(target_os = "linux")]
            assert!(has(&args, "-XX:+UseTransparentHugePages"));
            assert!(has(&args, "-XX:+UseG1GC"));
            assert!(has(&args, "-XX:+ParallelRefProcEnabled"));
            assert!(has(&args, "-XX:MaxGCPauseMillis=30"));
            assert!(has(&args, "-XX:G1NewSizePercent=30"));
            assert!(has(&args, "-XX:G1MaxNewSizePercent=40"));
            assert!(has(&args, "-XX:G1HeapRegionSize=8M"));
            assert!(has(&args, "-XX:G1ReservePercent=15"));
            assert!(has(&args, "-XX:InitiatingHeapOccupancyPercent=20"));
            assert!(has(&args, "-XX:G1MixedGCCountTarget=4"));
            assert!(has(&args, "-XX:SoftRefLRUPolicyMSPerMB=50"));
            assert!(!has(&args, "-XX:+UseShenandoahGC"));
            assert!(!has(&args, "-XX:+UseZGC"));
            assert!(has(&args, "-Dfoo=bar"));
            assert_eq!(count_prefix(&args, "-XX:MaxGCPauseMillis="), 1);

            if rt.major >= 25 && rt.supports_compact_headers {
                assert!(has(&args, "-XX:+UseCompactObjectHeaders"));
            } else {
                assert!(!has(&args, "-XX:+UseCompactObjectHeaders"));
            }
        }

        let args_8g = build_jvm_args(&rt25, PerformanceProfile::Smooth, 8192, "");
        assert!(has(&args_8g, "-XX:G1HeapRegionSize=16M"));
    }

    #[test]
    fn peak_fps_profile_uses_throughput_tuned_g1() {
        let rt17 = runtime_fixture(17, false, false, false, false);
        let rt21 = runtime_fixture(21, true, false, true, false);
        let rt25 = runtime_fixture(25, true, true, true, true);

        for rt in [&rt17, &rt21, &rt25] {
            let args = build_jvm_args(rt, PerformanceProfile::PeakFps, 6144, "");
            assert!(has(&args, "-Xms6144M"));
            assert!(has(&args, "-Xmx6144M"));
            assert!(has(&args, "-XX:+UseG1GC"));
            assert!(has(&args, "-XX:MaxGCPauseMillis=45"));
            assert!(has(&args, "-XX:G1NewSizePercent=35"));
            assert!(has(&args, "-XX:G1MaxNewSizePercent=45"));
            assert!(has(&args, "-XX:G1HeapRegionSize=8M"));
            assert!(has(&args, "-XX:InitiatingHeapOccupancyPercent=20"));
            assert!(has(&args, "-XX:G1MixedGCCountTarget=4"));
            assert!(has(&args, "-XX:SoftRefLRUPolicyMSPerMB=50"));
            assert_eq!(
                has(&args, "-XX:+UseCompactObjectHeaders"),
                rt.major >= 25 && rt.supports_compact_headers
            );
        }
    }

    #[test]
    fn zero_pause_profile_selects_gen_zgc_and_fallbacks_cleanly() {
        let rt25 = runtime_fixture(25, true, true, true, true);
        let args25 = build_jvm_args(&rt25, PerformanceProfile::ZeroPause, 6144, "");
        assert!(has(&args25, "-Xms6144M"));
        assert!(has(&args25, "-Xmx6144M"));
        assert!(has(&args25, "-XX:+DisableExplicitGC"));
        assert!(has(&args25, "-XX:+AlwaysPreTouch"));
        assert!(has(&args25, "-XX:+PerfDisableSharedMem"));
        #[cfg(target_os = "linux")]
        assert!(has(&args25, "-XX:+UseTransparentHugePages"));
        assert!(has(&args25, "-XX:+UseZGC"));
        assert!(!has(&args25, "-XX:+ZGenerational"));
        assert!(has(&args25, "-XX:-ZUncommit"));
        assert!(has(&args25, "-XX:+UseCompactObjectHeaders"));

        let rt21 = runtime_fixture(21, true, false, true, false);
        let args21 = build_jvm_args(&rt21, PerformanceProfile::ZeroPause, 6144, "");
        assert!(has(&args21, "-XX:+UseZGC"));
        assert!(has(&args21, "-XX:+ZGenerational"));
        assert!(has(&args21, "-XX:-ZUncommit"));
        assert!(!has(&args21, "-XX:+UseCompactObjectHeaders"));

        let rt17_sh = runtime_fixture(17, true, false, false, false);
        let args17_sh = build_jvm_args(&rt17_sh, PerformanceProfile::ZeroPause, 4096, "");
        assert!(has(&args17_sh, "-XX:+UseShenandoahGC"));
        assert!(!has(&args17_sh, "-XX:+UseZGC"));
        assert!(!has(&args17_sh, "-XX:+UseCompactObjectHeaders"));

        let rt17_g1 = runtime_fixture(17, false, false, false, false);
        let args17_g1 = build_jvm_args(&rt17_g1, PerformanceProfile::ZeroPause, 4096, "");
        assert!(has(&args17_g1, "-XX:+UseG1GC"));
        assert!(has(&args17_g1, "-XX:MaxGCPauseMillis=25"));
        assert_eq!(count_prefix(&args17_g1, "-XX:MaxGCPauseMillis="), 1);
        assert!(!has(&args17_g1, "-XX:+UseCompactObjectHeaders"));
    }

    #[test]
    fn compact_headers_gated_to_java_25_and_supported_flag() {
        let rt24_flag_true = runtime_fixture(24, true, true, true, true);
        let rt25_flag_false = runtime_fixture(25, true, true, true, false);
        for profile in [
            PerformanceProfile::Smooth,
            PerformanceProfile::PeakFps,
            PerformanceProfile::ZeroPause,
        ] {
            assert!(!has(
                &build_jvm_args(&rt24_flag_true, profile, 4096, ""),
                "-XX:+UseCompactObjectHeaders"
            ));
            assert!(!has(
                &build_jvm_args(&rt25_flag_false, profile, 4096, ""),
                "-XX:+UseCompactObjectHeaders"
            ));
        }
    }

    #[test]
    fn memory_advisory_flags_low_ram_for_zero_pause() {
        assert_eq!(
            evaluate_profile_memory_warning(PerformanceProfile::ZeroPause, 4096),
            Some(MemoryWarning::LowHeapForZeroPause {
                requested_mb: 4096,
                recommended_mb: 6144,
            })
        );
        assert_eq!(
            evaluate_profile_memory_warning(PerformanceProfile::ZeroPause, 6144),
            None
        );
        assert_eq!(
            evaluate_profile_memory_warning(PerformanceProfile::Smooth, 4096),
            None
        );
        assert_eq!(
            evaluate_memory_for_profile(4096, 16384, PerformanceProfile::ZeroPause).warning,
            Some(MemoryWarning::LowHeapForZeroPause {
                requested_mb: 4096,
                recommended_mb: 6144,
            })
        );
        assert_eq!(evaluate_memory_mb(4096, 16384).warning, None);
    }

    #[test]
    fn real_installed_jdks_accept_generated_flags_cleanly() {
        let candidates = [
            "/usr/lib/jvm/java-17-openjdk/bin/java",
            "/usr/lib/jvm/java-21-openjdk/bin/java",
            "/usr/lib/jvm/java-25-openjdk/bin/java",
        ];
        for path in candidates {
            let p = Path::new(path);
            if !p.is_file() {
                continue;
            }
            let rt = probe_java_runtime(p).expect("installed JDK should probe cleanly");
            for profile in PerformanceProfile::ALL {
                let mut args = build_jvm_args(&rt, profile, 1024, "");
                for arg in &mut args {
                    if arg.starts_with("-Xms") {
                        *arg = "-Xms256M".to_string();
                    } else if arg.starts_with("-Xmx") {
                        *arg = "-Xmx256M".to_string();
                    }
                }
                args.push("-version".to_string());
                let output = Command::new(&rt.path)
                    .args(&args)
                    .output()
                    .expect("failed to execute java");
                assert!(
                    output.status.success(),
                    "JDK {} failed for {profile:?} with args {args:?}:\nstderr: {}",
                    rt.version_label,
                    String::from_utf8_lossy(&output.stderr)
                );
            }
        }
    }
}
