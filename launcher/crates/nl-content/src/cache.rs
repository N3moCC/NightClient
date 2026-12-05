use rusqlite::{Connection, params};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::{Cursor, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::UNIX_EPOCH;

const MAX_MOD_METADATA_BYTES: u64 = 2 * 1024 * 1024;
const MAX_MOD_ICON_BYTES: u64 = 8 * 1024 * 1024;
const PNG_SIGNATURE: [u8; 8] = [0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
const PNG_IEND_CHUNK: [u8; 12] = [0, 0, 0, 0, b'I', b'E', b'N', b'D', 0xAE, 0x42, 0x60, 0x82];
const DISABLED_SUFFIX: &str = ".disabled";

static PNG_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

pub(crate) fn is_valid_cached_png(path: &Path) -> bool {
    let Ok(mut file) = fs::File::open(path) else {
        return false;
    };
    let Ok(meta) = file.metadata() else {
        return false;
    };
    if !meta.is_file() || meta.len() < (PNG_SIGNATURE.len() + PNG_IEND_CHUNK.len()) as u64 {
        return false;
    }
    let mut header = [0u8; 8];
    if file.read_exact(&mut header).is_err() || header != PNG_SIGNATURE {
        return false;
    }
    let mut trailer = [0u8; 12];
    if file.seek(SeekFrom::End(-12)).is_err() || file.read_exact(&mut trailer).is_err() {
        return false;
    }
    trailer == PNG_IEND_CHUNK
}

pub(crate) fn save_png_atomic(img: &image::DynamicImage, dest: &Path) -> std::io::Result<()> {
    let mut buf = Cursor::new(Vec::new());
    img.write_to(&mut buf, image::ImageFormat::Png)
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
    let png_bytes = buf.into_inner();

    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent)?;
    }
    let seq = PNG_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    let base = dest
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("icon.png");
    let tmp_path = dest.with_file_name(format!(".{base}.{}.{seq}.tmp", std::process::id()));

    let write_res = (|| -> std::io::Result<()> {
        let mut file = fs::File::create(&tmp_path)?;
        file.write_all(&png_bytes)?;
        file.sync_all()?;
        Ok(())
    })();
    if let Err(err) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(err);
    }

    match fs::rename(&tmp_path, dest) {
        Ok(()) => Ok(()),
        Err(err) => {
            if is_valid_cached_png(dest) {
                let _ = fs::remove_file(&tmp_path);
                return Ok(());
            }
            #[cfg(target_os = "windows")]
            if dest.exists()
                && fs::remove_file(dest).is_ok()
                && fs::rename(&tmp_path, dest).is_ok()
            {
                return Ok(());
            }
            let _ = fs::remove_file(&tmp_path);
            Err(err)
        }
    }
}

fn read_zip_entry_limited<R: Read>(entry: R, max_bytes: u64) -> Option<Vec<u8>> {
    let mut bytes = Vec::new();
    entry
        .take(max_bytes.saturating_add(1))
        .read_to_end(&mut bytes)
        .ok()?;
    if bytes.len() as u64 > max_bytes {
        return None;
    }
    Some(bytes)
}

fn read_zip_entry_string_limited<R: Read>(entry: R, max_bytes: u64) -> Option<String> {
    let bytes = read_zip_entry_limited(entry, max_bytes)?;
    String::from_utf8(bytes).ok()
}

fn strip_suffix_ignore_ascii_case<'a>(s: &'a str, suffix: &str) -> Option<&'a str> {
    if s.len() > suffix.len()
        && s.as_bytes()[s.len() - suffix.len()..].eq_ignore_ascii_case(suffix.as_bytes())
    {
        Some(&s[..s.len() - suffix.len()])
    } else {
        None
    }
}

#[derive(Debug, Clone)]
pub struct InstalledMod {
    pub mod_id: String,
    pub name: String,
    pub version: String,
    pub description: String,
    pub authors: String,
    pub filename: String,
    pub path: PathBuf,
    pub enabled: bool,
    pub file_size: u64,
    pub icon_path: Option<PathBuf>,
}

pub struct ModMetaCache {
    db_path: PathBuf,
    icons_dir: PathBuf,
}

impl ModMetaCache {
    pub fn new(db_path: PathBuf, icons_dir: PathBuf) -> Self {
        Self { db_path, icons_dir }
    }

    fn open(&self) -> rusqlite::Result<Connection> {
        if let Some(parent) = self.db_path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let conn = Connection::open(&self.db_path)?;
        conn.execute_batch(
            "PRAGMA journal_mode = WAL;
             PRAGMA synchronous = NORMAL;
             PRAGMA busy_timeout = 2000;
             CREATE TABLE IF NOT EXISTS mod_meta (
                path TEXT PRIMARY KEY,
                file_size INTEGER NOT NULL,
                mtime_secs INTEGER NOT NULL,
                mod_id TEXT NOT NULL,
                name TEXT NOT NULL,
                version TEXT NOT NULL,
                description TEXT NOT NULL,
                authors TEXT NOT NULL,
                icon_path TEXT
            );",
        )?;
        Ok(conn)
    }

    pub fn scan_mods_dir(&self, mods_dir: &Path) -> Vec<InstalledMod> {
        let Ok(entries) = fs::read_dir(mods_dir) else {
            return Vec::new();
        };
        let mut conn = self.open().ok();
        let mut mods = Vec::new();
        let mut to_insert: Vec<(String, i64, i64, InstalledMod)> = Vec::new();

        for entry in entries.flatten() {
            let path = entry.path();
            if !path.is_file() {
                continue;
            }
            let Some(filename) = path.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            if filename.starts_with('.') {
                continue;
            }
            let lower = filename.to_ascii_lowercase();
            let enabled = if lower.ends_with(".jar") {
                true
            } else if lower.ends_with(".jar.disabled") {
                false
            } else {
                continue;
            };

            let Ok(meta) = fs::metadata(&path) else {
                continue;
            };
            let file_size = meta.len();
            let mtime_secs = meta
                .modified()
                .ok()
                .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                .map(|d| d.as_secs())
                .unwrap_or(0);
            let key = path.to_string_lossy().to_string();

            if let Some(ref c) = conn
                && let Ok(cached) = c.query_row(
                    "SELECT mod_id, name, version, description, authors, icon_path
                     FROM mod_meta WHERE path = ?1 AND file_size = ?2 AND mtime_secs = ?3",
                    params![&key, file_size as i64, mtime_secs as i64],
                    |row| {
                        Ok((
                            row.get::<_, String>(0)?,
                            row.get::<_, String>(1)?,
                            row.get::<_, String>(2)?,
                            row.get::<_, String>(3)?,
                            row.get::<_, String>(4)?,
                            row.get::<_, Option<String>>(5)?,
                        ))
                    },
                )
                && cached
                    .5
                    .as_deref()
                    .is_none_or(|p| is_valid_cached_png(Path::new(p)))
            {
                let icon_path = cached.5.map(PathBuf::from);
                mods.push(InstalledMod {
                    mod_id: cached.0,
                    name: cached.1,
                    version: cached.2,
                    description: cached.3,
                    authors: cached.4,
                    filename: filename.to_string(),
                    path,
                    enabled,
                    file_size,
                    icon_path,
                });
                continue;
            }

            let parsed = parse_mod_jar(&path, &self.icons_dir, filename, enabled, file_size);
            to_insert.push((key, file_size as i64, mtime_secs as i64, parsed.clone()));
            mods.push(parsed);
        }

        if !to_insert.is_empty()
            && let Some(ref mut c) = conn
            && let Ok(tx) = c.transaction()
        {
            if let Ok(mut stmt) = tx.prepare(
                "INSERT OR REPLACE INTO mod_meta
                 (path, file_size, mtime_secs, mod_id, name, version, description, authors, icon_path)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
            ) {
                for (key, file_size, mtime_secs, parsed) in &to_insert {
                    let icon_str = parsed
                        .icon_path
                        .as_ref()
                        .map(|p| p.to_string_lossy().to_string());
                    let _ = stmt.execute(params![
                        key,
                        file_size,
                        mtime_secs,
                        &parsed.mod_id,
                        &parsed.name,
                        &parsed.version,
                        &parsed.description,
                        &parsed.authors,
                        icon_str,
                    ]);
                }
            }
            let _ = tx.commit();
        }

        mods.sort_by_key(|a| a.name.to_lowercase());
        mods
    }
}

fn parse_mod_jar(
    jar_path: &Path,
    icons_dir: &Path,
    filename: &str,
    enabled: bool,
    file_size: u64,
) -> InstalledMod {
    let without_disabled =
        strip_suffix_ignore_ascii_case(filename, DISABLED_SUFFIX).unwrap_or(filename);
    let fallback_name = strip_suffix_ignore_ascii_case(without_disabled, ".jar")
        .unwrap_or(without_disabled)
        .to_string();

    let mut info = InstalledMod {
        mod_id: fallback_name.to_lowercase(),
        name: fallback_name,
        version: String::new(),
        description: String::new(),
        authors: String::new(),
        filename: filename.to_string(),
        path: jar_path.to_path_buf(),
        enabled,
        file_size,
        icon_path: None,
    };

    let Ok(file) = fs::File::open(jar_path) else {
        return info;
    };
    let Ok(mut zip) = zip::ZipArchive::new(file) else {
        return info;
    };

    let mut icon_entry: Option<String> = None;

    if let Ok(entry) = zip.by_name("fabric.mod.json") {
        if entry.size() <= MAX_MOD_METADATA_BYTES
            && let Some(text) = read_zip_entry_string_limited(entry, MAX_MOD_METADATA_BYTES)
            && let Ok(json) = serde_json::from_str::<serde_json::Value>(&text)
        {
            if let Some(id) = json["id"].as_str() {
                info.mod_id = id.to_string();
            }
            if let Some(name) = json["name"].as_str() {
                info.name = name.to_string();
            }
            if let Some(ver) = json["version"].as_str() {
                info.version = ver.to_string();
            }
            if let Some(desc) = json["description"].as_str() {
                info.description = desc.lines().next().unwrap_or("").trim().to_string();
            }
            if let Some(authors) = json["authors"].as_array() {
                let list: Vec<String> = authors
                    .iter()
                    .filter_map(|a| {
                        a.as_str()
                            .map(str::to_string)
                            .or_else(|| a["name"].as_str().map(str::to_string))
                    })
                    .collect();
                info.authors = list.join(", ");
            }
            icon_entry = json["icon"].as_str().map(str::to_string);
        }
    } else if let Ok(entry) = zip.by_name("quilt.mod.json") {
        if entry.size() <= MAX_MOD_METADATA_BYTES
            && let Some(text) = read_zip_entry_string_limited(entry, MAX_MOD_METADATA_BYTES)
            && let Ok(json) = serde_json::from_str::<serde_json::Value>(&text)
        {
            let ql = &json["quilt_loader"];
            if let Some(id) = ql["id"].as_str() {
                info.mod_id = id.to_string();
            }
            if let Some(ver) = ql["version"].as_str() {
                info.version = ver.to_string();
            }
            let meta = &ql["metadata"];
            if let Some(name) = meta["name"].as_str() {
                info.name = name.to_string();
            }
            if let Some(desc) = meta["description"].as_str() {
                info.description = desc.lines().next().unwrap_or("").trim().to_string();
            }
            icon_entry = meta["icon"].as_str().map(str::to_string);
        }
    } else {
        for toml_path in ["META-INF/neoforge.mods.toml", "META-INF/mods.toml"] {
            if let Ok(entry) = zip.by_name(toml_path) {
                if entry.size() <= MAX_MOD_METADATA_BYTES
                    && let Some(text) =
                        read_zip_entry_string_limited(entry, MAX_MOD_METADATA_BYTES)
                {
                    parse_forge_mods_toml(&text, &mut info, &mut icon_entry);
                }
                break;
            }
        }
    }

    if let Some(icon_rel) = icon_entry {
        let clean = icon_rel.trim_start_matches('/');
        if let Ok(entry) = zip.by_name(clean)
            && entry.size() <= MAX_MOD_ICON_BYTES
            && let Some(bytes) = read_zip_entry_limited(entry, MAX_MOD_ICON_BYTES)
            && !bytes.is_empty()
        {
            let hash = hex::encode(&Sha256::digest(&bytes)[..10]);
            let out = icons_dir.join(format!("{hash}.png"));
            if is_valid_cached_png(&out) {
                info.icon_path = Some(out);
            } else if let Some((w, h)) = image::ImageReader::new(Cursor::new(&bytes))
                .with_guessed_format()
                .ok()
                .and_then(|r| r.into_dimensions().ok())
                && (1..=4096).contains(&w)
                && (1..=4096).contains(&h)
                && let Ok(img) = image::load_from_memory(&bytes)
            {
                let resized = img.thumbnail(64, 64);
                if save_png_atomic(&resized, &out).is_ok() {
                    info.icon_path = Some(out);
                }
            }
        }
    }

    info
}

fn strip_toml_comment(raw: &str) -> &str {
    let bytes = raw.as_bytes();
    let mut i = 0;
    let mut in_single = false;
    let mut in_double = false;
    let mut escaped = false;
    while i < bytes.len() {
        let b = bytes[i];
        if in_double {
            if escaped {
                escaped = false;
            } else if b == b'\\' {
                escaped = true;
            } else if b == b'"' {
                in_double = false;
            }
            i += 1;
        } else if in_single {
            if b == b'\'' {
                in_single = false;
            }
            i += 1;
        } else if bytes[i..].starts_with(b"\"\"\"") {
            if let Some(end) = raw[i + 3..].find("\"\"\"") {
                i += end + 6;
            } else {
                return raw;
            }
        } else if bytes[i..].starts_with(b"'''") {
            if let Some(end) = raw[i + 3..].find("'''") {
                i += end + 6;
            } else {
                return raw;
            }
        } else if b == b'"' {
            in_double = true;
            i += 1;
        } else if b == b'\'' {
            in_single = true;
            i += 1;
        } else if b == b'#' {
            return &raw[..i];
        } else {
            i += 1;
        }
    }
    raw
}

fn parse_forge_mods_toml(text: &str, info: &mut InstalledMod, icon_entry: &mut Option<String>) {
    let mut in_mods_block = false;
    let mut in_multiline: Option<&str> = None;

    for raw in text.trim_start_matches('\u{feff}').lines() {
        if let Some(delim) = in_multiline {
            if raw.contains(delim) {
                in_multiline = None;
            }
            continue;
        }

        let line = strip_toml_comment(raw).trim();
        if line.is_empty() {
            continue;
        }

        if line.starts_with('[') && line.ends_with(']') {
            let is_mods_header = line
                .strip_prefix("[[")
                .and_then(|s| s.strip_suffix("]]"))
                .is_some_and(|inner| inner.trim() == "mods");
            if is_mods_header {
                if in_mods_block {
                    break;
                }
                in_mods_block = true;
            } else if in_mods_block {
                break;
            }
            continue;
        }

        if !in_mods_block {
            if let Some((_, v)) = line.split_once('=') {
                let rhs = v.trim();
                for delim in ["\"\"\"", "'''"] {
                    if let Some(rest) = rhs.strip_prefix(delim)
                        && !rest.contains(delim)
                    {
                        in_multiline = Some(delim);
                        break;
                    }
                }
            }
            continue;
        }

        if let Some((k, v)) = line.split_once('=') {
            let key = k.trim();
            let raw_rhs = v.trim();
            let val = if let Some(rest) = raw_rhs.strip_prefix("\"\"\"") {
                if let Some((single, _)) = rest.split_once("\"\"\"") {
                    single.trim()
                } else {
                    in_multiline = Some("\"\"\"");
                    continue;
                }
            } else if let Some(rest) = raw_rhs.strip_prefix("'''") {
                if let Some((single, _)) = rest.split_once("'''") {
                    single.trim()
                } else {
                    in_multiline = Some("'''");
                    continue;
                }
            } else {
                raw_rhs.trim_matches('"').trim_matches('\'')
            };
            match key {
                "modId" if !val.is_empty() => info.mod_id = val.to_string(),
                "displayName" if !val.is_empty() => info.name = val.to_string(),
                "version" if !val.is_empty() && !val.contains("${") => {
                    info.version = val.to_string();
                }
                "authors" if !val.is_empty() => info.authors = val.to_string(),
                "logoFile" if !val.is_empty() => *icon_entry = Some(val.to_string()),
                _ => {}
            }
        }
    }
}

pub fn toggle_mod_enabled(path: &Path) -> std::io::Result<PathBuf> {
    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .ok_or_else(|| std::io::Error::new(std::io::ErrorKind::InvalidInput, "invalid filename"))?;
    let new_name = if let Some(stripped) = strip_suffix_ignore_ascii_case(name, DISABLED_SUFFIX) {
        stripped.to_string()
    } else {
        format!("{name}{DISABLED_SUFFIX}")
    };
    let dest = path.with_file_name(new_name);
    let src_meta = fs::symlink_metadata(path)?;
    if fs::symlink_metadata(&dest).is_ok() {
        return Err(std::io::Error::new(
            std::io::ErrorKind::AlreadyExists,
            format!("destination already exists: {}", dest.display()),
        ));
    }
    if src_meta.is_file() {
        match fs::hard_link(path, &dest) {
            Ok(()) => {
                if let Err(err) = fs::remove_file(path) {
                    let _ = fs::remove_file(&dest);
                    return Err(err);
                }
                return Ok(dest);
            }
            Err(err) if err.kind() == std::io::ErrorKind::AlreadyExists => {
                return Err(err);
            }
            Err(_) => {
                if fs::symlink_metadata(&dest).is_ok() {
                    return Err(std::io::Error::new(
                        std::io::ErrorKind::AlreadyExists,
                        format!("destination already exists: {}", dest.display()),
                    ));
                }
            }
        }
    }
    fs::rename(path, &dest)?;
    Ok(dest)
}

pub fn delete_mod_file(path: &Path) -> std::io::Result<()> {
    if path.exists() {
        fs::remove_file(path)?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn caches_and_reloads_fabric_mod_metadata() {
        let dir = tempfile::tempdir().unwrap();
        let mods_dir = dir.path().join("mods");
        fs::create_dir_all(&mods_dir).unwrap();
        let jar = mods_dir.join("sodium.jar");
        let f = fs::File::create(&jar).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        zw.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default())
            .unwrap();
        zw.write_all(br#"{"id":"sodium","name":"Sodium","version":"0.6.0","authors":["jellysquid3"]}"#)
            .unwrap();
        zw.finish().unwrap();

        let cache = ModMetaCache::new(dir.path().join("meta.sqlite"), dir.path().join("icons"));
        let first = cache.scan_mods_dir(&mods_dir);
        assert_eq!(first.len(), 1);
        assert_eq!(first[0].mod_id, "sodium");
        assert_eq!(first[0].name, "Sodium");

        let second = cache.scan_mods_dir(&mods_dir);
        assert_eq!(second.len(), 1);
        assert_eq!(second[0].version, "0.6.0");
    }

    #[test]
    fn skips_oversized_zip_entries_without_unbounded_read() {
        let oversized = vec![b'a'; 128];
        assert!(read_zip_entry_limited(Cursor::new(&oversized), 64).is_none());
        assert_eq!(
            read_zip_entry_limited(Cursor::new(&oversized), 128).map(|v| v.len()),
            Some(128)
        );

        let dir = tempfile::tempdir().unwrap();
        let mods_dir = dir.path().join("mods");
        fs::create_dir_all(&mods_dir).unwrap();
        let jar = mods_dir.join("bomb.jar");
        let f = fs::File::create(&jar).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        let opts = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated);
        zw.start_file("fabric.mod.json", opts).unwrap();
        let chunk = vec![b' '; 64 * 1024];
        let mut written = 0u64;
        while written <= MAX_MOD_METADATA_BYTES {
            zw.write_all(&chunk).unwrap();
            written += chunk.len() as u64;
        }
        zw.finish().unwrap();

        let cache = ModMetaCache::new(dir.path().join("meta.sqlite"), dir.path().join("icons"));
        let scanned = cache.scan_mods_dir(&mods_dir);
        assert_eq!(scanned.len(), 1);
        assert_eq!(scanned[0].mod_id, "bomb");
        assert_eq!(scanned[0].name, "bomb");
    }

    #[test]
    fn repairs_corrupt_icon_cache_with_atomic_png_write() {
        let dir = tempfile::tempdir().unwrap();
        let mods_dir = dir.path().join("mods");
        let icons_dir = dir.path().join("icons");
        fs::create_dir_all(&mods_dir).unwrap();
        fs::create_dir_all(&icons_dir).unwrap();

        let mut icon_png = Cursor::new(Vec::new());
        image::DynamicImage::new_rgba8(8, 8)
            .write_to(&mut icon_png, image::ImageFormat::Png)
            .unwrap();
        let icon_bytes = icon_png.into_inner();
        let icon_hash = hex::encode(&Sha256::digest(&icon_bytes)[..10]);
        let cached_icon = icons_dir.join(format!("{icon_hash}.png"));

        fs::write(&cached_icon, b"").unwrap();
        assert!(!is_valid_cached_png(&cached_icon));

        let jar = mods_dir.join("iconmod.jar");
        let f = fs::File::create(&jar).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        let opts = zip::write::SimpleFileOptions::default();
        zw.start_file("fabric.mod.json", opts).unwrap();
        zw.write_all(br#"{"id":"iconmod","name":"IconMod","icon":"assets/icon.png"}"#)
            .unwrap();
        zw.start_file("assets/icon.png", opts).unwrap();
        zw.write_all(&icon_bytes).unwrap();
        zw.finish().unwrap();

        let cache = ModMetaCache::new(dir.path().join("meta.sqlite"), icons_dir);
        let first = cache.scan_mods_dir(&mods_dir);
        assert_eq!(first.len(), 1);
        assert_eq!(first[0].icon_path.as_deref(), Some(cached_icon.as_path()));
        assert!(is_valid_cached_png(&cached_icon));

        // Corrupt the cached icon after SQLite recorded it and verify rescan repairs it.
        fs::write(&cached_icon, b"\x89PNG\r\n\x1a\ntruncated").unwrap();
        assert!(!is_valid_cached_png(&cached_icon));

        let second = cache.scan_mods_dir(&mods_dir);
        assert_eq!(second.len(), 1);
        assert_eq!(second[0].icon_path.as_deref(), Some(cached_icon.as_path()));
        assert!(is_valid_cached_png(&cached_icon));
    }

    #[test]
    fn parses_forge_mods_toml_without_dependency_overwrite() {
        let toml = r#"
modLoader="javafml"
loaderVersion="[47,)"
license="MIT"

[[mods]]
modId="create"
version="0.5.1"
displayName="Create #1" # trailing comment
logoFile="logo.png"
authors="simibubi"
description='''
Aesthetic Technology
[not a section header]
modId="fake_in_description"
'''

[[dependencies.create]]
modId="forge"
mandatory=true
versionRange="[47,)"

[[dependencies.create]]
modId="minecraft"
mandatory=true
versionRange="[1.20.1,1.21)"

[modproperties.create]
modId="wrong_prop"
"#;
        let mut info = InstalledMod {
            mod_id: "fallback".to_string(),
            name: "fallback".to_string(),
            version: String::new(),
            description: String::new(),
            authors: String::new(),
            filename: "create.jar".to_string(),
            path: PathBuf::from("create.jar"),
            enabled: true,
            file_size: 0,
            icon_path: None,
        };
        let mut icon = None;
        parse_forge_mods_toml(toml, &mut info, &mut icon);
        assert_eq!(info.mod_id, "create");
        assert_eq!(info.name, "Create #1");
        assert_eq!(info.version, "0.5.1");
        assert_eq!(info.authors, "simibubi");
        assert_eq!(icon.as_deref(), Some("logo.png"));
    }

    #[test]
    fn toggle_mod_enabled_handles_uppercase_disabled_and_prevents_overwrite() {
        let dir = tempfile::tempdir().unwrap();
        let upper = dir.path().join("Sodium.jar.DISABLED");
        fs::write(&upper, b"mod-bytes").unwrap();

        let toggled = toggle_mod_enabled(&upper).unwrap();
        assert_eq!(toggled, dir.path().join("Sodium.jar"));
        assert!(toggled.is_file());
        assert!(!upper.exists());

        // Create both enabled and disabled counterparts and verify neither is overwritten.
        let disabled_pair = dir.path().join("Sodium.jar.disabled");
        fs::write(&disabled_pair, b"old-disabled").unwrap();

        let err = toggle_mod_enabled(&toggled).unwrap_err();
        assert_eq!(err.kind(), std::io::ErrorKind::AlreadyExists);
        assert_eq!(fs::read(&toggled).unwrap(), b"mod-bytes");
        assert_eq!(fs::read(&disabled_pair).unwrap(), b"old-disabled");

        let err2 = toggle_mod_enabled(&disabled_pair).unwrap_err();
        assert_eq!(err2.kind(), std::io::ErrorKind::AlreadyExists);
        assert_eq!(fs::read(&toggled).unwrap(), b"mod-bytes");
        assert_eq!(fs::read(&disabled_pair).unwrap(), b"old-disabled");
    }
}
