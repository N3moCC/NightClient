use crate::redact::redact_log_text;
use nl_net::{NetClient, NetError};
use regex::Regex;
use std::fs;
use std::io::{Read, Seek, SeekFrom};
use std::path::{Path, PathBuf};
use std::sync::OnceLock;
use std::time::{Duration, SystemTime};
use tokio_util::sync::CancellationToken;

const MCLOGS_API_URL: &str = "https://api.mclo.gs/1/log";
const MAX_READ_BYTES: usize = 256 * 1024;
const HEAD_TAIL_SEPARATOR: &str = "\n... [truncated] ...\n";

#[derive(Clone, Copy)]
enum ReadMode {
    Tail,
    HeadAndTail,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CrashKind {
    DuplicateNightClient,
    UnsupportedJava { required_major: u32 },
    OutOfMemory,
    MissingDependency { mod_id: Option<String> },
    MixinConflict { culprit: Option<String> },
    GraphicsDriver,
    Unknown { exit_code: Option<i32> },
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CrashFixAction {
    RemoveDuplicateNightClient,
    InstallMod { mod_id: String },
    InstallAndUseJava { major: u32 },
    IncreaseMemory { target_mb: u32 },
    OpenModsFolder,
}

#[derive(Debug, Clone)]
pub struct CrashDiagnosis {
    pub kind: CrashKind,
    pub excerpt: Vec<String>,
    pub log_path: Option<PathBuf>,
    pub redacted_log: String,
    pub fix_action: Option<CrashFixAction>,
    pub mclogs_url: Option<String>,
}

pub fn has_fresh_crash_report(instance_dir: &Path, launched_at: SystemTime) -> bool {
    find_newest_file(&instance_dir.join("crash-reports"), "crash-", launched_at).is_some()
        || find_newest_file(instance_dir, "hs_err_pid", launched_at).is_some()
}

pub fn analyze_crash(
    instance_dir: &Path,
    launched_at: SystemTime,
    process_log_tail: &str,
    exit_code: Option<i32>,
) -> CrashDiagnosis {
    let newest_crash = find_newest_file(&instance_dir.join("crash-reports"), "crash-", launched_at);
    let newest_hs_err = find_newest_file(instance_dir, "hs_err_pid", launched_at);
    let latest_log = instance_dir.join("logs/latest.log");

    let (chosen_path, raw_text) = if let Some(p) = newest_crash
        && let Some(txt) = read_bounded(&p, ReadMode::HeadAndTail)
    {
        (Some(p), txt)
    } else if let Some(p) = newest_hs_err
        && let Some(txt) = read_bounded(&p, ReadMode::HeadAndTail)
    {
        (Some(p), txt)
    } else if latest_log.is_file()
        && fs::metadata(&latest_log)
            .and_then(|m| m.modified())
            .is_ok_and(|mtime| mtime >= launched_at)
        && let Some(txt) = read_bounded(&latest_log, ReadMode::Tail)
    {
        (Some(latest_log), txt)
    } else {
        (None, process_log_tail.to_string())
    };

    let combined = if chosen_path.is_none() || process_log_tail.is_empty() {
        raw_text.clone()
    } else {
        format!("{raw_text}\n{process_log_tail}")
    };

    let mut diag = diagnose_log_text(&combined, exit_code);
    diag.log_path = chosen_path;
    if diag.log_path.is_some() && !process_log_tail.is_empty() {
        diag.redacted_log = redact_log_text(&raw_text);
    }
    diag
}

pub fn diagnose_log_text(text: &str, exit_code: Option<i32>) -> CrashDiagnosis {
    let redacted = redact_log_text(text);
    let lower = redacted.to_ascii_lowercase();

    if is_duplicate_nightclient_crash(&redacted) {
        return CrashDiagnosis {
            kind: CrashKind::DuplicateNightClient,
            excerpt: extract_matching_lines(&redacted, &["duplicate", "same id", "nightclient"], 8),
            log_path: None,
            redacted_log: redacted,
            fix_action: Some(CrashFixAction::RemoveDuplicateNightClient),
            mclogs_url: None,
        };
    }

    if redacted.contains("UnsupportedClassVersionError") || lower.contains("class file version") {
        let required_major = parse_required_java_major(&redacted).unwrap_or(21);
        return CrashDiagnosis {
            kind: CrashKind::UnsupportedJava { required_major },
            excerpt: extract_matching_lines(
                &redacted,
                &["UnsupportedClassVersionError", "class file version"],
                8,
            ),
            log_path: None,
            redacted_log: redacted,
            fix_action: Some(CrashFixAction::InstallAndUseJava {
                major: required_major,
            }),
            mclogs_url: None,
        };
    }

    if redacted.contains("java.lang.OutOfMemoryError") || lower.contains("out of memory") {
        return CrashDiagnosis {
            kind: CrashKind::OutOfMemory,
            excerpt: extract_matching_lines(
                &redacted,
                &["OutOfMemoryError", "Java heap space", "out of memory"],
                8,
            ),
            log_path: None,
            redacted_log: redacted,
            fix_action: Some(CrashFixAction::IncreaseMemory { target_mb: 6144 }),
            mclogs_url: None,
        };
    }

    if lower.contains("incompatible mods found")
        || lower.contains("mod resolution failed")
        || lower.contains("requires version")
    {
        let mod_id = extract_missing_mod_id(&redacted);
        let fix = mod_id
            .clone()
            .map(|id| CrashFixAction::InstallMod { mod_id: id })
            .or(Some(CrashFixAction::OpenModsFolder));
        return CrashDiagnosis {
            kind: CrashKind::MissingDependency { mod_id },
            excerpt: extract_matching_lines(
                &redacted,
                &["Install", "requires", "Replace", "Incompatible"],
                10,
            ),
            log_path: None,
            redacted_log: redacted,
            fix_action: fix,
            mclogs_url: None,
        };
    }

    if redacted.contains("MixinApplyError") || redacted.contains("MixinTransformerError") {
        let culprit = extract_mixin_culprit(&redacted);
        return CrashDiagnosis {
            kind: CrashKind::MixinConflict { culprit },
            excerpt: extract_matching_lines(
                &redacted,
                &["MixinApplyError", "MixinTransformerError", "from mod"],
                10,
            ),
            log_path: None,
            redacted_log: redacted,
            fix_action: Some(CrashFixAction::OpenModsFolder),
            mclogs_url: None,
        };
    }

    if redacted.contains("EXCEPTION_ACCESS_VIOLATION")
        || redacted.contains("SIGSEGV")
        || lower.contains("glfw error")
        || lower.contains("vkresult")
        || (lower.contains("vulkan") && lower.contains("failed"))
    {
        return CrashDiagnosis {
            kind: CrashKind::GraphicsDriver,
            excerpt: extract_matching_lines(
                &redacted,
                &[
                    "SIGSEGV",
                    "EXCEPTION_ACCESS_VIOLATION",
                    "GLFW",
                    "Vulkan",
                    "Problematic frame",
                ],
                10,
            ),
            log_path: None,
            redacted_log: redacted,
            fix_action: None,
            mclogs_url: None,
        };
    }

    CrashDiagnosis {
        kind: CrashKind::Unknown { exit_code },
        excerpt: extract_matching_lines(
            &redacted,
            &["ERROR", "Exception", "Caused by", "FATAL"],
            10,
        ),
        log_path: None,
        redacted_log: redacted,
        fix_action: None,
        mclogs_url: None,
    }
}

pub async fn upload_to_mclogs(
    net: &NetClient,
    raw_log: &str,
    cancel: &CancellationToken,
) -> Result<String, NetError> {
    upload_to_mclogs_url(net, MCLOGS_API_URL, raw_log, cancel).await
}

async fn upload_to_mclogs_url(
    net: &NetClient,
    url: &str,
    raw_log: &str,
    cancel: &CancellationToken,
) -> Result<String, NetError> {
    if cancel.is_cancelled() {
        return Err(NetError::Cancelled);
    }
    let clean = redact_log_text(raw_log);
    let truncated = if clean.len() > MAX_READ_BYTES {
        let mut start = clean.len() - MAX_READ_BYTES;
        while start < clean.len() && !clean.is_char_boundary(start) {
            start += 1;
        }
        &clean[start..]
    } else {
        &clean
    };

    let timeout = Duration::from_secs(net.config().stall_timeout_secs.max(5));
    let deadline = tokio::time::Instant::now() + timeout;

    let req = net
        .inner()
        .post(url)
        .timeout(timeout.saturating_add(Duration::from_secs(5)))
        .form(&[("content", truncated)]);
    let resp = tokio::select! {
        _ = cancel.cancelled() => return Err(NetError::Cancelled),
        r = tokio::time::timeout_at(deadline, req.send()) => match r {
            Ok(res) => res?,
            Err(_) => {
                return Err(NetError::Stalled {
                    url: url.to_string(),
                    secs: timeout.as_secs(),
                });
            }
        },
    };
    if !resp.status().is_success() {
        return Err(NetError::HttpStatus {
            status: resp.status().as_u16(),
            url: url.to_string(),
        });
    }
    let body = tokio::select! {
        _ = cancel.cancelled() => return Err(NetError::Cancelled),
        r = tokio::time::timeout_at(deadline, resp.bytes()) => match r {
            Ok(res) => res?,
            Err(_) => {
                return Err(NetError::Stalled {
                    url: url.to_string(),
                    secs: timeout.as_secs(),
                });
            }
        },
    };
    let json: serde_json::Value = serde_json::from_slice(&body)?;
    json["url"]
        .as_str()
        .map(str::to_string)
        .ok_or_else(|| NetError::NoUrls("mclo.gs upload returned no url".into()))
}

fn is_duplicate_nightclient_crash(text: &str) -> bool {
    static SINGLE_LINE_RE: OnceLock<Regex> = OnceLock::new();
    static DUP_HEADER_RE: OnceLock<Regex> = OnceLock::new();
    static MOD_REF_RE: OnceLock<Regex> = OnceLock::new();

    let single_line = SINGLE_LINE_RE.get_or_init(|| {
        Regex::new(
            r#"(?i)(?:duplicate\s+(?:versions?\s+for\s+)?mods?[^\r\n]*?(?:['"`(\s=:]|^)nightclient(?:['"`)\s,;:]|$)|(?:['"`(\s]|^)nightclient(?:['"`)\s,;:]|$)[^\r\n]*?(?:duplicate\s+(?:versions?\s+for\s+)?mods?|same\s+mod\s+id)|same\s+(?:mod\s+)?id\s*[:=]?\s*['"`]?nightclient(?:['"`)\s,;:]|$)|duplicate\s+['"`]?nightclient(?:['"`)\s,;]|$))"#,
        )
        .unwrap()
    });
    let dup_header = DUP_HEADER_RE.get_or_init(|| {
        Regex::new(
            r"(?i)(?:found\s+duplicate\s+mods?|duplicate\s+mods?\s*(?:found|detected)?|mods?\s+with\s+(?:the\s+)?same\s+id)\s*[:!]?\s*$",
        )
        .unwrap()
    });
    let mod_ref = MOD_REF_RE.get_or_init(|| {
        Regex::new(
            r#"(?i)(?:(?:['"`(\s]|^)nightclient(?:['"`)\s,;:]|$)|nightclient-[0-9][^\s/\\]*\.jar)"#,
        )
        .unwrap()
    });

    let lines: Vec<&str> = text.lines().collect();
    for (idx, line) in lines.iter().enumerate() {
        if single_line.is_match(line) {
            return true;
        }
        if dup_header.is_match(line) {
            let end = (idx + 6).min(lines.len());
            for follow in &lines[idx + 1..end] {
                let trimmed = follow.trim();
                if trimmed.is_empty() {
                    break;
                }
                if mod_ref.is_match(trimmed) {
                    return true;
                }
            }
        }
    }
    false
}

fn parse_required_java_major(text: &str) -> Option<u32> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| Regex::new(r"class file version (\d+)\.").unwrap());
    let caps = re.captures(text)?;
    let class_ver: u32 = caps.get(1)?.as_str().parse().ok()?;
    if class_ver >= 52 {
        Some(class_ver - 44)
    } else {
        None
    }
}

fn extract_missing_mod_id(text: &str) -> Option<String> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| {
        Regex::new(r"(?i)install\s+([a-z0-9_\-]+),|mod\s+'([a-z0-9_\-]+)'\s+is\s+missing").unwrap()
    });
    let caps = re.captures(text)?;
    caps.get(1)
        .or_else(|| caps.get(2))
        .map(|m| m.as_str().to_string())
}

fn extract_mixin_culprit(text: &str) -> Option<String> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let re = RE.get_or_init(|| Regex::new(r"from mod ([a-zA-Z0-9_\-]+)").unwrap());
    re.captures(text)
        .and_then(|c| c.get(1))
        .map(|m| m.as_str().to_string())
}

fn extract_matching_lines(text: &str, needles: &[&str], limit: usize) -> Vec<String> {
    let lower_needles: Vec<String> = needles.iter().map(|n| n.to_ascii_lowercase()).collect();
    let mut out = Vec::new();
    for line in text.lines() {
        let line_lower = line.to_ascii_lowercase();
        if lower_needles.iter().any(|n| line_lower.contains(n)) {
            out.push(line.trim().to_string());
            if out.len() >= limit {
                break;
            }
        }
    }
    if out.is_empty() {
        out = text
            .lines()
            .rev()
            .take(limit)
            .map(|l| l.trim().to_string())
            .collect();
        out.reverse();
    }
    out
}

fn find_newest_file(dir: &Path, prefix: &str, after: SystemTime) -> Option<PathBuf> {
    let entries = fs::read_dir(dir).ok()?;
    entries
        .flatten()
        .filter_map(|e| {
            let p = e.path();
            let name = p.file_name()?.to_str()?;
            if !p.is_file() || !name.starts_with(prefix) {
                return None;
            }
            let modified = fs::metadata(&p).ok()?.modified().ok()?;
            if modified >= after {
                Some((modified, p))
            } else {
                None
            }
        })
        .max_by_key(|(m, _)| *m)
        .map(|(_, p)| p)
}

fn strip_leading_utf8_continuations(bytes: &[u8]) -> &[u8] {
    let mut idx = 0;
    while idx < bytes.len() && idx < 3 && (bytes[idx] & 0xC0) == 0x80 {
        idx += 1;
    }
    &bytes[idx..]
}

fn read_bounded(path: &Path, mode: ReadMode) -> Option<String> {
    read_bounded_with_limit(path, mode, MAX_READ_BYTES)
}

fn read_bounded_with_limit(path: &Path, mode: ReadMode, max_bytes: usize) -> Option<String> {
    let mut file = fs::File::open(path).ok()?;
    let len = file.metadata().ok()?.len();
    let max_u64 = max_bytes as u64;

    if len <= max_u64 {
        let mut buf = Vec::with_capacity(len as usize);
        file.by_ref().take(max_u64).read_to_end(&mut buf).ok()?;
        return Some(String::from_utf8_lossy(&buf).into_owned());
    }

    match mode {
        ReadMode::Tail => {
            file.seek(SeekFrom::Start(len - max_u64)).ok()?;
            let mut buf = Vec::with_capacity(max_bytes);
            file.by_ref().take(max_u64).read_to_end(&mut buf).ok()?;
            let trimmed = strip_leading_utf8_continuations(&buf);
            Some(String::from_utf8_lossy(trimmed).into_owned())
        }
        ReadMode::HeadAndTail => {
            let budget = max_bytes.saturating_sub(HEAD_TAIL_SEPARATOR.len());
            if budget < 64 {
                let mut buf = Vec::with_capacity(max_bytes);
                file.by_ref().take(max_u64).read_to_end(&mut buf).ok()?;
                return Some(String::from_utf8_lossy(&buf).into_owned());
            }
            let head_len = (budget * 3) / 4;
            let tail_len = budget - head_len;

            let mut head_buf = Vec::with_capacity(head_len);
            file.by_ref()
                .take(head_len as u64)
                .read_to_end(&mut head_buf)
                .ok()?;

            file.seek(SeekFrom::Start(len - tail_len as u64)).ok()?;
            let mut tail_buf = Vec::with_capacity(tail_len);
            file.by_ref()
                .take(tail_len as u64)
                .read_to_end(&mut tail_buf)
                .ok()?;

            let head = String::from_utf8_lossy(&head_buf);
            let tail = String::from_utf8_lossy(strip_leading_utf8_continuations(&tail_buf));
            let mut out =
                String::with_capacity(head.len() + HEAD_TAIL_SEPARATOR.len() + tail.len());
            out.push_str(&head);
            out.push_str(HEAD_TAIL_SEPARATOR);
            out.push_str(&tail);
            Some(out)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};

    #[test]
    fn diagnoses_oom_java_mismatch_and_duplicate_nightclient() {
        let d1 = diagnose_log_text(
            "java.lang.UnsupportedClassVersionError: class file version 69.0",
            Some(1),
        );
        assert_eq!(d1.kind, CrashKind::UnsupportedJava { required_major: 25 });
        assert_eq!(d1.fix_action, Some(CrashFixAction::InstallAndUseJava { major: 25 }));

        let d2 = diagnose_log_text("java.lang.OutOfMemoryError: Java heap space", Some(1));
        assert_eq!(d2.kind, CrashKind::OutOfMemory);
        assert_eq!(d2.fix_action, Some(CrashFixAction::IncreaseMemory { target_mb: 6144 }));

        let d3 = diagnose_log_text(
            "Mod resolution failed: duplicate mod with same id 'nightclient'",
            Some(1),
        );
        assert_eq!(d3.kind, CrashKind::DuplicateNightClient);
        assert_eq!(d3.fix_action, Some(CrashFixAction::RemoveDuplicateNightClient));

        let d4 = diagnose_log_text(
            "Incompatible mods found!\n - Install fabric-api, any version.",
            Some(1),
        );
        assert_eq!(
            d4.fix_action,
            Some(CrashFixAction::InstallMod {
                mod_id: "fabric-api".into()
            })
        );
    }

    #[test]
    fn avoids_duplicate_nightclient_false_positives_and_matches_case_insensitively() {
        let false_pos_oom = "\
Command Line: -Dminecraft.launcher.brand=NightClientLauncher --versionType NightClient
[WARN] Duplicate entity UUID 1111-2222
java.lang.OutOfMemoryError: Java heap space";
        let d_oom = diagnose_log_text(false_pos_oom, Some(1));
        assert_eq!(d_oom.kind, CrashKind::OutOfMemory);

        let false_pos_other_mod = "\
Incompatible mods found!
net.fabricmc.loader.impl.discovery.ModResolutionException: Duplicate versions for mod ID 'sodium': [sodium 0.5.8 at /home/user/.local/share/NightClientLauncher/instances/pvp/mods/sodium-1.jar]";
        let d_other = diagnose_log_text(false_pos_other_mod, Some(1));
        assert_ne!(d_other.kind, CrashKind::DuplicateNightClient);

        let capitalized = "Duplicate versions for mod ID 'NightClient': [1.5.0, 1.4.0]";
        let d_cap = diagnose_log_text(capitalized, Some(1));
        assert_eq!(d_cap.kind, CrashKind::DuplicateNightClient);
        assert_eq!(d_cap.excerpt, vec![capitalized.to_string()]);

        let multiline = "Found duplicate mods:\n - Mod 'NightClient' (nightclient) 1.5.0";
        let d_multi = diagnose_log_text(multiline, Some(1));
        assert_eq!(d_multi.kind, CrashKind::DuplicateNightClient);
    }

    #[test]
    fn redacts_excerpt_and_does_not_duplicate_process_log_tail() {
        let dir = tempfile::tempdir().unwrap();
        let tail = "Launching --accessToken super_secret_tok_999\nERROR fatal startup failure";
        let diag = analyze_crash(dir.path(), SystemTime::now(), tail, Some(1));
        assert!(diag.log_path.is_none());
        assert_eq!(
            diag.excerpt
                .iter()
                .filter(|l| l.contains("fatal startup failure"))
                .count(),
            1
        );
        assert!(!diag.excerpt.iter().any(|l| l.contains("super_secret_tok_999")));
        assert!(!diag.redacted_log.contains("super_secret_tok_999"));

        let hs_err = "\
# SIGSEGV (0xb) at pc=0x00007f
Command Line: --accessToken eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.sig999888777
Authorization: Bearer raw_bearer_secret";
        let d_sec = diagnose_log_text(hs_err, Some(139));
        assert_eq!(d_sec.kind, CrashKind::GraphicsDriver);
        assert!(!d_sec.excerpt.iter().any(|l| l.contains("sig999888777")));
        assert!(!d_sec.excerpt.iter().any(|l| l.contains("raw_bearer_secret")));

        // Fallback last-N-lines path in extract_matching_lines must also stay redacted.
        let fallback_log = "Command Line: --accessToken raw_fallback_secret";
        let d_fb = diagnose_log_text(fallback_log, Some(1));
        assert!(!d_fb.excerpt.iter().any(|l| l.contains("raw_fallback_secret")));
        assert!(d_fb.excerpt.iter().any(|l| l.contains("[REDACTED]")));
    }

    #[test]
    fn preserves_header_for_large_hs_err_and_crash_reports_and_tails_latest_log() {
        let dir = tempfile::tempdir().unwrap();
        let before = SystemTime::now() - Duration::from_secs(5);
        let padding = "7f0000000000-7f0000001000 r-xp 00000000 08:01 1 /usr/lib/libfoo.so\n"
            .repeat(5000);
        assert!(padding.len() > MAX_READ_BYTES);

        // Large hs_err_pid*.log keeps top SIGSEGV header.
        let hs_path = dir.path().join("hs_err_pid42.log");
        fs::write(
            &hs_path,
            format!(
                "# A fatal error has been detected by the Java Runtime Environment:\n\
                 #  SIGSEGV (0xb) at pc=0x0\n\
                 # Problematic frame:\n\
                 # C  [libnvidia-glcore.so+0x1234]\n\
                 {padding}\n\
                 OS: Linux\n"
            ),
        )
        .unwrap();
        let d_hs = analyze_crash(dir.path(), before, "", Some(139));
        assert_eq!(d_hs.kind, CrashKind::GraphicsDriver);
        assert!(d_hs.redacted_log.contains("SIGSEGV"));
        assert!(d_hs.redacted_log.contains("OS: Linux"));
        assert!(d_hs.redacted_log.len() <= MAX_READ_BYTES + 64);

        // Large crash-*.txt keeps top MixinApplyError header.
        let crash_dir = dir.path().join("crash-reports");
        fs::create_dir_all(&crash_dir).unwrap();
        fs::write(
            crash_dir.join("crash-2026-01-01-client.txt"),
            format!(
                "---- Minecraft Crash Report ----\n\
                 org.spongepowered.asm.mixin.transformer.throwables.MixinTransformerError: \
                 MixinApplyError from mod brokenmod\n\
                 -- System Details --\n\
                 {padding}\n"
            ),
        )
        .unwrap();
        let d_cr = analyze_crash(dir.path(), before, "", Some(1));
        assert_eq!(
            d_cr.kind,
            CrashKind::MixinConflict {
                culprit: Some("brokenmod".to_string())
            }
        );

        // Large logs/latest.log keeps the tail where the crash occurred.
        let logs_dir = dir.path().join("logs");
        fs::create_dir_all(&logs_dir).unwrap();
        let latest = logs_dir.join("latest.log");
        fs::write(
            &latest,
            format!("{padding}\njava.lang.OutOfMemoryError: Java heap space\n"),
        )
        .unwrap();
        let tail_text = read_bounded(&latest, ReadMode::Tail).unwrap();
        assert!(tail_text.contains("java.lang.OutOfMemoryError"));
        assert!(tail_text.len() <= MAX_READ_BYTES + 4);
    }

    #[tokio::test]
    async fn upload_to_mclogs_checks_http_status_and_honors_cancel_during_body_read() {
        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();

        // 1. Non-2xx status returns NetError::HttpStatus instead of JSON decode error.
        let listener_err = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr_err = listener_err.local_addr().unwrap();
        let srv_err = tokio::spawn(async move {
            if let Ok((mut sock, _)) = listener_err.accept().await {
                let mut req_buf = [0u8; 1024];
                let _ = sock.read(&mut req_buf).await;
                let body = "<html>502 Bad Gateway</html>";
                let resp = format!(
                    "HTTP/1.1 502 Bad Gateway\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                    body.len()
                );
                let _ = sock.write_all(resp.as_bytes()).await;
                let _ = sock.shutdown().await;
            }
        });
        let cancel = CancellationToken::new();
        let err = upload_to_mclogs_url(&net, &format!("http://{addr_err}/1/log"), "log", &cancel)
            .await
            .unwrap_err();
        assert!(matches!(err, NetError::HttpStatus { status: 502, .. }));
        let _ = srv_err.await;

        // 2. Stalled response body honors cancellation immediately.
        let listener_stall = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr_stall = listener_stall.local_addr().unwrap();
        let headers_sent = std::sync::Arc::new(tokio::sync::Notify::new());
        let headers_sent_srv = headers_sent.clone();
        let release = std::sync::Arc::new(tokio::sync::Notify::new());
        let release_srv = release.clone();
        let srv_stall = tokio::spawn(async move {
            if let Ok((mut sock, _)) = listener_stall.accept().await {
                let mut req_buf = [0u8; 1024];
                let _ = sock.read(&mut req_buf).await;
                let headers = "HTTP/1.1 200 OK\r\nContent-Length: 1024\r\n\r\n";
                let _ = sock.write_all(headers.as_bytes()).await;
                let _ = sock.flush().await;
                headers_sent_srv.notify_one();
                release_srv.notified().await;
            }
        });
        let cancel_stall = CancellationToken::new();
        let cancel_trigger = cancel_stall.clone();
        tokio::spawn(async move {
            headers_sent.notified().await;
            tokio::time::sleep(Duration::from_millis(10)).await;
            cancel_trigger.cancel();
        });
        let res = upload_to_mclogs_url(
            &net,
            &format!("http://{addr_stall}/1/log"),
            "log",
            &cancel_stall,
        )
        .await;
        release.notify_one();
        let _ = srv_stall.await;
        assert!(matches!(res, Err(NetError::Cancelled)));
    }
}
