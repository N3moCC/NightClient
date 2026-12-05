use nl_net::{BatchProgress, DownloadItem, ExpectedHash, NetClient, NetError};
use nl_platform::{DiskSpaceError, check_disk_space};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs;
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use thiserror::Error;
use tokio_util::sync::CancellationToken;

const MAX_INDEX_JSON_BYTES: u64 = 16 * 1024 * 1024;
const MAX_OVERRIDE_ENTRIES: usize = 20_000;
const MAX_OVERRIDE_ENTRY_BYTES: u64 = 512 * 1024 * 1024;
const MAX_OVERRIDE_TOTAL_BYTES: u64 = 2 * 1024 * 1024 * 1024;
const DISK_SPACE_HEADROOM_BYTES: u64 = 16 * 1024 * 1024;
const DISK_CHECK_INTERVAL_BYTES: u64 = 16 * 1024 * 1024;
const MAX_EXPORT_DEPTH: usize = 64;

#[derive(Clone, Copy)]
struct ExtractLimits {
    max_index_bytes: u64,
    max_override_entries: usize,
    max_entry_bytes: u64,
    max_total_bytes: u64,
    disk_headroom_bytes: u64,
}

impl ExtractLimits {
    const DEFAULT: Self = Self {
        max_index_bytes: MAX_INDEX_JSON_BYTES,
        max_override_entries: MAX_OVERRIDE_ENTRIES,
        max_entry_bytes: MAX_OVERRIDE_ENTRY_BYTES,
        max_total_bytes: MAX_OVERRIDE_TOTAL_BYTES,
        disk_headroom_bytes: DISK_SPACE_HEADROOM_BYTES,
    };
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MrpackIndex {
    #[serde(rename = "formatVersion")]
    format_version: u32,
    game: String,
    #[serde(rename = "versionId")]
    version_id: String,
    name: String,
    #[serde(default)]
    summary: String,
    files: Vec<MrpackFile>,
    dependencies: BTreeMap<String, String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MrpackFile {
    path: String,
    hashes: MrpackHashes,
    #[serde(default)]
    downloads: Vec<String>,
    #[serde(rename = "fileSize")]
    file_size: u64,
    #[serde(default)]
    env: Option<MrpackEnv>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MrpackHashes {
    sha1: String,
    #[serde(default)]
    sha512: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MrpackEnv {
    client: Option<String>,
    server: Option<String>,
}

#[derive(Debug, Clone)]
pub struct MrpackSummary {
    pub name: String,
    pub mc_version: String,
    pub loader: String,
    pub loader_version: Option<String>,
    pub file_count: usize,
}

#[derive(Debug, Error)]
pub enum MrpackError {
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("zip error: {0}")]
    Zip(#[from] zip::result::ZipError),
    #[error("json error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("network error: {0}")]
    Net(#[from] NetError),
    #[error("{0}")]
    DiskSpace(#[from] DiskSpaceError),
    #[error("mrpack missing required minecraft version dependency")]
    MissingMinecraftVersion,
    #[error("unsafe path in mrpack: {0}")]
    UnsafePath(String),
    #[error("mrpack exceeds safety limit: {0}")]
    LimitExceeded(String),
}

fn is_reserved_launcher_entry(first_component: &str) -> bool {
    let trimmed = first_component
        .trim_end_matches(['.', ' '])
        .to_ascii_lowercase();
    trimmed == "instance.json"
        || trimmed.starts_with("instance.json.")
        || trimmed.starts_with(".instance.json.")
        || trimmed == ".nightlauncher-content.json"
        || trimmed.starts_with(".nightlauncher-content.json.")
        || trimmed.starts_with("..nightlauncher-content.json.")
        || trimmed == ".launcher.lock"
}

fn is_safe_relative_path(raw: &str) -> bool {
    if raw.is_empty() || raw.contains('\\') || raw.contains(':') || raw.contains('\0') {
        return false;
    }
    let rel = Path::new(raw);
    if rel.is_absolute() {
        return false;
    }
    let mut first_normal: Option<&std::ffi::OsStr> = None;
    for comp in rel.components() {
        match comp {
            std::path::Component::Normal(seg) => {
                if first_normal.is_none() {
                    first_normal = Some(seg);
                }
            }
            _ => return false,
        }
    }
    let Some(first) = first_normal else {
        return false;
    };
    !is_reserved_launcher_entry(&first.to_string_lossy())
}

fn is_zip_symlink(unix_mode: Option<u32>) -> bool {
    const S_IFMT: u32 = 0o170_000;
    const S_IFLNK: u32 = 0o120_000;
    unix_mode.is_some_and(|mode| (mode & S_IFMT) == S_IFLNK)
}

fn read_entry_bounded<R: Read>(
    reader: &mut R,
    max_bytes: u64,
    cancel: &CancellationToken,
    entry_name: &str,
) -> Result<Vec<u8>, MrpackError> {
    let mut out = Vec::new();
    let mut buf = [0u8; 32 * 1024];
    loop {
        if cancel.is_cancelled() {
            return Err(MrpackError::Net(NetError::Cancelled));
        }
        let n = match reader.read(&mut buf) {
            Ok(0) => break,
            Ok(n) => n,
            Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(MrpackError::Io(e)),
        };
        if (out.len() as u64).saturating_add(n as u64) > max_bytes {
            return Err(MrpackError::LimitExceeded(format!(
                "entry '{entry_name}' exceeds {max_bytes} bytes"
            )));
        }
        out.extend_from_slice(&buf[..n]);
    }
    Ok(out)
}

struct OpenedMrpack {
    zip: zip::ZipArchive<fs::File>,
    index: MrpackIndex,
    declared_override_bytes: u64,
}

fn open_and_validate_mrpack(
    mrpack_path: &Path,
    cancel: &CancellationToken,
    limits: ExtractLimits,
) -> Result<OpenedMrpack, MrpackError> {
    if cancel.is_cancelled() {
        return Err(MrpackError::Net(NetError::Cancelled));
    }
    let file = fs::File::open(mrpack_path)?;
    let mut zip = zip::ZipArchive::new(file)?;

    let index: MrpackIndex = {
        let mut entry = zip.by_name("modrinth.index.json")?;
        if entry.size() > limits.max_index_bytes {
            return Err(MrpackError::LimitExceeded(format!(
                "modrinth.index.json exceeds {} bytes",
                limits.max_index_bytes
            )));
        }
        let bytes = read_entry_bounded(
            &mut entry,
            limits.max_index_bytes,
            cancel,
            "modrinth.index.json",
        )?;
        serde_json::from_slice(&bytes)?
    };

    let mut override_entries = 0usize;
    let mut declared_override_bytes = 0u64;
    for idx in 0..zip.len() {
        if cancel.is_cancelled() {
            return Err(MrpackError::Net(NetError::Cancelled));
        }
        let entry = zip.by_index(idx)?;
        let name = entry.name();
        let Some(stripped) = name
            .strip_prefix("overrides/")
            .or_else(|| name.strip_prefix("client-overrides/"))
        else {
            continue;
        };
        if stripped.is_empty() {
            continue;
        }
        let check_path = stripped.trim_end_matches('/');
        if check_path.is_empty() || (check_path == "." && entry.is_dir()) {
            continue;
        }
        if is_zip_symlink(entry.unix_mode()) || !is_safe_relative_path(check_path) {
            return Err(MrpackError::UnsafePath(name.to_string()));
        }
        override_entries += 1;
        if override_entries > limits.max_override_entries {
            return Err(MrpackError::LimitExceeded(format!(
                "override entry count exceeds {}",
                limits.max_override_entries
            )));
        }
        if !entry.is_dir() {
            let declared = entry.size();
            if declared > limits.max_entry_bytes {
                return Err(MrpackError::LimitExceeded(format!(
                    "entry '{name}' exceeds {} bytes",
                    limits.max_entry_bytes
                )));
            }
            declared_override_bytes = declared_override_bytes.saturating_add(declared);
            if declared_override_bytes > limits.max_total_bytes {
                return Err(MrpackError::LimitExceeded(format!(
                    "extracted overrides exceed {} bytes",
                    limits.max_total_bytes
                )));
            }
        }
    }

    Ok(OpenedMrpack {
        zip,
        index,
        declared_override_bytes,
    })
}

struct ExtractState<'a> {
    instance_dir: &'a Path,
    cancel: &'a CancellationToken,
    limits: ExtractLimits,
    total_written: u64,
    bytes_since_disk_check: u64,
    buf: Vec<u8>,
}

impl<'a> ExtractState<'a> {
    fn new(instance_dir: &'a Path, cancel: &'a CancellationToken, limits: ExtractLimits) -> Self {
        Self {
            instance_dir,
            cancel,
            limits,
            total_written: 0,
            bytes_since_disk_check: 0,
            buf: vec![0u8; 64 * 1024],
        }
    }

    fn copy_entry<R: Read, W: Write>(
        &mut self,
        reader: &mut R,
        writer: &mut W,
        entry_name: &str,
    ) -> Result<(), MrpackError> {
        let mut entry_written = 0u64;
        loop {
            if self.cancel.is_cancelled() {
                return Err(MrpackError::Net(NetError::Cancelled));
            }
            let n = match reader.read(&mut self.buf) {
                Ok(0) => break,
                Ok(n) => n,
                Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
                Err(e) => return Err(MrpackError::Io(e)),
            };
            let n_u64 = n as u64;
            entry_written = entry_written.saturating_add(n_u64);
            if entry_written > self.limits.max_entry_bytes {
                return Err(MrpackError::LimitExceeded(format!(
                    "entry '{entry_name}' exceeds {} bytes",
                    self.limits.max_entry_bytes
                )));
            }
            self.total_written = self.total_written.saturating_add(n_u64);
            if self.total_written > self.limits.max_total_bytes {
                return Err(MrpackError::LimitExceeded(format!(
                    "extracted overrides exceed {} bytes",
                    self.limits.max_total_bytes
                )));
            }
            self.bytes_since_disk_check = self.bytes_since_disk_check.saturating_add(n_u64);
            if self.bytes_since_disk_check >= DISK_CHECK_INTERVAL_BYTES {
                self.bytes_since_disk_check = 0;
                check_disk_space(self.instance_dir, self.limits.disk_headroom_bytes)?;
            }
            writer.write_all(&self.buf[..n])?;
        }
        Ok(())
    }
}

fn extract_mrpack_overrides(
    zip: &mut zip::ZipArchive<fs::File>,
    instance_dir: &Path,
    declared_override_bytes: u64,
    cancel: &CancellationToken,
    limits: ExtractLimits,
) -> Result<(), MrpackError> {
    if cancel.is_cancelled() {
        return Err(MrpackError::Net(NetError::Cancelled));
    }
    fs::create_dir_all(instance_dir)?;
    if declared_override_bytes > 0 {
        check_disk_space(
            instance_dir,
            declared_override_bytes.saturating_add(limits.disk_headroom_bytes),
        )?;
    }

    let mut override_entries = 0usize;
    let mut state = ExtractState::new(instance_dir, cancel, limits);

    for prefix in ["overrides/", "client-overrides/"] {
        for idx in 0..zip.len() {
            if cancel.is_cancelled() {
                return Err(MrpackError::Net(NetError::Cancelled));
            }
            let mut entry = zip.by_index(idx)?;
            let name = entry.name().to_string();
            let Some(stripped) = name.strip_prefix(prefix) else {
                continue;
            };
            if stripped.is_empty() {
                continue;
            }
            let check_path = stripped.trim_end_matches('/');
            if check_path.is_empty() || (check_path == "." && entry.is_dir()) {
                continue;
            }
            if is_zip_symlink(entry.unix_mode()) || !is_safe_relative_path(check_path) {
                return Err(MrpackError::UnsafePath(name));
            }
            override_entries += 1;
            if override_entries > limits.max_override_entries {
                return Err(MrpackError::LimitExceeded(format!(
                    "override entry count exceeds {}",
                    limits.max_override_entries
                )));
            }

            let rel = Path::new(check_path);
            let dest = instance_dir.join(rel);
            if dest
                .symlink_metadata()
                .is_ok_and(|m| m.file_type().is_symlink())
            {
                return Err(MrpackError::UnsafePath(name));
            }

            if entry.is_dir() {
                fs::create_dir_all(&dest)?;
            } else {
                let declared = entry.size();
                if declared > limits.max_entry_bytes {
                    return Err(MrpackError::LimitExceeded(format!(
                        "entry '{name}' exceeds {} bytes",
                        limits.max_entry_bytes
                    )));
                }
                if state.total_written.saturating_add(declared) > limits.max_total_bytes {
                    return Err(MrpackError::LimitExceeded(format!(
                        "extracted overrides exceed {} bytes",
                        limits.max_total_bytes
                    )));
                }
                check_disk_space(
                    instance_dir,
                    declared.saturating_add(limits.disk_headroom_bytes),
                )?;
                if let Some(parent) = dest.parent() {
                    fs::create_dir_all(parent)?;
                }
                let mut out = fs::File::create(&dest)?;
                let copy_res = state.copy_entry(&mut entry, &mut out, &name);
                drop(out);
                if let Err(err) = copy_res {
                    let _ = fs::remove_file(&dest);
                    return Err(err);
                }
            }
        }
    }
    Ok(())
}

pub async fn import_mrpack<F>(
    net: &NetClient,
    mrpack_path: &Path,
    instance_dir: &Path,
    cancel: &CancellationToken,
    on_progress: F,
) -> Result<MrpackSummary, MrpackError>
where
    F: Fn(BatchProgress) + Send + Sync + 'static,
{
    if cancel.is_cancelled() {
        return Err(MrpackError::Net(NetError::Cancelled));
    }

    let mrpack_owned = mrpack_path.to_path_buf();
    let cancel_open = cancel.clone();
    let OpenedMrpack {
        mut zip,
        index,
        declared_override_bytes,
    } = tokio::task::spawn_blocking(move || {
        open_and_validate_mrpack(&mrpack_owned, &cancel_open, ExtractLimits::DEFAULT)
    })
    .await
    .map_err(|e| MrpackError::Io(std::io::Error::other(e)))??;

    let mc_version = index
        .dependencies
        .get("minecraft")
        .cloned()
        .ok_or(MrpackError::MissingMinecraftVersion)?;

    let (loader, loader_version) = if let Some(v) = index.dependencies.get("fabric-loader") {
        ("fabric".to_string(), Some(v.clone()))
    } else if let Some(v) = index.dependencies.get("quilt-loader") {
        ("quilt".to_string(), Some(v.clone()))
    } else if let Some(v) = index.dependencies.get("neoforge") {
        ("neoforge".to_string(), Some(v.clone()))
    } else if let Some(v) = index.dependencies.get("forge") {
        ("forge".to_string(), Some(v.clone()))
    } else {
        ("vanilla".to_string(), None)
    };

    let mut downloads = Vec::new();
    for f in &index.files {
        if let Some(ref env) = f.env
            && env.client.as_deref() == Some("unsupported")
        {
            continue;
        }
        if !is_safe_relative_path(&f.path) {
            return Err(MrpackError::UnsafePath(f.path.clone()));
        }
        let rel = Path::new(&f.path);
        downloads.push(DownloadItem {
            urls: f.downloads.clone(),
            dest: instance_dir.join(rel),
            expected_hash: Some(ExpectedHash::Sha1(f.hashes.sha1.clone())),
            expected_size: Some(f.file_size),
            label: f.path.clone(),
        });
    }

    tokio::fs::create_dir_all(instance_dir).await?;

    let file_count = downloads.len();
    net.download_batch(downloads, cancel, on_progress).await?;

    if cancel.is_cancelled() {
        return Err(MrpackError::Net(NetError::Cancelled));
    }

    let inst_owned = instance_dir.to_path_buf();
    let cancel_extract = cancel.clone();
    tokio::task::spawn_blocking(move || {
        extract_mrpack_overrides(
            &mut zip,
            &inst_owned,
            declared_override_bytes,
            &cancel_extract,
            ExtractLimits::DEFAULT,
        )
    })
    .await
    .map_err(|e| MrpackError::Io(std::io::Error::other(e)))??;

    Ok(MrpackSummary {
        name: index.name,
        mc_version,
        loader,
        loader_version,
        file_count,
    })
}

struct OutputFileId {
    canonical: Option<PathBuf>,
    raw: PathBuf,
    #[cfg(unix)]
    dev_ino: Option<(u64, u64)>,
}

impl OutputFileId {
    fn from_file_and_path(file: &fs::File, path: &Path) -> Self {
        #[cfg(unix)]
        let dev_ino = {
            use std::os::unix::fs::MetadataExt;
            file.metadata().ok().map(|m| (m.dev(), m.ino()))
        };
        #[cfg(not(unix))]
        let _ = file;
        Self {
            canonical: fs::canonicalize(path).ok(),
            raw: path.to_path_buf(),
            #[cfg(unix)]
            dev_ino,
        }
    }

    fn matches(&self, candidate: &Path) -> bool {
        if candidate == self.raw {
            return true;
        }
        if let Some(canon_out) = self.canonical.as_deref()
            && let Ok(canon_cand) = fs::canonicalize(candidate)
            && canon_cand.as_path() == canon_out
        {
            return true;
        }
        #[cfg(unix)]
        if let Some((out_dev, out_ino)) = self.dev_ino {
            use std::os::unix::fs::MetadataExt;
            if let Ok(meta) = fs::symlink_metadata(candidate)
                && meta.dev() == out_dev
                && meta.ino() == out_ino
            {
                return true;
            }
        }
        false
    }
}

fn non_symlink_file_type(path: &Path) -> Option<fs::FileType> {
    let meta = fs::symlink_metadata(path).ok()?;
    let ft = meta.file_type();
    if ft.is_symlink() {
        return None;
    }
    #[cfg(windows)]
    {
        use std::os::windows::fs::MetadataExt;
        const FILE_ATTRIBUTE_REPARSE_POINT: u32 = 0x0400;
        if (meta.file_attributes() & FILE_ATTRIBUTE_REPARSE_POINT) != 0 {
            return None;
        }
    }
    Some(ft)
}

pub fn export_mrpack(
    instance_dir: &Path,
    name: &str,
    mc_version: &str,
    loader: &str,
    loader_version: Option<&str>,
    output_path: &Path,
) -> Result<(), MrpackError> {
    let mut deps = BTreeMap::new();
    deps.insert("minecraft".to_string(), mc_version.to_string());
    if let Some(lv) = loader_version {
        let key = match loader {
            "fabric" => Some("fabric-loader"),
            "quilt" => Some("quilt-loader"),
            "neoforge" => Some("neoforge"),
            "forge" => Some("forge"),
            _ => None,
        };
        if let Some(k) = key {
            deps.insert(k.to_string(), lv.to_string());
        }
    }

    let index = MrpackIndex {
        format_version: 1,
        game: "minecraft".to_string(),
        version_id: "1.0.0".to_string(),
        name: name.to_string(),
        summary: "Exported from NightClient Launcher".to_string(),
        files: Vec::new(),
        dependencies: deps,
    };

    let out = fs::File::create(output_path)?;
    let output_id = OutputFileId::from_file_and_path(&out, output_path);
    let mut zw = zip::ZipWriter::new(out);
    let opts = zip::write::SimpleFileOptions::default()
        .compression_method(zip::CompressionMethod::Deflated);

    zw.start_file("modrinth.index.json", opts)?;
    zw.write_all(&serde_json::to_vec_pretty(&index)?)?;

    for subdir in ["mods", "config", "resourcepacks", "shaderpacks"] {
        let dir = instance_dir.join(subdir);
        if non_symlink_file_type(&dir).is_some_and(|ft| ft.is_dir()) {
            add_dir_to_zip(
                &mut zw,
                &dir,
                Path::new("overrides").join(subdir).as_path(),
                opts,
                &output_id,
                0,
            )?;
        }
    }
    let options_txt = instance_dir.join("options.txt");
    if non_symlink_file_type(&options_txt).is_some_and(|ft| ft.is_file())
        && !output_id.matches(&options_txt)
    {
        zw.start_file("overrides/options.txt", opts)?;
        let mut f = fs::File::open(&options_txt)?;
        std::io::copy(&mut f, &mut zw)?;
    }

    zw.finish()?;
    Ok(())
}

fn add_dir_to_zip<W: Write + std::io::Seek>(
    zw: &mut zip::ZipWriter<W>,
    src_dir: &Path,
    zip_prefix: &Path,
    opts: zip::write::SimpleFileOptions,
    output_id: &OutputFileId,
    depth: usize,
) -> Result<(), MrpackError> {
    if depth >= MAX_EXPORT_DEPTH {
        return Ok(());
    }
    for entry in fs::read_dir(src_dir)?.flatten() {
        let p = entry.path();
        let name = entry.file_name();
        let name_str = name.to_string_lossy();
        if name_str.starts_with('.') {
            continue;
        }
        let Some(ft) = non_symlink_file_type(&p) else {
            continue;
        };
        let target = zip_prefix.join(&name);
        if ft.is_dir() {
            add_dir_to_zip(zw, &p, &target, opts, output_id, depth + 1)?;
        } else if ft.is_file() {
            if output_id.matches(&p) {
                continue;
            }
            let zip_name = target.to_string_lossy().replace('\\', "/");
            zw.start_file(zip_name, opts)?;
            let mut f = fs::File::open(&p)?;
            std::io::copy(&mut f, zw)?;
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn write_test_mrpack(path: &Path, index_json: &[u8], extra_entries: &[(&str, &[u8])]) {
        let out = fs::File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(out);
        let opts = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated);
        zw.start_file("modrinth.index.json", opts).unwrap();
        zw.write_all(index_json).unwrap();
        for (name, data) in extra_entries {
            zw.start_file(*name, opts).unwrap();
            zw.write_all(data).unwrap();
        }
        zw.finish().unwrap();
    }

    #[test]
    fn rejects_unsafe_mrpack_paths() {
        assert!(is_safe_relative_path("mods/sodium.jar"));
        assert!(is_safe_relative_path("config/sodium-options.json"));
        assert!(is_safe_relative_path("config/instance.json"));
        assert!(is_safe_relative_path("options.txt"));
        assert!(!is_safe_relative_path("../escape.jar"));
        assert!(!is_safe_relative_path(r"mods\..\escape.jar"));
        assert!(!is_safe_relative_path("/etc/passwd"));
        assert!(!is_safe_relative_path("C:/Windows/win.ini"));
        assert!(!is_safe_relative_path("C:evil.dll"));
        assert!(!is_safe_relative_path(""));
        assert!(!is_safe_relative_path("instance.json"));
        assert!(!is_safe_relative_path("INSTANCE.JSON"));
        assert!(!is_safe_relative_path("instance.json."));
        assert!(!is_safe_relative_path("instance.json.bak"));
        assert!(!is_safe_relative_path(".instance.json.123.0.tmp"));
        assert!(!is_safe_relative_path(".nightlauncher-content.json"));
        assert!(!is_safe_relative_path(".nightlauncher-content.json.bak"));
        assert!(!is_safe_relative_path("..nightlauncher-content.json.123.0.tmp"));
        assert!(!is_safe_relative_path("instance.json/nested"));
    }

    #[test]
    fn rejects_oversized_index_and_overrides_and_control_files() {
        let dir = tempfile::tempdir().unwrap();
        let cancel = CancellationToken::new();
        let small_limits = ExtractLimits {
            max_index_bytes: 256,
            max_override_entries: 16,
            max_entry_bytes: 512,
            max_total_bytes: 1024,
            disk_headroom_bytes: 0,
        };

        let valid_index = br#"{"formatVersion":1,"game":"minecraft","versionId":"1.0","name":"Test","files":[],"dependencies":{"minecraft":"1.21.4"}}"#;

        // Oversized modrinth.index.json
        let big_index = vec![b' '; 1024];
        let p_big_index = dir.path().join("big-index.mrpack");
        write_test_mrpack(&p_big_index, &big_index, &[]);
        assert!(matches!(
            open_and_validate_mrpack(&p_big_index, &cancel, small_limits),
            Err(MrpackError::LimitExceeded(_))
        ));

        // Oversized override entry
        let big_override = vec![b'A'; 1024];
        let p_big_override = dir.path().join("big-override.mrpack");
        write_test_mrpack(&p_big_override, valid_index, &[("overrides/config/a.bin", &big_override)]);
        assert!(matches!(
            open_and_validate_mrpack(&p_big_override, &cancel, small_limits),
            Err(MrpackError::LimitExceeded(_))
        ));

        // Control file overwrite via overrides/
        let p_ctrl = dir.path().join("ctrl.mrpack");
        write_test_mrpack(&p_ctrl, valid_index, &[("overrides/instance.json", b"{}")]);
        assert!(matches!(
            open_and_validate_mrpack(&p_ctrl, &cancel, small_limits),
            Err(MrpackError::UnsafePath(_))
        ));

        // Cancelled extraction cleans up and returns Cancelled
        let p_ok = dir.path().join("ok.mrpack");
        write_test_mrpack(&p_ok, valid_index, &[("overrides/config/test.txt", b"hello")]);
        let mut opened = open_and_validate_mrpack(&p_ok, &cancel, small_limits).unwrap();
        let cancelled = CancellationToken::new();
        cancelled.cancel();
        let inst = dir.path().join("inst");
        assert!(matches!(
            extract_mrpack_overrides(
                &mut opened.zip,
                &inst,
                opened.declared_override_bytes,
                &cancelled,
                small_limits,
            ),
            Err(MrpackError::Net(NetError::Cancelled))
        ));
    }

    #[test]
    fn export_excludes_self_output_and_skips_symlinks() {
        let dir = tempfile::tempdir().unwrap();
        let inst = dir.path().join("instance");
        let mods = inst.join("mods");
        fs::create_dir_all(&mods).unwrap();
        fs::write(mods.join("legit.jar"), b"mod-bytes").unwrap();
        fs::write(inst.join("options.txt"), b"fov:1.0\n").unwrap();

        #[cfg(unix)]
        {
            let outside = dir.path().join("secret.txt");
            fs::write(&outside, b"top-secret").unwrap();
            std::os::unix::fs::symlink(&outside, mods.join("linked.txt")).unwrap();
            std::os::unix::fs::symlink(&mods, mods.join("cycle_dir")).unwrap();
        }

        // Save exported .mrpack directly inside mods/ to verify self-inclusion prevention
        let output = mods.join("exported.mrpack");
        export_mrpack(&inst, "Test", "1.21.4", "fabric", Some("0.16.0"), &output).unwrap();

        let zip = zip::ZipArchive::new(fs::File::open(&output).unwrap()).unwrap();
        let names: Vec<String> = zip.file_names().map(str::to_string).collect();
        assert!(names.contains(&"modrinth.index.json".to_string()));
        assert!(names.contains(&"overrides/mods/legit.jar".to_string()));
        assert!(names.contains(&"overrides/options.txt".to_string()));
        assert!(!names.iter().any(|n| n.ends_with("exported.mrpack")));
        assert!(!names.iter().any(|n| n.contains("linked.txt")));
        assert!(!names.iter().any(|n| n.contains("cycle_dir")));
    }
}
