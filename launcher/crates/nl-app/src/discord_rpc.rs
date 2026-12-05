use serde_json::json;
use std::io;
#[cfg(unix)]
use std::io::{Read, Write};
#[cfg(any(unix, test))]
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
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
const DISCONNECT_RETRY_DELAY: Duration = Duration::from_secs(2);
const MIN_UPDATE_INTERVAL: Duration = Duration::from_secs(4);
const IPC_IO_TIMEOUT: Duration = Duration::from_secs(2);
const SHUTDOWN_IO_TIMEOUT: Duration = Duration::from_millis(250);
const IO_POLL_SLICE: Duration = Duration::from_millis(50);

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LauncherPresence {
    pub details: String,
    pub state: String,
    pub large_text: String,
    pub start_timestamp_sec: Option<u64>,
}

struct SharedState {
    desired: Option<LauncherPresence>,
    revision: u64,
    shutdown: bool,
}

pub struct DiscordRpcHandle {
    shared: Arc<(Mutex<SharedState>, Condvar)>,
    shutdown: Arc<AtomicBool>,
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
                revision: 0,
                shutdown: false,
            }),
            Condvar::new(),
        ));
        let shutdown = Arc::new(AtomicBool::new(false));
        let worker_shared = Arc::clone(&shared);
        let worker_shutdown = Arc::clone(&shutdown);
        let worker = thread::Builder::new()
            .name("nightclient-launcher-rpc".to_string())
            .spawn(move || run_worker(worker_shared, worker_shutdown))
            .ok();
        Self {
            shared,
            shutdown,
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
            guard.revision = guard.revision.wrapping_add(1);
            cvar.notify_all();
        }
    }
}

impl Drop for DiscordRpcHandle {
    fn drop(&mut self) {
        self.shutdown.store(true, Ordering::Release);
        {
            let (lock, cvar) = &*self.shared;
            if let Ok(mut guard) = lock.lock() {
                guard.desired = None;
                guard.revision = guard.revision.wrapping_add(1);
                guard.shutdown = true;
                cvar.notify_all();
            }
        }
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

fn run_worker(shared: Arc<(Mutex<SharedState>, Condvar)>, shutdown_flag: Arc<AtomicBool>) {
    let mut ipc: Option<IpcConnection> = None;
    let mut last_sent: Option<LauncherPresence> = None;
    let mut last_send_at = Instant::now() - MIN_UPDATE_INTERVAL;
    let mut next_connect_at = Instant::now();

    loop {
        let (desired, observed_rev, shutdown) = {
            let (lock, _) = &*shared;
            match lock.lock() {
                Ok(g) => (g.desired.clone(), g.revision, g.shutdown),
                Err(_) => return,
            }
        };

        if shutdown || shutdown_flag.load(Ordering::Acquire) {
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
            wait_shared(&shared, observed_rev, Duration::from_secs(5));
            continue;
        };

        if ipc.is_none() {
            let now = Instant::now();
            if now < next_connect_at {
                let rem = next_connect_at.saturating_duration_since(now);
                wait_shared(&shared, observed_rev, rem.min(Duration::from_secs(2)));
                continue;
            }
            match IpcConnection::connect(APPLICATION_ID, &shutdown_flag) {
                Ok(conn) => {
                    ipc = Some(conn);
                    last_sent = None;
                    last_send_at = Instant::now() - MIN_UPDATE_INTERVAL;
                }
                Err(_) => {
                    if shutdown_flag.load(Ordering::Acquire) {
                        return;
                    }
                    next_connect_at = Instant::now() + RECONNECT_BACKOFF;
                    wait_shared(&shared, observed_rev, RECONNECT_BACKOFF);
                    continue;
                }
            }
        }

        if let Some(conn) = ipc.as_mut() {
            if last_sent.as_ref() != Some(&target) {
                let elapsed = last_send_at.elapsed();
                if last_sent.is_some() && elapsed < MIN_UPDATE_INTERVAL {
                    wait_shared(&shared, observed_rev, MIN_UPDATE_INTERVAL - elapsed);
                    continue;
                }
                if conn.set_activity(&target, &shutdown_flag).is_ok() {
                    last_sent = Some(target);
                    last_send_at = Instant::now();
                } else {
                    if let Some(c) = ipc.take() {
                        c.close();
                    }
                    last_sent = None;
                    next_connect_at = Instant::now() + RECONNECT_BACKOFF;
                }
            } else if conn.poll_idle(&shutdown_flag).is_err() {
                if let Some(c) = ipc.take() {
                    c.close();
                }
                last_sent = None;
                next_connect_at = Instant::now() + DISCONNECT_RETRY_DELAY;
            } else {
                wait_shared(&shared, observed_rev, Duration::from_secs(2));
            }
        }
    }
}

fn wait_shared(
    shared: &Arc<(Mutex<SharedState>, Condvar)>,
    observed_rev: u64,
    dur: Duration,
) {
    let (lock, cvar) = &**shared;
    if let Ok(mut guard) = lock.lock() {
        let deadline = Instant::now() + dur;
        while !guard.shutdown && guard.revision == observed_rev {
            let Some(remaining) = deadline.checked_duration_since(Instant::now()) else {
                break;
            };
            let (next_guard, result) = match cvar.wait_timeout(guard, remaining) {
                Ok(pair) => pair,
                Err(_) => return,
            };
            guard = next_guard;
            if result.timed_out() {
                break;
            }
        }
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
type PlatformStream = win32_pipe::WinPipe;

struct IpcConnection {
    stream: PlatformStream,
}

impl IpcConnection {
    fn connect(client_id: &str, cancel: &AtomicBool) -> io::Result<Self> {
        connect_platform(client_id, cancel)
    }

    fn try_handshake(
        stream: PlatformStream,
        client_id: &str,
        cancel: &AtomicBool,
    ) -> io::Result<Self> {
        let mut conn = Self { stream };
        let handshake = json!({ "v": 1, "client_id": client_id }).to_string();
        conn.send_frame_timeout(OP_HANDSHAKE, &handshake, IPC_IO_TIMEOUT, Some(cancel))?;
        let deadline = Instant::now() + IPC_IO_TIMEOUT;
        for _ in 0..8 {
            let remaining = remaining_or_timeout(deadline, "Discord IPC handshake timed out")?;
            let (op, body) = conn.read_frame_timeout(remaining, Some(cancel))?;
            match op {
                OP_PING => {
                    let pong_rem =
                        remaining_or_timeout(deadline, "Discord IPC handshake timed out")?;
                    conn.send_frame_timeout(OP_PONG, &body, pong_rem, Some(cancel))?;
                }
                OP_PONG => {}
                OP_CLOSE => {
                    return Err(io::Error::new(
                        io::ErrorKind::ConnectionReset,
                        "Discord IPC closed during handshake",
                    ));
                }
                OP_FRAME => {
                    if let Ok(val) = serde_json::from_str::<serde_json::Value>(&body)
                        && val.get("evt").and_then(|v| v.as_str()) == Some("ERROR")
                    {
                        return Err(io::Error::other("Discord IPC handshake rejected"));
                    }
                    return Ok(conn);
                }
                _ => return Ok(conn),
            }
        }
        Err(io::Error::other("Discord IPC handshake did not complete"))
    }

    fn set_activity(&mut self, presence: &LauncherPresence, cancel: &AtomicBool) -> io::Result<()> {
        let nonce = uuid::Uuid::new_v4().to_string();
        let payload = build_activity_payload(std::process::id(), Some(presence), &nonce);
        self.send_frame_timeout(OP_FRAME, &payload, IPC_IO_TIMEOUT, Some(cancel))?;
        self.drain_response(Some(&nonce), IPC_IO_TIMEOUT, Some(cancel))
    }

    fn clear_activity(&mut self) -> io::Result<()> {
        let nonce = uuid::Uuid::new_v4().to_string();
        let payload = build_activity_payload(std::process::id(), None, &nonce);
        self.send_frame_timeout(OP_FRAME, &payload, SHUTDOWN_IO_TIMEOUT, None)?;
        let _ = self.drain_response(Some(&nonce), SHUTDOWN_IO_TIMEOUT, None);
        Ok(())
    }

    fn drain_response(
        &mut self,
        expected_nonce: Option<&str>,
        timeout: Duration,
        cancel: Option<&AtomicBool>,
    ) -> io::Result<()> {
        let deadline = Instant::now() + timeout;
        for _ in 0..16 {
            let Some(remaining) = deadline
                .checked_duration_since(Instant::now())
                .filter(|d| !d.is_zero())
            else {
                return Ok(());
            };
            match self.read_frame_timeout(remaining, cancel) {
                Ok((OP_PING, body)) => {
                    let pong_rem = deadline
                        .checked_duration_since(Instant::now())
                        .filter(|d| !d.is_zero())
                        .unwrap_or(SHUTDOWN_IO_TIMEOUT);
                    self.send_frame_timeout(OP_PONG, &body, pong_rem, cancel)?;
                }
                Ok((OP_PONG, _)) => {}
                Ok((OP_CLOSE, _)) => {
                    return Err(io::Error::new(
                        io::ErrorKind::ConnectionReset,
                        "Discord IPC closed",
                    ));
                }
                Ok((OP_FRAME, body)) => {
                    if let Some(nonce) = expected_nonce
                        && let Ok(val) = serde_json::from_str::<serde_json::Value>(&body)
                        && val.get("nonce").and_then(|v| v.as_str()) != Some(nonce)
                    {
                        continue;
                    }
                    return Ok(());
                }
                Ok(_) => return Ok(()),
                Err(e)
                    if e.kind() == io::ErrorKind::WouldBlock
                        || e.kind() == io::ErrorKind::TimedOut =>
                {
                    return Ok(());
                }
                Err(e) => return Err(e),
            }
        }
        Ok(())
    }

    fn poll_idle(&mut self, cancel: &AtomicBool) -> io::Result<()> {
        for _ in 0..16 {
            match self.try_read_frame_nonblocking(cancel)? {
                None => return Ok(()),
                Some((OP_PING, body)) => {
                    self.send_frame_timeout(OP_PONG, &body, IPC_IO_TIMEOUT, Some(cancel))?;
                }
                Some((OP_CLOSE, _)) => {
                    return Err(io::Error::new(
                        io::ErrorKind::ConnectionReset,
                        "Discord IPC closed",
                    ));
                }
                Some(_) => {}
            }
        }
        Ok(())
    }

    fn close(mut self) {
        let _ = self.send_frame_timeout(OP_CLOSE, "{}", SHUTDOWN_IO_TIMEOUT, None);
    }

    fn send_frame_timeout(
        &mut self,
        opcode: u32,
        payload: &str,
        timeout: Duration,
        cancel: Option<&AtomicBool>,
    ) -> io::Result<()> {
        let bytes = encode_frame(opcode, payload);
        write_all_timeout(&mut self.stream, &bytes, timeout, cancel)
    }

    fn read_frame_timeout(
        &mut self,
        timeout: Duration,
        cancel: Option<&AtomicBool>,
    ) -> io::Result<(u32, String)> {
        self.finish_read_frame([0u8; 8], 0, timeout, cancel)
    }

    fn finish_read_frame(
        &mut self,
        mut header: [u8; 8],
        header_read: usize,
        timeout: Duration,
        cancel: Option<&AtomicBool>,
    ) -> io::Result<(u32, String)> {
        let deadline = Instant::now() + timeout;
        if header_read < header.len() {
            let remaining = remaining_or_timeout(deadline, "Discord IPC read timed out")?;
            read_exact_timeout(
                &mut self.stream,
                &mut header[header_read..],
                remaining,
                cancel,
                header_read > 0,
            )?;
        }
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
            let remaining =
                remaining_or_timeout(deadline, "Truncated Discord IPC frame").map_err(|_| {
                    io::Error::new(io::ErrorKind::UnexpectedEof, "Truncated Discord IPC frame")
                })?;
            read_exact_timeout(&mut self.stream, &mut body, remaining, cancel, true)?;
        }
        Ok((opcode, String::from_utf8_lossy(&body).into_owned()))
    }

    #[cfg(unix)]
    fn try_read_frame_nonblocking(
        &mut self,
        cancel: &AtomicBool,
    ) -> io::Result<Option<(u32, String)>> {
        let mut header = [0u8; 8];
        self.stream.set_nonblocking(true)?;
        let first_read = loop {
            match self.stream.read(&mut header) {
                Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
                other => break other,
            }
        };
        let restore_res = self.stream.set_nonblocking(false);
        match first_read {
            Ok(0) => Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "Discord IPC socket closed",
            )),
            Ok(n) => {
                restore_res?;
                self.finish_read_frame(header, n, IPC_IO_TIMEOUT, Some(cancel))
                    .map(Some)
            }
            Err(e) if e.kind() == io::ErrorKind::WouldBlock => {
                restore_res?;
                Ok(None)
            }
            Err(e) => Err(e),
        }
    }

    #[cfg(windows)]
    fn try_read_frame_nonblocking(
        &mut self,
        cancel: &AtomicBool,
    ) -> io::Result<Option<(u32, String)>> {
        if self.stream.peek_available()? == 0 {
            return Ok(None);
        }
        self.read_frame_timeout(IPC_IO_TIMEOUT, Some(cancel))
            .map(Some)
    }
}

fn remaining_or_timeout(deadline: Instant, msg: &'static str) -> io::Result<Duration> {
    deadline
        .checked_duration_since(Instant::now())
        .filter(|d| !d.is_zero())
        .ok_or_else(|| io::Error::new(io::ErrorKind::TimedOut, msg))
}

fn timeout_error(partial: bool) -> io::Error {
    if partial {
        io::Error::new(io::ErrorKind::UnexpectedEof, "Truncated Discord IPC frame")
    } else {
        io::Error::new(io::ErrorKind::TimedOut, "Discord IPC read timed out")
    }
}

#[cfg(unix)]
fn read_exact_timeout(
    stream: &mut PlatformStream,
    buf: &mut [u8],
    timeout: Duration,
    cancel: Option<&AtomicBool>,
    partial_started: bool,
) -> io::Result<()> {
    let deadline = Instant::now() + timeout;
    let mut offset = 0;
    while offset < buf.len() {
        if cancel.is_some_and(|flag| flag.load(Ordering::Acquire)) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC cancelled for shutdown",
            ));
        }
        let Some(remaining) = deadline
            .checked_duration_since(Instant::now())
            .filter(|d| !d.is_zero())
        else {
            return Err(timeout_error(partial_started || offset > 0));
        };
        let slice = remaining.clamp(Duration::from_millis(1), IO_POLL_SLICE);
        let _ = stream.set_read_timeout(Some(slice));
        match stream.read(&mut buf[offset..]) {
            Ok(0) => {
                return Err(io::Error::new(
                    io::ErrorKind::UnexpectedEof,
                    "Discord IPC socket closed",
                ));
            }
            Ok(n) => offset += n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e)
                if e.kind() == io::ErrorKind::WouldBlock || e.kind() == io::ErrorKind::TimedOut =>
            {
                continue;
            }
            Err(e) => return Err(e),
        }
    }
    Ok(())
}

#[cfg(unix)]
fn write_all_timeout(
    stream: &mut PlatformStream,
    buf: &[u8],
    timeout: Duration,
    cancel: Option<&AtomicBool>,
) -> io::Result<()> {
    let deadline = Instant::now() + timeout;
    let mut offset = 0;
    while offset < buf.len() {
        if cancel.is_some_and(|flag| flag.load(Ordering::Acquire)) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC cancelled for shutdown",
            ));
        }
        let Some(remaining) = deadline
            .checked_duration_since(Instant::now())
            .filter(|d| !d.is_zero())
        else {
            return Err(io::Error::new(
                io::ErrorKind::TimedOut,
                "Discord IPC write timed out",
            ));
        };
        let slice = remaining.clamp(Duration::from_millis(1), IO_POLL_SLICE);
        let _ = stream.set_write_timeout(Some(slice));
        match stream.write(&buf[offset..]) {
            Ok(0) => {
                return Err(io::Error::new(
                    io::ErrorKind::WriteZero,
                    "Discord IPC socket write returned 0",
                ));
            }
            Ok(n) => offset += n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e)
                if e.kind() == io::ErrorKind::WouldBlock || e.kind() == io::ErrorKind::TimedOut =>
            {
                continue;
            }
            Err(e) => return Err(e),
        }
    }
    stream.flush()
}

#[cfg(unix)]
fn connect_platform(client_id: &str, cancel: &AtomicBool) -> io::Result<IpcConnection> {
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
    connect_unix_candidates(&candidates, client_id, cancel)
}

#[cfg(unix)]
fn connect_unix_candidates(
    candidates: &[PathBuf],
    client_id: &str,
    cancel: &AtomicBool,
) -> io::Result<IpcConnection> {
    let mut last_err = None;
    for path in candidates {
        if cancel.load(Ordering::Acquire) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC connect cancelled",
            ));
        }
        if !path.exists() {
            continue;
        }
        match std::os::unix::net::UnixStream::connect(path) {
            Ok(stream) => {
                let _ = stream.set_read_timeout(Some(IO_POLL_SLICE));
                let _ = stream.set_write_timeout(Some(IO_POLL_SLICE));
                match IpcConnection::try_handshake(stream, client_id, cancel) {
                    Ok(conn) => return Ok(conn),
                    Err(err) => {
                        if cancel.load(Ordering::Acquire) {
                            return Err(err);
                        }
                        last_err = Some(err);
                    }
                }
            }
            Err(err) => {
                last_err = Some(err);
            }
        }
    }
    Err(last_err.unwrap_or_else(|| {
        io::Error::new(io::ErrorKind::NotFound, "No Discord IPC Unix socket found")
    }))
}

#[cfg(windows)]
fn read_exact_timeout(
    stream: &mut PlatformStream,
    buf: &mut [u8],
    timeout: Duration,
    cancel: Option<&AtomicBool>,
    partial_started: bool,
) -> io::Result<()> {
    let deadline = Instant::now() + timeout;
    let mut offset = 0;
    while offset < buf.len() {
        if cancel.is_some_and(|flag| flag.load(Ordering::Acquire)) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC cancelled for shutdown",
            ));
        }
        if Instant::now() >= deadline {
            return Err(timeout_error(partial_started || offset > 0));
        }
        let n = stream
            .read_chunk_overlapped(&mut buf[offset..], deadline, cancel)
            .map_err(|e| {
                if e.kind() == io::ErrorKind::TimedOut && (partial_started || offset > 0) {
                    timeout_error(true)
                } else {
                    e
                }
            })?;
        if n == 0 {
            return Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "Discord IPC pipe closed",
            ));
        }
        offset += n;
    }
    Ok(())
}

#[cfg(windows)]
fn write_all_timeout(
    stream: &mut PlatformStream,
    buf: &[u8],
    timeout: Duration,
    cancel: Option<&AtomicBool>,
) -> io::Result<()> {
    let deadline = Instant::now() + timeout;
    let mut offset = 0;
    while offset < buf.len() {
        if cancel.is_some_and(|flag| flag.load(Ordering::Acquire)) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC cancelled for shutdown",
            ));
        }
        if Instant::now() >= deadline {
            return Err(io::Error::new(
                io::ErrorKind::TimedOut,
                "Discord IPC write timed out",
            ));
        }
        let n = stream.write_chunk_overlapped(&buf[offset..], deadline, cancel)?;
        if n == 0 {
            return Err(io::Error::new(
                io::ErrorKind::WriteZero,
                "Discord IPC pipe write returned 0",
            ));
        }
        offset += n;
    }
    Ok(())
}

#[cfg(windows)]
fn connect_platform(client_id: &str, cancel: &AtomicBool) -> io::Result<IpcConnection> {
    let mut last_err = None;
    for idx in 0..10 {
        if cancel.load(Ordering::Acquire) {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "Discord IPC connect cancelled",
            ));
        }
        let pipe = format!(r"\\.\pipe\discord-ipc-{idx}");
        match win32_pipe::WinPipe::open(&pipe) {
            Ok(stream) => match IpcConnection::try_handshake(stream, client_id, cancel) {
                Ok(conn) => return Ok(conn),
                Err(err) => {
                    if cancel.load(Ordering::Acquire) {
                        return Err(err);
                    }
                    last_err = Some(err);
                }
            },
            Err(err) => {
                last_err = Some(err);
            }
        }
    }
    Err(last_err.unwrap_or_else(|| {
        io::Error::new(io::ErrorKind::NotFound, "No Discord IPC named pipe found")
    }))
}

#[cfg(windows)]
mod win32_pipe {
    use super::{IO_POLL_SLICE, Ordering};
    use std::ffi::c_void;
    use std::io;
    use std::sync::atomic::AtomicBool;
    use std::time::Instant;

    const GENERIC_READ: u32 = 0x8000_0000;
    const GENERIC_WRITE: u32 = 0x4000_0000;
    const OPEN_EXISTING: u32 = 3;
    const FILE_FLAG_OVERLAPPED: u32 = 0x4000_0000;
    const WAIT_OBJECT_0: u32 = 0;
    const WAIT_TIMEOUT: u32 = 258;
    const ERROR_IO_PENDING: i32 = 997;
    const ERROR_MORE_DATA: i32 = 234;

    #[repr(C)]
    struct Overlapped {
        internal: usize,
        internal_high: usize,
        offset: u32,
        offset_high: u32,
        h_event: *mut c_void,
    }

    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn CreateFileW(
            lp_file_name: *const u16,
            dw_desired_access: u32,
            dw_share_mode: u32,
            lp_security_attributes: *mut c_void,
            dw_creation_disposition: u32,
            dw_flags_and_attributes: u32,
            h_template_file: *mut c_void,
        ) -> *mut c_void;
        fn CreateEventW(
            lp_event_attributes: *mut c_void,
            b_manual_reset: i32,
            b_initial_state: i32,
            lp_name: *const u16,
        ) -> *mut c_void;
        fn ResetEvent(h_event: *mut c_void) -> i32;
        fn ReadFile(
            h_file: *mut c_void,
            lp_buffer: *mut c_void,
            n_number_of_bytes_to_read: u32,
            lp_number_of_bytes_read: *mut u32,
            lp_overlapped: *mut Overlapped,
        ) -> i32;
        fn WriteFile(
            h_file: *mut c_void,
            lp_buffer: *const c_void,
            n_number_of_bytes_to_write: u32,
            lp_number_of_bytes_written: *mut u32,
            lp_overlapped: *mut Overlapped,
        ) -> i32;
        fn WaitForSingleObject(h_handle: *mut c_void, dw_milliseconds: u32) -> u32;
        fn GetOverlappedResult(
            h_file: *mut c_void,
            lp_overlapped: *mut Overlapped,
            lp_number_of_bytes_transferred: *mut u32,
            b_wait: i32,
        ) -> i32;
        fn CancelIoEx(h_file: *mut c_void, lp_overlapped: *mut Overlapped) -> i32;
        fn PeekNamedPipe(
            h_named_pipe: *mut c_void,
            lp_buffer: *mut c_void,
            n_buffer_size: u32,
            lp_bytes_read: *mut u32,
            lp_total_bytes_avail: *mut u32,
            lp_bytes_left_this_message: *mut u32,
        ) -> i32;
        fn CloseHandle(h_object: *mut c_void) -> i32;
    }

    pub(super) struct WinPipe {
        handle: *mut c_void,
        event: *mut c_void,
    }

    impl Drop for WinPipe {
        fn drop(&mut self) {
            unsafe {
                let _ = CloseHandle(self.event);
                let _ = CloseHandle(self.handle);
            }
        }
    }

    impl WinPipe {
        pub(super) fn open(pipe_name: &str) -> io::Result<Self> {
            let wide: Vec<u16> = pipe_name.encode_utf16().chain(std::iter::once(0)).collect();
            let handle = unsafe {
                CreateFileW(
                    wide.as_ptr(),
                    GENERIC_READ | GENERIC_WRITE,
                    0,
                    std::ptr::null_mut(),
                    OPEN_EXISTING,
                    FILE_FLAG_OVERLAPPED,
                    std::ptr::null_mut(),
                )
            };
            if handle.is_null() || handle == std::ptr::without_provenance_mut(usize::MAX) {
                return Err(io::Error::last_os_error());
            }
            let event = unsafe { CreateEventW(std::ptr::null_mut(), 1, 0, std::ptr::null()) };
            if event.is_null() {
                let err = io::Error::last_os_error();
                unsafe {
                    let _ = CloseHandle(handle);
                }
                return Err(err);
            }
            Ok(Self { handle, event })
        }

        pub(super) fn peek_available(&self) -> io::Result<usize> {
            let mut avail: u32 = 0;
            let ok = unsafe {
                PeekNamedPipe(
                    self.handle,
                    std::ptr::null_mut(),
                    0,
                    std::ptr::null_mut(),
                    &mut avail,
                    std::ptr::null_mut(),
                )
            };
            if ok == 0 {
                return Err(io::Error::last_os_error());
            }
            Ok(avail as usize)
        }

        pub(super) fn read_chunk_overlapped(
            &mut self,
            buf: &mut [u8],
            deadline: Instant,
            cancel: Option<&AtomicBool>,
        ) -> io::Result<usize> {
            let len = buf.len().min(u32::MAX as usize) as u32;
            let mut overlapped = Overlapped {
                internal: 0,
                internal_high: 0,
                offset: 0,
                offset_high: 0,
                h_event: self.event,
            };
            unsafe {
                let _ = ResetEvent(self.event);
            }
            let ok = unsafe {
                ReadFile(
                    self.handle,
                    buf.as_mut_ptr().cast(),
                    len,
                    std::ptr::null_mut(),
                    &mut overlapped,
                )
            };
            self.finish_overlapped(ok, &mut overlapped, deadline, cancel)
        }

        pub(super) fn write_chunk_overlapped(
            &mut self,
            buf: &[u8],
            deadline: Instant,
            cancel: Option<&AtomicBool>,
        ) -> io::Result<usize> {
            let len = buf.len().min(u32::MAX as usize) as u32;
            let mut overlapped = Overlapped {
                internal: 0,
                internal_high: 0,
                offset: 0,
                offset_high: 0,
                h_event: self.event,
            };
            unsafe {
                let _ = ResetEvent(self.event);
            }
            let ok = unsafe {
                WriteFile(
                    self.handle,
                    buf.as_ptr().cast(),
                    len,
                    std::ptr::null_mut(),
                    &mut overlapped,
                )
            };
            self.finish_overlapped(ok, &mut overlapped, deadline, cancel)
        }

        fn finish_overlapped(
            &mut self,
            started_ok: i32,
            overlapped: &mut Overlapped,
            deadline: Instant,
            cancel: Option<&AtomicBool>,
        ) -> io::Result<usize> {
            let mut transferred: u32 = 0;
            if started_ok != 0 {
                let ok =
                    unsafe { GetOverlappedResult(self.handle, overlapped, &mut transferred, 1) };
                return if ok != 0 {
                    Ok(transferred as usize)
                } else {
                    Err(io::Error::last_os_error())
                };
            }

            let err = io::Error::last_os_error();
            if err.raw_os_error() == Some(ERROR_MORE_DATA) {
                let _ =
                    unsafe { GetOverlappedResult(self.handle, overlapped, &mut transferred, 1) };
                return Ok(transferred as usize);
            }
            if err.raw_os_error() != Some(ERROR_IO_PENDING) {
                return Err(err);
            }

            loop {
                if cancel.is_some_and(|flag| flag.load(Ordering::Acquire)) {
                    unsafe {
                        let _ = CancelIoEx(self.handle, overlapped);
                        let _ = GetOverlappedResult(self.handle, overlapped, &mut transferred, 1);
                    }
                    return Err(io::Error::new(
                        io::ErrorKind::Interrupted,
                        "Discord IPC cancelled for shutdown",
                    ));
                }
                let Some(remaining) = deadline
                    .checked_duration_since(Instant::now())
                    .filter(|d| !d.is_zero())
                else {
                    let ok = unsafe {
                        let _ = CancelIoEx(self.handle, overlapped);
                        GetOverlappedResult(self.handle, overlapped, &mut transferred, 1)
                    };
                    if ok != 0 {
                        return Ok(transferred as usize);
                    }
                    return Err(io::Error::new(
                        io::ErrorKind::TimedOut,
                        "Discord IPC I/O timed out",
                    ));
                };
                let wait_ms = remaining
                    .min(IO_POLL_SLICE)
                    .as_millis()
                    .clamp(1, u32::MAX as u128) as u32;
                let wait_res = unsafe { WaitForSingleObject(self.event, wait_ms) };
                match wait_res {
                    WAIT_OBJECT_0 => {
                        let ok = unsafe {
                            GetOverlappedResult(self.handle, overlapped, &mut transferred, 1)
                        };
                        if ok != 0 {
                            return Ok(transferred as usize);
                        }
                        let done_err = io::Error::last_os_error();
                        if done_err.raw_os_error() == Some(ERROR_MORE_DATA) {
                            return Ok(transferred as usize);
                        }
                        return Err(done_err);
                    }
                    WAIT_TIMEOUT => continue,
                    _ => {
                        let wait_err = io::Error::last_os_error();
                        unsafe {
                            let _ = CancelIoEx(self.handle, overlapped);
                            let _ =
                                GetOverlappedResult(self.handle, overlapped, &mut transferred, 1);
                        }
                        return Err(wait_err);
                    }
                }
            }
        }
    }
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

    #[test]
    fn wait_shared_returns_immediately_when_revision_changed() {
        let shared = Arc::new((
            Mutex::new(SharedState {
                desired: None,
                revision: 1,
                shutdown: false,
            }),
            Condvar::new(),
        ));
        let start = Instant::now();
        wait_shared(&shared, 0, Duration::from_secs(5));
        assert!(start.elapsed() < Duration::from_secs(1));
    }

    #[cfg(unix)]
    #[test]
    fn connect_falls_back_past_handshake_error_and_handles_ping_and_eof() {
        use std::os::unix::net::UnixListener;

        fn read_raw_frame(stream: &mut std::os::unix::net::UnixStream) -> (u32, String) {
            let mut hdr = [0u8; 8];
            stream.read_exact(&mut hdr).unwrap();
            let op = u32::from_le_bytes([hdr[0], hdr[1], hdr[2], hdr[3]]);
            let len = u32::from_le_bytes([hdr[4], hdr[5], hdr[6], hdr[7]]) as usize;
            let mut body = vec![0u8; len];
            if len > 0 {
                stream.read_exact(&mut body).unwrap();
            }
            (op, String::from_utf8(body).unwrap())
        }

        let base = std::env::temp_dir().join(format!(
            "nl-{:08x}",
            uuid::Uuid::new_v4().as_u128() as u32
        ));
        std::fs::create_dir_all(&base).unwrap();
        let bad_path = base.join("0");
        let good_path = base.join("1");

        let bad_listener = UnixListener::bind(&bad_path).unwrap();
        let good_listener = UnixListener::bind(&good_path).unwrap();
        let (ping2_sent_tx, ping2_sent_rx) = std::sync::mpsc::channel();
        let (close_tx, close_rx) = std::sync::mpsc::channel();

        let bad_server = thread::spawn(move || {
            let (mut s, _) = bad_listener.accept().unwrap();
            let _ = read_raw_frame(&mut s);
            let err = encode_frame(OP_FRAME, r#"{"evt":"ERROR"}"#);
            let _ = s.write_all(&err);
        });

        let good_server = thread::spawn(move || {
            let (mut s, _) = good_listener.accept().unwrap();
            let (op, _) = read_raw_frame(&mut s);
            assert_eq!(op, OP_HANDSHAKE);
            s.write_all(&encode_frame(OP_FRAME, r#"{"evt":"READY"}"#))
                .unwrap();

            let (op, body) = read_raw_frame(&mut s);
            assert_eq!(op, OP_FRAME);
            let parsed: serde_json::Value = serde_json::from_str(&body).unwrap();
            let nonce = parsed["nonce"].as_str().unwrap().to_string();

            // Send OP_PING before the SET_ACTIVITY reply to ensure drain_response reads both.
            s.write_all(&encode_frame(OP_PING, r#"{"ping":1}"#))
                .unwrap();
            let reply = json!({ "cmd": "SET_ACTIVITY", "nonce": nonce }).to_string();
            s.write_all(&encode_frame(OP_FRAME, &reply)).unwrap();

            let (pong_op, pong_body) = read_raw_frame(&mut s);
            assert_eq!(pong_op, OP_PONG);
            assert_eq!(pong_body, r#"{"ping":1}"#);

            // Send an idle OP_PING, verify OP_PONG, then close the socket when signalled.
            s.write_all(&encode_frame(OP_PING, r#"{"ping":2}"#))
                .unwrap();
            ping2_sent_tx.send(()).unwrap();
            let (pong2_op, pong2_body) = read_raw_frame(&mut s);
            assert_eq!(pong2_op, OP_PONG);
            assert_eq!(pong2_body, r#"{"ping":2}"#);
            let _ = close_rx.recv();
            drop(s);
        });

        let cancel = AtomicBool::new(false);
        let mut conn = connect_unix_candidates(
            &[bad_path.clone(), good_path.clone()],
            APPLICATION_ID,
            &cancel,
        )
        .unwrap();

        let presence = LauncherPresence {
            details: "NightClient Launcher".to_string(),
            state: "Browsing instances".to_string(),
            large_text: "NightClient Launcher".to_string(),
            start_timestamp_sec: Some(1_700_000_000),
        };
        conn.set_activity(&presence, &cancel).unwrap();

        ping2_sent_rx.recv().unwrap();
        conn.poll_idle(&cancel).unwrap();
        // When idle with no pending frames, poll_idle returns Ok without blocking.
        conn.poll_idle(&cancel).unwrap();

        close_tx.send(()).unwrap();
        good_server.join().unwrap();
        bad_server.join().unwrap();

        // Peer dropped the socket; poll_idle must detect EOF.
        assert!(conn.poll_idle(&cancel).is_err());

        let _ = std::fs::remove_dir_all(&base);
    }
}
