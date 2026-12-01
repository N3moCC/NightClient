use serde_json::json;
use std::io::{self, Read, Write};
#[cfg(any(unix, test))]
use std::path::PathBuf;
use std::sync::{Arc, Condvar, Mutex};
use std::thread::{self, JoinHandle};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

pub const APPLICATION_ID: &str = "1577324664944984135";
pub const GITHUB_URL: &str = "https://github.com/N3moCC/NightClient";
pub const DISCORD_URL: &str = "https://discord.gg/GenCYdp7NX";
pub const LARGE_IMAGE_URL: &str =
    "https://raw.githubusercontent.com/N3moCC/NightClient/main/assets/nightclient-logo.png";

const OP_HANDSHAKE: u32 = 0;
const OP_FRAME: u32 = 1;
const OP_CLOSE: u32 = 2;
const OP_PING: u32 = 3;
const OP_PONG: u32 = 4;

const MAX_FRAME_BYTES: usize = 1024 * 1024;
const RECONNECT_BACKOFF: Duration = Duration::from_secs(10);
const MIN_UPDATE_INTERVAL: Duration = Duration::from_secs(4);

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LauncherPresence {
    pub details: String,
    pub state: String,
    pub large_text: String,
    pub start_timestamp_sec: Option<u64>,
}

struct SharedState {
    desired: Option<LauncherPresence>,
    shutdown: bool,
}

pub struct DiscordRpcHandle {
    shared: Arc<(Mutex<SharedState>, Condvar)>,
    worker: Option<JoinHandle<()>>,
    session_start_sec: u64,
}

impl DiscordRpcHandle {
    pub fn spawn(initial: Option<LauncherPresence>) -> Self {
        let session_start_sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let shared = Arc::new((
            Mutex::new(SharedState {
                desired: initial,
                shutdown: false,
            }),
            Condvar::new(),
        ));
        let worker_shared = Arc::clone(&shared);
        let worker = thread::Builder::new()
            .name("nightclient-launcher-rpc".to_string())
            .spawn(move || run_worker(worker_shared))
            .ok();
        Self {
            shared,
            worker,
            session_start_sec,
        }
    }

    pub fn session_start_sec(&self) -> u64 {
        self.session_start_sec
    }

    pub fn update(&self, presence: Option<LauncherPresence>) {
        let (lock, cvar) = &*self.shared;
        if let Ok(mut guard) = lock.lock()
            && guard.desired != presence
        {
            guard.desired = presence;
            cvar.notify_all();
        }
    }
}

impl Drop for DiscordRpcHandle {
    fn drop(&mut self) {
        {
            let (lock, cvar) = &*self.shared;
            if let Ok(mut guard) = lock.lock() {
                guard.desired = None;
                guard.shutdown = true;
                cvar.notify_all();
            }
        }
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

fn run_worker(shared: Arc<(Mutex<SharedState>, Condvar)>) {
    let mut ipc: Option<IpcConnection> = None;
    let mut last_sent: Option<LauncherPresence> = None;
    let mut last_send_at = Instant::now() - MIN_UPDATE_INTERVAL;
    let mut next_connect_at = Instant::now();

    loop {
        let (desired, shutdown) = {
            let (lock, _) = &*shared;
            match lock.lock() {
                Ok(g) => (g.desired.clone(), g.shutdown),
                Err(_) => return,
            }
        };

        if shutdown {
            if let Some(mut conn) = ipc.take() {
                let _ = conn.clear_activity();
                conn.close();
            }
            return;
        }

        let Some(target) = desired else {
            if let Some(mut conn) = ipc.take() {
                let _ = conn.clear_activity();
                conn.close();
            }
            last_sent = None;
            wait_shared(&shared, Duration::from_secs(5));
            continue;
        };

        if ipc.is_none() {
            let now = Instant::now();
            if now < next_connect_at {
                let rem = next_connect_at.saturating_duration_since(now);
                wait_shared(&shared, rem.min(Duration::from_secs(2)));
                continue;
            }
            match IpcConnection::connect(APPLICATION_ID) {
                Ok(conn) => {
                    ipc = Some(conn);
                    last_sent = None;
                    last_send_at = Instant::now() - MIN_UPDATE_INTERVAL;
                }
                Err(_) => {
                    next_connect_at = Instant::now() + RECONNECT_BACKOFF;
                    wait_shared(&shared, RECONNECT_BACKOFF);
                    continue;
                }
            }
        }

        if let Some(conn) = ipc.as_mut() {
            if last_sent.as_ref() != Some(&target) {
                let elapsed = last_send_at.elapsed();
                if last_sent.is_some() && elapsed < MIN_UPDATE_INTERVAL {
                    wait_shared(&shared, MIN_UPDATE_INTERVAL - elapsed);
                    continue;
                }
                if conn.set_activity(&target).is_ok() {
                    last_sent = Some(target);
                    last_send_at = Instant::now();
                } else {
                    if let Some(c) = ipc.take() {
                        c.close();
                    }
                    last_sent = None;
                    next_connect_at = Instant::now() + RECONNECT_BACKOFF;
                }
            } else {
                wait_shared(&shared, Duration::from_secs(2));
            }
        }
    }
}

fn wait_shared(shared: &Arc<(Mutex<SharedState>, Condvar)>, dur: Duration) {
    let (lock, cvar) = &**shared;
    if let Ok(guard) = lock.lock() {
        if guard.shutdown {
            return;
        }
        let _ = cvar.wait_timeout(guard, dur);
    }
}

pub fn encode_frame(opcode: u32, json_payload: &str) -> Vec<u8> {
    let body = json_payload.as_bytes();
    let mut out = Vec::with_capacity(8 + body.len());
    out.extend_from_slice(&opcode.to_le_bytes());
    out.extend_from_slice(&(body.len() as u32).to_le_bytes());
    out.extend_from_slice(body);
    out
}

pub fn sanitize_field(value: &str) -> String {
    let cleaned = value.replace(['\r', '\n'], " ");
    let trimmed = cleaned.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    if trimmed.chars().count() == 1 {
        return format!("{trimmed} ");
    }
    trim_to_utf8_bytes(trimmed, 128)
}

fn trim_to_utf8_bytes(value: &str, max_bytes: usize) -> String {
    if value.len() <= max_bytes {
        return value.to_string();
    }
    let budget = max_bytes.saturating_sub(3);
    let mut out = String::with_capacity(max_bytes);
    for ch in value.chars() {
        if out.len() + ch.len_utf8() > budget {
            break;
        }
        out.push(ch);
    }
    if max_bytes >= 3 {
        out.push_str("...");
    }
    out
}

pub fn build_activity_payload(
    pid: u32,
    presence: Option<&LauncherPresence>,
    nonce: &str,
) -> String {
    let args = match presence {
        Some(p) => {
            let mut activity = serde_json::Map::new();
            let details = sanitize_field(&p.details);
            if !details.is_empty() {
                activity.insert("details".to_string(), json!(details));
            }
            let state = sanitize_field(&p.state);
            if !state.is_empty() {
                activity.insert("state".to_string(), json!(state));
            }
            if let Some(start) = p.start_timestamp_sec
                && start > 0
            {
                activity.insert("timestamps".to_string(), json!({ "start": start }));
            }
            let large_text = sanitize_field(&p.large_text);
            let mut assets = serde_json::Map::new();
            assets.insert("large_image".to_string(), json!(LARGE_IMAGE_URL));
            if !large_text.is_empty() {
                assets.insert("large_text".to_string(), json!(large_text));
            }
            activity.insert("assets".to_string(), serde_json::Value::Object(assets));
            activity.insert(
                "buttons".to_string(),
                json!([
                    { "label": "GitHub", "url": GITHUB_URL },
                    { "label": "Discord", "url": DISCORD_URL }
                ]),
            );
            json!({
                "pid": pid,
                "activity": serde_json::Value::Object(activity)
            })
        }
        None => json!({ "pid": pid, "activity": serde_json::Value::Null }),
    };

    json!({
        "cmd": "SET_ACTIVITY",
        "args": args,
        "nonce": nonce
    })
    .to_string()
}

#[cfg(any(unix, test))]
pub fn discover_unix_socket_candidates(
    xdg_runtime_dir: Option<&str>,
    tmpdir: Option<&str>,
    tmp: Option<&str>,
    temp: Option<&str>,
) -> Vec<PathBuf> {
    let mut dirs: Vec<PathBuf> = Vec::new();
    let mut push_unique = |p: PathBuf| {
        if !dirs.contains(&p) {
            dirs.push(p);
        }
    };

    if let Some(xdg) = xdg_runtime_dir.map(str::trim).filter(|s| !s.is_empty()) {
        let base = PathBuf::from(xdg);
        push_unique(base.clone());
        push_unique(base.join("app").join("com.discordapp.Discord"));
        push_unique(base.join("app").join("com.discordapp.DiscordCanary"));
        push_unique(base.join("app").join("com.discordapp.DiscordPTB"));
        push_unique(base.join("snap.discord"));
        push_unique(
            base.join(".flatpak")
                .join("com.discordapp.Discord")
                .join("xdg-run"),
        );
    }
    for dir in [tmpdir, tmp, temp].into_iter().flatten() {
        let trimmed = dir.trim();
        if !trimmed.is_empty() {
            push_unique(PathBuf::from(trimmed));
        }
    }
    push_unique(PathBuf::from("/tmp"));

    let mut out = Vec::with_capacity(dirs.len() * 10);
    for dir in dirs {
        for idx in 0..10 {
            out.push(dir.join(format!("discord-ipc-{idx}")));
        }
    }
    out
}

#[cfg(unix)]
type PlatformStream = std::os::unix::net::UnixStream;

#[cfg(windows)]
type PlatformStream = std::fs::File;

struct IpcConnection {
    stream: PlatformStream,
}

impl IpcConnection {
    fn connect(client_id: &str) -> io::Result<Self> {
        let stream = open_platform_stream()?;
        let mut conn = Self { stream };
        let handshake = json!({ "v": 1, "client_id": client_id }).to_string();
        conn.send_frame(OP_HANDSHAKE, &handshake)?;
        let (op, body) = conn.read_frame()?;
        if op == OP_CLOSE {
            return Err(io::Error::new(
                io::ErrorKind::ConnectionReset,
                "Discord IPC closed during handshake",
            ));
        }
        if op == OP_FRAME
            && let Ok(val) = serde_json::from_str::<serde_json::Value>(&body)
            && val.get("evt").and_then(|v| v.as_str()) == Some("ERROR")
        {
            return Err(io::Error::other("Discord IPC handshake rejected"));
        }
        Ok(conn)
    }

    fn set_activity(&mut self, presence: &LauncherPresence) -> io::Result<()> {
        let nonce = uuid::Uuid::new_v4().to_string();
        let payload = build_activity_payload(std::process::id(), Some(presence), &nonce);
        self.send_frame(OP_FRAME, &payload)?;
        self.drain_response()
    }

    fn clear_activity(&mut self) -> io::Result<()> {
        let nonce = uuid::Uuid::new_v4().to_string();
        let payload = build_activity_payload(std::process::id(), None, &nonce);
        self.send_frame(OP_FRAME, &payload)?;
        #[cfg(unix)]
        {
            let _ = self.drain_response();
        }
        Ok(())
    }

    fn drain_response(&mut self) -> io::Result<()> {
        match self.read_frame() {
            Ok((OP_PING, body)) => {
                self.send_frame(OP_PONG, &body)?;
                Ok(())
            }
            Ok((OP_CLOSE, _)) => Err(io::Error::new(
                io::ErrorKind::ConnectionReset,
                "Discord IPC closed",
            )),
            Ok(_) => Ok(()),
            Err(e)
                if e.kind() == io::ErrorKind::WouldBlock
                    || e.kind() == io::ErrorKind::TimedOut =>
            {
                Ok(())
            }
            Err(e) => Err(e),
        }
    }

    fn close(mut self) {
        let _ = self.send_frame(OP_CLOSE, "{}");
    }

    fn send_frame(&mut self, opcode: u32, payload: &str) -> io::Result<()> {
        let bytes = encode_frame(opcode, payload);
        self.stream.write_all(&bytes)?;
        self.stream.flush()
    }

    fn read_frame(&mut self) -> io::Result<(u32, String)> {
        let mut header = [0u8; 8];
        self.stream.read_exact(&mut header)?;
        let opcode = u32::from_le_bytes([header[0], header[1], header[2], header[3]]);
        let len = u32::from_le_bytes([header[4], header[5], header[6], header[7]]) as usize;
        if len > MAX_FRAME_BYTES {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "Discord IPC frame too large",
            ));
        }
        let mut body = vec![0u8; len];
        if len > 0 {
            self.stream.read_exact(&mut body)?;
        }
        Ok((opcode, String::from_utf8_lossy(&body).into_owned()))
    }
}

#[cfg(unix)]
fn open_platform_stream() -> io::Result<PlatformStream> {
    let xdg = std::env::var("XDG_RUNTIME_DIR").ok();
    let tmpdir = std::env::var("TMPDIR").ok();
    let tmp = std::env::var("TMP").ok();
    let temp = std::env::var("TEMP").ok();
    let candidates = discover_unix_socket_candidates(
        xdg.as_deref(),
        tmpdir.as_deref(),
        tmp.as_deref(),
        temp.as_deref(),
    );
    for path in candidates {
        if !path.exists() {
            continue;
        }
        if let Ok(stream) = std::os::unix::net::UnixStream::connect(&path) {
            let _ = stream.set_read_timeout(Some(Duration::from_secs(2)));
            let _ = stream.set_write_timeout(Some(Duration::from_secs(2)));
            return Ok(stream);
        }
    }
    Err(io::Error::new(
        io::ErrorKind::NotFound,
        "No Discord IPC Unix socket found",
    ))
}

#[cfg(windows)]
fn open_platform_stream() -> io::Result<PlatformStream> {
    use std::fs::OpenOptions;
    for idx in 0..10 {
        let pipe = format!(r"\\.\pipe\discord-ipc-{idx}");
        if let Ok(file) = OpenOptions::new().read(true).write(true).open(&pipe) {
            return Ok(file);
        }
    }
    Err(io::Error::new(
        io::ErrorKind::NotFound,
        "No Discord IPC named pipe found",
    ))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encodes_little_endian_ipc_frame() {
        let payload = r#"{"v":1}"#;
        let frame = encode_frame(OP_HANDSHAKE, payload);
        assert_eq!(&frame[0..4], &0u32.to_le_bytes());
        assert_eq!(&frame[4..8], &(payload.len() as u32).to_le_bytes());
        assert_eq!(&frame[8..], payload.as_bytes());
    }

    #[test]
    fn builds_activity_with_github_and_discord_buttons() {
        let presence = LauncherPresence {
            details: "NightClient Launcher".to_string(),
            state: "Browsing instances".to_string(),
            large_text: "NightClient Launcher v1.5.0".to_string(),
            start_timestamp_sec: Some(1_700_000_000),
        };
        let raw = build_activity_payload(4321, Some(&presence), "nonce-1");
        let parsed: serde_json::Value = serde_json::from_str(&raw).unwrap();
        assert_eq!(parsed["cmd"], "SET_ACTIVITY");
        assert_eq!(parsed["args"]["pid"], 4321);
        assert_eq!(parsed["args"]["activity"]["details"], "NightClient Launcher");
        assert_eq!(parsed["args"]["activity"]["state"], "Browsing instances");
        assert_eq!(parsed["args"]["activity"]["timestamps"]["start"], 1_700_000_000);
        assert_eq!(
            parsed["args"]["activity"]["assets"]["large_image"],
            LARGE_IMAGE_URL
        );
        let buttons = parsed["args"]["activity"]["buttons"].as_array().unwrap();
        assert_eq!(buttons.len(), 2);
        assert_eq!(buttons[0]["label"], "GitHub");
        assert_eq!(buttons[0]["url"], GITHUB_URL);
        assert_eq!(buttons[1]["label"], "Discord");
        assert_eq!(buttons[1]["url"], DISCORD_URL);

        let cleared_raw = build_activity_payload(4321, None, "nonce-2");
        let cleared: serde_json::Value = serde_json::from_str(&cleared_raw).unwrap();
        assert_eq!(cleared["args"]["activity"], serde_json::Value::Null);
    }

    #[test]
    fn discovers_flatpak_snap_and_tmpdir_sockets() {
        let list = discover_unix_socket_candidates(
            Some("/run/user/1000"),
            Some("/var/folders/tmp"),
            None,
            None,
        );
        assert!(list.contains(&PathBuf::from("/run/user/1000/discord-ipc-0")));
        assert!(list.contains(&PathBuf::from(
            "/run/user/1000/app/com.discordapp.Discord/discord-ipc-0"
        )));
        assert!(list.contains(&PathBuf::from(
            "/run/user/1000/snap.discord/discord-ipc-0"
        )));
        assert!(list.contains(&PathBuf::from("/var/folders/tmp/discord-ipc-0")));
        assert!(list.contains(&PathBuf::from("/tmp/discord-ipc-9")));
    }

    #[test]
    fn sanitizes_cyrillic_and_single_char_fields() {
        assert_eq!(sanitize_field("a"), "a ");
        let long = "Кириллица для проверки обрезки байт ".repeat(6);
        let out = sanitize_field(&long);
        assert!(out.len() <= 128);
        assert!(out.ends_with("..."));
    }
}
