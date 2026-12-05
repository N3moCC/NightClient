use chrono::{DateTime, Local};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::{BufWriter, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::UNIX_EPOCH;

static THUMB_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

#[derive(Debug, Clone)]
pub struct ScreenshotEntry {
    pub filename: String,
    pub path: PathBuf,
    pub thumbnail_path: PathBuf,
    pub width: u32,
    pub height: u32,
    pub size_bytes: u64,
    pub modified_label: String,
    pub modified_secs: u64,
}

pub fn scan_screenshots(instance_dir: &Path, thumb_cache_dir: &Path) -> Vec<ScreenshotEntry> {
    let shots_dir = instance_dir.join("screenshots");
    let Ok(entries) = fs::read_dir(&shots_dir) else {
        return Vec::new();
    };
    let _ = fs::create_dir_all(thumb_cache_dir);

    let mut out = Vec::new();
    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let ext = path
            .extension()
            .and_then(|e| e.to_str())
            .map(|s| s.to_ascii_lowercase())
            .unwrap_or_default();
        if !matches!(ext.as_str(), "png" | "jpg" | "jpeg" | "webp") {
            continue;
        }
        let Ok(meta) = fs::metadata(&path) else {
            continue;
        };
        let modified = meta.modified().ok();
        let modified_secs = modified
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let modified_label = modified
            .map(|t| {
                let dt: DateTime<Local> = t.into();
                dt.format("%Y-%m-%d %H:%M").to_string()
            })
            .unwrap_or_default();

        let filename = path
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("screenshot.png")
            .to_string();

        let key = format!("{}:{}:{}", path.display(), meta.len(), modified_secs);
        let hash = hex::encode(&Sha256::digest(key.as_bytes())[..12]);
        let thumb_path = thumb_cache_dir.join(format!("{hash}_v2.png"));

        let ((width, height), thumb_ready) = if is_valid_cached_thumbnail(&thumb_path) {
            (image::image_dimensions(&path).unwrap_or((0, 0)), true)
        } else if let Ok(img) = image::open(&path) {
            let dims = (img.width(), img.height());
            let thumb = img.thumbnail(640, 360);
            let saved = save_thumbnail_atomic(&thumb, thumb_cache_dir, &hash, &thumb_path).is_ok();
            (dims, saved)
        } else {
            ((0, 0), false)
        };

        out.push(ScreenshotEntry {
            filename,
            thumbnail_path: if thumb_ready {
                thumb_path
            } else {
                path.clone()
            },
            path,
            width,
            height,
            size_bytes: meta.len(),
            modified_label,
            modified_secs,
        });
    }

    out.sort_by_key(|entry| std::cmp::Reverse(entry.modified_secs));
    out
}

fn is_valid_cached_thumbnail(path: &Path) -> bool {
    const PNG_SIGNATURE: [u8; 8] = [0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
    const PNG_IEND_CHUNK: [u8; 12] = [
        0x00, 0x00, 0x00, 0x00, b'I', b'E', b'N', b'D', 0xAE, 0x42, 0x60, 0x82,
    ];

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
    if file
        .seek(SeekFrom::End(-(PNG_IEND_CHUNK.len() as i64)))
        .is_err()
    {
        return false;
    }
    let mut trailer = [0u8; 12];
    if file.read_exact(&mut trailer).is_err() || trailer != PNG_IEND_CHUNK {
        return false;
    }
    image::image_dimensions(path).is_ok()
}

fn save_thumbnail_atomic(
    thumb: &image::DynamicImage,
    thumb_cache_dir: &Path,
    hash: &str,
    thumb_path: &Path,
) -> std::io::Result<()> {
    let seq = THUMB_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    let tmp_path = thumb_cache_dir.join(format!(".{hash}_v2.{}.{seq}.tmp", std::process::id()));

    let write_res = (|| -> std::io::Result<()> {
        let file = fs::File::create(&tmp_path)?;
        let mut writer = BufWriter::new(file);
        thumb
            .write_to(&mut writer, image::ImageFormat::Png)
            .map_err(std::io::Error::other)?;
        writer.flush()?;
        Ok(())
    })();

    if let Err(err) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(err);
    }

    match fs::rename(&tmp_path, thumb_path) {
        Ok(()) => Ok(()),
        Err(rename_err) => {
            #[cfg(target_os = "windows")]
            {
                if is_valid_cached_thumbnail(thumb_path) {
                    let _ = fs::remove_file(&tmp_path);
                    return Ok(());
                }
                let _ = fs::remove_file(thumb_path);
                if fs::rename(&tmp_path, thumb_path).is_ok()
                    || is_valid_cached_thumbnail(thumb_path)
                {
                    let _ = fs::remove_file(&tmp_path);
                    return Ok(());
                }
            }
            let _ = fs::remove_file(&tmp_path);
            Err(rename_err)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn write_sample_screenshot(path: &Path) {
        let img = image::DynamicImage::ImageRgba8(image::RgbaImage::from_pixel(
            32,
            24,
            image::Rgba([20, 40, 80, 255]),
        ));
        img.save(path).unwrap();
    }

    #[test]
    fn heals_corrupt_cache_and_falls_back_on_save_failure() {
        let dir = tempfile::tempdir().unwrap();
        let inst = dir.path().join("inst");
        let shots = inst.join("screenshots");
        let cache = dir.path().join("thumbs");
        fs::create_dir_all(&shots).unwrap();
        fs::create_dir_all(&cache).unwrap();

        let shot = shots.join("shot.png");
        write_sample_screenshot(&shot);

        let first = scan_screenshots(&inst, &cache);
        assert_eq!(first.len(), 1);
        assert_ne!(first[0].thumbnail_path, shot);
        assert!(is_valid_cached_thumbnail(&first[0].thumbnail_path));

        // Corrupt the cached thumbnail (0-byte) and ensure next scan heals it atomically.
        fs::write(&first[0].thumbnail_path, b"").unwrap();
        assert!(!is_valid_cached_thumbnail(&first[0].thumbnail_path));
        let healed = scan_screenshots(&inst, &cache);
        assert_eq!(healed.len(), 1);
        assert_eq!(healed[0].thumbnail_path, first[0].thumbnail_path);
        assert!(is_valid_cached_thumbnail(&healed[0].thumbnail_path));

        // Unwritable cache target (a regular file instead of directory) falls back to source shot.
        let blocked_cache = dir.path().join("not_a_dir");
        fs::write(&blocked_cache, b"blocker").unwrap();
        let fallback = scan_screenshots(&inst, &blocked_cache);
        assert_eq!(fallback.len(), 1);
        assert_eq!(fallback[0].thumbnail_path, shot);
    }

    #[test]
    fn concurrent_scans_produce_valid_thumbnails_without_temp_leaks() {
        let dir = tempfile::tempdir().unwrap();
        let inst = dir.path().join("inst");
        let shots = inst.join("screenshots");
        let cache = dir.path().join("thumbs");
        fs::create_dir_all(&shots).unwrap();
        write_sample_screenshot(&shots.join("a.png"));
        write_sample_screenshot(&shots.join("b.png"));

        let mut handles = Vec::new();
        for _ in 0..4 {
            let i = inst.clone();
            let c = cache.clone();
            handles.push(std::thread::spawn(move || scan_screenshots(&i, &c)));
        }
        for h in handles {
            let entries = h.join().unwrap();
            assert_eq!(entries.len(), 2);
            for e in entries {
                assert!(image::open(&e.thumbnail_path).is_ok());
            }
        }

        let leftovers: Vec<_> = fs::read_dir(&cache)
            .unwrap()
            .flatten()
            .filter(|e| e.file_name().to_string_lossy().ends_with(".tmp"))
            .collect();
        assert!(leftovers.is_empty());
    }
}
