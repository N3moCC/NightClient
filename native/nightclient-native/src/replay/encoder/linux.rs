use crate::replay::encoder::{AudioEncoder, VideoEncoder};
use crate::replay::mp4_muxer::annex_b_to_mp4_sample;
use crate::replay::types::{
    AudioCodec, AudioCodecConfig, AudioSample, CodecPreference, ReplayConfig, VideoCodec,
    VideoCodecConfig, VideoSample,
};
use parking_lot::Mutex;
use std::collections::VecDeque;
use std::ffi::{CStr, CString, c_char, c_int, c_uint, c_void};
use std::io::{Read, Write};
use std::path::Path;
use std::process::{Child, ChildStdin, Command, Stdio};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread::{self, JoinHandle};

// ==================== LINUX HARDWARE VIDEO ENCODER ====================
// Probes real hardware encoders in priority order:
//   1. NVIDIA NVENC (hevc_nvenc / h264_nvenc)
//   2. AMD / Intel VA-API (hevc_vaapi / h264_vaapi across /dev/dri/renderD128..135)
//   3. Fallback low-overhead CPU (libx264 ultrafast / veryfast)
// Feeds zero-overhead NV12 directly from our GPU shader over a large kernel pipe (no temp files,
// zero stall on Minecraft's render thread) and reads compressed Annex-B packets live into our GOP ring.

struct CandidateSpec {
    display_name: String,
    codec: VideoCodec,
    args: Vec<String>,
}

fn find_ffmpeg_binary() -> Option<String> {
    for cand in ["ffmpeg", "/usr/bin/ffmpeg", "/usr/local/bin/ffmpeg"] {
        if Command::new(cand)
            .arg("-version")
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status()
            .map(|s| s.success())
            .unwrap_or(false)
        {
            return Some(cand.to_string());
        }
    }
    None
}

fn query_ffmpeg_encoders(ffmpeg: &str) -> String {
    Command::new(ffmpeg)
        .args(["-hide_banner", "-encoders"])
        .stderr(Stdio::null())
        .output()
        .ok()
        .map(|o| String::from_utf8_lossy(&o.stdout).into_owned())
        .unwrap_or_default()
}

fn render_nodes() -> Vec<String> {
    let mut nodes = Vec::new();
    for i in 128..=135 {
        let p = format!("/dev/dri/renderD{i}");
        if Path::new(&p).exists() {
            nodes.push(p);
        }
    }
    nodes
}

fn build_candidates(ffmpeg: &str, cfg: &ReplayConfig) -> Vec<CandidateSpec> {
    let enc_list = query_ffmpeg_encoders(ffmpeg);
    let has = |name: &str| enc_list.contains(name);

    let w = cfg.width;
    let h = cfg.height;
    let fps = cfg.fps;
    let gop = (fps * 2).max(30);
    let br = format!("{}k", cfg.bitrate_kbps);
    let maxrate = format!("{}k", (cfg.bitrate_kbps as u64 * 125 / 100));
    let bufsize = format!("{}k", (cfg.bitrate_kbps as u64 * 2));
    let size = format!("{w}x{h}");
    let fps_s = fps.to_string();
    let gop_s = gop.to_string();

    let want_hevc_first = cfg.codec_pref != CodecPreference::H264;
    let allow_hevc = cfg.codec_pref != CodecPreference::H264;
    let allow_h264 = cfg.codec_pref != CodecPreference::Hevc;

    let mut out = Vec::new();

    let push_nvenc = |out: &mut Vec<CandidateSpec>, codec: VideoCodec| {
        let enc = match codec {
            VideoCodec::Hevc => "hevc_nvenc",
            VideoCodec::H264 => "h264_nvenc",
        };
        if !has(enc) || !Path::new("/dev/nvidia0").exists() {
            return;
        }
        let fmt = if codec == VideoCodec::Hevc { "hevc" } else { "h264" };
        let mut args = vec![
            "-hide_banner".into(),
            "-loglevel".into(), "error".into(),
            "-f".into(), "rawvideo".into(),
            "-pix_fmt".into(), "nv12".into(),
            "-s:v".into(), size.clone(),
            "-r".into(), fps_s.clone(),
            "-i".into(), "pipe:0".into(),
            "-vf".into(), "setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709".into(),
            "-c:v".into(), enc.into(),
            "-preset".into(), "p4".into(),
            "-tune".into(), "hq".into(),
            "-rc".into(), "vbr".into(),
            "-cq".into(), "19".into(),
            "-b:v".into(), br.clone(),
            "-maxrate".into(), maxrate.clone(),
            "-bufsize".into(), bufsize.clone(),
            "-g".into(), gop_s.clone(),
            "-bf".into(), "0".into(),
        ];
        if codec == VideoCodec::H264 {
            args.extend(["-profile:v".into(), "high".into()]);
        } else {
            args.extend(["-profile:v".into(), "main".into()]);
        }
        args.extend(["-f".into(), fmt.into(), "pipe:1".into()]);
        out.push(CandidateSpec {
            display_name: format!("NVENC {}", if codec == VideoCodec::Hevc { "HEVC" } else { "H.264" }),
            codec,
            args,
        });
    };

    let push_vaapi = |out: &mut Vec<CandidateSpec>, codec: VideoCodec| {
        let enc = match codec {
            VideoCodec::Hevc => "hevc_vaapi",
            VideoCodec::H264 => "h264_vaapi",
        };
        if !has(enc) {
            return;
        }
        let fmt = if codec == VideoCodec::Hevc { "hevc" } else { "h264" };
        for node in render_nodes() {
            let mut args = vec![
                "-hide_banner".into(),
                "-loglevel".into(), "error".into(),
                "-vaapi_device".into(), node.clone(),
                "-f".into(), "rawvideo".into(),
                "-pix_fmt".into(), "nv12".into(),
                "-s:v".into(), size.clone(),
                "-r".into(), fps_s.clone(),
                "-i".into(), "pipe:0".into(),
                "-vf".into(), "setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709,format=nv12,hwupload".into(),
                "-c:v".into(), enc.into(),
                "-rc_mode".into(), "VBR".into(),
                "-b:v".into(), br.clone(),
                "-maxrate".into(), maxrate.clone(),
                "-bufsize".into(), bufsize.clone(),
                "-g".into(), gop_s.clone(),
                "-bf".into(), "0".into(),
            ];
            if codec == VideoCodec::H264 {
                args.extend(["-profile:v".into(), "high".into()]);
            }
            args.extend(["-f".into(), fmt.into(), "pipe:1".into()]);
            let dev_short = node.rsplit('/').next().unwrap_or("vaapi");
            out.push(CandidateSpec {
                display_name: format!(
                    "VA-API {} ({dev_short})",
                    if codec == VideoCodec::Hevc { "HEVC" } else { "H.264" }
                ),
                codec,
                args,
            });
        }
    };

    let push_sw = |out: &mut Vec<CandidateSpec>| {
        if has("libx264") {
            let args = vec![
                "-hide_banner".into(),
                "-loglevel".into(), "error".into(),
                "-f".into(), "rawvideo".into(),
                "-pix_fmt".into(), "nv12".into(),
                "-s:v".into(), size.clone(),
                "-r".into(), fps_s.clone(),
                "-i".into(), "pipe:0".into(),
                "-c:v".into(), "libx264".into(),
                "-preset".into(), "ultrafast".into(),
                "-tune".into(), "zerolatency".into(),
                "-b:v".into(), br.clone(),
                "-maxrate".into(), maxrate.clone(),
                "-bufsize".into(), bufsize.clone(),
                "-g".into(), gop_s.clone(),
                "-bf".into(), "0".into(),
                "-pix_fmt".into(), "yuv420p".into(),
                "-color_primaries".into(), "bt709".into(),
                "-color_trc".into(), "bt709".into(),
                "-colorspace".into(), "bt709".into(),
                "-color_range".into(), "tv".into(),
                "-f".into(), "h264".into(),
                "pipe:1".into(),
            ];
            out.push(CandidateSpec {
                display_name: "CPU x264 (Fallback)".into(),
                codec: VideoCodec::H264,
                args,
            });
        }
        if has("libopenh264") {
            let args = vec![
                "-hide_banner".into(),
                "-loglevel".into(), "error".into(),
                "-f".into(), "rawvideo".into(),
                "-pix_fmt".into(), "nv12".into(),
                "-s:v".into(), size.clone(),
                "-r".into(), fps_s.clone(),
                "-i".into(), "pipe:0".into(),
                "-c:v".into(), "libopenh264".into(),
                "-b:v".into(), br.clone(),
                "-maxrate".into(), maxrate.clone(),
                "-g".into(), gop_s.clone(),
                "-pix_fmt".into(), "yuv420p".into(),
                "-f".into(), "h264".into(),
                "pipe:1".into(),
            ];
            out.push(CandidateSpec {
                display_name: "CPU OpenH264 (Fallback)".into(),
                codec: VideoCodec::H264,
                args,
            });
        }
    };

    // 1. Hardware encoders first (NVENC -> VA-API)
    if want_hevc_first {
        if allow_hevc {
            push_nvenc(&mut out, VideoCodec::Hevc);
            push_vaapi(&mut out, VideoCodec::Hevc);
        }
        if allow_h264 {
            push_nvenc(&mut out, VideoCodec::H264);
            push_vaapi(&mut out, VideoCodec::H264);
        }
    } else {
        if allow_h264 {
            push_nvenc(&mut out, VideoCodec::H264);
            push_vaapi(&mut out, VideoCodec::H264);
        }
        if allow_hevc {
            push_nvenc(&mut out, VideoCodec::Hevc);
            push_vaapi(&mut out, VideoCodec::Hevc);
        }
    }

    // 2. Software fallback (guarantees Instant Replay works on any hardware)
    if allow_h264 || cfg.codec_pref == CodecPreference::Auto {
        push_sw(&mut out);
    }

    out
}

/// Tests a candidate encoder with a single tiny synthetic NV12 frame so broken drivers/nodes
/// (e.g. an iGPU without HEVC encode or missing render permission) are cleanly skipped at startup!
fn probe_candidate(ffmpeg: &str, spec: &CandidateSpec, w: u32, h: u32) -> bool {
    let mut child = match Command::new(ffmpeg)
        .args(&spec.args)
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .spawn()
    {
        Ok(c) => c,
        Err(_) => return false,
    };

    let stdout_handle = child.stdout.take().map(|mut stdout| {
        thread::spawn(move || {
            let mut out = Vec::new();
            let _ = stdout.read_to_end(&mut out);
            out.len()
        })
    });

    let y_sz = (w as usize) * (h as usize);
    let uv_sz = ((w as usize) / 2) * ((h as usize) / 2) * 2;
    let frame = vec![128u8; y_sz + uv_sz];
    if let Some(mut stdin) = child.stdin.take() {
        let _ = stdin.write_all(&frame);
        let _ = stdin.write_all(&frame);
    }
    let out_bytes = stdout_handle
        .and_then(|h| h.join().ok())
        .unwrap_or(0);
    let ok = child.wait().map(|s| s.success()).unwrap_or(false);
    ok && out_bytes > 16
}

struct SharedOutput {
    codec_cfg: VideoCodecConfig,
    pts_queue: VecDeque<i64>,
    ready: VecDeque<VideoSample>,
    last_pts_us: i64,
    frame_step_us: i64,
}

pub struct LinuxPipeVideoEncoder {
    name: String,
    codec: VideoCodec,
    child: Child,
    stdin: Option<ChildStdin>,
    reader: Option<JoinHandle<()>>,
    shared: Arc<Mutex<SharedOutput>>,
    dead: Arc<AtomicBool>,
}

impl LinuxPipeVideoEncoder {
    fn spawn(ffmpeg: &str, spec: CandidateSpec, cfg: &ReplayConfig) -> Result<Self, String> {
        let mut child = Command::new(ffmpeg)
            .args(&spec.args)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .map_err(|e| format!("Failed spawning {}: {e}", spec.display_name))?;

        let stdin = child
            .stdin
            .take()
            .ok_or_else(|| "Missing encoder stdin".to_string())?;
        let stdout = child
            .stdout
            .take()
            .ok_or_else(|| "Missing encoder stdout".to_string())?;

        // Enlarge Linux kernel pipes so 1080p60/120 NV12 writes never block on small 64KB buffers
        #[cfg(target_os = "linux")]
        {
            use std::os::unix::io::AsRawFd;
            unsafe {
                libc::fcntl(stdin.as_raw_fd(), libc::F_SETPIPE_SZ, 8 * 1024 * 1024);
                libc::fcntl(stdout.as_raw_fd(), libc::F_SETPIPE_SZ, 2 * 1024 * 1024);
            }
        }

        let shared = Arc::new(Mutex::new(SharedOutput {
            codec_cfg: VideoCodecConfig {
                codec: Some(spec.codec),
                width: cfg.width,
                height: cfg.height,
                fps: cfg.fps,
                sps: Vec::new(),
                pps: Vec::new(),
                vps: Vec::new(),
            },
            pts_queue: VecDeque::with_capacity(64),
            ready: VecDeque::with_capacity(64),
            last_pts_us: 0,
            frame_step_us: (1_000_000 / cfg.fps.max(1)) as i64,
        }));
        let dead = Arc::new(AtomicBool::new(false));
        let codec = spec.codec;

        let shared_r = Arc::clone(&shared);
        let dead_r = Arc::clone(&dead);
        let reader = thread::Builder::new()
            .name("nightclient-replay-vread".to_string())
            .spawn(move || {
                read_annex_b_stream(stdout, codec, shared_r, dead_r);
            })
            .map_err(|e| format!("Failed spawning video reader thread: {e}"))?;

        Ok(Self {
            name: spec.display_name,
            codec: spec.codec,
            child,
            stdin: Some(stdin),
            reader: Some(reader),
            shared,
            dead,
        })
    }
}

impl VideoEncoder for LinuxPipeVideoEncoder {
    fn name(&self) -> String {
        self.name.clone()
    }

    fn codec(&self) -> VideoCodec {
        self.codec
    }

    fn codec_config(&self) -> VideoCodecConfig {
        self.shared.lock().codec_cfg.clone()
    }

    fn encode_nv12(
        &mut self,
        y: &[u8],
        uv: &[u8],
        pts_us: i64,
        out_samples: &mut Vec<VideoSample>,
    ) -> Result<(), String> {
        if self.dead.load(Ordering::Relaxed) {
            return Err(format!("Encoder '{}' stopped unexpectedly", self.name));
        }
        {
            let mut sh = self.shared.lock();
            sh.pts_queue.push_back(pts_us);
        }
        if let Some(ref mut stdin) = self.stdin {
            stdin
                .write_all(y)
                .and_then(|_| stdin.write_all(uv))
                .map_err(|e| format!("Encoder '{}' write failed: {e}", self.name))?;
        }
        let mut sh = self.shared.lock();
        while let Some(s) = sh.ready.pop_front() {
            out_samples.push(s);
        }
        Ok(())
    }

    fn flush(&mut self, out_samples: &mut Vec<VideoSample>) {
        self.stdin.take(); // close stdin -> signals EOF to encoder
        if let Some(handle) = self.reader.take() {
            let _ = handle.join();
        }
        let _ = self.child.wait();
        let mut sh = self.shared.lock();
        while let Some(s) = sh.ready.pop_front() {
            out_samples.push(s);
        }
    }
}

impl Drop for LinuxPipeVideoEncoder {
    fn drop(&mut self) {
        self.stdin.take();
        let _ = self.child.kill();
        let _ = self.child.wait();
        if let Some(handle) = self.reader.take() {
            let _ = handle.join();
        }
    }
}

/// Parses a continuous Annex-B H.264 / HEVC byte stream into individual access units (frames).
fn read_annex_b_stream<R: Read>(
    mut reader: R,
    codec: VideoCodec,
    shared: Arc<Mutex<SharedOutput>>,
    dead: Arc<AtomicBool>,
) {
    let mut buf = vec![0u8; 256 * 1024];
    let mut pending: Vec<u8> = Vec::with_capacity(512 * 1024);
    let mut cur_au: Vec<u8> = Vec::with_capacity(256 * 1024);
    let mut cur_au_has_vcl = false;

    let emit_au = |au: &mut Vec<u8>, has_vcl: &mut bool| {
        if !*has_vcl || au.is_empty() {
            au.clear();
            *has_vcl = false;
            return;
        }
        let mut sh = shared.lock();
        let (payload, is_keyframe) = annex_b_to_mp4_sample(codec, au, &mut sh.codec_cfg);
        au.clear();
        *has_vcl = false;
        if payload.is_empty() {
            return;
        }
        let pts_us = sh
            .pts_queue
            .pop_front()
            .unwrap_or_else(|| sh.last_pts_us + sh.frame_step_us);
        sh.last_pts_us = pts_us;
        sh.ready.push_back(VideoSample {
            data: payload,
            pts_us,
            dts_us: pts_us,
            is_keyframe,
        });
    };

    loop {
        match reader.read(&mut buf) {
            Ok(0) => break,
            Ok(n) => {
                pending.extend_from_slice(&buf[..n]);
                process_pending_nals(&mut pending, codec, &mut cur_au, &mut cur_au_has_vcl, &emit_au);
            }
            Err(_) => break,
        }
    }

    // Flush final NAL in `pending`
    if !pending.is_empty() {
        cur_au.extend_from_slice(&pending);
        pending.clear();
        cur_au_has_vcl = true;
    }
    emit_au(&mut cur_au, &mut cur_au_has_vcl);
    dead.store(true, Ordering::Relaxed);
}

fn find_next_start_code(data: &[u8], from: usize) -> Option<(usize, usize)> {
    let len = data.len();
    let mut i = from;
    while i + 2 < len {
        if data[i] == 0 && data[i + 1] == 0 {
            if data[i + 2] == 1 {
                return Some((i, 3));
            }
            if i + 3 < len && data[i + 2] == 0 && data[i + 3] == 1 {
                return Some((i, 4));
            }
        }
        i += 1;
    }
    None
}

fn is_vcl_nal(codec: VideoCodec, nal: &[u8]) -> bool {
    if nal.is_empty() {
        return false;
    }
    match codec {
        VideoCodec::H264 => {
            let t = nal[0] & 0x1F;
            (1..=5).contains(&t)
        }
        VideoCodec::Hevc => {
            let t = (nal[0] >> 1) & 0x3F;
            t <= 31
        }
    }
}

fn is_au_delimiter_or_header(codec: VideoCodec, nal: &[u8]) -> bool {
    if nal.is_empty() {
        return false;
    }
    match codec {
        VideoCodec::H264 => matches!(nal[0] & 0x1F, 6..=9),
        VideoCodec::Hevc => matches!((nal[0] >> 1) & 0x3F, 32 | 33 | 34 | 35 | 39),
    }
}

fn is_first_slice_of_picture(codec: VideoCodec, nal: &[u8]) -> bool {
    match codec {
        VideoCodec::H264 => {
            // In H.264 slice header, first_mb_in_slice is ue(0) => MSB of nal[1] is 1 (0x80)
            nal.len() >= 2 && (nal[1] & 0x80) != 0
        }
        VideoCodec::Hevc => {
            // In HEVC slice header, first_slice_segment_in_pic_flag is MSB of nal[2] (0x80)
            nal.len() >= 3 && (nal[2] & 0x80) != 0
        }
    }
}

fn process_pending_nals<F>(
    pending: &mut Vec<u8>,
    codec: VideoCodec,
    cur_au: &mut Vec<u8>,
    cur_au_has_vcl: &mut bool,
    emit_au: &F,
) where
    F: Fn(&mut Vec<u8>, &mut bool),
{
    let Some((first_pos, first_sc)) = find_next_start_code(pending, 0) else {
        if pending.len() > 4 {
            let drain = pending.len() - 4;
            pending.drain(..drain);
        }
        return;
    };

    let mut pos = first_pos;
    let mut sc = first_sc;
    let mut consumed_until = first_pos;

    while let Some((next_pos, next_sc)) = find_next_start_code(pending, pos + sc) {
        let nal = &pending[pos + sc..next_pos];
        let full_chunk = &pending[pos..next_pos];
        let vcl = is_vcl_nal(codec, nal);

        if *cur_au_has_vcl
            && (is_au_delimiter_or_header(codec, nal)
                || (vcl && is_first_slice_of_picture(codec, nal)))
        {
            emit_au(cur_au, cur_au_has_vcl);
        }
        cur_au.extend_from_slice(full_chunk);
        if vcl {
            *cur_au_has_vcl = true;
        }
        consumed_until = next_pos;
        pos = next_pos;
        sc = next_sc;
    }

    if consumed_until > 0 {
        pending.drain(..consumed_until);
    }
}

pub fn create_video_encoder(cfg: &ReplayConfig) -> Result<Box<dyn VideoEncoder>, String> {
    let ffmpeg = find_ffmpeg_binary()
        .ok_or_else(|| "ffmpeg not found in PATH (required for Linux VA-API/NVENC encode)".to_string())?;
    let candidates = build_candidates(&ffmpeg, cfg);
    if candidates.is_empty() {
        return Err("No compatible video encoders available on this Linux system".to_string());
    }
    for spec in candidates {
        if probe_candidate(&ffmpeg, &spec, cfg.width, cfg.height) {
            if let Ok(enc) = LinuxPipeVideoEncoder::spawn(&ffmpeg, spec, cfg) {
                return Ok(Box::new(enc));
            }
        }
    }
    Err("All Linux video encoder probes failed (check VA-API/NVENC driver)".to_string())
}

// ==================== LINUX IN-PROCESS AUDIO ENCODER ====================
// Dynamically loads `libopus.so.0` (present on essentially every Linux desktop via PipeWire/Firefox)
// for studio-grade 48kHz stereo 192 kbps Opus directly inside MP4 (`Opus` + `dOps`), zero subprocesses!

type OpusEncoderCreateFn =
    unsafe extern "C" fn(fs: i32, channels: c_int, application: c_int, err: *mut c_int) -> *mut c_void;
type OpusEncoderCtlFn = unsafe extern "C" fn(st: *mut c_void, req: c_int, ...) -> c_int;
type OpusEncodeFn = unsafe extern "C" fn(
    st: *mut c_void,
    pcm: *const i16,
    frame_size: c_int,
    data: *mut u8,
    max_bytes: i32,
) -> i32;
type OpusEncoderDestroyFn = unsafe extern "C" fn(st: *mut c_void);

const OPUS_APPLICATION_AUDIO: c_int = 2049;
const OPUS_SET_BITRATE_REQUEST: c_int = 4002;
const OPUS_FRAME_SAMPLES: usize = 960; // 20 ms at 48 kHz

struct LinuxOpusEncoder {
    _lib: *mut c_void,
    state: *mut c_void,
    encode_fn: OpusEncodeFn,
    destroy_fn: OpusEncoderDestroyFn,
    pcm_accum: Vec<i16>,
    accum_start_pts_us: Option<i64>,
    packet_buf: Vec<u8>,
}

unsafe impl Send for LinuxOpusEncoder {}

impl LinuxOpusEncoder {
    unsafe fn try_open() -> Option<Self> {
        let mut handle: *mut c_void = std::ptr::null_mut();
        for name in ["libopus.so.0", "libopus.so"] {
            let cname = CString::new(name).ok()?;
            handle = libc::dlopen(cname.as_ptr(), libc::RTLD_LAZY | libc::RTLD_LOCAL);
            if !handle.is_null() {
                break;
            }
        }
        if handle.is_null() {
            return None;
        }
        let load = |sym: &str| -> Option<*mut c_void> {
            let csym = CString::new(sym).ok()?;
            let p = libc::dlsym(handle, csym.as_ptr());
            if p.is_null() { None } else { Some(p) }
        };
        let create_fn: OpusEncoderCreateFn = std::mem::transmute(load("opus_encoder_create")?);
        let ctl_fn: OpusEncoderCtlFn = std::mem::transmute(load("opus_encoder_ctl")?);
        let encode_fn: OpusEncodeFn = std::mem::transmute(load("opus_encode")?);
        let destroy_fn: OpusEncoderDestroyFn = std::mem::transmute(load("opus_encoder_destroy")?);

        let mut err: c_int = 0;
        let state = create_fn(48_000, 2, OPUS_APPLICATION_AUDIO, &mut err);
        if state.is_null() || err != 0 {
            libc::dlclose(handle);
            return None;
        }
        let _ = ctl_fn(state, OPUS_SET_BITRATE_REQUEST, 192_000i32);

        Some(Self {
            _lib: handle,
            state,
            encode_fn,
            destroy_fn,
            pcm_accum: Vec::with_capacity(OPUS_FRAME_SAMPLES * 4),
            accum_start_pts_us: None,
            packet_buf: vec![0u8; 4096],
        })
    }
}

impl AudioEncoder for LinuxOpusEncoder {
    fn name(&self) -> &'static str {
        "Opus 192k"
    }

    fn config(&self) -> AudioCodecConfig {
        AudioCodecConfig {
            codec: AudioCodec::Opus,
            sample_rate: 48_000,
            channels: 2,
            bitrate_bps: 192_000,
        }
    }

    fn encode_pcm_i16(
        &mut self,
        pcm: &[i16],
        pts_us: i64,
        out_samples: &mut Vec<AudioSample>,
    ) -> Result<(), String> {
        if pcm.is_empty() {
            return Ok(());
        }
        if self.pcm_accum.is_empty() {
            self.accum_start_pts_us = Some(pts_us);
        }
        self.pcm_accum.extend_from_slice(pcm);

        let needed = OPUS_FRAME_SAMPLES * 2; // stereo interleaved
        let mut cursor = 0usize;
        let mut frame_pts = self.accum_start_pts_us.unwrap_or(pts_us);

        while cursor + needed <= self.pcm_accum.len() {
            let nbytes = unsafe {
                (self.encode_fn)(
                    self.state,
                    self.pcm_accum[cursor..].as_ptr(),
                    OPUS_FRAME_SAMPLES as c_int,
                    self.packet_buf.as_mut_ptr(),
                    self.packet_buf.len() as i32,
                )
            };
            if nbytes > 0 {
                out_samples.push(AudioSample {
                    data: self.packet_buf[..nbytes as usize].to_vec(),
                    pts_us: frame_pts,
                    duration_samples: OPUS_FRAME_SAMPLES as u32,
                });
            }
            cursor += needed;
            frame_pts += 20_000; // 960 / 48000 = 20 ms
        }

        if cursor > 0 {
            self.pcm_accum.drain(..cursor);
            self.accum_start_pts_us = if self.pcm_accum.is_empty() {
                None
            } else {
                Some(frame_pts)
            };
        }
        Ok(())
    }

    fn flush(&mut self, _out_samples: &mut Vec<AudioSample>) {}
}

impl Drop for LinuxOpusEncoder {
    fn drop(&mut self) {
        unsafe {
            if !self.state.is_null() {
                (self.destroy_fn)(self.state);
                self.state = std::ptr::null_mut();
            }
            if !self._lib.is_null() {
                libc::dlclose(self._lib);
                self._lib = std::ptr::null_mut();
            }
        }
    }
}

pub fn create_audio_encoder() -> Option<Box<dyn AudioEncoder>> {
    unsafe { LinuxOpusEncoder::try_open().map(|e| Box::new(e) as Box<dyn AudioEncoder>) }
}

// Keep unused imports silent if libc types change
const _: Option<(*const c_char, c_uint, &CStr)> = None;
