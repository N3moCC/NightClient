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

    let legacy = mods_dir.join(LEGACY_MANAGED_NAME);
    if legacy.exists() {
        let _ = fs::remove_file(&legacy);
    }

    if let Some(prev) = prev_managed_name
        && prev != target_name
    {
        let prev_path = mods_dir.join(prev);
        if prev_path.is_file() {
            let _ = fs::remove_file(prev_path);
        }
    }

    for existing in find_nightclient_jars_in_mods(&mods_dir) {
        if existing != dst {
            let _ = fs::remove_file(existing);
        }
    }

    if dst.is_file() && files_identical(&abs, &dst) {
        return Ok(target_name);
    }

    let tmp = mods_dir.join(format!(".{target_name}.tmp"));
    let _ = fs::remove_file(&tmp);
    if fs::hard_link(&abs, &tmp).is_err() {
        fs::copy(&abs, &tmp)?;
    }
    if let Err(err) = fs::rename(&tmp, &dst) {
        let _ = fs::remove_file(&dst);
        if let Err(err2) = fs::rename(&tmp, &dst) {
            let _ = fs::remove_file(&tmp);
            return Err(err2.kind().into());
        }
        let _ = err;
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

pub fn detect_duplicate_nightclient_jars(instance_dir: &Path) -> Vec<PathBuf> {
    let mods_dir = instance_dir.join("mods");
    let mut jars = find_nightclient_jars_in_mods(&mods_dir);
    if jars.len() <= 1 {
        return Vec::new();
    }
    jars.sort();
    jars.pop();
    jars
}

fn find_nightclient_jars_in_mods(mods_dir: &Path) -> Vec<PathBuf> {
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
        if jar_declares_nightclient(&path) {
            found.push(path);
        }
    }
    found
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

fn jar_declares_nightclient(jar_path: &Path) -> bool {
    let Ok(file) = fs::File::open(jar_path) else {
        return false;
    };
    let Ok(mut archive) = zip::ZipArchive::new(file) else {
        return false;
    };
    let Ok(mut meta) = archive.by_name("fabric.mod.json") else {
        return false;
    };
    let mut text = String::new();
    if meta.read_to_string(&mut text).is_err() {
        return false;
    }
    let Ok(json) = serde_json::from_str::<serde_json::Value>(&text) else {
        return false;
    };
    json.get("id")
        .and_then(|v| v.as_str())
        .map(|id| id.eq_ignore_ascii_case("nightclient"))
        .unwrap_or(false)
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
}
