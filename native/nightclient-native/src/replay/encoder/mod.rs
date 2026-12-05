use crate::replay::types::{
    AudioCodecConfig, AudioSample, ReplayConfig, VideoCodec, VideoCodecConfig, VideoSample,
};

#[cfg(target_os = "linux")]
pub mod linux;
#[cfg(target_os = "macos")]
pub mod macos;
#[cfg(target_os = "windows")]
pub mod windows;

pub trait VideoEncoder: Send {
    fn name(&self) -> String;
    fn codec(&self) -> VideoCodec;
    fn codec_config(&self) -> VideoCodecConfig;
    fn encode_nv12(
        &mut self,
        y: &[u8],
        uv: &[u8],
        pts_us: i64,
        out_samples: &mut Vec<VideoSample>,
    ) -> Result<(), String>;
    fn flush(&mut self, out_samples: &mut Vec<VideoSample>);
}

pub trait AudioEncoder: Send {
    fn name(&self) -> &'static str;
    fn config(&self) -> AudioCodecConfig;
    /// Encodes interleaved stereo 48kHz i16 PCM (`[L, R, L, R, ...]`).
    fn encode_pcm_i16(
        &mut self,
        pcm: &[i16],
        pts_us: i64,
        out_samples: &mut Vec<AudioSample>,
    ) -> Result<(), String>;
    fn flush(&mut self, out_samples: &mut Vec<AudioSample>);
}

pub fn create_best_video_encoder(cfg: &ReplayConfig) -> Result<Box<dyn VideoEncoder>, String> {
    #[cfg(target_os = "windows")]
    {
        windows::create_video_encoder(cfg)
    }
    #[cfg(target_os = "macos")]
    {
        macos::create_video_encoder(cfg)
    }
    #[cfg(target_os = "linux")]
    {
        linux::create_video_encoder(cfg)
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos", target_os = "linux")))]
    {
        let _ = cfg;
        Err("Unsupported operating system for Instant Replay".to_string())
    }
}

pub fn create_best_audio_encoder() -> Option<Box<dyn AudioEncoder>> {
    #[cfg(target_os = "windows")]
    {
        windows::create_audio_encoder()
    }
    #[cfg(target_os = "macos")]
    {
        macos::create_audio_encoder()
    }
    #[cfg(target_os = "linux")]
    {
        linux::create_audio_encoder()
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos", target_os = "linux")))]
    {
        None
    }
}
