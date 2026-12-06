use crate::replay::types::{AudioSample, RamGopData, SharedRamGop, VideoSample};
use std::collections::VecDeque;
use std::fs::{self, File};
use std::io::{BufReader, BufWriter, Read, Write};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};

const SEG_MAGIC: &[u8; 4] = b"NCGP";
const RING_DIR_PREFIX: &str = ".nightclient-ring-";

/// Advises the OS kernel (Linux) to drop pages of `file` from page cache so multi-GB replay
/// ring buffers & clip exports never evict Minecraft's working set or trigger swap storms!
#[cfg(target_os = "linux")]
pub fn advise_dontneed(file: &File, offset: i64, len: i64) {
    use std::os::unix::io::AsRawFd;
    unsafe {
        libc::posix_fadvise(file.as_raw_fd(), offset, len, libc::POSIX_FADV_DONTNEED);
    }
}

#[cfg(not(target_os = "linux"))]
pub fn advise_dontneed(_file: &File, _offset: i64, _len: i64) {}

#[derive(Debug)]
pub struct DiskRingDirGuard {
    pub dir: PathBuf,
}

impl Drop for DiskRingDirGuard {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.dir);
    }
}

#[derive(Debug)]
pub struct DiskGopGuard {
    pub path: PathBuf,
    _dir_guard: Option<Arc<DiskRingDirGuard>>,
}

impl Drop for DiskGopGuard {
    fn drop(&mut self) {
        let _ = fs::remove_file(&self.path);
    }
}

#[derive(Debug, Clone)]
pub enum GopStorage {
    Ram(SharedRamGop),
    Disk(Arc<DiskGopGuard>),
}

#[derive(Debug, Clone)]
pub struct SealedGop {
    pub id: u64,
    pub start_pts_us: i64,
    pub end_pts_us: i64,
    pub byte_size: u64,
    pub storage: GopStorage,
}

pub struct PendingDiskSpill {
    pub gop_id: u64,
    pub path: PathBuf,
    pub data: SharedRamGop,
    pub dir_guard: Option<Arc<DiskRingDirGuard>>,
}

impl PendingDiskSpill {
    pub fn write_to_disk(self) -> Option<(u64, Arc<DiskGopGuard>)> {
        if write_disk_gop(&self.path, &self.data.video, &self.data.audio).is_ok() {
            Some((
                self.gop_id,
                Arc::new(DiskGopGuard {
                    path: self.path,
                    _dir_guard: self.dir_guard,
                }),
            ))
        } else {
            None
        }
    }
}

pub enum StreamedSample<'a> {
    Video {
        data: &'a [u8],
        pts_us: i64,
        dts_us: i64,
        is_keyframe: bool,
    },
    Audio {
        data: &'a [u8],
        pts_us: i64,
        duration_samples: u32,
    },
}

/// Snapshot taken in < 0.5 ms without blocking live recording while background thread streams MP4.
pub struct RingSnapshot {
    pub gops: Vec<SealedGop>,
    pub tail_video: Vec<VideoSample>,
    pub tail_audio: Vec<AudioSample>,
}

impl RingSnapshot {
    /// Streams every video and audio sample in GOP-interleaved order using O(1) RAM (no bulk clone
    /// or full-clip read into heap memory).
    pub fn stream_samples<F>(&self, mut on_sample: F) -> Result<(), String>
    where
        F: FnMut(StreamedSample<'_>) -> Result<(), String>,
    {
        let mut scratch: Vec<u8> = Vec::with_capacity(256 * 1024);
        for gop in &self.gops {
            match &gop.storage {
                GopStorage::Ram(ram) => {
                    for v in &ram.video {
                        on_sample(StreamedSample::Video {
                            data: &v.data,
                            pts_us: v.pts_us,
                            dts_us: v.dts_us,
                            is_keyframe: v.is_keyframe,
                        })?;
                    }
                    for a in &ram.audio {
                        on_sample(StreamedSample::Audio {
                            data: &a.data,
                            pts_us: a.pts_us,
                            duration_samples: a.duration_samples,
                        })?;
                    }
                }
                GopStorage::Disk(guard) => {
                    stream_disk_gop(&guard.path, &mut scratch, &mut on_sample)?;
                }
            }
            // Yield gently between 2-second GOPs so the game render thread always wins scheduling
            std::thread::yield_now();
        }
        for v in &self.tail_video {
            on_sample(StreamedSample::Video {
                data: &v.data,
                pts_us: v.pts_us,
                dts_us: v.dts_us,
                is_keyframe: v.is_keyframe,
            })?;
        }
        for a in &self.tail_audio {
            on_sample(StreamedSample::Audio {
                data: &a.data,
                pts_us: a.pts_us,
                duration_samples: a.duration_samples,
            })?;
        }
        Ok(())
    }

    /// Materializes all samples in RAM (used by small unit tests).
    #[cfg(test)]
    pub fn materialize(self) -> Result<(Vec<VideoSample>, Vec<AudioSample>), String> {
        let mut video = Vec::new();
        let mut audio = Vec::new();
        self.stream_samples(|sample| {
            match sample {
                StreamedSample::Video { data, pts_us, dts_us, is_keyframe } => {
                    video.push(VideoSample {
                        data: data.to_vec(),
                        pts_us,
                        dts_us,
                        is_keyframe,
                    });
                }
                StreamedSample::Audio { data, pts_us, duration_samples } => {
                    audio.push(AudioSample {
                        data: data.to_vec(),
                        pts_us,
                        duration_samples,
                    });
                }
            }
            Ok(())
        })?;
        Ok((video, audio))
    }
}

pub struct ReplayRingBuffer {
    max_duration_us: i64,
    use_disk: bool,
    temp_dir: Option<Arc<DiskRingDirGuard>>,
    next_seg_id: u64,

    sealed: VecDeque<SealedGop>,
    cur_video: Vec<VideoSample>,
    cur_audio: Vec<AudioSample>,
    cur_bytes: u64,
    sealed_bytes: u64,
}

impl ReplayRingBuffer {
    pub fn new(duration_sec: u32, use_disk: bool, output_dir: &str) -> Self {
        let temp_dir = if use_disk {
            // IMPORTANT: Store disk ring segments inside `output_dir` (real SSD/NVMe),
            // NEVER in `/tmp` which is almost always a RAM-backed `tmpfs` on Linux!
            let base = if !output_dir.trim().is_empty() {
                PathBuf::from(output_dir)
            } else {
                std::env::temp_dir()
            };
            let _ = fs::create_dir_all(&base);
            cleanup_stale_ring_dirs(&base);

            let stamp = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .map(|d| d.as_millis())
                .unwrap_or(0);
            let dir = base.join(format!("{RING_DIR_PREFIX}{}-{stamp}", std::process::id()));
            if fs::create_dir_all(&dir).is_ok() {
                Some(Arc::new(DiskRingDirGuard { dir }))
            } else {
                None
            }
        } else {
            None
        };

        Self {
            max_duration_us: (duration_sec.max(10) as i64) * 1_000_000,
            use_disk: temp_dir.is_some(),
            temp_dir,
            next_seg_id: 1,
            sealed: VecDeque::new(),
            cur_video: Vec::with_capacity(128),
            cur_audio: Vec::with_capacity(128),
            cur_bytes: 0,
            sealed_bytes: 0,
        }
    }

    pub fn is_using_disk(&self) -> bool {
        self.use_disk
    }

    /// Pushes an encoded video sample. Never performs disk I/O inside this call: if a GOP seals
    /// in Disk mode, returns `Some(PendingDiskSpill)` to be written outside any lock.
    pub fn push_video(&mut self, sample: VideoSample) -> Option<PendingDiskSpill> {
        let mut spill = None;
        if sample.is_keyframe && !self.cur_video.is_empty() {
            spill = self.seal_current_gop();
        }
        // Discard leading non-keyframes before the very first IDR
        if self.cur_video.is_empty() && !sample.is_keyframe {
            return spill;
        }
        self.cur_bytes += sample.data.len() as u64;
        let newest_pts = sample.pts_us;
        self.cur_video.push(sample);
        self.evict_expired(newest_pts);
        spill
    }

    /// Replaces the in-RAM copy of an already-sealed GOP with its persisted SSD file guard,
    /// immediately freeing its RAM bytes.
    pub fn commit_disk_spill(&mut self, gop_id: u64, guard: Arc<DiskGopGuard>) {
        // Search from back (almost always the newest sealed GOP)
        for gop in self.sealed.iter_mut().rev() {
            if gop.id == gop_id {
                gop.storage = GopStorage::Disk(guard);
                return;
            }
        }
        // If already evicted before spill completed, `guard` drops here and removes the file.
    }

    pub fn push_audio(&mut self, sample: AudioSample) {
        if self.cur_video.is_empty() && self.sealed.is_empty() {
            return;
        }
        self.cur_bytes += sample.data.len() as u64;
        self.cur_audio.push(sample);
    }

    pub fn buffered_ms(&self) -> u64 {
        let start = self
            .sealed
            .front()
            .map(|g| g.start_pts_us)
            .or_else(|| self.cur_video.first().map(|v| v.pts_us));
        let end = self
            .cur_video
            .last()
            .map(|v| v.pts_us)
            .or_else(|| self.sealed.back().map(|g| g.end_pts_us));
        match (start, end) {
            (Some(s), Some(e)) if e >= s => ((e - s) / 1000) as u64,
            _ => 0,
        }
    }

    pub fn buffered_bytes(&self) -> u64 {
        self.sealed_bytes + self.cur_bytes
    }

    pub fn snapshot(&self, requested_duration_sec: u32) -> RingSnapshot {
        let req_us = (requested_duration_sec.max(5) as i64) * 1_000_000;
        let newest_pts = self
            .cur_video
            .last()
            .map(|v| v.pts_us)
            .or_else(|| self.sealed.back().map(|g| g.end_pts_us))
            .unwrap_or(0);
        let cutoff = newest_pts - req_us;

        // Include from the first sealed GOP whose end_pts >= cutoff (starts on exact IDR keyframe!)
        let mut gops = Vec::with_capacity(self.sealed.len());
        let mut started = false;
        for g in &self.sealed {
            if !started && g.end_pts_us >= cutoff {
                started = true;
            }
            if started {
                gops.push(g.clone());
            }
        }
        RingSnapshot {
            gops,
            tail_video: self.cur_video.clone(),
            tail_audio: self.cur_audio.clone(),
        }
    }

    fn seal_current_gop(&mut self) -> Option<PendingDiskSpill> {
        if self.cur_video.is_empty() {
            return None;
        }
        let start_pts_us = self.cur_video.first().map(|v| v.pts_us).unwrap_or(0);
        let end_pts_us = self.cur_video.last().map(|v| v.pts_us).unwrap_or(start_pts_us);
        let video = std::mem::take(&mut self.cur_video);
        let audio = std::mem::take(&mut self.cur_audio);
        let byte_size = self.cur_bytes;
        self.cur_bytes = 0;

        let id = self.next_seg_id;
        self.next_seg_id += 1;

        let ram = Arc::new(RamGopData { video, audio });
        let spill = if self.use_disk {
            self.temp_dir.as_ref().map(|dir_guard| PendingDiskSpill {
                gop_id: id,
                path: dir_guard.dir.join(format!("gop_{id:06}.bin")),
                data: Arc::clone(&ram),
                dir_guard: Some(Arc::clone(dir_guard)),
            })
        } else {
            None
        };

        self.sealed_bytes += byte_size;
        self.sealed.push_back(SealedGop {
            id,
            start_pts_us,
            end_pts_us,
            byte_size,
            storage: GopStorage::Ram(ram),
        });
        spill
    }

    fn evict_expired(&mut self, newest_pts_us: i64) {
        // Keep one extra GOP margin (+3s) so the requested duration is always fully covered
        let keep_after = newest_pts_us - (self.max_duration_us + 3_000_000);
        while self.sealed.len() > 1 {
            let should_drop = self
                .sealed
                .front()
                .map(|g| g.end_pts_us < keep_after)
                .unwrap_or(false);
            if should_drop {
                if let Some(old) = self.sealed.pop_front() {
                    self.sealed_bytes = self.sealed_bytes.saturating_sub(old.byte_size);
                }
            } else {
                break;
            }
        }
    }
}

impl Drop for ReplayRingBuffer {
    fn drop(&mut self) {
        self.sealed.clear();
        self.temp_dir.take();
    }
}

/// Removes leftover `.nightclient-ring-<pid>-*` directories left behind if a previous JVM crashed.
fn cleanup_stale_ring_dirs(base: &Path) {
    let Ok(entries) = fs::read_dir(base) else {
        return;
    };
    let my_pid = std::process::id();
    for entry in entries.flatten() {
        let name = entry.file_name();
        let Some(name_str) = name.to_str() else {
            continue;
        };
        if !name_str.starts_with(RING_DIR_PREFIX) {
            continue;
        }
        let rest = &name_str[RING_DIR_PREFIX.len()..];
        let pid_str = rest.split('-').next().unwrap_or("");
        let Ok(pid) = pid_str.parse::<u32>() else {
            continue;
        };
        if pid == my_pid {
            continue;
        }
        if !is_pid_alive(pid) {
            let _ = fs::remove_dir_all(entry.path());
        }
    }
}

#[cfg(target_os = "linux")]
fn is_pid_alive(pid: u32) -> bool {
    Path::new(&format!("/proc/{pid}")).exists()
}

#[cfg(target_os = "macos")]
fn is_pid_alive(pid: u32) -> bool {
    if pid == 0 {
        return false;
    }
    unsafe {
        if libc::kill(pid as libc::pid_t, 0) == 0 {
            return true;
        }
        std::io::Error::last_os_error().raw_os_error() == Some(libc::EPERM)
    }
}

#[cfg(target_os = "windows")]
fn is_pid_alive(pid: u32) -> bool {
    if pid == 0 {
        return false;
    }
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn OpenProcess(desired_access: u32, inherit_handle: i32, process_id: u32) -> *mut std::ffi::c_void;
        fn GetExitCodeProcess(process: *mut std::ffi::c_void, exit_code: *mut u32) -> i32;
        fn CloseHandle(handle: *mut std::ffi::c_void) -> i32;
    }
    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
    const STILL_ACTIVE: u32 = 259;
    unsafe {
        let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if h.is_null() {
            return false;
        }
        let mut code: u32 = 0;
        let ok = GetExitCodeProcess(h, &mut code) != 0 && code == STILL_ACTIVE;
        CloseHandle(h);
        ok
    }
}

#[cfg(not(any(target_os = "linux", target_os = "macos", target_os = "windows")))]
fn is_pid_alive(_pid: u32) -> bool {
    false
}

fn write_disk_gop(
    path: &PathBuf,
    video: &[VideoSample],
    audio: &[AudioSample],
) -> Result<(), String> {
    let f = File::create(path).map_err(|e| e.to_string())?;
    let mut w = BufWriter::with_capacity(256 * 1024, f);
    w.write_all(SEG_MAGIC).map_err(|e| e.to_string())?;
    w.write_all(&(video.len() as u32).to_le_bytes())
        .map_err(|e| e.to_string())?;
    w.write_all(&(audio.len() as u32).to_le_bytes())
        .map_err(|e| e.to_string())?;

    for s in video {
        w.write_all(&s.pts_us.to_le_bytes()).map_err(|e| e.to_string())?;
        w.write_all(&s.dts_us.to_le_bytes()).map_err(|e| e.to_string())?;
        w.write_all(&[if s.is_keyframe { 1u8 } else { 0u8 }])
            .map_err(|e| e.to_string())?;
        w.write_all(&(s.data.len() as u32).to_le_bytes())
            .map_err(|e| e.to_string())?;
        w.write_all(&s.data).map_err(|e| e.to_string())?;
    }
    for a in audio {
        w.write_all(&a.pts_us.to_le_bytes()).map_err(|e| e.to_string())?;
        w.write_all(&a.duration_samples.to_le_bytes())
            .map_err(|e| e.to_string())?;
        w.write_all(&(a.data.len() as u32).to_le_bytes())
            .map_err(|e| e.to_string())?;
        w.write_all(&a.data).map_err(|e| e.to_string())?;
    }
    w.flush().map_err(|e| e.to_string())?;
    advise_dontneed(w.get_ref(), 0, 0);
    Ok(())
}

fn stream_disk_gop<F>(
    path: &PathBuf,
    scratch: &mut Vec<u8>,
    on_sample: &mut F,
) -> Result<(), String>
where
    F: FnMut(StreamedSample<'_>) -> Result<(), String>,
{
    let f = File::open(path).map_err(|e| format!("Failed opening GOP segment: {e}"))?;
    let mut r = BufReader::with_capacity(256 * 1024, f);
    let mut magic = [0u8; 4];
    r.read_exact(&mut magic).map_err(|e| e.to_string())?;
    if &magic != SEG_MAGIC {
        return Err("Corrupt replay GOP segment magic".to_string());
    }
    let vcount = read_u32(&mut r)? as usize;
    let acount = read_u32(&mut r)? as usize;

    for _ in 0..vcount {
        let pts_us = read_i64(&mut r)?;
        let dts_us = read_i64(&mut r)?;
        let mut kf = [0u8; 1];
        r.read_exact(&mut kf).map_err(|e| e.to_string())?;
        let dlen = read_u32(&mut r)? as usize;
        if dlen > scratch.len() {
            scratch.resize(dlen, 0);
        }
        r.read_exact(&mut scratch[..dlen]).map_err(|e| e.to_string())?;
        on_sample(StreamedSample::Video {
            data: &scratch[..dlen],
            pts_us,
            dts_us,
            is_keyframe: kf[0] != 0,
        })?;
    }
    for _ in 0..acount {
        let pts_us = read_i64(&mut r)?;
        let duration_samples = read_u32(&mut r)?;
        let dlen = read_u32(&mut r)? as usize;
        if dlen > scratch.len() {
            scratch.resize(dlen, 0);
        }
        r.read_exact(&mut scratch[..dlen]).map_err(|e| e.to_string())?;
        on_sample(StreamedSample::Audio {
            data: &scratch[..dlen],
            pts_us,
            duration_samples,
        })?;
    }
    advise_dontneed(r.get_ref(), 0, 0);
    Ok(())
}

fn read_u32<R: Read>(r: &mut R) -> Result<u32, String> {
    let mut b = [0u8; 4];
    r.read_exact(&mut b).map_err(|e| e.to_string())?;
    Ok(u32::from_le_bytes(b))
}

fn read_i64<R: Read>(r: &mut R) -> Result<i64, String> {
    let mut b = [0u8; 8];
    r.read_exact(&mut b).map_err(|e| e.to_string())?;
    Ok(i64::from_le_bytes(b))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ring_buffer_evicts_old_gops_in_both_ram_and_disk_modes() {
        let base_dir = std::env::temp_dir().join("nightclient-ring-unit-test");
        let _ = fs::create_dir_all(&base_dir);
        let base_str = base_dir.to_string_lossy().into_owned();
        for use_disk in [false, true] {
            let mut ring = ReplayRingBuffer::new(10, use_disk, &base_str);
            // Push 20 seconds of 2-second GOPs (10 GOPs)
            for sec in 0..20i64 {
                if let Some(spill) = ring.push_video(VideoSample {
                    data: vec![sec as u8; 128],
                    pts_us: sec * 1_000_000,
                    dts_us: sec * 1_000_000,
                    is_keyframe: sec % 2 == 0,
                }) {
                    if let Some((gid, guard)) = spill.write_to_disk() {
                        ring.commit_disk_spill(gid, guard);
                    }
                }
                ring.push_audio(AudioSample {
                    data: vec![0xAA; 32],
                    pts_us: sec * 1_000_000,
                    duration_samples: 1024,
                });
            }
            assert!(ring.buffered_ms() >= 10_000 && ring.buffered_ms() <= 15_000);
            let snap = ring.snapshot(10);
            let (v, a) = snap.materialize().unwrap();
            assert!(!v.is_empty());
            assert!(v[0].is_keyframe, "Snapshot must begin on IDR keyframe");
            assert!(!a.is_empty());
        }
        let _ = fs::remove_dir_all(&base_dir);
    }
}
