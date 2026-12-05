use futures::stream::{FuturesUnordered, StreamExt};
use nl_platform::{check_disk_space, DiskSpaceError};
use reqwest::header::{
    CONTENT_RANGE, ETAG, HeaderMap, IF_NONE_MATCH, IF_RANGE, LAST_MODIFIED, RANGE,
};
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, OnceLock, Weak};
use std::time::{Duration, Instant};
use thiserror::Error;
use tokio::io::AsyncWriteExt;
use tokio::sync::Semaphore;
use tokio_util::sync::CancellationToken;

type PathLockMap = HashMap<PathBuf, Weak<tokio::sync::Mutex<()>>>;

static DOWNLOAD_PART_SEQ: AtomicU64 = AtomicU64::new(0);

pub const USER_AGENT: &str = concat!(
    "NightClientLauncher/",
    env!("CARGO_PKG_VERSION"),
    " (by N3moCC; +https://github.com/N3moCC/NightClient)"
);

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct NetConfig {
    pub proxy_url: Option<String>,
    pub max_concurrency: usize,
    pub stall_timeout_secs: u64,
    pub connect_timeout_secs: u64,
}

impl Default for NetConfig {
    fn default() -> Self {
        Self {
            proxy_url: None,
            max_concurrency: 10,
            stall_timeout_secs: 30,
            connect_timeout_secs: 15,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ExpectedHash {
    Sha1(String),
    Sha256(String),
    Md5(String),
}

#[derive(Debug, Clone)]
pub struct DownloadItem {
    pub urls: Vec<String>,
    pub dest: PathBuf,
    pub expected_hash: Option<ExpectedHash>,
    pub expected_size: Option<u64>,
    pub label: String,
}

impl DownloadItem {
    pub fn single(url: impl Into<String>, dest: PathBuf) -> Self {
        let u = url.into();
        let label = dest
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("file")
            .to_string();
        Self {
            urls: vec![u],
            dest,
            expected_hash: None,
            expected_size: None,
            label,
        }
    }
}

#[derive(Debug, Clone, Default)]
pub struct BatchProgress {
    pub completed_files: usize,
    pub total_files: usize,
    pub downloaded_bytes: u64,
    pub total_bytes: u64,
    pub bytes_per_sec: u64,
    pub current_label: String,
}

#[derive(Debug, Error)]
pub enum NetError {
    #[error("network request failed: {0}")]
    Http(#[from] reqwest::Error),
    #[error("http status {status} for {url}")]
    HttpStatus { status: u16, url: String },
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("json parse error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("checksum mismatch for {path}: expected {expected}, got {actual}")]
    HashMismatch {
        path: String,
        expected: String,
        actual: String,
    },
    #[error("download stalled after {secs}s for {url}")]
    Stalled { url: String, secs: u64 },
    #[error("operation cancelled")]
    Cancelled,
    #[error("{0}")]
    DiskSpace(#[from] DiskSpaceError),
    #[error("no download URLs provided for {0}")]
    NoUrls(String),
    #[error("invalid proxy configuration: {0}")]
    InvalidProxy(String),
}

#[derive(Clone)]
pub struct NetClient {
    client: reqwest::Client,
    config: NetConfig,
}

impl NetClient {
    pub fn new(config: NetConfig) -> Result<Self, NetError> {
        let stall_timeout = Duration::from_secs(config.stall_timeout_secs.max(5));
        let mut builder = reqwest::Client::builder()
            .user_agent(USER_AGENT)
            .connect_timeout(Duration::from_secs(config.connect_timeout_secs.max(5)))
            .read_timeout(stall_timeout)
            .pool_max_idle_per_host(16);

        if let Some(proxy_str) = config
            .proxy_url
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
        {
            let proxy = reqwest::Proxy::all(proxy_str)
                .map_err(|e| NetError::InvalidProxy(e.to_string()))?;
            builder = builder.proxy(proxy);
        }

        let client = builder.build()?;
        Ok(Self { client, config })
    }

    pub fn inner(&self) -> &reqwest::Client {
        &self.client
    }

    pub fn config(&self) -> &NetConfig {
        &self.config
    }

    pub async fn fetch_json<T: DeserializeOwned>(
        &self,
        url: &str,
        cancel: &CancellationToken,
    ) -> Result<T, NetError> {
        let bytes = self.fetch_bytes(url, cancel).await?;
        Ok(serde_json::from_slice(&bytes)?)
    }

    pub async fn fetch_bytes(
        &self,
        url: &str,
        cancel: &CancellationToken,
    ) -> Result<Vec<u8>, NetError> {
        let mut last_err = None;
        for attempt in 0..3u32 {
            if cancel.is_cancelled() {
                return Err(NetError::Cancelled);
            }
            let fut = self.client.get(url).send();
            let resp = tokio::select! {
                _ = cancel.cancelled() => return Err(NetError::Cancelled),
                res = fut => res,
            };
            match resp {
                Ok(r) if r.status().is_success() => {
                    let bytes_fut = r.bytes();
                    let body = tokio::select! {
                        _ = cancel.cancelled() => return Err(NetError::Cancelled),
                        b = bytes_fut => b,
                    };
                    match body {
                        Ok(bytes) => return Ok(bytes.to_vec()),
                        Err(e) => {
                            last_err = Some(NetError::Http(e));
                        }
                    }
                }
                Ok(r) => {
                    let status = r.status().as_u16();
                    last_err = Some(NetError::HttpStatus {
                        status,
                        url: url.to_string(),
                    });
                    if (400..500).contains(&status) && status != 429 && status != 408 {
                        break;
                    }
                }
                Err(e) => {
                    last_err = Some(NetError::Http(e));
                }
            }
            let backoff = Duration::from_millis(350 * (1u64 << attempt));
            tokio::select! {
                _ = cancel.cancelled() => return Err(NetError::Cancelled),
                _ = tokio::time::sleep(backoff) => {}
            }
        }
        Err(last_err.unwrap_or(NetError::Cancelled))
    }

    pub async fn fetch_json_cached<T: DeserializeOwned>(
        &self,
        url: &str,
        cache_dir: &Path,
        cancel: &CancellationToken,
    ) -> Result<T, NetError> {
        if cancel.is_cancelled() {
            return Err(NetError::Cancelled);
        }

        let key = short_sha256(url.as_bytes());
        let body_path = cache_dir.join(format!("{key}.json"));
        let etag_path = cache_dir.join(format!("{key}.etag"));

        let cached_value = fs::read(&body_path)
            .ok()
            .and_then(|raw| serde_json::from_slice::<T>(&raw).ok());
        let existing_etag = if cached_value.is_some() {
            fs::read_to_string(&etag_path)
                .ok()
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
        } else {
            if etag_path.exists() {
                let _ = fs::remove_file(&etag_path);
            }
            None
        };

        let mut req = self.client.get(url);
        if let Some(etag) = existing_etag.as_deref() {
            req = req.header(IF_NONE_MATCH, etag);
        }

        let send_res = tokio::select! {
            _ = cancel.cancelled() => return Err(NetError::Cancelled),
            r = req.send() => r,
        };

        match send_res {
            Ok(resp) if resp.status() == reqwest::StatusCode::NOT_MODIFIED => {
                if let Some(parsed) = cached_value {
                    return Ok(parsed);
                }
                let _ = fs::remove_file(&etag_path);
            }
            Ok(resp) if resp.status().is_success() => {
                let new_etag = resp
                    .headers()
                    .get(ETAG)
                    .and_then(|v| v.to_str().ok())
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty());
                let bytes_res = tokio::select! {
                    _ = cancel.cancelled() => return Err(NetError::Cancelled),
                    b = resp.bytes() => b,
                };
                let bytes = match bytes_res {
                    Ok(b) => b,
                    Err(err) => {
                        if let Some(cached) = cached_value {
                            tracing::warn!(
                                "Failed reading response body for {url} ({err}); serving cached copy from {}",
                                body_path.display()
                            );
                            return Ok(cached);
                        }
                        return Err(NetError::Http(err));
                    }
                };
                let parsed: T = match serde_json::from_slice(&bytes) {
                    Ok(p) => p,
                    Err(err) => {
                        if let Some(cached) = cached_value {
                            tracing::warn!(
                                "Malformed JSON response for {url} ({err}); serving cached copy from {}",
                                body_path.display()
                            );
                            return Ok(cached);
                        }
                        return Err(NetError::Json(err));
                    }
                };
                let _ = fs::create_dir_all(cache_dir);
                if nl_platform::atomic_write(&body_path, &bytes).is_ok() {
                    if let Some(etag) = new_etag {
                        let _ = nl_platform::atomic_write(&etag_path, etag.as_bytes());
                    } else if etag_path.exists() {
                        let _ = fs::remove_file(&etag_path);
                    }
                } else if etag_path.exists() {
                    let _ = fs::remove_file(&etag_path);
                }
                return Ok(parsed);
            }
            Ok(resp) => {
                let status = resp.status().as_u16();
                if let Some(parsed) = cached_value {
                    tracing::warn!(
                        "HTTP {status} for {url}; serving cached copy from {}",
                        body_path.display()
                    );
                    return Ok(parsed);
                }
                return Err(NetError::HttpStatus {
                    status,
                    url: url.to_string(),
                });
            }
            Err(err) => {
                if let Some(parsed) = cached_value {
                    tracing::warn!("Offline or network error for {url} ({err}); using cache");
                    return Ok(parsed);
                }
                return Err(NetError::Http(err));
            }
        }

        let bytes = self.fetch_bytes(url, cancel).await?;
        let parsed: T = serde_json::from_slice(&bytes)?;
        let _ = fs::create_dir_all(cache_dir);
        let _ = nl_platform::atomic_write(&body_path, &bytes);
        Ok(parsed)
    }

    pub async fn download_file<F>(
        &self,
        item: &DownloadItem,
        cancel: &CancellationToken,
        mut on_delta: F,
    ) -> Result<u64, NetError>
    where
        F: FnMut(u64),
    {
        if item.urls.is_empty() {
            return Err(NetError::NoUrls(item.dest.display().to_string()));
        }
        if cancel.is_cancelled() {
            return Err(NetError::Cancelled);
        }

        if let Some(parent) = item.dest.parent()
            && !parent.as_os_str().is_empty()
            && !parent.is_dir()
        {
            fs::create_dir_all(parent)?;
        }

        let dest_lock = download_mutex_for(&item.dest);
        let _dest_guard = tokio::select! {
            _ = cancel.cancelled() => return Err(NetError::Cancelled),
            guard = dest_lock.lock() => guard,
        };

        if let Some(size) = verify_file_async(
            item.dest.clone(),
            item.expected_hash.clone(),
            item.expected_size,
            cancel.clone(),
        )
        .await?
        {
            if size > 0 {
                on_delta(size);
            }
            return Ok(size);
        }

        if let Some(needed) = item.expected_size {
            check_disk_space(&item.dest, needed.saturating_add(16 * 1024 * 1024))?;
        }

        let mut reported_bytes = 0u64;
        let resumable_across_runs = item.expected_hash.is_some();
        let part_path = if resumable_across_runs {
            part_path_for(&item.dest)
        } else {
            unique_part_path_for(&item.dest)
        };
        let mut part_cleanup = if resumable_across_runs {
            RemoveFileOnDrop(None)
        } else {
            RemoveFileOnDrop(Some(part_path.clone()))
        };

        if resumable_across_runs
            && let Ok(meta) = fs::metadata(&part_path)
            && meta.is_file()
            && let Some(exp_size) = item.expected_size
        {
            let part_len = meta.len();
            if part_len > exp_size {
                let _ = fs::remove_file(&part_path);
            } else if part_len == exp_size {
                if let Some(verified_len) = verify_file_async(
                    part_path.clone(),
                    item.expected_hash.clone(),
                    item.expected_size,
                    cancel.clone(),
                )
                .await?
                {
                    #[cfg(target_os = "windows")]
                    if item.dest.exists() {
                        let _ = fs::remove_file(&item.dest);
                    }
                    fs::rename(&part_path, &item.dest)?;
                    emit_progress(&mut reported_bytes, &mut on_delta, verified_len);
                    return Ok(verified_len);
                }
                let _ = fs::remove_file(&part_path);
            }
        }

        let stall_duration = Duration::from_secs(self.config.stall_timeout_secs.max(5));
        let mut last_err = None;

        for (url_idx, url) in item.urls.iter().enumerate() {
            let mut resume_validator: Option<String> = None;
            if url_idx > 0 {
                let _ = fs::remove_file(&part_path);
            }
            for attempt in 0..3u32 {
                if cancel.is_cancelled() {
                    return Err(NetError::Cancelled);
                }

                let raw_existing_len = fs::metadata(&part_path).map(|m| m.len()).unwrap_or(0);
                let can_resume = raw_existing_len > 0
                    && (resume_validator.is_some() || item.expected_hash.is_some());
                let (existing_len, sent_if_range) = if can_resume {
                    (raw_existing_len, resume_validator.clone())
                } else {
                    if raw_existing_len > 0 {
                        let _ = fs::remove_file(&part_path);
                    }
                    (0u64, None)
                };

                let mut req = self.client.get(url);
                if existing_len > 0 {
                    req = req.header(RANGE, format!("bytes={existing_len}-"));
                    if let Some(ref validator) = sent_if_range {
                        req = req.header(IF_RANGE, validator);
                    }
                }

                let resp_res = tokio::select! {
                    _ = cancel.cancelled() => return Err(NetError::Cancelled),
                    r = req.send() => r,
                };

                let resp = match resp_res {
                    Ok(r) => r,
                    Err(e) => {
                        last_err = Some(NetError::Http(e));
                        sleep_backoff(attempt, cancel).await?;
                        continue;
                    }
                };

                let status = resp.status();
                let (mut file, mut written) = if status == reqwest::StatusCode::PARTIAL_CONTENT {
                    if existing_len > 0
                        && validate_partial_response(
                            resp.headers(),
                            existing_len,
                            item.expected_size,
                            sent_if_range.as_deref(),
                        )
                    {
                        if resume_validator.is_none() {
                            resume_validator = extract_if_range_validator(resp.headers());
                        }
                        let f = tokio::fs::OpenOptions::new()
                            .append(true)
                            .open(&part_path)
                            .await?;
                        emit_progress(&mut reported_bytes, &mut on_delta, existing_len);
                        (f, existing_len)
                    } else {
                        let _ = fs::remove_file(&part_path);
                        resume_validator = None;
                        last_err = Some(NetError::HttpStatus {
                            status: status.as_u16(),
                            url: url.clone(),
                        });
                        sleep_backoff(attempt, cancel).await?;
                        continue;
                    }
                } else if status.is_success() {
                    resume_validator = extract_if_range_validator(resp.headers());
                    let f = tokio::fs::File::create(&part_path).await?;
                    (f, 0u64)
                } else if status == reqwest::StatusCode::RANGE_NOT_SATISFIABLE {
                    let _ = fs::remove_file(&part_path);
                    resume_validator = None;
                    last_err = Some(NetError::HttpStatus {
                        status: status.as_u16(),
                        url: url.clone(),
                    });
                    if existing_len == 0 {
                        break;
                    }
                    continue;
                } else {
                    let code = status.as_u16();
                    last_err = Some(NetError::HttpStatus {
                        status: code,
                        url: url.clone(),
                    });
                    if (400..500).contains(&code) && code != 429 && code != 408 {
                        break;
                    }
                    sleep_backoff(attempt, cancel).await?;
                    continue;
                };

                let mut stream = resp.bytes_stream();
                let mut stream_err: Option<NetError> = None;

                loop {
                    let next_chunk = tokio::select! {
                        _ = cancel.cancelled() => {
                            stream_err = Some(NetError::Cancelled);
                            break;
                        }
                        chunk = tokio::time::timeout(stall_duration, stream.next()) => chunk,
                    };

                    match next_chunk {
                        Err(_) => {
                            stream_err = Some(NetError::Stalled {
                                url: url.clone(),
                                secs: stall_duration.as_secs(),
                            });
                            break;
                        }
                        Ok(None) => break,
                        Ok(Some(Err(e))) => {
                            stream_err = Some(NetError::Http(e));
                            break;
                        }
                        Ok(Some(Ok(bytes))) => {
                            file.write_all(&bytes).await?;
                            let len = bytes.len() as u64;
                            written = written.saturating_add(len);
                            emit_progress(&mut reported_bytes, &mut on_delta, written);
                        }
                    }
                }

                if let Some(err) = stream_err {
                    let _ = file.flush().await;
                    drop(file);
                    if matches!(err, NetError::Cancelled) {
                        return Err(NetError::Cancelled);
                    }
                    last_err = Some(err);
                    sleep_backoff(attempt, cancel).await?;
                    continue;
                }

                file.flush().await?;
                drop(file);

                if let Some(ref expected) = item.expected_hash {
                    let actual =
                        compute_hash_async(part_path.clone(), expected.clone(), cancel.clone())
                            .await?;
                    let expected_hex = expected_hash_hex(expected);
                    if !actual.eq_ignore_ascii_case(expected_hex) {
                        let _ = fs::remove_file(&part_path);
                        resume_validator = None;
                        last_err = Some(NetError::HashMismatch {
                            path: item.dest.display().to_string(),
                            expected: expected_hex.to_string(),
                            actual,
                        });
                        sleep_backoff(attempt, cancel).await?;
                        continue;
                    }
                } else if let Some(exp_size) = item.expected_size
                    && written != exp_size
                {
                    let _ = fs::remove_file(&part_path);
                    resume_validator = None;
                    last_err = Some(NetError::HashMismatch {
                        path: item.dest.display().to_string(),
                        expected: format!("{exp_size} bytes"),
                        actual: format!("{written} bytes"),
                    });
                    sleep_backoff(attempt, cancel).await?;
                    continue;
                }

                #[cfg(target_os = "windows")]
                if item.dest.exists() {
                    let _ = fs::remove_file(&item.dest);
                }
                fs::rename(&part_path, &item.dest)?;
                part_cleanup.disarm();
                return Ok(written);
            }
        }

        Err(last_err.unwrap_or_else(|| NetError::NoUrls(item.dest.display().to_string())))
    }

    pub async fn download_batch<F>(
        &self,
        mut items: Vec<DownloadItem>,
        cancel: &CancellationToken,
        on_progress: F,
    ) -> Result<(), NetError>
    where
        F: Fn(BatchProgress) + Send + Sync + 'static,
    {
        let mut seen = std::collections::HashSet::with_capacity(items.len());
        items.retain(|i| seen.insert(i.dest.clone()));
        if items.is_empty() {
            return Ok(());
        }

        let total_files = items.len();
        let total_bytes: u64 = items
            .iter()
            .map(|i| i.expected_size.unwrap_or(0))
            .sum();

        let semaphore = Arc::new(Semaphore::new(self.config.max_concurrency.clamp(1, 32)));
        let completed_files = Arc::new(AtomicUsize::new(0));
        let downloaded_bytes = Arc::new(AtomicU64::new(0));
        let started_at = Instant::now();
        let on_progress = Arc::new(on_progress);

        let mut tasks = FuturesUnordered::new();
        for item in items {
            let client = self.clone();
            let sem = Arc::clone(&semaphore);
            let done_files = Arc::clone(&completed_files);
            let dl_bytes = Arc::clone(&downloaded_bytes);
            let cb = Arc::clone(&on_progress);
            let token = cancel.clone();

            tasks.push(async move {
                let _permit = tokio::select! {
                    _ = token.cancelled() => return Err(NetError::Cancelled),
                    p = sem.acquire_owned() => p.map_err(|_| NetError::Cancelled)?,
                };
                let label = item.label.clone();
                let dl_ref = Arc::clone(&dl_bytes);
                let cb_ref = Arc::clone(&cb);
                let done_ref = Arc::clone(&done_files);

                client
                    .download_file(&item, &token, move |delta| {
                        let so_far = dl_ref.fetch_add(delta, Ordering::Relaxed) + delta;
                        let elapsed = started_at.elapsed().as_secs_f64().max(0.05);
                        cb_ref(BatchProgress {
                            completed_files: done_ref.load(Ordering::Relaxed),
                            total_files,
                            downloaded_bytes: so_far,
                            total_bytes: total_bytes.max(so_far),
                            bytes_per_sec: (so_far as f64 / elapsed) as u64,
                            current_label: label.clone(),
                        });
                    })
                    .await?;

                let finished = done_files.fetch_add(1, Ordering::Relaxed) + 1;
                let so_far = dl_bytes.load(Ordering::Relaxed);
                let elapsed = started_at.elapsed().as_secs_f64().max(0.05);
                cb(BatchProgress {
                    completed_files: finished,
                    total_files,
                    downloaded_bytes: so_far,
                    total_bytes: total_bytes.max(so_far),
                    bytes_per_sec: (so_far as f64 / elapsed) as u64,
                    current_label: item.label,
                });
                Ok::<(), NetError>(())
            });
        }

        while let Some(res) = tasks.next().await {
            res?;
        }
        Ok(())
    }
}

pub fn verify_file_sync(
    path: &Path,
    expected_hash: Option<&ExpectedHash>,
    expected_size: Option<u64>,
) -> bool {
    let Ok(meta) = fs::metadata(path) else {
        return false;
    };
    if !meta.is_file() {
        return false;
    }
    if let Some(size) = expected_size
        && meta.len() != size
    {
        return false;
    }
    if let Some(expected) = expected_hash {
        let Ok(actual) = compute_hash(path, expected) else {
            return false;
        };
        let target = match expected {
            ExpectedHash::Sha1(h) | ExpectedHash::Sha256(h) | ExpectedHash::Md5(h) => h,
        };
        return actual.eq_ignore_ascii_case(target);
    }
    meta.len() > 0
}

pub fn compute_sha1_file(path: &Path) -> std::io::Result<String> {
    let mut file = fs::File::open(path)?;
    let mut hasher = Sha1::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

pub fn compute_sha256_file(path: &Path) -> std::io::Result<String> {
    let mut file = fs::File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

fn compute_hash(path: &Path, kind: &ExpectedHash) -> std::io::Result<String> {
    match kind {
        ExpectedHash::Sha1(_) => compute_sha1_file(path),
        ExpectedHash::Sha256(_) => compute_sha256_file(path),
        ExpectedHash::Md5(_) => {
            let mut file = fs::File::open(path)?;
            let mut hasher = md5::Md5::new();
            let mut buf = [0u8; 64 * 1024];
            loop {
                let n = file.read(&mut buf)?;
                if n == 0 {
                    break;
                }
                hasher.update(&buf[..n]);
            }
            Ok(hex::encode(hasher.finalize()))
        }
    }
}

fn expected_hash_hex(expected: &ExpectedHash) -> &str {
    match expected {
        ExpectedHash::Sha1(h) | ExpectedHash::Sha256(h) | ExpectedHash::Md5(h) => h,
    }
}

fn hash_file_cancellable<D: Digest>(
    path: &Path,
    cancel: &CancellationToken,
) -> Result<String, NetError> {
    let mut file = fs::File::open(path)?;
    let mut hasher = D::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        if cancel.is_cancelled() {
            return Err(NetError::Cancelled);
        }
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

fn compute_hash_cancellable(
    path: &Path,
    kind: &ExpectedHash,
    cancel: &CancellationToken,
) -> Result<String, NetError> {
    match kind {
        ExpectedHash::Sha1(_) => hash_file_cancellable::<Sha1>(path, cancel),
        ExpectedHash::Sha256(_) => hash_file_cancellable::<Sha256>(path, cancel),
        ExpectedHash::Md5(_) => hash_file_cancellable::<md5::Md5>(path, cancel),
    }
}

async fn verify_file_async(
    path: PathBuf,
    expected_hash: Option<ExpectedHash>,
    expected_size: Option<u64>,
    cancel: CancellationToken,
) -> Result<Option<u64>, NetError> {
    if cancel.is_cancelled() {
        return Err(NetError::Cancelled);
    }
    tokio::task::spawn_blocking(move || {
        let Ok(meta) = fs::metadata(&path) else {
            return Ok(None);
        };
        if !meta.is_file() {
            return Ok(None);
        }
        let len = meta.len();
        if let Some(size) = expected_size
            && len != size
        {
            return Ok(None);
        }
        if let Some(ref expected) = expected_hash {
            let actual = match compute_hash_cancellable(&path, expected, &cancel) {
                Ok(h) => h,
                Err(NetError::Cancelled) => return Err(NetError::Cancelled),
                Err(_) => return Ok(None),
            };
            if actual.eq_ignore_ascii_case(expected_hash_hex(expected)) {
                return Ok(Some(len));
            }
            return Ok(None);
        }
        if len > 0 {
            Ok(Some(len))
        } else {
            Ok(None)
        }
    })
    .await
    .map_err(|e| NetError::Io(std::io::Error::other(e.to_string())))?
}

async fn compute_hash_async(
    path: PathBuf,
    expected: ExpectedHash,
    cancel: CancellationToken,
) -> Result<String, NetError> {
    if cancel.is_cancelled() {
        return Err(NetError::Cancelled);
    }
    tokio::task::spawn_blocking(move || compute_hash_cancellable(&path, &expected, &cancel))
        .await
        .map_err(|e| NetError::Io(std::io::Error::other(e.to_string())))?
}

fn emit_progress<F: FnMut(u64)>(
    reported_bytes: &mut u64,
    on_delta: &mut F,
    current_written: u64,
) {
    if current_written > *reported_bytes {
        let delta = current_written - *reported_bytes;
        *reported_bytes = current_written;
        on_delta(delta);
    }
}

fn download_lock_key(dest: &Path) -> PathBuf {
    let parent = dest
        .parent()
        .filter(|p| !p.as_os_str().is_empty())
        .unwrap_or_else(|| Path::new("."));
    let canonical_parent = fs::canonicalize(parent).unwrap_or_else(|_| parent.to_path_buf());
    let file_name = dest.file_name().unwrap_or(dest.as_os_str());
    #[cfg(target_os = "windows")]
    {
        let key = canonical_parent.join(file_name);
        PathBuf::from(key.to_string_lossy().to_ascii_lowercase())
    }
    #[cfg(not(target_os = "windows"))]
    {
        canonical_parent.join(file_name)
    }
}

fn download_mutex_for(dest: &Path) -> Arc<tokio::sync::Mutex<()>> {
    static LOCKS: OnceLock<std::sync::Mutex<PathLockMap>> = OnceLock::new();
    let map = LOCKS.get_or_init(|| std::sync::Mutex::new(HashMap::new()));
    let key = download_lock_key(dest);
    let mut guard = map.lock().unwrap_or_else(|e| e.into_inner());
    guard.retain(|_, w| w.strong_count() > 0);
    if let Some(existing) = guard.get(&key).and_then(Weak::upgrade) {
        return existing;
    }
    let lock = Arc::new(tokio::sync::Mutex::new(()));
    guard.insert(key, Arc::downgrade(&lock));
    lock
}

struct RemoveFileOnDrop(Option<PathBuf>);

impl RemoveFileOnDrop {
    fn disarm(&mut self) {
        self.0 = None;
    }
}

impl Drop for RemoveFileOnDrop {
    fn drop(&mut self) {
        if let Some(path) = self.0.take() {
            let _ = fs::remove_file(path);
        }
    }
}

fn extract_if_range_validator(headers: &HeaderMap) -> Option<String> {
    if let Some(etag) = headers
        .get(ETAG)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty() && !s.starts_with("W/") && !s.starts_with("w/"))
    {
        return Some(etag.to_string());
    }
    if let Some(last_mod) = headers
        .get(LAST_MODIFIED)
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        return Some(last_mod.to_string());
    }
    None
}

fn parse_content_range(raw: &str) -> Option<(u64, u64, Option<u64>)> {
    let trimmed = raw.trim();
    let (unit, rest) = trimmed.split_once(char::is_whitespace)?;
    if !unit.eq_ignore_ascii_case("bytes") {
        return None;
    }
    let (range_part, total_part) = rest.trim().split_once('/')?;
    let (start_str, end_str) = range_part.trim().split_once('-')?;
    let start: u64 = start_str.trim().parse().ok()?;
    let end: u64 = end_str.trim().parse().ok()?;
    if end < start {
        return None;
    }
    let total_trimmed = total_part.trim();
    let total = if total_trimmed == "*" {
        None
    } else {
        let t: u64 = total_trimmed.parse().ok()?;
        if end >= t {
            return None;
        }
        Some(t)
    };
    Some((start, end, total))
}

fn validate_partial_response(
    headers: &HeaderMap,
    existing_len: u64,
    expected_size: Option<u64>,
    sent_if_range: Option<&str>,
) -> bool {
    let Some(raw_cr) = headers.get(CONTENT_RANGE).and_then(|v| v.to_str().ok()) else {
        return false;
    };
    let Some((start, _end, total)) = parse_content_range(raw_cr) else {
        return false;
    };
    if start != existing_len {
        return false;
    }
    if let (Some(total_len), Some(exp)) = (total, expected_size)
        && total_len != exp
    {
        return false;
    }
    if let Some(sent) = sent_if_range
        && sent.starts_with('"')
        && let Some(resp_etag) = headers
            .get(ETAG)
            .and_then(|v| v.to_str().ok())
            .map(str::trim)
        && resp_etag != sent
    {
        return false;
    }
    true
}

fn part_path_for(dest: &Path) -> PathBuf {
    let name = dest
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("download");
    dest.with_file_name(format!("{name}.part"))
}

fn unique_part_path_for(dest: &Path) -> PathBuf {
    let name = dest
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("download");
    let seq = DOWNLOAD_PART_SEQ.fetch_add(1, Ordering::Relaxed);
    dest.with_file_name(format!(".{name}.{}.{seq}.part", std::process::id()))
}

fn short_sha256(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    hex::encode(&digest[..12])
}

async fn sleep_backoff(attempt: u32, cancel: &CancellationToken) -> Result<(), NetError> {
    let delay = Duration::from_millis(400 * (1u64 << attempt));
    tokio::select! {
        _ = cancel.cancelled() => Err(NetError::Cancelled),
        _ = tokio::time::sleep(delay) => Ok(()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn verifies_sha1_and_sha256() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("sample.bin");
        fs::write(&path, b"nightclient").unwrap();
        let sha1 = compute_sha1_file(&path).unwrap();
        let sha256 = compute_sha256_file(&path).unwrap();
        assert!(verify_file_sync(&path, Some(&ExpectedHash::Sha1(sha1)), Some(11)));
        assert!(verify_file_sync(
            &path,
            Some(&ExpectedHash::Sha256(sha256)),
            Some(11)
        ));
        assert!(!verify_file_sync(
            &path,
            Some(&ExpectedHash::Sha1("0000".into())),
            Some(11)
        ));
    }

    #[test]
    fn parses_and_validates_content_range_and_if_range_validators() {
        assert_eq!(parse_content_range("bytes 10-19/20"), Some((10, 19, Some(20))));
        assert_eq!(parse_content_range("Bytes 10-19/*"), Some((10, 19, None)));
        assert_eq!(parse_content_range("bytes 10-5/20"), None);
        assert_eq!(parse_content_range("bytes 10-20/20"), None);
        assert_eq!(parse_content_range("bytes */20"), None);
        assert_eq!(parse_content_range("items 0-9/10"), None);

        let mut headers = HeaderMap::new();
        headers.insert(CONTENT_RANGE, "bytes 5-10/11".parse().unwrap());
        headers.insert(ETAG, "\"v1\"".parse().unwrap());
        assert!(validate_partial_response(&headers, 5, Some(11), Some("\"v1\"")));
        assert!(!validate_partial_response(&headers, 0, Some(11), Some("\"v1\"")));
        assert!(!validate_partial_response(&headers, 5, Some(12), Some("\"v1\"")));
        assert!(!validate_partial_response(&headers, 5, Some(11), Some("\"v2\"")));

        let empty = HeaderMap::new();
        assert!(!validate_partial_response(&empty, 5, Some(11), None));

        let mut weak_etag = HeaderMap::new();
        weak_etag.insert(ETAG, "W/\"weak\"".parse().unwrap());
        weak_etag.insert(
            LAST_MODIFIED,
            "Wed, 21 Oct 2015 07:28:00 GMT".parse().unwrap(),
        );
        assert_eq!(
            extract_if_range_validator(&weak_etag).as_deref(),
            Some("Wed, 21 Oct 2015 07:28:00 GMT")
        );

        let mut strong_etag = HeaderMap::new();
        strong_etag.insert(ETAG, "\"strong\"".parse().unwrap());
        assert_eq!(
            extract_if_range_validator(&strong_etag).as_deref(),
            Some("\"strong\"")
        );
    }

    async fn read_http_request(sock: &mut tokio::net::TcpStream) -> String {
        use tokio::io::AsyncReadExt;
        let mut req = Vec::new();
        let mut buf = [0u8; 1024];
        while let Ok(n) = sock.read(&mut buf).await {
            if n == 0 {
                break;
            }
            req.extend_from_slice(&buf[..n]);
            if req.windows(4).any(|w| w == b"\r\n\r\n") || req.len() >= 16 * 1024 {
                break;
            }
        }
        String::from_utf8_lossy(&req).into_owned()
    }

    #[tokio::test]
    async fn fetch_json_cached_heals_missing_body_clears_stale_etag_and_falls_back_on_bad_200() {
        let dir = tempfile::tempdir().unwrap();
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let step = Arc::new(AtomicUsize::new(0));
        let saw_if_none_match_on_step0 = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let step_srv = Arc::clone(&step);
        let inm_srv = Arc::clone(&saw_if_none_match_on_step0);

        let srv = tokio::spawn(async move {
            loop {
                let Ok((mut sock, _)) = listener.accept().await else {
                    break;
                };
                let req = read_http_request(&mut sock).await;
                let cur = step_srv.fetch_add(1, Ordering::SeqCst);
                let resp = match cur {
                    0 => {
                        if req.to_ascii_lowercase().contains("if-none-match:") {
                            inm_srv.store(true, Ordering::SeqCst);
                        }
                        let body = r#"{"ok":1}"#;
                        format!(
                            "HTTP/1.1 200 OK\r\nETag: \"v2\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        )
                    }
                    1 => {
                        let body = r#"{"ok":2}"#;
                        format!(
                            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        )
                    }
                    _ => {
                        let body = "<html>captive portal</html>";
                        format!(
                            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        )
                    }
                };
                let _ = sock.write_all(resp.as_bytes()).await;
                let _ = sock.shutdown().await;
            }
        });

        let url = format!("http://{addr}/manifest.json");
        let key = short_sha256(url.as_bytes());
        let body_path = dir.path().join(format!("{key}.json"));
        let etag_path = dir.path().join(format!("{key}.etag"));
        fs::write(&etag_path, b"\"v1\"").unwrap();

        let net = NetClient::new(NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();

        // 1. Orphaned ETag with missing body must not send If-None-Match and must heal cache.
        let v1: serde_json::Value = net.fetch_json_cached(&url, dir.path(), &cancel).await.unwrap();
        assert_eq!(v1["ok"], 1);
        assert!(!saw_if_none_match_on_step0.load(Ordering::SeqCst));
        assert!(body_path.is_file());
        assert_eq!(fs::read_to_string(&etag_path).unwrap(), "\"v2\"");

        // 2. 200 OK without ETag must remove stale etag_path.
        let v2: serde_json::Value = net.fetch_json_cached(&url, dir.path(), &cancel).await.unwrap();
        assert_eq!(v2["ok"], 2);
        assert!(!etag_path.exists());

        // 3. Captive-portal 200 HTML must fall back to valid cached body_path.
        let v3: serde_json::Value = net.fetch_json_cached(&url, dir.path(), &cancel).await.unwrap();
        assert_eq!(v3["ok"], 2);
        assert_eq!(step.load(Ordering::SeqCst), 3);

        srv.abort();
    }

    #[tokio::test]
    async fn download_file_validates_206_reports_416_and_tracks_progress_without_double_counting() {
        let dir = tempfile::tempdir().unwrap();
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let bad206_hits = Arc::new(AtomicUsize::new(0));
        let retry200_hits = Arc::new(AtomicUsize::new(0));
        let ifrange_hits = Arc::new(AtomicUsize::new(0));
        let bad206_srv = Arc::clone(&bad206_hits);
        let retry200_srv = Arc::clone(&retry200_hits);
        let ifrange_srv = Arc::clone(&ifrange_hits);

        let srv = tokio::spawn(async move {
            loop {
                let Ok((mut sock, _)) = listener.accept().await else {
                    break;
                };
                let req = read_http_request(&mut sock).await;
                let lower = req.to_ascii_lowercase();
                if req.starts_with("GET /always416 ") {
                    let resp = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    let _ = sock.write_all(resp.as_bytes()).await;
                } else if req.starts_with("GET /resume ") {
                    if lower.contains("range: bytes=5-") {
                        let resp = "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes 5-10/11\r\nContent-Length: 6\r\nConnection: close\r\n\r\n world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else {
                        let resp = "HTTP/1.1 200 OK\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    }
                } else if req.starts_with("GET /bad206 ") {
                    let n = bad206_srv.fetch_add(1, Ordering::SeqCst);
                    if n == 0 {
                        // Mismatched Content-Range start (0 instead of 5): must be rejected!
                        let resp = "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes 0-10/11\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else if lower.contains("range:") {
                        let resp = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else {
                        let resp = "HTTP/1.1 200 OK\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    }
                } else if req.starts_with("GET /retry200 ") {
                    let n = retry200_srv.fetch_add(1, Ordering::SeqCst);
                    if n == 0 {
                        // Mid-body disconnect without ETag/Last-Modified.
                        let resp = "HTTP/1.1 200 OK\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else if lower.contains("range:") {
                        // Unhashed retry without ETag/Last-Modified must NOT send Range!
                        let resp = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else {
                        let resp = "HTTP/1.1 200 OK\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    }
                } else if req.starts_with("GET /ifrange ") {
                    let n = ifrange_srv.fetch_add(1, Ordering::SeqCst);
                    if n == 0 {
                        let resp = "HTTP/1.1 200 OK\r\nETag: \"v1\"\r\nContent-Length: 11\r\nConnection: close\r\n\r\nhello";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else if lower.contains("range: bytes=5-") && lower.contains("if-range: \"v1\"") {
                        let resp = "HTTP/1.1 206 Partial Content\r\nETag: \"v1\"\r\nContent-Range: bytes 5-10/11\r\nContent-Length: 6\r\nConnection: close\r\n\r\n world";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    } else {
                        let resp = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        let _ = sock.write_all(resp.as_bytes()).await;
                    }
                }
                let _ = sock.shutdown().await;
            }
        });

        let net = NetClient::new(NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        let expected_sha256 = hex::encode(Sha256::digest(b"hello world"));

        // 1. Persistent 416 must report HttpStatus { status: 416 }, NOT NoUrls.
        let err416 = net
            .download_file(
                &DownloadItem::single(format!("http://{addr}/always416"), dir.path().join("a.bin")),
                &cancel,
                |_| {},
            )
            .await
            .unwrap_err();
        assert!(matches!(err416, NetError::HttpStatus { status: 416, .. }));

        // 2. Cross-run 206 resume reports resumed bytes + downloaded bytes = 11.
        let resume_dest = dir.path().join("resume.bin");
        fs::write(part_path_for(&resume_dest), b"hello").unwrap();
        let resume_item = DownloadItem {
            urls: vec![format!("http://{addr}/resume")],
            dest: resume_dest.clone(),
            expected_hash: Some(ExpectedHash::Sha256(expected_sha256.clone())),
            expected_size: Some(11),
            label: "resume.bin".into(),
        };
        let mut resume_deltas = 0u64;
        net.download_file(&resume_item, &cancel, |d| resume_deltas += d)
            .await
            .unwrap();
        assert_eq!(fs::read(&resume_dest).unwrap(), b"hello world");
        assert_eq!(resume_deltas, 11);

        // 3. Invalid 206 Content-Range is discarded and cleanly retried from byte 0.
        let bad206_dest = dir.path().join("bad206.bin");
        fs::write(part_path_for(&bad206_dest), b"hello").unwrap();
        let bad206_item = DownloadItem {
            urls: vec![format!("http://{addr}/bad206")],
            dest: bad206_dest.clone(),
            expected_hash: Some(ExpectedHash::Sha256(expected_sha256)),
            expected_size: Some(11),
            label: "bad206.bin".into(),
        };
        let mut bad206_deltas = 0u64;
        net.download_file(&bad206_item, &cancel, |d| bad206_deltas += d)
            .await
            .unwrap();
        assert_eq!(fs::read(&bad206_dest).unwrap(), b"hello world");
        assert_eq!(bad206_deltas, 11);

        // 4. Retry from byte 0 after mid-stream disconnect must NOT double-count progress.
        let retry_dest = dir.path().join("retry.bin");
        let retry_item = DownloadItem::single(format!("http://{addr}/retry200"), retry_dest.clone());
        let mut retry_deltas = 0u64;
        net.download_file(&retry_item, &cancel, |d| retry_deltas += d)
            .await
            .unwrap();
        assert_eq!(fs::read(&retry_dest).unwrap(), b"hello world");
        assert_eq!(retry_deltas, 11);

        // 5. Unhashed retry with strong ETag sends If-Range and resumes cleanly without double-counting.
        let ifrange_dest = dir.path().join("ifrange.bin");
        let ifrange_item =
            DownloadItem::single(format!("http://{addr}/ifrange"), ifrange_dest.clone());
        let mut ifrange_deltas = 0u64;
        net.download_file(&ifrange_item, &cancel, |d| ifrange_deltas += d)
            .await
            .unwrap();
        assert_eq!(fs::read(&ifrange_dest).unwrap(), b"hello world");
        assert_eq!(ifrange_deltas, 11);
        assert_eq!(bad206_hits.load(Ordering::SeqCst), 2);
        assert_eq!(retry200_hits.load(Ordering::SeqCst), 2);
        assert_eq!(ifrange_hits.load(Ordering::SeqCst), 2);

        srv.abort();
    }

    #[tokio::test]
    async fn concurrent_download_file_same_dest_does_not_corrupt() {
        let dir = tempfile::tempdir().unwrap();
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let payload = Arc::new(vec![0x5Au8; 32 * 1024]);
        let hits = Arc::new(AtomicUsize::new(0));
        let payload_srv = Arc::clone(&payload);
        let hits_srv = Arc::clone(&hits);

        let srv = tokio::spawn(async move {
            loop {
                let Ok((mut sock, _)) = listener.accept().await else {
                    break;
                };
                hits_srv.fetch_add(1, Ordering::SeqCst);
                let _ = read_http_request(&mut sock).await;
                let headers = format!(
                    "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                    payload_srv.len()
                );
                let _ = sock.write_all(headers.as_bytes()).await;
                let mid = payload_srv.len() / 2;
                let _ = sock.write_all(&payload_srv[..mid]).await;
                let _ = sock.flush().await;
                tokio::time::sleep(Duration::from_millis(15)).await;
                let _ = sock.write_all(&payload_srv[mid..]).await;
                let _ = sock.shutdown().await;
            }
        });

        let net = NetClient::new(NetConfig::default()).unwrap();
        let cancel = CancellationToken::new();
        let dest = dir.path().join("shared.jar");
        let item = DownloadItem::single(format!("http://{addr}/shared.jar"), dest.clone());

        let (r1, r2) = tokio::join!(
            net.download_file(&item, &cancel, |_| {}),
            net.download_file(&item, &cancel, |_| {}),
        );
        assert_eq!(r1.unwrap(), payload.len() as u64);
        assert_eq!(r2.unwrap(), payload.len() as u64);
        assert_eq!(fs::read(&dest).unwrap(), *payload);
        assert_eq!(hits.load(Ordering::SeqCst), 1);

        srv.abort();
    }
}
