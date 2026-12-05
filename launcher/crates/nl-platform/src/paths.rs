use directories::ProjectDirs;
use serde::de::DeserializeOwned;
use serde::Serialize;
use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};

static ATOMIC_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

#[derive(Debug, Clone)]
pub struct LauncherPaths {
    pub root: PathBuf,
}

impl LauncherPaths {
    pub fn default_root() -> PathBuf {
        if let Ok(override_dir) = std::env::var("NIGHTLAUNCHER_HOME") {
            let trimmed = override_dir.trim();
            if !trimmed.is_empty() {
                return PathBuf::from(trimmed);
            }
        }
        if let Some(proj) = ProjectDirs::from("dev", "nightclient", "NightClientLauncher") {
            return proj.data_local_dir().to_path_buf();
        }
        dirs_fallback()
    }

    pub fn new(root: PathBuf) -> Self {
        Self { root }
    }

    pub fn config_file(&self) -> PathBuf {
        self.root.join("launcher.json")
    }

    pub fn accounts_file(&self) -> PathBuf {
        self.root.join("accounts.json")
    }

    pub fn vault_file(&self) -> PathBuf {
        self.root.join("vault.enc")
    }

    pub fn lock_file(&self) -> PathBuf {
        self.root.join(".launcher.lock")
    }

    pub fn instances_dir(&self) -> PathBuf {
        self.root.join("instances")
    }

    pub fn libraries_dir(&self) -> PathBuf {
        self.root.join("libraries")
    }

    pub fn assets_dir(&self) -> PathBuf {
        self.root.join("assets")
    }

    pub fn versions_dir(&self) -> PathBuf {
        self.root.join("versions")
    }

    pub fn runtimes_dir(&self) -> PathBuf {
        self.root.join("runtimes")
    }

    pub fn cache_dir(&self) -> PathBuf {
        self.root.join("cache")
    }

    pub fn http_cache_dir(&self) -> PathBuf {
        self.cache_dir().join("http")
    }

    pub fn mod_cache_db(&self) -> PathBuf {
        self.cache_dir().join("mod-metadata.sqlite")
    }

    pub fn icons_cache_dir(&self) -> PathBuf {
        self.cache_dir().join("icons")
    }

    pub fn skins_cache_dir(&self) -> PathBuf {
        self.cache_dir().join("skins")
    }

    pub fn thumbnails_cache_dir(&self) -> PathBuf {
        self.cache_dir().join("thumbnails")
    }

    pub fn java_probes_file(&self) -> PathBuf {
        self.cache_dir().join("java-probes.json")
    }

    pub fn nightclient_dir(&self) -> PathBuf {
        self.root.join("nightclient")
    }

    pub fn nightclient_cache_dir(&self) -> PathBuf {
        self.nightclient_dir().join("jars")
    }

    pub fn nightclient_manifest_cache(&self) -> PathBuf {
        self.nightclient_dir().join("manifest.json")
    }

    pub fn nightclient_shared_config_dir(&self) -> PathBuf {
        self.nightclient_dir().join("shared-config")
    }

    pub fn nightclient_themes_dir(&self) -> PathBuf {
        self.nightclient_dir().join("themes")
    }

    pub fn logs_dir(&self) -> PathBuf {
        self.root.join("logs")
    }

    pub fn locales_dir(&self) -> PathBuf {
        self.root.join("locales")
    }

    pub fn ensure_all(&self) -> std::io::Result<()> {
        for dir in [
            &self.root,
            &self.instances_dir(),
            &self.libraries_dir(),
            &self.assets_dir(),
            &self.versions_dir(),
            &self.runtimes_dir(),
            &self.cache_dir(),
            &self.http_cache_dir(),
            &self.icons_cache_dir(),
            &self.skins_cache_dir(),
            &self.thumbnails_cache_dir(),
            &self.nightclient_dir(),
            &self.nightclient_cache_dir(),
            &self.nightclient_shared_config_dir(),
            &self.nightclient_themes_dir(),
            &self.locales_dir(),
            &self.logs_dir(),
        ] {
            fs::create_dir_all(dir)?;
        }
        Ok(())
    }
}

fn dirs_fallback() -> PathBuf {
    #[cfg(target_os = "windows")]
    if let Ok(app) = std::env::var("APPDATA") {
        return PathBuf::from(app).join("NightClientLauncher");
    }
    if let Ok(home) = std::env::var("HOME") {
        return PathBuf::from(home).join(".nightclient-launcher");
    }
    PathBuf::from(".nightclient-launcher")
}

pub fn sanitize_filename(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.trim().chars() {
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
    let trimmed = out.trim_matches(|c: char| c == '.' || c.is_whitespace());
    if trimmed.is_empty() {
        return "instance".to_string();
    }
    let stem = trimmed.split('.').next().unwrap_or("").trim_end();
    let lower_stem = stem.to_ascii_lowercase();
    let reserved = matches!(
        lower_stem.as_str(),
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
    );
    if reserved {
        format!("_{trimmed}")
    } else {
        trimmed.to_string()
    }
}

pub fn atomic_write(path: &Path, data: &[u8]) -> std::io::Result<()> {
    atomic_write_opts(path, data, true, false)
}

pub(crate) fn atomic_write_opts(
    path: &Path,
    data: &[u8],
    create_backup: bool,
    restrict_permissions: bool,
) -> std::io::Result<()> {
    if let Some(parent) = path.parent()
        && !parent.as_os_str().is_empty()
    {
        fs::create_dir_all(parent)?;
    }

    let (tmp_path, mut f) = open_unique_temp_file(path, restrict_permissions)?;
    if let Err(e) = f.write_all(data).and_then(|()| f.sync_all()) {
        drop(f);
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }
    drop(f);

    if create_backup && path.exists() {
        let bak_path = backup_path(path);
        let bak_tmp = temp_sibling_path(path, "bak.tmp");
        let backup_res =
            fs::copy(path, &bak_tmp).and_then(|_| rename_replacing(&bak_tmp, &bak_path));
        if backup_res.is_err() {
            let _ = fs::remove_file(&bak_tmp);
        }
    }

    if let Err(e) = rename_replacing(&tmp_path, path) {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }
    Ok(())
}

fn temp_sibling_path(path: &Path, suffix: &str) -> PathBuf {
    let seq = ATOMIC_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    let tmp_name = format!(
        ".{}.{}.{}.{suffix}",
        path.file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("file"),
        std::process::id(),
        seq
    );
    path.with_file_name(tmp_name)
}

fn create_temp_file(tmp_path: &Path, restrict_permissions: bool) -> std::io::Result<fs::File> {
    let mut opts = fs::OpenOptions::new();
    opts.write(true).create_new(true);
    #[cfg(unix)]
    if restrict_permissions {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }
    #[cfg(not(unix))]
    let _ = restrict_permissions;
    opts.open(tmp_path)
}

fn open_unique_temp_file(
    path: &Path,
    restrict_permissions: bool,
) -> std::io::Result<(PathBuf, fs::File)> {
    for _ in 0..64 {
        let candidate = temp_sibling_path(path, "tmp");
        match create_temp_file(&candidate, restrict_permissions) {
            Ok(file) => return Ok((candidate, file)),
            Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => continue,
            Err(e) => return Err(e),
        }
    }
    Err(std::io::Error::new(
        std::io::ErrorKind::AlreadyExists,
        "failed to allocate unique temporary file",
    ))
}

fn rename_replacing(tmp_path: &Path, path: &Path) -> std::io::Result<()> {
    #[cfg(target_os = "windows")]
    {
        for attempt in 1u64..=3 {
            match fs::rename(tmp_path, path) {
                Ok(()) => return Ok(()),
                Err(e) if e.kind() == std::io::ErrorKind::PermissionDenied => {
                    std::thread::sleep(std::time::Duration::from_millis(15 * attempt));
                }
                Err(e) => return Err(e),
            }
        }
    }
    fs::rename(tmp_path, path)
}

pub fn write_json_atomic<T: Serialize>(path: &Path, value: &T) -> std::io::Result<()> {
    let bytes = serde_json::to_vec_pretty(value)
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
    atomic_write(path, &bytes)
}

pub fn read_json_with_backup<T: DeserializeOwned>(path: &Path) -> Option<T> {
    if let Ok(raw) = fs::read(path)
        && let Ok(parsed) = serde_json::from_slice::<T>(&raw)
    {
        return Some(parsed);
    }
    let bak = backup_path(path);
    if let Ok(raw) = fs::read(&bak)
        && let Ok(parsed) = serde_json::from_slice::<T>(&raw)
    {
        tracing::warn!("Recovered corrupted JSON from backup: {}", bak.display());
        let _ = atomic_write_opts(path, &raw, false, false);
        return Some(parsed);
    }
    None
}

pub(crate) fn backup_path(path: &Path) -> PathBuf {
    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("file");
    path.with_file_name(format!("{name}.bak"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitizes_windows_reserved_and_unicode_paths() {
        assert_eq!(sanitize_filename("CON"), "_CON");
        assert_eq!(sanitize_filename("1.21.4 / PvP: тест"), "1.21.4 _ PvP_ тест");
        assert_eq!(sanitize_filename("..."), "instance");
    }

    #[test]
    fn sanitizes_windows_reserved_extensions_and_dot_whitespace() {
        assert_eq!(sanitize_filename("CON.nc"), "_CON.nc");
        assert_eq!(sanitize_filename("NUL.json"), "_NUL.json");
        assert_eq!(sanitize_filename("AUX.1.21"), "_AUX.1.21");
        assert_eq!(sanitize_filename("lpt9 .txt"), "_lpt9 .txt");
        assert_eq!(sanitize_filename(". ."), "instance");
        assert_eq!(sanitize_filename("foo ."), "foo");
        assert_eq!(sanitize_filename("foo. ."), "foo");
        assert_eq!(sanitize_filename("PvP ..."), "PvP");
    }

    #[test]
    fn atomic_write_recovers_from_backup() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("cfg.json");
        write_json_atomic(&path, &serde_json::json!({ "ok": 42 })).unwrap();
        write_json_atomic(&path, &serde_json::json!({ "ok": 99 })).unwrap();
        fs::write(&path, b"{not valid json").unwrap();
        let recovered: serde_json::Value = read_json_with_backup(&path).unwrap();
        assert_eq!(recovered["ok"], 42);
        // Recovery must preserve the valid .bak file instead of overwriting it with corrupted bytes.
        let bak_raw = fs::read(backup_path(&path)).unwrap();
        let bak_json: serde_json::Value = serde_json::from_slice(&bak_raw).unwrap();
        assert_eq!(bak_json["ok"], 42);
    }

    #[test]
    fn atomic_write_cleans_up_temp_file_on_rename_error() {
        let dir = tempfile::tempdir().unwrap();
        let target_dir = dir.path().join("existing_dir");
        fs::create_dir(&target_dir).unwrap();
        assert!(atomic_write(&target_dir, b"hello").is_err());
        let leftover: Vec<_> = fs::read_dir(dir.path())
            .unwrap()
            .flatten()
            .filter(|e| e.file_name().to_string_lossy().ends_with(".tmp"))
            .collect();
        assert!(leftover.is_empty(), "leftover tmp files: {leftover:?}");
    }
}
