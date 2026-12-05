use sha2::{Digest, Sha256};
use std::fs;
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::SystemTime;

const SHARED_FILES: &[&str] = &["settings.json", "skin.nc", "cosmetics.json"];
const SKIN_FILENAME: &str = "skin.nc";
const INJECTED_SKIN_MARKER: &str = ".launcher-injected-skin.sha256";

static SYNC_LOCK: Mutex<()> = Mutex::new(());
static SYNC_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

pub fn sync_before_launch(
    shared_dir: &Path,
    instance_dir: &Path,
    active_theme_file: Option<&Path>,
) -> std::io::Result<()> {
    let _guard = SYNC_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let target_dir = instance_dir.join("config").join("nightclient");
    fs::create_dir_all(&target_dir)?;
    fs::create_dir_all(shared_dir)?;

    let custom_theme = active_theme_file.filter(|p| p.is_file());
    let skin_dst = target_dir.join(SKIN_FILENAME);
    let marker_path = target_dir.join(INJECTED_SKIN_MARKER);

    if custom_theme.is_none() && marker_path.is_file() {
        if is_unmodified_injected_skin(&skin_dst, &marker_path) {
            let _ = fs::remove_file(&skin_dst);
        }
        let _ = fs::remove_file(&marker_path);
    }

    for filename in SHARED_FILES {
        if *filename == SKIN_FILENAME && custom_theme.is_some() {
            continue;
        }
        let src = shared_dir.join(filename);
        let dst = target_dir.join(filename);
        sync_file_if_newer(&src, &dst)?;
    }

    if let Some(theme_src) = custom_theme
        && let Ok((bytes, mtime)) = read_file_with_mtime(theme_src)
    {
        let hash = sha256_hex(&bytes);
        if atomic_write_with_mtime(&skin_dst, &bytes, mtime).is_ok() {
            let _ = atomic_write_with_mtime(&marker_path, hash.as_bytes(), None);
        }
    }

    Ok(())
}

pub fn sync_after_exit(shared_dir: &Path, instance_dir: &Path) -> std::io::Result<()> {
    let _guard = SYNC_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let source_dir = instance_dir.join("config").join("nightclient");
    if !source_dir.is_dir() {
        return Ok(());
    }
    fs::create_dir_all(shared_dir)?;

    let skin_src = source_dir.join(SKIN_FILENAME);
    let marker_path = source_dir.join(INJECTED_SKIN_MARKER);
    let mut skip_skin = false;
    if marker_path.is_file() {
        if is_unmodified_injected_skin(&skin_src, &marker_path) {
            // Keep the marker so switching back to the built-in default theme
            // on a future launch knows to clear this injected skin.nc.
            skip_skin = true;
        } else {
            let _ = fs::remove_file(&marker_path);
        }
    }

    for filename in SHARED_FILES {
        if *filename == SKIN_FILENAME && skip_skin {
            continue;
        }
        let src = source_dir.join(filename);
        let dst = shared_dir.join(filename);
        sync_file_if_newer(&src, &dst)?;
    }
    Ok(())
}

fn sync_file_if_newer(src: &Path, dst: &Path) -> std::io::Result<()> {
    if !src.is_file() {
        return Ok(());
    }
    let Ok(src_time) = fs::metadata(src).and_then(|m| m.modified()) else {
        return Ok(());
    };
    if let Ok(dst_time) = fs::metadata(dst).and_then(|m| m.modified())
        && (src_time <= dst_time || src_time == SystemTime::UNIX_EPOCH)
    {
        return Ok(());
    }

    let (bytes, mtime) = match read_file_with_mtime(src) {
        Ok(res) => res,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(()),
        Err(e) => return Err(e),
    };
    if let Ok(dst_bytes) = fs::read(dst)
        && dst_bytes == bytes
    {
        return Ok(());
    }

    atomic_write_with_mtime(dst, &bytes, mtime.or(Some(src_time)))
}

fn read_file_with_mtime(path: &Path) -> std::io::Result<(Vec<u8>, Option<SystemTime>)> {
    let mut file = fs::File::open(path)?;
    let mtime = file.metadata().ok().and_then(|m| m.modified().ok());
    let mut bytes = Vec::new();
    file.read_to_end(&mut bytes)?;
    Ok((bytes, mtime))
}

fn atomic_write_with_mtime(
    path: &Path,
    data: &[u8],
    modified: Option<SystemTime>,
) -> std::io::Result<()> {
    if let Some(parent) = path.parent()
        && !parent.as_os_str().is_empty()
    {
        fs::create_dir_all(parent)?;
    }
    let (tmp_path, mut file) = open_unique_temp_file(path)?;
    let write_res = (|| -> std::io::Result<()> {
        file.write_all(data)?;
        file.sync_all()?;
        if let Some(mtime) = modified {
            let _ = file.set_modified(mtime);
        }
        Ok(())
    })();
    drop(file);
    if let Err(e) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }
    if let Err(e) = rename_replacing(&tmp_path, path) {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }
    Ok(())
}

fn open_unique_temp_file(path: &Path) -> std::io::Result<(PathBuf, fs::File)> {
    let base_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("file");
    for _ in 0..64 {
        let seq = SYNC_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
        let candidate = path.with_file_name(format!(
            ".{base_name}.{}.{seq}.tmp",
            std::process::id()
        ));
        match fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&candidate)
        {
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

fn is_unmodified_injected_skin(skin_path: &Path, marker_path: &Path) -> bool {
    let Ok(marker_hash) = fs::read_to_string(marker_path) else {
        return false;
    };
    let expected = marker_hash.trim();
    if expected.is_empty() {
        return false;
    }
    let Ok(skin_bytes) = fs::read(skin_path) else {
        return false;
    };
    sha256_hex(&skin_bytes) == expected
}

fn sha256_hex(bytes: &[u8]) -> String {
    hex::encode(Sha256::digest(bytes))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    fn write_with_mtime(path: &Path, data: &[u8], mtime: SystemTime) {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent).unwrap();
        }
        let mut f = fs::File::create(path).unwrap();
        f.write_all(data).unwrap();
        f.sync_all().unwrap();
        f.set_modified(mtime).unwrap();
    }

    #[test]
    fn injected_theme_does_not_pollute_shared_skin_and_reverts_to_default() {
        let dir = tempfile::tempdir().unwrap();
        let shared = dir.path().join("shared");
        let inst_a = dir.path().join("inst_a");
        let inst_b = dir.path().join("inst_b");
        let theme = dir.path().join("obsidian.nc");
        fs::write(&theme, b"defaults { themeName = \"Obsidian\" }\n").unwrap();

        // Launch Instance A with a custom launcher theme and exit without editing skin.nc.
        sync_before_launch(&shared, &inst_a, Some(&theme)).unwrap();
        let a_skin = inst_a.join("config/nightclient/skin.nc");
        assert_eq!(
            fs::read_to_string(&a_skin).unwrap(),
            "defaults { themeName = \"Obsidian\" }\n"
        );
        sync_after_exit(&shared, &inst_a).unwrap();

        // shared_dir/skin.nc must NOT be polluted by the injected theme.
        assert!(!shared.join("skin.nc").exists());

        // Switching back to built-in default (active_theme_file = None) clears injected skin.nc
        // from Instance A and leaves new Instance B clean.
        sync_before_launch(&shared, &inst_a, None).unwrap();
        assert!(!a_skin.exists());
        sync_before_launch(&shared, &inst_b, None).unwrap();
        assert!(!inst_b.join("config/nightclient/skin.nc").exists());
    }

    #[test]
    fn reverting_to_default_restores_existing_shared_skin_and_keeps_user_edits() {
        let dir = tempfile::tempdir().unwrap();
        let shared = dir.path().join("shared");
        let inst_a = dir.path().join("inst_a");
        let theme = dir.path().join("custom.nc");
        fs::create_dir_all(&shared).unwrap();
        fs::write(shared.join("skin.nc"), b"defaults { themeName = \"Baseline\" }\n").unwrap();
        fs::write(&theme, b"defaults { themeName = \"Injected\" }\n").unwrap();

        sync_before_launch(&shared, &inst_a, Some(&theme)).unwrap();
        sync_after_exit(&shared, &inst_a).unwrap();
        assert_eq!(
            fs::read_to_string(shared.join("skin.nc")).unwrap(),
            "defaults { themeName = \"Baseline\" }\n"
        );

        // Switching back to default restores shared_dir/skin.nc into Instance A.
        sync_before_launch(&shared, &inst_a, None).unwrap();
        assert_eq!(
            fs::read_to_string(inst_a.join("config/nightclient/skin.nc")).unwrap(),
            "defaults { themeName = \"Baseline\" }\n"
        );

        // If the user modifies skin.nc in-game during a custom theme session, sync_after_exit keeps it.
        sync_before_launch(&shared, &inst_a, Some(&theme)).unwrap();
        let edited_time = SystemTime::now() + Duration::from_secs(10);
        write_with_mtime(
            &inst_a.join("config/nightclient/skin.nc"),
            b"defaults { themeName = \"UserEdited\" }\n",
            edited_time,
        );
        sync_after_exit(&shared, &inst_a).unwrap();
        assert_eq!(
            fs::read_to_string(shared.join("skin.nc")).unwrap(),
            "defaults { themeName = \"UserEdited\" }\n"
        );
    }

    #[test]
    fn preserves_mtime_so_unmodified_instance_does_not_clobber_newer_settings() {
        let dir = tempfile::tempdir().unwrap();
        let shared = dir.path().join("shared");
        let inst_a = dir.path().join("inst_a");
        let inst_b = dir.path().join("inst_b");

        let now = SystemTime::now();
        let t0 = now - Duration::from_secs(120);
        let t1 = now - Duration::from_secs(60);

        write_with_mtime(&shared.join("settings.json"), br#"{"ver":1}"#, t0);
        write_with_mtime(
            &inst_a.join("config/nightclient/settings.json"),
            br#"{"ver":2}"#,
            t1,
        );

        // Launch and exit unmodified Instance B.
        sync_before_launch(&shared, &inst_b, None).unwrap();
        assert_eq!(
            fs::read_to_string(inst_b.join("config/nightclient/settings.json")).unwrap(),
            r#"{"ver":1}"#
        );
        sync_after_exit(&shared, &inst_b).unwrap();

        // Instance A's genuinely newer settings (t1 > t0) must NOT be clobbered on launch.
        sync_before_launch(&shared, &inst_a, None).unwrap();
        assert_eq!(
            fs::read_to_string(inst_a.join("config/nightclient/settings.json")).unwrap(),
            r#"{"ver":2}"#
        );

        // Exiting Instance A promotes its newer settings to shared_dir.
        sync_after_exit(&shared, &inst_a).unwrap();
        assert_eq!(
            fs::read_to_string(shared.join("settings.json")).unwrap(),
            r#"{"ver":2}"#
        );
    }
}
