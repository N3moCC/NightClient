use crate::github::{SemVer, extract_version_from_jar_filename, is_full_nightclient_variant};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};

const LEGACY_MANAGED_NAME: &str = ".nightclient-managed.jar";

pub fn install_mod_jar(
    jar_path: &Path,
    instance_dir: &Path,
    prev_managed_name: Option<&str>,
) -> std::io::Result<String> {
    let abs = fs::canonicalize(jar_path).unwrap_or_else(|_| jar_path.to_path_buf());
    let target_name = abs
        .file_name()
        .and_then(|n| n.to_str())
        .filter(|n| !n.is_empty() && n.ends_with(".jar"))
        .unwrap_or("NightClient.jar")
        .to_string();

    let mods_dir = instance_dir.join("mods");
    fs::create_dir_all(&mods_dir)?;
    let dst = mods_dir.join(&target_name);

    if !dst.is_file() || !files_identical(&abs, &dst) {
        let tmp = mods_dir.join(format!(".{target_name}.tmp"));
        let _ = fs::remove_file(&tmp);
        if fs::hard_link(&abs, &tmp).is_err()
            && let Err(copy_err) = fs::copy(&abs, &tmp)
        {
            let _ = fs::remove_file(&tmp);
            return Err(copy_err);
        }
        if fs::rename(&tmp, &dst).is_err() {
            let bak = mods_dir.join(format!(".{target_name}.bak"));
            let _ = fs::remove_file(&bak);
            let moved_existing = dst.is_file() && fs::rename(&dst, &bak).is_ok();
            if !moved_existing {
                let _ = fs::remove_file(&dst);
            }
            if let Err(err2) = fs::rename(&tmp, &dst) {
                let _ = fs::remove_file(&tmp);
                if moved_existing {
                    let _ = fs::rename(&bak, &dst);
                }
                return Err(err2);
            }
            if moved_existing {
                let _ = fs::remove_file(&bak);
            }
        }
    }

    let legacy = mods_dir.join(LEGACY_MANAGED_NAME);
    if legacy.exists() && !is_same_entry(&legacy, &dst) {
        let _ = fs::remove_file(&legacy);
    }

    if let Some(prev) = prev_managed_name
        && prev != target_name
    {
        let prev_path = mods_dir.join(prev);
        if prev_path.is_file() && !is_same_entry(&prev_path, &dst) {
            let _ = fs::remove_file(prev_path);
        }
    }

    for existing in find_nightclient_jars_in_mods(&mods_dir) {
        if !is_same_entry(&existing, &dst) {
            let _ = fs::remove_file(existing);
        }
    }

    Ok(target_name)
}

pub fn remove_managed_mod(instance_dir: &Path, managed_name: Option<&str>) {
    let mods_dir = instance_dir.join("mods");
    let legacy = mods_dir.join(LEGACY_MANAGED_NAME);
    if legacy.exists() {
        let _ = fs::remove_file(legacy);
    }
    if let Some(name) = managed_name.filter(|n| !n.is_empty()) {
        let path = mods_dir.join(name);
        if path.is_file() {
            let _ = fs::remove_file(path);
        }
    }
}

pub fn remove_all_nightclient_mods(instance_dir: &Path, managed_name: Option<&str>) -> usize {
    let mut removed = 0usize;
    let mods_dir = instance_dir.join("mods");
    let legacy = mods_dir.join(LEGACY_MANAGED_NAME);
    if legacy.is_file() && fs::remove_file(&legacy).is_ok() {
        removed += 1;
    }
    if let Some(name) = managed_name.filter(|n| !n.is_empty()) {
        let path = mods_dir.join(name);
        if path.is_file() && fs::remove_file(&path).is_ok() {
            removed += 1;
        }
    }
    for jar in find_nightclient_jars_in_mods(&mods_dir) {
        if fs::remove_file(&jar).is_ok() {
            removed += 1;
        }
    }
    removed
}

pub fn has_nightclient_mod(instance_dir: &Path) -> bool {
    !find_nightclient_jars_in_mods(&instance_dir.join("mods")).is_empty()
}

fn jar_keep_key(path: &Path, mod_version: Option<&str>) -> impl Ord + use<> {
    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or_default();
    let lower_name = name.to_ascii_lowercase();
    let filename_ver = extract_version_from_jar_filename(name);
    let has_versioned_name = filename_ver.is_some();
    let version = mod_version.and_then(SemVer::parse).or(filename_ver);
    (
        version,
        is_full_nightclient_variant(name),
        !lower_name.contains("+mc"),
        has_versioned_name,
        name.starts_with("NightClient"),
        lower_name,
        path.to_path_buf(),
    )
}

pub fn detect_duplicate_nightclient_jars(instance_dir: &Path) -> Vec<PathBuf> {
    let mods_dir = instance_dir.join("mods");
    let mut jars = find_nightclient_jars_with_versions(&mods_dir);
    if jars.len() <= 1 {
        return Vec::new();
    }
    jars.sort_by_cached_key(|(path, ver)| jar_keep_key(path, ver.as_deref()));
    jars.pop();
    jars.into_iter().map(|(path, _)| path).collect()
}

fn find_nightclient_jars_in_mods(mods_dir: &Path) -> Vec<PathBuf> {
    find_nightclient_jars_with_versions(mods_dir)
        .into_iter()
        .map(|(path, _)| path)
        .collect()
}

fn find_nightclient_jars_with_versions(mods_dir: &Path) -> Vec<(PathBuf, Option<String>)> {
    let Ok(entries) = fs::read_dir(mods_dir) else {
        return Vec::new();
    };
    let mut found = Vec::new();
    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let Some(name) = path.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if !name.ends_with(".jar") {
            continue;
        }
        if let Some(version) = jar_nightclient_version(&path) {
            found.push((path, version));
        }
    }
    found
}

fn is_same_entry(a: &Path, b: &Path) -> bool {
    if a == b {
        return true;
    }
    if let (Ok(ca), Ok(cb)) = (fs::canonicalize(a), fs::canonicalize(b)) {
        return ca == cb;
    }
    false
}

fn files_identical(a: &Path, b: &Path) -> bool {
    let Ok(ma) = fs::metadata(a) else {
        return false;
    };
    let Ok(mb) = fs::metadata(b) else {
        return false;
    };
    if ma.len() != mb.len() {
        return false;
    }
    let (Ok(ha), Ok(hb)) = (sha256_file(a), sha256_file(b)) else {
        return false;
    };
    ha == hb
}

fn sha256_file(path: &Path) -> std::io::Result<[u8; 32]> {
    let mut f = fs::File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 65536];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hasher.finalize().into())
}

fn jar_nightclient_version(jar_path: &Path) -> Option<Option<String>> {
    let file = fs::File::open(jar_path).ok()?;
    let mut archive = zip::ZipArchive::new(file).ok()?;
    let mut meta = archive.by_name("fabric.mod.json").ok()?;
    let mut text = String::new();
    meta.read_to_string(&mut text).ok()?;
    let json = serde_json::from_str::<serde_json::Value>(&text).ok()?;
    let is_nightclient = json
        .get("id")
        .and_then(|v| v.as_str())
        .is_some_and(|id| id.eq_ignore_ascii_case("nightclient"));
    if !is_nightclient {
        return None;
    }
    let version = json
        .get("version")
        .and_then(|v| v.as_str())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    Some(version)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn write_fake_nc_jar(path: &Path, version: &str) {
        let f = fs::File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        zw.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default())
            .unwrap();
        zw.write_all(
            format!(r#"{{"schemaVersion":1,"id":"nightclient","version":"{version}"}}"#).as_bytes(),
        )
        .unwrap();
        zw.finish().unwrap();
    }

    #[test]
    fn installs_into_mods_deduplicates_old_jars_and_removes_cleanly() {
        let dir = tempfile::tempdir().unwrap();
        let cache_jar = dir.path().join("NightClient-1.5.0.jar");
        write_fake_nc_jar(&cache_jar, "1.5.0");

        let inst = dir.path().join("inst");
        fs::create_dir_all(inst.join("mods")).unwrap();
        let old_jar = inst.join("mods/NightClient-1.4.0.jar");
        write_fake_nc_jar(&old_jar, "1.4.0");
        let legacy = inst.join("mods/.nightclient-managed.jar");
        fs::write(&legacy, b"legacy").unwrap();

        let installed = install_mod_jar(&cache_jar, &inst, Some("NightClient-1.4.0.jar")).unwrap();
        assert_eq!(installed, "NightClient-1.5.0.jar");
        assert!(has_nightclient_mod(&inst));
        assert!(inst.join("mods/NightClient-1.5.0.jar").is_file());
        assert!(!old_jar.exists());
        assert!(!legacy.exists());
        assert!(detect_duplicate_nightclient_jars(&inst).is_empty());

        let extra = inst.join("mods/NightClient-1.3.0.jar");
        write_fake_nc_jar(&extra, "1.3.0");
        let dups = detect_duplicate_nightclient_jars(&inst);
        assert_eq!(dups.len(), 1);

        let removed = remove_all_nightclient_mods(&inst, Some(&installed));
        assert_eq!(removed, 2);
        assert!(!has_nightclient_mod(&inst));
        assert!(!inst.join("mods/NightClient-1.5.0.jar").exists());
        assert!(!extra.exists());
    }

    #[test]
    fn failed_install_preserves_existing_working_jars() {
        let dir = tempfile::tempdir().unwrap();
        let inst = dir.path().join("inst");
        fs::create_dir_all(inst.join("mods")).unwrap();
        let existing = inst.join("mods/NightClient-1.4.0.jar");
        write_fake_nc_jar(&existing, "1.4.0");
        let legacy = inst.join("mods/.nightclient-managed.jar");
        fs::write(&legacy, b"legacy").unwrap();

        let missing = dir.path().join("NightClient-1.5.0.jar");
        let err = install_mod_jar(&missing, &inst, Some("NightClient-1.4.0.jar")).unwrap_err();
        assert_eq!(err.kind(), std::io::ErrorKind::NotFound);
        assert!(existing.is_file());
        assert!(legacy.is_file());
    }

    #[test]
    fn duplicate_detection_keeps_newest_full_jar() {
        let dir = tempfile::tempdir().unwrap();

        // Lowercase legacy 1.4.0 vs 1.5.0
        let inst1 = dir.path().join("inst1");
        fs::create_dir_all(inst1.join("mods")).unwrap();
        let legacy_lower = inst1.join("mods/nightclient-1.4.0.jar");
        let newer = inst1.join("mods/NightClient-1.5.0.jar");
        write_fake_nc_jar(&legacy_lower, "1.4.0");
        write_fake_nc_jar(&newer, "1.5.0");
        assert_eq!(detect_duplicate_nightclient_jars(&inst1), vec![legacy_lower]);

        // 1.9.0 vs 1.10.0
        let inst2 = dir.path().join("inst2");
        fs::create_dir_all(inst2.join("mods")).unwrap();
        let v19 = inst2.join("mods/NightClient-1.9.0.jar");
        let v110 = inst2.join("mods/NightClient-1.10.0.jar");
        write_fake_nc_jar(&v19, "1.9.0");
        write_fake_nc_jar(&v110, "1.10.0");
        assert_eq!(detect_duplicate_nightclient_jars(&inst2), vec![v19]);

        // Fallback NightClient.jar vs NightClient-1.5.0.jar
        let inst3 = dir.path().join("inst3");
        fs::create_dir_all(inst3.join("mods")).unwrap();
        let fallback = inst3.join("mods/NightClient.jar");
        let versioned = inst3.join("mods/NightClient-1.5.0.jar");
        write_fake_nc_jar(&fallback, "1.5.0");
        write_fake_nc_jar(&versioned, "1.5.0");
        assert_eq!(detect_duplicate_nightclient_jars(&inst3), vec![fallback]);

        // Store variant vs full JAR
        let inst4 = dir.path().join("inst4");
        fs::create_dir_all(inst4.join("mods")).unwrap();
        let store = inst4.join("mods/NightClient-store-1.5.0+mc1.21.4.jar");
        let full = inst4.join("mods/NightClient-1.5.0+mc1.21.4.jar");
        write_fake_nc_jar(&store, "1.5.0+mc1.21.4");
        write_fake_nc_jar(&full, "1.5.0+mc1.21.4");
        assert_eq!(detect_duplicate_nightclient_jars(&inst4), vec![store]);
    }
}
