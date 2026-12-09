#![allow(dead_code)]

pub mod audio_capture;
pub mod encoder;
pub mod gl_capture;
pub mod mp4_muxer;
pub mod ring_buffer;
pub mod types;

use crate::gl_api::{GLuint, GlApi};
use audio_capture::{GameAudioCapture, PcmChunk};
use encoder::{create_best_audio_encoder, create_best_video_encoder};
use gl_capture::{CapturedFrame, GlNv12Capture, rgba_to_nv12_bt709};
use mp4_muxer::write_mp4_from_snapshot;
use parking_lot::{Condvar, Mutex};
use ring_buffer::{PendingDiskSpill, ReplayRingBuffer};
use std::collections::VecDeque;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::thread::{self, JoinHandle};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use types::{
    AudioCodecConfig, AudioSample, Nv12Frame, ReplayConfig, ReplayStatus, SaveResult,
    VideoCodecConfig, VideoSample,
};

static ACTIVE_ASYNC_STOPS: AtomicUsize = AtomicUsize::new(0);
static ASYNC_STOP_LOCK: Mutex<()> = Mutex::new(());
static ASYNC_STOP_CV: Condvar = Condvar::new();

pub fn wait_for_async_stops(max_wait: Duration) {
    let deadline = Instant::now() + max_wait;
    let mut guard = ASYNC_STOP_LOCK.lock();
    while ACTIVE_ASYNC_STOPS.load(Ordering::Acquire) > 0 {
        let now = Instant::now();
        if now >= deadline {
            break;
        }
        ASYNC_STOP_CV.wait_for(&mut guard, deadline - now);
    }
}

struct AsyncStopGuard;

impl Drop for AsyncStopGuard {
    fn drop(&mut self) {
        let _guard = ASYNC_STOP_LOCK.lock();
        ACTIVE_ASYNC_STOPS.fetch_sub(1, Ordering::AcqRel);
        ASYNC_STOP_CV.notify_all();
    }
}

type WorkerInitSync = Arc<(Mutex<Option<Result<String, String>>>, Condvar)>;

struct FrameMailbox {
    frames: VecDeque<CapturedFrame>,
    free_pool: Vec<(Vec<u8>, Vec<u8>)>,
    rgba_pool: Vec<Vec<u8>>,
}

struct RingState {
    ring: ReplayRingBuffer,
    video_cfg: VideoCodecConfig,
    audio_cfg: AudioCodecConfig,
}

pub struct ReplayEngine {
    cfg: ReplayConfig,
    encoder_name: String,
    using_disk_ring: bool,
    gl_capture: Option<GlNv12Capture>,
    start_instant: Instant,
    next_capture_ns: u64,
    frame_interval_ns: u64,

    mailbox: Arc<Mutex<FrameMailbox>>,
    frame_notify: Arc<Condvar>,
    scratch_ready: Vec<CapturedFrame>,
    scratch_pool: Vec<(Vec<u8>, Vec<u8>)>,
    ring_state: Arc<Mutex<RingState>>,
    last_error: Arc<Mutex<String>>,
    save_result: Arc<Mutex<Option<SaveResult>>>,
    has_save_result: Arc<AtomicBool>,

    stop_flag: Arc<AtomicBool>,
    saving_flag: Arc<AtomicBool>,
    audio_active_flag: Arc<AtomicBool>,
    buffered_ms: Arc<AtomicU64>,
    buffered_bytes: Arc<AtomicU64>,
    encoded_frames: Arc<AtomicU64>,
    dropped_frames: Arc<AtomicU64>,
    worker: Option<JoinHandle<()>>,
}

impl ReplayEngine {
    pub fn start(cfg: ReplayConfig) -> Result<Self, String> {
        let cfg = cfg.sanitized();
        let start_instant = Instant::now();

        let use_disk = cfg.use_disk_segments();
        let ring = ReplayRingBuffer::new(cfg.duration_sec, use_disk, &cfg.output_dir);
        let using_disk_ring = ring.is_using_disk();

        let ring_state = Arc::new(Mutex::new(RingState {
            ring,
            video_cfg: VideoCodecConfig::default(),
            audio_cfg: AudioCodecConfig::default(),
        }));
        let mailbox = Arc::new(Mutex::new(FrameMailbox {
            frames: VecDeque::with_capacity(8),
            free_pool: Vec::with_capacity(4),
            rgba_pool: Vec::with_capacity(4),
        }));
        let frame_notify = Arc::new(Condvar::new());
        let last_error = Arc::new(Mutex::new(String::new()));
        let save_result = Arc::new(Mutex::new(None));
        let has_save_result = Arc::new(AtomicBool::new(false));
        let stop_flag = Arc::new(AtomicBool::new(false));
        let saving_flag = Arc::new(AtomicBool::new(false));
        let audio_active_flag = Arc::new(AtomicBool::new(false));
        let buffered_ms = Arc::new(AtomicU64::new(0));
        let buffered_bytes = Arc::new(AtomicU64::new(0));
        let encoded_frames = Arc::new(AtomicU64::new(0));
        let dropped_frames = Arc::new(AtomicU64::new(0));

        let init_sync: WorkerInitSync = Arc::new((Mutex::new(None), Condvar::new()));

        let worker = spawn_encoder_worker(
            cfg.clone(),
            start_instant,
            Arc::clone(&init_sync),
            Arc::clone(&mailbox),
            Arc::clone(&frame_notify),
            Arc::clone(&ring_state),
            Arc::clone(&last_error),
            Arc::clone(&stop_flag),
            Arc::clone(&audio_active_flag),
            Arc::clone(&buffered_ms),
            Arc::clone(&buffered_bytes),
            Arc::clone(&encoded_frames),
        )?;

        let init_res = {
            let (lock, cv) = &*init_sync;
            let mut guard = lock.lock();
            while guard.is_none() {
                cv.wait(&mut guard);
            }
            guard.take().unwrap_or_else(|| Err("Replay worker failed to initialize".to_string()))
        };

        let enc_name = match init_res {
            Ok(name) => name,
            Err(err) => {
                let _ = worker.join();
                return Err(err);
            }
        };

        let frame_interval_ns = (1_000_000_000u64 / (cfg.fps.max(1) as u64)).max(1);

        Ok(Self {
            cfg,
            encoder_name: enc_name,
            using_disk_ring,
            gl_capture: None,
            start_instant,
            next_capture_ns: 0,
            frame_interval_ns,
            mailbox,
            frame_notify,
            scratch_ready: Vec::with_capacity(6),
            scratch_pool: Vec::with_capacity(4),
            ring_state,
            last_error,
            save_result,
            has_save_result,
            stop_flag,
            saving_flag,
            audio_active_flag,
            buffered_ms,
            buffered_bytes,
            encoded_frames,
            dropped_frames,
            worker: Some(worker),
        })
    }

    /// Called at end of Minecraft frame on the render thread.
    /// Does ZERO blocking I/O and returns in nanoseconds when frame pacing skips the frame.
    pub unsafe fn submit_gl_frame(
        &mut self,
        gl: &GlApi,
        src_tex_id: GLuint,
        src_w: u32,
        src_h: u32,
    ) -> bool {
        let now_ns = self.start_instant.elapsed().as_nanos() as u64;
        if now_ns < self.next_capture_ns {
            if let Some(ref mut cap) = self.gl_capture {
                self.scratch_ready.clear();
                cap.poll_completed_slots(gl, &mut self.scratch_ready, &mut self.scratch_pool);
                if !self.scratch_ready.is_empty() {
                    self.flush_scratch_frames();
                }
            }
            return false;
        }
        let next = self.next_capture_ns + self.frame_interval_ns;
        self.next_capture_ns = if next + self.frame_interval_ns < now_ns {
            now_ns + self.frame_interval_ns
        } else {
            next
        };

        if self.gl_capture.is_none() {
            match GlNv12Capture::new(gl, self.cfg.width, self.cfg.height) {
                Ok(cap) => self.gl_capture = Some(cap),
                Err(e) => {
                    *self.last_error.lock() = e;
                    return false;
                }
            }
        }

        self.scratch_ready.clear();
        let scheduled = if let Some(ref mut cap) = self.gl_capture {
            cap.capture_async(
                gl,
                src_tex_id,
                src_w,
                src_h,
                (now_ns / 1000) as i64,
                &mut self.scratch_ready,
                &mut self.scratch_pool,
            )
        } else {
            false
        };
        if !self.scratch_ready.is_empty() {
            self.flush_scratch_frames();
        }
        if !scheduled {
            self.dropped_frames.fetch_add(1, Ordering::Relaxed);
        }
        scheduled
    }

    pub fn submit_rgba_frame(
        &mut self,
        rgba: &[u8],
        src_w: u32,
        src_h: u32,
        flip_y: bool,
        pts_us_override: Option<i64>,
    ) -> bool {
        let pts_us = match pts_us_override {
            Some(p) => p,
            None => {
                let now_ns = self.start_instant.elapsed().as_nanos() as u64;
                if now_ns < self.next_capture_ns {
                    return false;
                }
                let next = self.next_capture_ns + self.frame_interval_ns;
                self.next_capture_ns = if next + self.frame_interval_ns < now_ns {
                    now_ns + self.frame_interval_ns
                } else {
                    next
                };
                (now_ns / 1000) as i64
            }
        };
        let mut buf = {
            let mut mb = self.mailbox.lock();
            mb.rgba_pool.pop().unwrap_or_else(|| Vec::with_capacity(rgba.len()))
        };
        buf.clear();
        buf.extend_from_slice(rgba);
        self.enqueue_captured_frame(CapturedFrame::Rgba {
            rgba: buf,
            src_w,
            src_h,
            flip_y,
            pts_us,
        });
        true
    }

    /// Directly pushes a pre-converted NV12 frame (used by unit/E2E tests).
    pub fn submit_nv12_frame(&mut self, y: Vec<u8>, uv: Vec<u8>, pts_us: i64) {
        self.enqueue_captured_frame(CapturedFrame::Owned(Nv12Frame {
            width: self.cfg.width,
            height: self.cfg.height,
            pts_us,
            y,
            uv,
        }));
    }

    fn flush_scratch_frames(&mut self) {
        let mut mb = self.mailbox.lock();
        for f in self.scratch_ready.drain(..) {
            if mb.frames.len() >= 6 {
                match mb.frames.pop_front() {
                    Some(CapturedFrame::Owned(old)) if mb.free_pool.len() < 4 => {
                        mb.free_pool.push((old.y, old.uv));
                    }
                    Some(CapturedFrame::Rgba { rgba, .. }) if mb.rgba_pool.len() < 4 => {
                        mb.rgba_pool.push(rgba);
                    }
                    _ => {}
                }
                self.dropped_frames.fetch_add(1, Ordering::Relaxed);
            }
            mb.frames.push_back(f);
        }
        while self.scratch_pool.len() < 4 {
            match mb.free_pool.pop() {
                Some(buf) => self.scratch_pool.push(buf),
                None => break,
            }
        }
        drop(mb);
        self.frame_notify.notify_one();
    }

    fn enqueue_captured_frame(&self, frame: CapturedFrame) {
        let mut mb = self.mailbox.lock();
        if mb.frames.len() >= 6 {
            match mb.frames.pop_front() {
                Some(CapturedFrame::Owned(old)) if mb.free_pool.len() < 4 => {
                    mb.free_pool.push((old.y, old.uv));
                }
                Some(CapturedFrame::Rgba { rgba, .. }) if mb.rgba_pool.len() < 4 => {
                    mb.rgba_pool.push(rgba);
                }
                _ => {}
            }
            self.dropped_frames.fetch_add(1, Ordering::Relaxed);
        }
        mb.frames.push_back(frame);
        drop(mb);
        self.frame_notify.notify_one();
    }

    /// Snapshots the last `requested_sec` (0 = configured duration) in < 0.5 ms and streams it
    /// to MP4 on a low-priority background thread using O(1) RAM (~4 MB even for 10-minute clips!).
    pub fn trigger_save(&self, requested_sec: u32, tag: Option<&str>) -> bool {
        if self
            .saving_flag
            .compare_exchange(false, true, Ordering::AcqRel, Ordering::Relaxed)
            .is_err()
        {
            return false; // save already in progress
        }

        let dur = if requested_sec > 0 {
            requested_sec.min(self.cfg.duration_sec)
        } else {
            self.cfg.duration_sec
        };

        // Never blocks on disk I/O: `ring_state` mutex is ONLY held for pure in-memory Vec ops!
        let (snapshot, video_cfg, audio_cfg) = {
            let sh = self.ring_state.lock();
            (
                sh.ring.snapshot(dur),
                sh.video_cfg.clone(),
                sh.audio_cfg,
            )
        };

        let out_path = build_clip_path(&self.cfg.output_dir, tag);
        let save_result = Arc::clone(&self.save_result);
        let has_save_result = Arc::clone(&self.has_save_result);
        let saving_flag = Arc::clone(&self.saving_flag);

        let spawned = thread::Builder::new()
            .name("nightclient-replay-save".to_string())
            .spawn(move || {
                lower_current_thread_priority();
                let result =
                    match write_mp4_from_snapshot(&out_path, &video_cfg, &audio_cfg, &snapshot) {
                        Ok((bytes, duration_ms)) => SaveResult {
                            ok: true,
                            path: out_path.to_string_lossy().into_owned(),
                            duration_ms,
                            bytes,
                            error: String::new(),
                        },
                        Err(err) => SaveResult {
                            ok: false,
                            path: String::new(),
                            duration_ms: 0,
                            bytes: 0,
                            error: err,
                        },
                    };
                drop(snapshot);
                *save_result.lock() = Some(result);
                has_save_result.store(true, Ordering::Release);
                saving_flag.store(false, Ordering::Release);
            });

        if spawned.is_err() {
            self.saving_flag.store(false, Ordering::Release);
            return false;
        }
        true
    }

    /// Synchronous save helper (used by automated tests).
    pub fn save_blocking(&self, requested_sec: u32, out_path: &Path) -> Result<(u64, u64), String> {
        let dur = if requested_sec > 0 { requested_sec } else { self.cfg.duration_sec };
        let (snapshot, video_cfg, audio_cfg) = {
            let sh = self.ring_state.lock();
            (sh.ring.snapshot(dur), sh.video_cfg.clone(), sh.audio_cfg)
        };
        write_mp4_from_snapshot(out_path, &video_cfg, &audio_cfg, &snapshot)
    }

    /// Lock-free fast path called every frame on Minecraft's render thread (~1 ns when idle).
    pub fn take_save_result(&self) -> Option<SaveResult> {
        if !self.has_save_result.swap(false, Ordering::AcqRel) {
            return None;
        }
        self.save_result.lock().take()
    }

    /// Lock-free status snapshot (never contends with `ring_state` or disk I/O).
    pub fn status(&self) -> ReplayStatus {
        let err = self
            .last_error
            .try_lock()
            .map(|e| e.clone())
            .unwrap_or_default();
        ReplayStatus {
            running: !self.stop_flag.load(Ordering::Relaxed),
            saving: self.saving_flag.load(Ordering::Acquire),
            encoder_name: self.encoder_name.clone(),
            audio_active: self.audio_active_flag.load(Ordering::Relaxed),
            buffered_ms: self.buffered_ms.load(Ordering::Relaxed),
            buffered_bytes: self.buffered_bytes.load(Ordering::Relaxed),
            encoded_frames: self.encoded_frames.load(Ordering::Relaxed),
            dropped_frames: self.dropped_frames.load(Ordering::Relaxed),
            using_disk_ring: self.using_disk_ring,
            last_error: err,
        }
    }

    pub fn config(&self) -> &ReplayConfig {
        &self.cfg
    }

    /// Releases only GL resources on the render thread (zero thread joins).
    pub unsafe fn destroy_gl(&mut self, gl: &GlApi) {
        self.stop_flag.store(true, Ordering::Release);
        {
            let mut mb = self.mailbox.lock();
            mb.frames.clear();
        }
        self.frame_notify.notify_all();
        if let Some(cap) = self.gl_capture.as_mut() {
            cap.wait_for_worker_slots(Duration::from_millis(250));
            cap.destroy(gl);
        }
        self.gl_capture = None;
    }

    pub fn shutdown_async(self) {
        self.stop_flag.store(true, Ordering::Release);
        self.frame_notify.notify_all();
        ACTIVE_ASYNC_STOPS.fetch_add(1, Ordering::AcqRel);
        if thread::Builder::new()
            .name("nightclient-replay-stop".to_string())
            .spawn(move || {
                let _stop_guard = AsyncStopGuard;
                drop(self);
            })
            .is_err()
        {
            let _stop_guard = AsyncStopGuard;
        }
    }

    pub unsafe fn shutdown(&mut self, gl: Option<&GlApi>) {
        self.stop_flag.store(true, Ordering::Release);
        self.frame_notify.notify_all();
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
        if let (Some(cap), Some(gl_api)) = (self.gl_capture.as_mut(), gl) {
            cap.destroy(gl_api);
        }
        self.gl_capture = None;
    }
}

impl Drop for ReplayEngine {
    fn drop(&mut self) {
        self.stop_flag.store(true, Ordering::Release);
        self.frame_notify.notify_all();
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

/// Lowers ONLY the calling thread's scheduling priority so heavy MP4 remuxing never preempts
/// Minecraft's render or audio threads.
fn lower_current_thread_priority() {
    #[cfg(target_os = "linux")]
    unsafe {
        let tid = libc::syscall(libc::SYS_gettid) as libc::id_t;
        if tid > 0 {
            let _ = libc::setpriority(libc::PRIO_PROCESS, tid, 10);
        }
    }
    #[cfg(target_os = "windows")]
    unsafe {
        #[link(name = "kernel32")]
        unsafe extern "system" {
            fn GetCurrentThread() -> *mut std::ffi::c_void;
            fn SetThreadPriority(thread: *mut std::ffi::c_void, priority: i32) -> i32;
        }
        const THREAD_PRIORITY_BELOW_NORMAL: i32 = -1;
        let _ = SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_BELOW_NORMAL);
    }
}

#[allow(clippy::too_many_arguments)]
fn spawn_encoder_worker(
    cfg: ReplayConfig,
    start_instant: Instant,
    init_sync: WorkerInitSync,
    mailbox: Arc<Mutex<FrameMailbox>>,
    frame_notify: Arc<Condvar>,
    ring_state: Arc<Mutex<RingState>>,
    last_error: Arc<Mutex<String>>,
    stop_flag: Arc<AtomicBool>,
    audio_active_flag: Arc<AtomicBool>,
    buffered_ms: Arc<AtomicU64>,
    buffered_bytes: Arc<AtomicU64>,
    encoded_frames: Arc<AtomicU64>,
) -> Result<JoinHandle<()>, String> {
    thread::Builder::new()
        .name("nightclient-replay-enc".to_string())
        .spawn(move || {
            let mut video_enc = match create_best_video_encoder(&cfg) {
                Ok(enc) => enc,
                Err(err) => {
                    let (lock, cv) = &*init_sync;
                    *lock.lock() = Some(Err(err));
                    cv.notify_all();
                    return;
                }
            };
            let enc_name = video_enc.name();
            let initial_vcfg = video_enc.codec_config();

            let mut audio_enc = if cfg.capture_game_audio {
                create_best_audio_encoder()
            } else {
                None
            };
            let initial_acfg = audio_enc
                .as_ref()
                .map(|a| a.config())
                .unwrap_or_default();

            let audio_cap = if cfg.capture_game_audio && audio_enc.is_some() {
                Some(GameAudioCapture::start(start_instant, cfg.audio_gain))
            } else {
                None
            };

            {
                let mut sh = ring_state.lock();
                sh.video_cfg = initial_vcfg;
                sh.audio_cfg = initial_acfg;
            }
            {
                let (lock, cv) = &*init_sync;
                *lock.lock() = Some(Ok(enc_name));
                cv.notify_all();
            }

            let mut v_out: Vec<VideoSample> = Vec::with_capacity(8);
            let mut a_out: Vec<AudioSample> = Vec::with_capacity(16);
            let mut pcm_chunks: Vec<PcmChunk> = Vec::with_capacity(16);
            let mut spills: Vec<PendingDiskSpill> = Vec::with_capacity(2);

            while !stop_flag.load(Ordering::Acquire) {
                let mut did_work = false;

                // 1. Drain game-only audio chunks and encode into AAC/Opus
                if let (Some(cap), Some(aenc)) = (&audio_cap, &mut audio_enc) {
                    audio_active_flag.store(cap.is_active(), Ordering::Relaxed);
                    pcm_chunks.clear();
                    cap.drain(&mut pcm_chunks);
                    for chunk in &pcm_chunks {
                        a_out.clear();
                        if aenc.encode_pcm_i16(&chunk.samples, chunk.pts_us, &mut a_out).is_ok()
                            && !a_out.is_empty()
                        {
                            let mut sh = ring_state.lock();
                            for s in a_out.drain(..) {
                                sh.ring.push_audio(s);
                            }
                            buffered_bytes.store(sh.ring.buffered_bytes(), Ordering::Relaxed);
                            did_work = true;
                        }
                    }
                }

                // 2. Pop next NV12 frame (zero-copy persistent PBO ref or pooled Owned buffer)
                let next_frame = mailbox.lock().frames.pop_front();
                if let Some(frame) = next_frame {
                    v_out.clear();
                    let encode_res = match &frame {
                        CapturedFrame::Owned(f) => {
                            video_enc.encode_nv12(&f.y, &f.uv, f.pts_us, &mut v_out)
                        }
                        CapturedFrame::Pbo(pbo_ref) => {
                            let (y, uv) = unsafe { pbo_ref.planes() };
                            video_enc.encode_nv12(y, uv, pbo_ref.pts_us, &mut v_out)
                        }
                        CapturedFrame::Rgba {
                            rgba,
                            src_w,
                            src_h,
                            flip_y,
                            pts_us,
                        } => {
                            let (y, uv) = rgba_to_nv12_bt709(
                                rgba, *src_w, *src_h, cfg.width, cfg.height, *flip_y,
                            );
                            video_enc.encode_nv12(&y, &uv, *pts_us, &mut v_out)
                        }
                    };
                    match frame {
                        CapturedFrame::Owned(owned) => {
                            let mut mb = mailbox.lock();
                            if mb.free_pool.len() < 4 {
                                mb.free_pool.push((owned.y, owned.uv));
                            }
                        }
                        CapturedFrame::Rgba { rgba, .. } => {
                            let mut mb = mailbox.lock();
                            if mb.rgba_pool.len() < 4 {
                                mb.rgba_pool.push(rgba);
                            }
                        }
                        CapturedFrame::Pbo(_) => {}
                    }
                    match encode_res {
                        Ok(()) => {
                            encoded_frames.fetch_add(1, Ordering::Relaxed);
                            let vcfg = video_enc.codec_config();
                            spills.clear();
                            {
                                let mut sh = ring_state.lock();
                                if vcfg.is_ready() {
                                    sh.video_cfg = vcfg;
                                }
                                for s in v_out.drain(..) {
                                    if let Some(sp) = sh.ring.push_video(s) {
                                        spills.push(sp);
                                    }
                                }
                                buffered_ms.store(sh.ring.buffered_ms(), Ordering::Relaxed);
                                buffered_bytes.store(sh.ring.buffered_bytes(), Ordering::Relaxed);
                            }
                            // Perform any sealed-GOP SSD write COMPLETELY OUTSIDE `ring_state` lock!
                            for sp in spills.drain(..) {
                                if let Some((gid, guard)) = sp.write_to_disk() {
                                    ring_state.lock().ring.commit_disk_spill(gid, guard);
                                }
                            }
                            did_work = true;
                        }
                        Err(e) => {
                            *last_error.lock() = e;
                            stop_flag.store(true, Ordering::Release);
                            break;
                        }
                    }
                }

                if !did_work {
                    let mut mb = mailbox.lock();
                    if mb.frames.is_empty() && !stop_flag.load(Ordering::Acquire) {
                        frame_notify.wait_for(&mut mb, Duration::from_millis(2));
                    }
                }
            }

            // Final flush on shutdown
            v_out.clear();
            video_enc.flush(&mut v_out);
            let vcfg = video_enc.codec_config();
            {
                let mut sh = ring_state.lock();
                if vcfg.is_ready() {
                    sh.video_cfg = vcfg;
                }
                for s in v_out.drain(..) {
                    let _ = sh.ring.push_video(s);
                }
                if let Some(aenc) = &mut audio_enc {
                    a_out.clear();
                    aenc.flush(&mut a_out);
                    for s in a_out.drain(..) {
                        sh.ring.push_audio(s);
                    }
                }
            }
            audio_active_flag.store(false, Ordering::Relaxed);
        })
        .map_err(|e| format!("Failed spawning replay encoder thread: {e}"))
}

fn build_clip_path(output_dir: &str, tag: Option<&str>) -> PathBuf {
    let dir = if output_dir.trim().is_empty() {
        std::env::temp_dir().join("nightclient-replays")
    } else {
        PathBuf::from(output_dir)
    };
    let secs = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let (y, m, d, hh, mm, ss) = unix_secs_to_utc(secs);
    let suffix = tag
        .filter(|s| !s.trim().is_empty())
        .map(|s| {
            let clean: String = s
                .chars()
                .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
                .take(24)
                .collect();
            if clean.is_empty() { String::new() } else { format!("_{clean}") }
        })
        .unwrap_or_default();
    dir.join(format!("NightClient_{y:04}-{m:02}-{d:02}_{hh:02}-{mm:02}-{ss:02}{suffix}.mp4"))
}

fn unix_secs_to_utc(secs: u64) -> (i64, u32, u32, u32, u32, u32) {
    let ss = (secs % 60) as u32;
    let mins = secs / 60;
    let mm = (mins % 60) as u32;
    let hours = mins / 60;
    let hh = (hours % 24) as u32;
    let days = (hours / 24) as i64;
    let z = days + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = (z - era * 146_097) as u64;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365;
    let y = (yoe as i64) + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = (if mp < 10 { mp + 3 } else { mp - 9 }) as u32;
    let year = y + if m <= 2 { 1 } else { 0 };
    (year, m, d, hh, mm, ss)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::replay::types::{CodecPreference, StorageMode};

    #[test]
    fn end_to_end_hardware_encode_and_mp4_remux() {
        let out_dir = std::env::temp_dir().join("nightclient-replay-e2e");
        let _ = std::fs::create_dir_all(&out_dir);
        for storage_mode in [StorageMode::Ram, StorageMode::Disk] {
            let cfg = ReplayConfig {
                width: 640,
                height: 360,
                fps: 30,
                bitrate_kbps: 8_000,
                duration_sec: 30,
                codec_pref: CodecPreference::Auto,
                storage_mode,
                capture_game_audio: false,
                audio_gain: 1.0,
                output_dir: out_dir.to_string_lossy().into_owned(),
            };

            let mut engine = match ReplayEngine::start(cfg) {
                Ok(eng) => eng,
                Err(e) if std::env::var_os("CI").is_some() => {
                    eprintln!(
                        "[E2E {storage_mode:?}] Skipping E2E replay encode test in headless CI: {e}"
                    );
                    let _ = std::fs::remove_dir_all(&out_dir);
                    return;
                }
                Err(e) => panic!("ReplayEngine should initialize on host: {e}"),
            };
            let st0 = engine.status();
            println!(
                "[E2E {:?}] Active hardware/software encoder: {} (disk={})",
                storage_mode, st0.encoder_name, st0.using_disk_ring
            );
            assert!(st0.running);

            // Feed 75 colorful animated NV12 frames (2.5 seconds @ 30fps -> spans multiple GOPs!)
            let w = 640usize;
            let h = 360usize;
            for f in 0..75i64 {
                let wait_start = Instant::now();
                while engine.mailbox.lock().frames.len() >= 4
                    && wait_start.elapsed() < Duration::from_millis(500)
                {
                    thread::sleep(Duration::from_millis(2));
                }
                let mut y = vec![0u8; w * h];
                let mut uv = vec![128u8; (w / 2) * (h / 2) * 2];
                for row in 0..h {
                    for col in 0..w {
                        y[row * w + col] = (24 + ((col + (f as usize) * 8) % 200)) as u8;
                    }
                }
                for cy in 0..(h / 2) {
                    for cx in 0..(w / 2) {
                        let idx = (cy * (w / 2) + cx) * 2;
                        uv[idx] = (80 + ((cx + (f as usize) * 3) % 120)) as u8;
                        uv[idx + 1] = (90 + ((cy + (f as usize) * 2) % 110)) as u8;
                    }
                }
                engine.submit_nv12_frame(y, uv, f * 33_333);
                thread::sleep(Duration::from_millis(4));
            }
            let drain_start = Instant::now();
            while (!engine.mailbox.lock().frames.is_empty()
                || engine.encoded_frames.load(Ordering::Acquire) < 60)
                && drain_start.elapsed() < Duration::from_secs(4)
            {
                thread::sleep(Duration::from_millis(10));
            }
            thread::sleep(Duration::from_millis(200));

            let out_mp4 = out_dir.join(format!("e2e_{storage_mode:?}.mp4"));
            let _ = std::fs::remove_file(&out_mp4);
            let (bytes, dur_ms) = engine.save_blocking(30, &out_mp4).expect("Streaming MP4 remux must succeed");
            println!(
                "[E2E {:?}] Wrote {} bytes, duration={} ms -> {}",
                storage_mode, bytes, dur_ms, out_mp4.display()
            );
            assert!(bytes > 8_000, "Encoded MP4 unexpectedly tiny: {bytes}");
            assert!(dur_ms >= 1_200, "Encoded duration too short: {dur_ms}ms");

            if let Ok(status) = std::process::Command::new("ffmpeg")
                .args(["-v", "error", "-i", out_mp4.to_str().unwrap(), "-f", "null", "-"])
                .status()
            {
                assert!(status.success(), "ffmpeg decode validation failed for generated MP4");
            }
            unsafe { engine.shutdown(None); }
        }
        let _ = std::fs::remove_dir_all(&out_dir);
    }
}
