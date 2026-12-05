use std::sync::Arc;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum VideoCodec {
    H264 = 0,
    Hevc = 1,
}

impl VideoCodec {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => VideoCodec::Hevc,
            _ => VideoCodec::H264,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum CodecPreference {
    Auto = 0,
    Hevc = 1,
    H264 = 2,
}

impl CodecPreference {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => CodecPreference::Hevc,
            2 => CodecPreference::H264,
            _ => CodecPreference::Auto,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum StorageMode {
    Auto = 0,
    Ram = 1,
    Disk = 2,
}

impl StorageMode {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => StorageMode::Ram,
            2 => StorageMode::Disk,
            _ => StorageMode::Auto,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum AudioCodec {
    None = 0,
    AacLc = 1,
    Opus = 2,
}

#[derive(Debug, Clone)]
pub struct ReplayConfig {
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub bitrate_kbps: u32,
    pub duration_sec: u32,
    pub codec_pref: CodecPreference,
    pub storage_mode: StorageMode,
    pub capture_game_audio: bool,
    pub audio_gain: f32,
    pub output_dir: String,
}

impl ReplayConfig {
    pub fn sanitized(mut self) -> Self {
        // Hardware encoders require even dimensions; clamp safely to [320x180 .. 3840x2160]
        self.width = (self.width.clamp(320, 3840)) & !1;
        self.height = (self.height.clamp(180, 2160)) & !1;
        self.fps = self.fps.clamp(24, 120);
        self.bitrate_kbps = self.bitrate_kbps.clamp(4_000, 100_000);
        self.duration_sec = self.duration_sec.clamp(10, 600);
        if !self.audio_gain.is_finite() {
            self.audio_gain = 1.0;
        }
        self.audio_gain = self.audio_gain.clamp(0.0, 2.0);
        self
    }

    pub fn estimated_buffer_bytes(&self) -> u64 {
        let total_kbps = self.bitrate_kbps as u64 + if self.capture_game_audio { 192 } else { 0 };
        (total_kbps * 125) * (self.duration_sec as u64 + 4)
    }

    pub fn use_disk_segments(&self) -> bool {
        match self.storage_mode {
            StorageMode::Ram => false,
            StorageMode::Disk => true,
            // Switch automatically to temp SSD ring segments when buffer > 640 MB
            StorageMode::Auto => self.estimated_buffer_bytes() > 640 * 1024 * 1024,
        }
    }
}

#[derive(Debug, Clone)]
pub struct VideoSample {
    /// Length-prefixed AVCC/HVCC NAL payload (ready for MP4 `mdat`).
    pub data: Vec<u8>,
    pub pts_us: i64,
    pub dts_us: i64,
    pub is_keyframe: bool,
}

#[derive(Debug, Clone)]
pub struct AudioSample {
    /// Raw AAC-LC access unit (without ADTS header) or raw Opus packet.
    pub data: Vec<u8>,
    pub pts_us: i64,
    pub duration_samples: u32,
}

#[derive(Debug, Clone, Default)]
pub struct VideoCodecConfig {
    pub codec: Option<VideoCodec>,
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub sps: Vec<u8>,
    pub pps: Vec<u8>,
    pub vps: Vec<u8>,
}

impl VideoCodecConfig {
    pub fn is_ready(&self) -> bool {
        match self.codec {
            Some(VideoCodec::H264) => !self.sps.is_empty() && !self.pps.is_empty(),
            Some(VideoCodec::Hevc) => {
                !self.vps.is_empty() && !self.sps.is_empty() && !self.pps.is_empty()
            }
            None => false,
        }
    }
}

#[derive(Debug, Clone, Copy)]
pub struct AudioCodecConfig {
    pub codec: AudioCodec,
    pub sample_rate: u32,
    pub channels: u16,
    pub bitrate_bps: u32,
}

impl Default for AudioCodecConfig {
    fn default() -> Self {
        Self {
            codec: AudioCodec::None,
            sample_rate: 48_000,
            channels: 2,
            bitrate_bps: 192_000,
        }
    }
}

/// Raw NV12 frame queued from GPU capture thread to background encoder thread.
pub struct Nv12Frame {
    pub width: u32,
    pub height: u32,
    pub pts_us: i64,
    pub y: Vec<u8>,
    pub uv: Vec<u8>,
}

#[derive(Debug, Clone)]
pub struct SaveResult {
    pub ok: bool,
    pub path: String,
    pub duration_ms: u64,
    pub bytes: u64,
    pub error: String,
}

#[derive(Debug, Clone, Default)]
pub struct ReplayStatus {
    pub running: bool,
    pub saving: bool,
    pub encoder_name: String,
    pub audio_active: bool,
    pub buffered_ms: u64,
    pub buffered_bytes: u64,
    pub encoded_frames: u64,
    pub dropped_frames: u64,
    pub using_disk_ring: bool,
    pub last_error: String,
}

/// Immutable snapshot of a completed GOP chunk held in RAM.
#[derive(Debug)]
pub struct RamGopData {
    pub video: Vec<VideoSample>,
    pub audio: Vec<AudioSample>,
}

pub type SharedRamGop = Arc<RamGopData>;
