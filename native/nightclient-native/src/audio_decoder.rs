use parking_lot::Mutex;
use std::collections::HashMap;
use std::io::Cursor;
use std::sync::atomic::{AtomicI64, Ordering};
use symphonia::core::audio::SampleBuffer;
use symphonia::core::codecs::{CODEC_TYPE_NULL, Decoder, DecoderOptions};
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::{FormatOptions, FormatReader};
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::MetadataOptions;
use symphonia::core::probe::Hint;

pub struct AudioMeta {
    pub sample_rate: u32,
    pub channels: u32,
}

struct AudioStreamSession {
    format: Box<dyn FormatReader>,
    decoder: Box<dyn Decoder>,
    track_id: u32,
    pending: Vec<u8>,
    pending_offset: usize,
    eof: bool,
}

static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);
static SESSIONS: Mutex<Option<HashMap<i64, AudioStreamSession>>> = Mutex::new(None);
const MAX_STREAM_BYTES: usize = 64 * 1024 * 1024;
const MAX_RESET_RETRIES: u32 = 8;
const MAX_DECODE_ERRORS: u32 = 64;

fn extension_for_hint(format_hint: i32) -> Option<&'static str> {
    match format_hint {
        0 => Some("mp4"),
        1 => Some("mp3"),
        2 => Some("ogg"),
        _ => None,
    }
}

fn try_open_with_hint(
    combined: Vec<u8>,
    hint: &Hint,
) -> Result<(AudioStreamSession, u32), Vec<u8>> {
    let mss = MediaSourceStream::new(Box::new(Cursor::new(combined)), Default::default());
    let probed = match symphonia::default::get_probe().format(
        hint,
        mss,
        &FormatOptions::default(),
        &MetadataOptions::default(),
    ) {
        Ok(p) => p,
        Err(_) => return Err(Vec::new()),
    };
    let format = probed.format;

    let codecs = symphonia::default::get_codecs();
    let Some((track_id, sample_rate, decoder)) = format.tracks().iter().find_map(|t| {
        if t.codec_params.codec == CODEC_TYPE_NULL {
            return None;
        }
        let decoder = codecs
            .make(&t.codec_params, &DecoderOptions::default())
            .ok()?;
        Some((t.id, t.codec_params.sample_rate.unwrap_or(44100), decoder))
    }) else {
        return Err(Vec::new());
    };

    let mut session = AudioStreamSession {
        format,
        decoder,
        track_id,
        pending: Vec::new(),
        pending_offset: 0,
        eof: false,
    };

    let mut resolved_rate = sample_rate;
    if !session.decode_next_packet(&mut resolved_rate) {
        return Err(Vec::new());
    }

    Ok((session, resolved_rate))
}

pub fn open_stream(init_bytes: &[u8], seg_bytes: &[u8], format_hint: i32) -> Option<(i64, AudioMeta)> {
    if init_bytes.is_empty() && seg_bytes.is_empty() {
        return None;
    }
    let total_len = init_bytes.len().checked_add(seg_bytes.len())?;
    if total_len > MAX_STREAM_BYTES {
        return None;
    }
    let build_buf = || {
        let mut combined = Vec::with_capacity(total_len);
        combined.extend_from_slice(init_bytes);
        combined.extend_from_slice(seg_bytes);
        combined
    };

    let (session, resolved_rate) = if let Some(ext) = extension_for_hint(format_hint) {
        let mut hint = Hint::new();
        hint.with_extension(ext);
        match try_open_with_hint(build_buf(), &hint) {
            Ok(opened) => opened,
            Err(_) => try_open_with_hint(build_buf(), &Hint::new()).ok()?,
        }
    } else {
        try_open_with_hint(build_buf(), &Hint::new()).ok()?
    };

    let handle = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    let mut guard = SESSIONS.lock();
    let map = guard.get_or_insert_with(HashMap::new);
    if map.len() >= 64 {
        if let Some(&oldest_key) = map.keys().min() {
            map.remove(&oldest_key);
        }
    }
    map.insert(handle, session);

    Some((
        handle,
        AudioMeta {
            sample_rate: resolved_rate.clamp(8000, 192000),
            channels: 2,
        },
    ))
}

pub fn read_pcm(handle: i64, out: &mut [u8]) -> i32 {
    if handle <= 0 || out.is_empty() {
        return -1;
    }
    let mut guard = SESSIONS.lock();
    let Some(map) = guard.as_mut() else {
        return -1;
    };
    let Some(session) = map.get_mut(&handle) else {
        return -1;
    };

    let mut written = 0usize;
    let mut rate_scratch = 44100u32;
    while written < out.len() {
        if session.pending_offset < session.pending.len() {
            let avail = session.pending.len() - session.pending_offset;
            let take = avail.min(out.len() - written);
            out[written..written + take]
                .copy_from_slice(&session.pending[session.pending_offset..session.pending_offset + take]);
            session.pending_offset += take;
            written += take;
            if session.pending_offset >= session.pending.len() {
                session.pending.clear();
                session.pending_offset = 0;
            }
            continue;
        }
        if session.eof {
            break;
        }
        if !session.decode_next_packet(&mut rate_scratch) {
            session.eof = true;
            break;
        }
    }

    written as i32
}

pub fn close_stream(handle: i64) {
    if handle <= 0 {
        return;
    }
    let mut guard = SESSIONS.lock();
    if let Some(map) = guard.as_mut() {
        map.remove(&handle);
    }
}

impl AudioStreamSession {
    fn rebind_decoder(&mut self, resolved_rate: &mut u32) -> bool {
        let codecs = symphonia::default::get_codecs();
        let Some((track_id, sample_rate, decoder)) = self.format.tracks().iter().find_map(|t| {
            if t.codec_params.codec == CODEC_TYPE_NULL {
                return None;
            }
            let decoder = codecs
                .make(&t.codec_params, &DecoderOptions::default())
                .ok()?;
            Some((t.id, t.codec_params.sample_rate, decoder))
        }) else {
            return false;
        };
        self.track_id = track_id;
        self.decoder = decoder;
        if let Some(rate) = sample_rate.filter(|&r| r > 0) {
            *resolved_rate = rate;
        }
        true
    }

    fn decode_next_packet(&mut self, resolved_rate: &mut u32) -> bool {
        let mut reset_retries = 0u32;
        let mut decode_errors = 0u32;
        let mut empty_packets = 0u32;
        loop {
            let packet = match self.format.next_packet() {
                Ok(p) => p,
                Err(SymphoniaError::IoError(ref err))
                    if err.kind() == std::io::ErrorKind::UnexpectedEof =>
                {
                    return false;
                }
                Err(SymphoniaError::ResetRequired) => {
                    reset_retries += 1;
                    if reset_retries > MAX_RESET_RETRIES || !self.rebind_decoder(resolved_rate) {
                        return false;
                    }
                    continue;
                }
                Err(_) => return false,
            };

            if packet.track_id() != self.track_id {
                continue;
            }

            let decoded = match self.decoder.decode(&packet) {
                Ok(buf) => {
                    decode_errors = 0;
                    buf
                }
                Err(SymphoniaError::DecodeError(_)) => {
                    decode_errors += 1;
                    if decode_errors > MAX_DECODE_ERRORS {
                        return false;
                    }
                    continue;
                }
                Err(SymphoniaError::IoError(_)) => return false,
                Err(_) => return false,
            };

            let spec = *decoded.spec();
            let src_channels = spec.channels.count();
            if src_channels == 0 || decoded.frames() == 0 {
                empty_packets += 1;
                if empty_packets > MAX_DECODE_ERRORS {
                    return false;
                }
                continue;
            }
            if spec.rate > 0 {
                *resolved_rate = spec.rate;
            }

            let mut sample_buf = SampleBuffer::<i16>::new(decoded.capacity() as u64, spec);
            sample_buf.copy_interleaved_ref(decoded);
            let samples = sample_buf.samples();
            if samples.is_empty() {
                continue;
            }

            self.pending.clear();
            self.pending_offset = 0;
            if src_channels == 1 {
                self.pending.reserve(samples.len() * 4);
                for &s in samples {
                    let b = s.to_le_bytes();
                    self.pending.extend_from_slice(&b);
                    self.pending.extend_from_slice(&b);
                }
            } else if src_channels == 2 {
                self.pending.reserve(samples.len() * 2);
                for &s in samples {
                    self.pending.extend_from_slice(&s.to_le_bytes());
                }
            } else {
                let frames = samples.len() / src_channels;
                self.pending.reserve(frames * 4);
                for f in 0..frames {
                    let base = f * src_channels;
                    self.pending.extend_from_slice(&samples[base].to_le_bytes());
                    self.pending.extend_from_slice(&samples[base + 1].to_le_bytes());
                }
            }
            return !self.pending.is_empty();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_empty_and_corrupt_audio_streams() {
        assert!(open_stream(&[], &[], 0).is_none());
        assert!(open_stream(b"not valid mp4 data", b"garbage", 0).is_none());
        assert_eq!(read_pcm(999_999, &mut [0u8; 64]), -1);
        close_stream(999_999);
    }
}
