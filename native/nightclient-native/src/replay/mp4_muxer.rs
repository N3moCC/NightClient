use crate::replay::ring_buffer::{RingSnapshot, StreamedSample, advise_dontneed};
use crate::replay::types::{
    AudioCodec, AudioCodecConfig, AudioSample, VideoCodec, VideoCodecConfig, VideoSample,
};
use std::fs::File;
use std::io::{BufWriter, Seek, SeekFrom, Write};
use std::path::Path;

const VIDEO_TIMESCALE: u32 = 90_000;

/// Splits an Annex-B byte stream (0x000001 or 0x00000001 start codes) into raw NAL slices.
pub fn split_annex_b_nals(data: &[u8]) -> Vec<&[u8]> {
    let mut nals = Vec::new();
    let len = data.len();
    let mut i = 0;
    let mut nal_start: Option<usize> = None;

    while i + 2 < len {
        let sc_len = if data[i] == 0 && data[i + 1] == 0 {
            if data[i + 2] == 1 {
                3
            } else if i + 3 < len && data[i + 2] == 0 && data[i + 3] == 1 {
                4
            } else {
                0
            }
        } else {
            0
        };
        if sc_len > 0 {
            if let Some(start) = nal_start {
                if i > start {
                    nals.push(&data[start..i]);
                }
            }
            i += sc_len;
            nal_start = Some(i);
        } else {
            i += 1;
        }
    }

    if let Some(start) = nal_start {
        if len > start {
            nals.push(&data[start..len]);
        }
    }
    nals
}

/// Converts an Annex-B bitstream packet into MP4 length-prefixed AVCC/HVCC format,
/// capturing VPS/SPS/PPS into `codec_cfg` and detecting whether this packet is a keyframe.
pub fn annex_b_to_mp4_sample(
    codec: VideoCodec,
    annex_b: &[u8],
    codec_cfg: &mut VideoCodecConfig,
) -> (Vec<u8>, bool) {
    let mut out = Vec::with_capacity(annex_b.len() + 32);
    let mut is_keyframe = false;

    for nal in split_annex_b_nals(annex_b) {
        if nal.is_empty() {
            continue;
        }
        match codec {
            VideoCodec::H264 => {
                let nal_type = nal[0] & 0x1F;
                match nal_type {
                    7 => {
                        if codec_cfg.sps.is_empty() {
                            codec_cfg.sps = nal.to_vec();
                        }
                        continue; // stored in avcC
                    }
                    8 => {
                        if codec_cfg.pps.is_empty() {
                            codec_cfg.pps = nal.to_vec();
                        }
                        continue; // stored in avcC
                    }
                    9 => continue, // AUD
                    5 => is_keyframe = true,
                    _ => {}
                }
            }
            VideoCodec::Hevc => {
                let nal_type = (nal[0] >> 1) & 0x3F;
                match nal_type {
                    32 => {
                        if codec_cfg.vps.is_empty() {
                            codec_cfg.vps = nal.to_vec();
                        }
                        continue;
                    }
                    33 => {
                        if codec_cfg.sps.is_empty() {
                            codec_cfg.sps = nal.to_vec();
                        }
                        continue;
                    }
                    34 => {
                        if codec_cfg.pps.is_empty() {
                            codec_cfg.pps = nal.to_vec();
                        }
                        continue;
                    }
                    35 => continue, // AUD
                    16..=21 => is_keyframe = true,
                    _ => {}
                }
            }
        }
        let nlen = nal.len() as u32;
        out.extend_from_slice(&nlen.to_be_bytes());
        out.extend_from_slice(nal);
    }

    (out, is_keyframe)
}

/// Strips a 7- or 9-byte ADTS header from an AAC-LC packet if present.
pub fn strip_adts_header(packet: &[u8]) -> &[u8] {
    if packet.len() >= 7 && packet[0] == 0xFF && (packet[1] & 0xF0) == 0xF0 {
        let has_crc = (packet[1] & 0x01) == 0;
        let hdr = if has_crc { 9 } else { 7 };
        if packet.len() > hdr {
            return &packet[hdr..];
        }
    }
    packet
}

/// Writes a fully compliant, high-compatibility MP4 file (BT.709 `colr`, `co64`, H.264/HEVC + AAC/Opus).
pub fn write_mp4_file(
    path: &Path,
    video_cfg: &VideoCodecConfig,
    audio_cfg: &AudioCodecConfig,
    video_samples: &[VideoSample],
    audio_samples: &[AudioSample],
) -> Result<(u64, u64), String> {
    if video_samples.is_empty() {
        return Err("No video samples in replay buffer".to_string());
    }
    let vcodec = video_cfg
        .codec
        .ok_or_else(|| "Video codec configuration not initialized".to_string())?;
    if !video_cfg.is_ready() {
        return Err("Missing SPS/PPS/VPS codec headers".to_string());
    }

    let first_key = video_samples
        .iter()
        .position(|s| s.is_keyframe)
        .unwrap_or(0);
    let v_slice = &video_samples[first_key..];
    if v_slice.is_empty() {
        return Err("No keyframe available in replay buffer".to_string());
    }

    let base_pts_us = v_slice[0].pts_us;
    let base_dts_us = v_slice[0].dts_us;

    // Filter audio samples starting at or slightly before base_pts_us
    let has_audio = audio_cfg.codec != AudioCodec::None && !audio_samples.is_empty();
    let a_slice: Vec<&AudioSample> = if has_audio {
        audio_samples
            .iter()
            .filter(|a| a.pts_us >= base_pts_us - 40_000 && !a.data.is_empty())
            .collect()
    } else {
        Vec::new()
    };
    let include_audio = has_audio && !a_slice.is_empty();

    // Precompute mdat layout and 64-bit offsets
    let ftyp = build_ftyp(vcodec, if include_audio { audio_cfg.codec } else { AudioCodec::None });
    let mdat_header_size: u64 = 16; // 64-bit extended size mdat
    let mut cursor: u64 = ftyp.len() as u64 + mdat_header_size;

    let mut video_offsets = Vec::with_capacity(v_slice.len());
    let mut video_sizes = Vec::with_capacity(v_slice.len());
    let mut mdat_payload_bytes: u64 = 0;

    for s in v_slice {
        video_offsets.push(cursor);
        let sz = s.data.len() as u32;
        video_sizes.push(sz);
        cursor += sz as u64;
        mdat_payload_bytes += sz as u64;
    }

    let mut audio_offsets = Vec::with_capacity(a_slice.len());
    let mut audio_sizes = Vec::with_capacity(a_slice.len());
    if include_audio {
        for s in &a_slice {
            let payload = if audio_cfg.codec == AudioCodec::AacLc {
                strip_adts_header(&s.data)
            } else {
                &s.data
            };
            audio_offsets.push(cursor);
            let sz = payload.len() as u32;
            audio_sizes.push(sz);
            cursor += sz as u64;
            mdat_payload_bytes += sz as u64;
        }
    }

    // Compute video durations & composition offsets in VIDEO_TIMESCALE (90 kHz)
    let default_frame_ticks =
        ((VIDEO_TIMESCALE as u64) / (video_cfg.fps.max(1) as u64)).max(1) as u32;
    let mut video_durations = Vec::with_capacity(v_slice.len());
    let mut video_ctts = Vec::with_capacity(v_slice.len());
    let mut has_ctts = false;
    let mut video_total_ticks: u64 = 0;

    let mut dts_ticks: Vec<i64> = Vec::with_capacity(v_slice.len());
    for (idx, s) in v_slice.iter().enumerate() {
        let rel_dts = (s.dts_us - base_dts_us).max(0);
        let mut t = us_to_ticks(rel_dts, VIDEO_TIMESCALE);
        if idx > 0 && t <= dts_ticks[idx - 1] {
            t = dts_ticks[idx - 1] + 1;
        }
        dts_ticks.push(t);
    }

    for i in 0..v_slice.len() {
        let dur = if i + 1 < v_slice.len() {
            (dts_ticks[i + 1] - dts_ticks[i]).clamp(1, VIDEO_TIMESCALE as i64 * 2) as u32
        } else {
            default_frame_ticks
        };
        video_durations.push(dur);
        video_total_ticks += dur as u64;

        let rel_pts = (v_slice[i].pts_us - base_pts_us).max(0);
        let pts_t = us_to_ticks(rel_pts, VIDEO_TIMESCALE);
        let cto = (pts_t - dts_ticks[i]).clamp(i32::MIN as i64, i32::MAX as i64) as i32;
        if cto != 0 {
            has_ctts = true;
        }
        video_ctts.push(cto);
    }

    let video_sync: Vec<u32> = v_slice
        .iter()
        .enumerate()
        .filter_map(|(idx, s)| if s.is_keyframe { Some((idx + 1) as u32) } else { None })
        .collect();

    let duration_ms = (video_total_ticks * 1000) / VIDEO_TIMESCALE as u64;

    // Audio timing
    let audio_timescale = audio_cfg.sample_rate.max(8_000);
    let mut audio_durations = Vec::with_capacity(a_slice.len());
    let mut audio_total_ticks: u64 = 0;
    let mut audio_delay_ms: i64 = 0;
    if include_audio {
        audio_delay_ms = ((a_slice[0].pts_us - base_pts_us) / 1000).clamp(0, 5_000);
        for s in &a_slice {
            let dur = if s.duration_samples > 0 {
                s.duration_samples
            } else if audio_cfg.codec == AudioCodec::AacLc {
                1024
            } else {
                960 // 20ms at 48kHz for Opus
            };
            audio_durations.push(dur);
            audio_total_ticks += dur as u64;
        }
    }

    let movie_timescale: u32 = 1000;
    let movie_duration = duration_ms.max(1);

    // Build moov box
    let video_trak = build_video_trak(
        1,
        video_cfg,
        movie_timescale,
        movie_duration,
        VIDEO_TIMESCALE,
        video_total_ticks,
        &video_durations,
        if has_ctts { Some(&video_ctts) } else { None },
        &video_sync,
        &video_sizes,
        &video_offsets,
    )?;

    let audio_trak = if include_audio {
        Some(build_audio_trak(
            2,
            audio_cfg,
            movie_timescale,
            audio_timescale,
            audio_total_ticks,
            audio_delay_ms,
            &audio_durations,
            &audio_sizes,
            &audio_offsets,
        ))
    } else {
        None
    };

    let moov = build_moov(
        movie_timescale,
        movie_duration,
        if include_audio { 3 } else { 2 },
        &video_trak,
        audio_trak.as_deref(),
    );

    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|e| format!("Failed creating replay directory: {e}"))?;
    }

    let file = File::create(path).map_err(|e| format!("Failed creating MP4 file: {e}"))?;
    let mut w = BufWriter::with_capacity(1024 * 1024, file);

    w.write_all(&ftyp).map_err(|e| format!("MP4 write error: {e}"))?;

    // Extended 64-bit mdat header: size=1, type="mdat", largesize=16+payload
    let mdat_total = mdat_header_size + mdat_payload_bytes;
    w.write_all(&1u32.to_be_bytes()).map_err(|e| e.to_string())?;
    w.write_all(b"mdat").map_err(|e| e.to_string())?;
    w.write_all(&mdat_total.to_be_bytes())
        .map_err(|e| e.to_string())?;

    for s in v_slice {
        w.write_all(&s.data).map_err(|e| e.to_string())?;
    }
    if include_audio {
        for s in &a_slice {
            let payload = if audio_cfg.codec == AudioCodec::AacLc {
                strip_adts_header(&s.data)
            } else {
                &s.data
            };
            w.write_all(payload).map_err(|e| e.to_string())?;
        }
    }

    w.write_all(&moov).map_err(|e| e.to_string())?;
    w.flush().map_err(|e| e.to_string())?;

    let total_bytes = ftyp.len() as u64 + mdat_total + moov.len() as u64;
    Ok((total_bytes, duration_ms))
}

/// Streams a `RingSnapshot` directly into a compliant MP4 file using O(1) heap RAM (~2–8 MB even
/// for 10-minute 80 Mbps clips > 4 GB), interleaving video & audio per GOP and advising the kernel
/// to drop written pages from page cache so the live Minecraft process never stalls or swaps!
pub fn write_mp4_from_snapshot(
    path: &Path,
    video_cfg: &VideoCodecConfig,
    audio_cfg: &AudioCodecConfig,
    snapshot: &RingSnapshot,
) -> Result<(u64, u64), String> {
    let vcodec = video_cfg
        .codec
        .ok_or_else(|| "Video codec configuration not initialized".to_string())?;
    if !video_cfg.is_ready() {
        return Err("Missing SPS/PPS/VPS codec headers".to_string());
    }

    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|e| format!("Failed creating replay directory: {e}"))?;
    }

    let file = File::create(path).map_err(|e| format!("Failed creating MP4 file: {e}"))?;
    let res = stream_snapshot_into_file(file, vcodec, video_cfg, audio_cfg, snapshot);
    if res.is_err() {
        let _ = std::fs::remove_file(path);
    }
    res
}

fn stream_snapshot_into_file(
    file: File,
    vcodec: VideoCodec,
    video_cfg: &VideoCodecConfig,
    audio_cfg: &AudioCodecConfig,
    snapshot: &RingSnapshot,
) -> Result<(u64, u64), String> {
    let mut w = BufWriter::with_capacity(512 * 1024, file);

    let ftyp = build_ftyp(vcodec, audio_cfg.codec);
    let mdat_header_pos: u64 = ftyp.len() as u64;
    let mdat_header_size: u64 = 16;

    w.write_all(&ftyp).map_err(|e| format!("MP4 write error: {e}"))?;
    w.write_all(&1u32.to_be_bytes()).map_err(|e| e.to_string())?;
    w.write_all(b"mdat").map_err(|e| e.to_string())?;
    w.write_all(&0u64.to_be_bytes()).map_err(|e| e.to_string())?; // patched after streaming

    let mut cursor: u64 = mdat_header_pos + mdat_header_size;
    let mut last_advised: u64 = 0;

    let mut started_video = false;
    let mut base_pts_us: i64 = 0;
    let mut base_dts_us: i64 = 0;

    let mut video_offsets: Vec<u64> = Vec::with_capacity(2048);
    let mut video_sizes: Vec<u32> = Vec::with_capacity(2048);
    let mut video_pts: Vec<i64> = Vec::with_capacity(2048);
    let mut video_dts: Vec<i64> = Vec::with_capacity(2048);
    let mut video_sync: Vec<u32> = Vec::with_capacity(128);

    let want_audio = audio_cfg.codec != AudioCodec::None;
    let mut audio_offsets: Vec<u64> = Vec::with_capacity(if want_audio { 2048 } else { 0 });
    let mut audio_sizes: Vec<u32> = Vec::with_capacity(if want_audio { 2048 } else { 0 });
    let mut audio_durations: Vec<u32> = Vec::with_capacity(if want_audio { 2048 } else { 0 });
    let mut audio_total_ticks: u64 = 0;
    let mut first_audio_pts: Option<i64> = None;

    const ADVISE_CHUNK: u64 = 8 * 1024 * 1024;

    snapshot.stream_samples(|sample| match sample {
        StreamedSample::Video {
            data,
            pts_us,
            dts_us,
            is_keyframe,
        } => {
            if data.is_empty() {
                return Ok(());
            }
            if !started_video {
                if !is_keyframe {
                    return Ok(());
                }
                started_video = true;
                base_pts_us = pts_us;
                base_dts_us = dts_us;
            }
            w.write_all(data).map_err(|e| format!("MP4 write error: {e}"))?;
            video_offsets.push(cursor);
            let sz = data.len() as u32;
            video_sizes.push(sz);
            video_pts.push(pts_us);
            video_dts.push(dts_us);
            if is_keyframe {
                video_sync.push(video_offsets.len() as u32);
            }
            cursor += sz as u64;
            if cursor - last_advised >= ADVISE_CHUNK {
                w.flush().map_err(|e| format!("MP4 flush error: {e}"))?;
                advise_dontneed(w.get_ref(), last_advised as i64, (cursor - last_advised) as i64);
                last_advised = cursor;
            }
            Ok(())
        }
        StreamedSample::Audio {
            data,
            pts_us,
            duration_samples,
        } => {
            if !want_audio || !started_video || data.is_empty() || pts_us < base_pts_us - 40_000 {
                return Ok(());
            }
            let payload = if audio_cfg.codec == AudioCodec::AacLc {
                strip_adts_header(data)
            } else {
                data
            };
            if payload.is_empty() {
                return Ok(());
            }
            w.write_all(payload).map_err(|e| format!("MP4 write error: {e}"))?;
            audio_offsets.push(cursor);
            let sz = payload.len() as u32;
            audio_sizes.push(sz);
            let dur = if duration_samples > 0 {
                duration_samples
            } else if audio_cfg.codec == AudioCodec::AacLc {
                1024
            } else {
                960
            };
            audio_durations.push(dur);
            audio_total_ticks += dur as u64;
            if first_audio_pts.is_none() {
                first_audio_pts = Some(pts_us);
            }
            cursor += sz as u64;
            Ok(())
        }
    })?;

    if video_offsets.is_empty() {
        return Err("No keyframe available in replay buffer".to_string());
    }

    let vcount = video_offsets.len();
    let default_frame_ticks =
        ((VIDEO_TIMESCALE as u64) / (video_cfg.fps.max(1) as u64)).max(1) as u32;
    let mut video_durations = Vec::with_capacity(vcount);
    let mut video_ctts = Vec::with_capacity(vcount);
    let mut has_ctts = false;
    let mut video_total_ticks: u64 = 0;

    let mut dts_ticks: Vec<i64> = Vec::with_capacity(vcount);
    for (idx, &dts_us) in video_dts.iter().enumerate() {
        let rel_dts = (dts_us - base_dts_us).max(0);
        let mut t = us_to_ticks(rel_dts, VIDEO_TIMESCALE);
        if idx > 0 && t <= dts_ticks[idx - 1] {
            t = dts_ticks[idx - 1] + 1;
        }
        dts_ticks.push(t);
    }

    for i in 0..vcount {
        let dur = if i + 1 < vcount {
            (dts_ticks[i + 1] - dts_ticks[i]).clamp(1, VIDEO_TIMESCALE as i64 * 2) as u32
        } else {
            default_frame_ticks
        };
        video_durations.push(dur);
        video_total_ticks += dur as u64;

        let rel_pts = (video_pts[i] - base_pts_us).max(0);
        let pts_t = us_to_ticks(rel_pts, VIDEO_TIMESCALE);
        let cto = (pts_t - dts_ticks[i]).clamp(i32::MIN as i64, i32::MAX as i64) as i32;
        if cto != 0 {
            has_ctts = true;
        }
        video_ctts.push(cto);
    }

    let duration_ms = (video_total_ticks * 1000) / VIDEO_TIMESCALE as u64;
    let movie_timescale: u32 = 1000;
    let movie_duration = duration_ms.max(1);
    let include_audio = want_audio && !audio_offsets.is_empty();
    let audio_timescale = audio_cfg.sample_rate.max(8_000);
    let audio_delay_ms = first_audio_pts
        .map(|p| ((p - base_pts_us) / 1000).clamp(0, 5_000))
        .unwrap_or(0);

    let video_trak = build_video_trak(
        1,
        video_cfg,
        movie_timescale,
        movie_duration,
        VIDEO_TIMESCALE,
        video_total_ticks,
        &video_durations,
        if has_ctts { Some(&video_ctts) } else { None },
        &video_sync,
        &video_sizes,
        &video_offsets,
    )?;

    let audio_trak = if include_audio {
        Some(build_audio_trak(
            2,
            audio_cfg,
            movie_timescale,
            audio_timescale,
            audio_total_ticks,
            audio_delay_ms,
            &audio_durations,
            &audio_sizes,
            &audio_offsets,
        ))
    } else {
        None
    };

    let moov = build_moov(
        movie_timescale,
        movie_duration,
        if include_audio { 3 } else { 2 },
        &video_trak,
        audio_trak.as_deref(),
    );

    w.write_all(&moov).map_err(|e| format!("MP4 moov write error: {e}"))?;
    w.flush().map_err(|e| format!("MP4 flush error: {e}"))?;

    let mdat_total = cursor - mdat_header_pos;
    let total_bytes = cursor + moov.len() as u64;

    // Patch 64-bit mdat largesize in-place
    let mut raw_file = w.into_inner().map_err(|e| format!("MP4 finalize error: {e}"))?;
    raw_file
        .seek(SeekFrom::Start(mdat_header_pos + 8))
        .map_err(|e| format!("MP4 seek error: {e}"))?;
    raw_file
        .write_all(&mdat_total.to_be_bytes())
        .map_err(|e| format!("MP4 patch mdat error: {e}"))?;
    raw_file.flush().map_err(|e| format!("MP4 flush error: {e}"))?;
    advise_dontneed(&raw_file, 0, 0);

    Ok((total_bytes, duration_ms))
}

fn us_to_ticks(us: i64, timescale: u32) -> i64 {
    ((us as i128 * timescale as i128) / 1_000_000i128) as i64
}

fn make_box(fourcc: &[u8; 4], body: &[u8]) -> Vec<u8> {
    let size = (8 + body.len()) as u32;
    let mut b = Vec::with_capacity(size as usize);
    b.extend_from_slice(&size.to_be_bytes());
    b.extend_from_slice(fourcc);
    b.extend_from_slice(body);
    b
}

fn make_full_box(fourcc: &[u8; 4], version: u8, flags: u32, body: &[u8]) -> Vec<u8> {
    let size = (12 + body.len()) as u32;
    let mut b = Vec::with_capacity(size as usize);
    b.extend_from_slice(&size.to_be_bytes());
    b.extend_from_slice(fourcc);
    b.push(version);
    b.push(((flags >> 16) & 0xFF) as u8);
    b.push(((flags >> 8) & 0xFF) as u8);
    b.push((flags & 0xFF) as u8);
    b.extend_from_slice(body);
    b
}

fn build_ftyp(vcodec: VideoCodec, acodec: AudioCodec) -> Vec<u8> {
    let mut body = Vec::with_capacity(32);
    body.extend_from_slice(b"isom");
    body.extend_from_slice(&0x0000_0200u32.to_be_bytes());
    body.extend_from_slice(b"isom");
    body.extend_from_slice(b"iso2");
    if vcodec == VideoCodec::H264 {
        body.extend_from_slice(b"avc1");
    } else {
        body.extend_from_slice(b"hvc1");
    }
    body.extend_from_slice(b"mp41");
    if acodec == AudioCodec::Opus {
        body.extend_from_slice(b"mp42");
    }
    make_box(b"ftyp", &body)
}

fn build_moov(
    movie_timescale: u32,
    movie_duration: u64,
    next_track_id: u32,
    video_trak: &[u8],
    audio_trak: Option<&[u8]>,
) -> Vec<u8> {
    let mut mvhd = Vec::with_capacity(112);
    // Version 1 (64-bit times/duration)
    mvhd.extend_from_slice(&0u64.to_be_bytes()); // creation_time
    mvhd.extend_from_slice(&0u64.to_be_bytes()); // modification_time
    mvhd.extend_from_slice(&movie_timescale.to_be_bytes());
    mvhd.extend_from_slice(&movie_duration.to_be_bytes());
    mvhd.extend_from_slice(&0x0001_0000u32.to_be_bytes()); // rate 1.0
    mvhd.extend_from_slice(&0x0100u16.to_be_bytes()); // volume 1.0
    mvhd.extend_from_slice(&[0u8; 10]); // reserved
    write_identity_matrix(&mut mvhd);
    mvhd.extend_from_slice(&[0u8; 24]); // pre_defined
    mvhd.extend_from_slice(&next_track_id.to_be_bytes());
    let mvhd_box = make_full_box(b"mvhd", 1, 0, &mvhd);

    let mut body = Vec::with_capacity(
        mvhd_box.len() + video_trak.len() + audio_trak.map_or(0, |a| a.len()),
    );
    body.extend_from_slice(&mvhd_box);
    body.extend_from_slice(video_trak);
    if let Some(a) = audio_trak {
        body.extend_from_slice(a);
    }
    make_box(b"moov", &body)
}

fn write_identity_matrix(out: &mut Vec<u8>) {
    let mat: [u32; 9] = [0x0001_0000, 0, 0, 0, 0x0001_0000, 0, 0, 0, 0x4000_0000];
    for v in mat {
        out.extend_from_slice(&v.to_be_bytes());
    }
}

#[allow(clippy::too_many_arguments)]
fn build_video_trak(
    track_id: u32,
    cfg: &VideoCodecConfig,
    movie_timescale: u32,
    movie_duration: u64,
    media_timescale: u32,
    media_duration: u64,
    durations: &[u32],
    ctts: Option<&[i32]>,
    sync_samples: &[u32],
    sizes: &[u32],
    offsets: &[u64],
) -> Result<Vec<u8>, String> {
    let tkhd = build_tkhd(track_id, movie_duration, cfg.width, cfg.height, false);
    let mdhd = build_mdhd(media_timescale, media_duration);
    let hdlr = build_hdlr(b"vide", b"NightClient Video");
    let vmhd = make_full_box(b"vmhd", 0, 1, &[0u8; 8]);
    let dinf = build_dinf();

    let stsd = build_video_stsd(cfg)?;
    let stts = build_stts(durations);
    let stss = build_stss(sync_samples);
    let stsc = build_stsc_one_per_chunk();
    let stsz = build_stsz(sizes);
    let co64 = build_co64(offsets);

    let mut stbl_body = Vec::with_capacity(
        stsd.len() + stts.len() + stss.len() + stsc.len() + stsz.len() + co64.len() + 64,
    );
    stbl_body.extend_from_slice(&stsd);
    stbl_body.extend_from_slice(&stts);
    if let Some(c) = ctts {
        stbl_body.extend_from_slice(&build_ctts(c));
    }
    stbl_body.extend_from_slice(&stss);
    stbl_body.extend_from_slice(&stsc);
    stbl_body.extend_from_slice(&stsz);
    stbl_body.extend_from_slice(&co64);
    let stbl = make_box(b"stbl", &stbl_body);

    let mut minf_body = Vec::with_capacity(vmhd.len() + dinf.len() + stbl.len());
    minf_body.extend_from_slice(&vmhd);
    minf_body.extend_from_slice(&dinf);
    minf_body.extend_from_slice(&stbl);
    let minf = make_box(b"minf", &minf_body);

    let mut mdia_body = Vec::with_capacity(mdhd.len() + hdlr.len() + minf.len());
    mdia_body.extend_from_slice(&mdhd);
    mdia_body.extend_from_slice(&hdlr);
    mdia_body.extend_from_slice(&minf);
    let mdia = make_box(b"mdia", &mdia_body);

    let _ = movie_timescale;
    let mut trak_body = Vec::with_capacity(tkhd.len() + mdia.len());
    trak_body.extend_from_slice(&tkhd);
    trak_body.extend_from_slice(&mdia);
    Ok(make_box(b"trak", &trak_body))
}

#[allow(clippy::too_many_arguments)]
fn build_audio_trak(
    track_id: u32,
    cfg: &AudioCodecConfig,
    movie_timescale: u32,
    media_timescale: u32,
    media_duration: u64,
    delay_ms: i64,
    durations: &[u32],
    sizes: &[u32],
    offsets: &[u64],
) -> Vec<u8> {
    let track_movie_dur =
        ((media_duration as u128 * movie_timescale as u128) / media_timescale.max(1) as u128)
            .max(1) as u64;
    let tkhd = build_tkhd(track_id, track_movie_dur + delay_ms.max(0) as u64, 0, 0, true);
    let edts = if delay_ms > 5 {
        Some(build_edts_delay(delay_ms as u64, track_movie_dur))
    } else {
        None
    };

    let mdhd = build_mdhd(media_timescale, media_duration);
    let hdlr = build_hdlr(b"soun", b"NightClient Game Audio");
    let smhd = make_full_box(b"smhd", 0, 0, &[0u8; 4]);
    let dinf = build_dinf();

    let stsd = build_audio_stsd(cfg);
    let stts = build_stts(durations);
    let stsc = build_stsc_one_per_chunk();
    let stsz = build_stsz(sizes);
    let co64 = build_co64(offsets);

    let mut stbl_body = Vec::with_capacity(
        stsd.len() + stts.len() + stsc.len() + stsz.len() + co64.len(),
    );
    stbl_body.extend_from_slice(&stsd);
    stbl_body.extend_from_slice(&stts);
    stbl_body.extend_from_slice(&stsc);
    stbl_body.extend_from_slice(&stsz);
    stbl_body.extend_from_slice(&co64);
    let stbl = make_box(b"stbl", &stbl_body);

    let mut minf_body = Vec::with_capacity(smhd.len() + dinf.len() + stbl.len());
    minf_body.extend_from_slice(&smhd);
    minf_body.extend_from_slice(&dinf);
    minf_body.extend_from_slice(&stbl);
    let minf = make_box(b"minf", &minf_body);

    let mut mdia_body = Vec::with_capacity(mdhd.len() + hdlr.len() + minf.len());
    mdia_body.extend_from_slice(&mdhd);
    mdia_body.extend_from_slice(&hdlr);
    mdia_body.extend_from_slice(&minf);
    let mdia = make_box(b"mdia", &mdia_body);

    let mut trak_body = Vec::with_capacity(tkhd.len() + edts.as_ref().map_or(0, |e| e.len()) + mdia.len());
    trak_body.extend_from_slice(&tkhd);
    if let Some(e) = edts {
        trak_body.extend_from_slice(&e);
    }
    trak_body.extend_from_slice(&mdia);
    make_box(b"trak", &trak_body)
}

fn build_edts_delay(delay_movie_ticks: u64, media_movie_ticks: u64) -> Vec<u8> {
    let mut elst = Vec::with_capacity(4 + 2 * 20);
    elst.extend_from_slice(&2u32.to_be_bytes());
    // Empty edit for delay
    elst.extend_from_slice(&delay_movie_ticks.to_be_bytes());
    elst.extend_from_slice(&(-1i64).to_be_bytes());
    elst.extend_from_slice(&1u16.to_be_bytes());
    elst.extend_from_slice(&0u16.to_be_bytes());
    // Normal playback from media time 0
    elst.extend_from_slice(&media_movie_ticks.to_be_bytes());
    elst.extend_from_slice(&0i64.to_be_bytes());
    elst.extend_from_slice(&1u16.to_be_bytes());
    elst.extend_from_slice(&0u16.to_be_bytes());
    let elst_box = make_full_box(b"elst", 1, 0, &elst);
    make_box(b"edts", &elst_box)
}

fn build_tkhd(track_id: u32, duration: u64, width: u32, height: u32, is_audio: bool) -> Vec<u8> {
    let mut b = Vec::with_capacity(100);
    b.extend_from_slice(&0u64.to_be_bytes()); // creation
    b.extend_from_slice(&0u64.to_be_bytes()); // mod
    b.extend_from_slice(&track_id.to_be_bytes());
    b.extend_from_slice(&0u32.to_be_bytes()); // reserved
    b.extend_from_slice(&duration.to_be_bytes());
    b.extend_from_slice(&[0u8; 8]); // reserved
    b.extend_from_slice(&0u16.to_be_bytes()); // layer
    b.extend_from_slice(&(if is_audio { 1u16 } else { 0u16 }).to_be_bytes()); // alternate_group
    b.extend_from_slice(&(if is_audio { 0x0100u16 } else { 0u16 }).to_be_bytes()); // volume
    b.extend_from_slice(&0u16.to_be_bytes()); // reserved
    write_identity_matrix(&mut b);
    b.extend_from_slice(&(width << 16).to_be_bytes());
    b.extend_from_slice(&(height << 16).to_be_bytes());
    make_full_box(b"tkhd", 1, 0x0000_0003, &b) // enabled | in_movie
}

fn build_mdhd(timescale: u32, duration: u64) -> Vec<u8> {
    let mut b = Vec::with_capacity(32);
    b.extend_from_slice(&0u64.to_be_bytes());
    b.extend_from_slice(&0u64.to_be_bytes());
    b.extend_from_slice(&timescale.to_be_bytes());
    b.extend_from_slice(&duration.to_be_bytes());
    b.extend_from_slice(&0x55C4u16.to_be_bytes()); // 'und'
    b.extend_from_slice(&0u16.to_be_bytes());
    make_full_box(b"mdhd", 1, 0, &b)
}

fn build_hdlr(handler_type: &[u8; 4], name: &[u8]) -> Vec<u8> {
    let mut b = Vec::with_capacity(24 + name.len() + 1);
    b.extend_from_slice(&0u32.to_be_bytes());
    b.extend_from_slice(handler_type);
    b.extend_from_slice(&[0u8; 12]);
    b.extend_from_slice(name);
    b.push(0);
    make_full_box(b"hdlr", 0, 0, &b)
}

fn build_dinf() -> Vec<u8> {
    let url = make_full_box(b"url ", 0, 1, &[]);
    let mut dref = Vec::with_capacity(4 + url.len());
    dref.extend_from_slice(&1u32.to_be_bytes());
    dref.extend_from_slice(&url);
    let dref_box = make_full_box(b"dref", 0, 0, &dref);
    make_box(b"dinf", &dref_box)
}

fn build_colr_bt709() -> Vec<u8> {
    let mut b = Vec::with_capacity(11);
    b.extend_from_slice(b"nclx");
    b.extend_from_slice(&1u16.to_be_bytes()); // BT.709 primaries
    b.extend_from_slice(&1u16.to_be_bytes()); // BT.709 transfer
    b.extend_from_slice(&1u16.to_be_bytes()); // BT.709 matrix
    b.push(0x00); // limited / video range
    make_box(b"colr", &b)
}

fn build_video_stsd(cfg: &VideoCodecConfig) -> Result<Vec<u8>, String> {
    let codec = cfg.codec.ok_or_else(|| "Missing video codec".to_string())?;
    let mut sample_entry = Vec::with_capacity(256);
    sample_entry.extend_from_slice(&[0u8; 6]); // reserved
    sample_entry.extend_from_slice(&1u16.to_be_bytes()); // data_reference_index
    sample_entry.extend_from_slice(&[0u8; 16]); // pre_defined + reserved
    sample_entry.extend_from_slice(&(cfg.width as u16).to_be_bytes());
    sample_entry.extend_from_slice(&(cfg.height as u16).to_be_bytes());
    sample_entry.extend_from_slice(&0x0048_0000u32.to_be_bytes()); // horizresolution 72 dpi
    sample_entry.extend_from_slice(&0x0048_0000u32.to_be_bytes()); // vertresolution 72 dpi
    sample_entry.extend_from_slice(&0u32.to_be_bytes()); // reserved
    sample_entry.extend_from_slice(&1u16.to_be_bytes()); // frame_count
    sample_entry.extend_from_slice(&[0u8; 32]); // compressorname
    sample_entry.extend_from_slice(&0x0018u16.to_be_bytes()); // depth 24
    sample_entry.extend_from_slice(&(-1i16).to_be_bytes()); // pre_defined

    let codec_box = match codec {
        VideoCodec::H264 => {
            let avcc = build_avcc(&cfg.sps, &cfg.pps)?;
            sample_entry.extend_from_slice(&avcc);
            sample_entry.extend_from_slice(&build_colr_bt709());
            make_box(b"avc1", &sample_entry)
        }
        VideoCodec::Hevc => {
            let hvcc = build_hvcc(&cfg.vps, &cfg.sps, &cfg.pps)?;
            sample_entry.extend_from_slice(&hvcc);
            sample_entry.extend_from_slice(&build_colr_bt709());
            make_box(b"hvc1", &sample_entry)
        }
    };

    let mut stsd_body = Vec::with_capacity(4 + codec_box.len());
    stsd_body.extend_from_slice(&1u32.to_be_bytes());
    stsd_body.extend_from_slice(&codec_box);
    Ok(make_full_box(b"stsd", 0, 0, &stsd_body))
}

fn build_avcc(sps: &[u8], pps: &[u8]) -> Result<Vec<u8>, String> {
    if sps.len() < 4 || pps.is_empty() {
        return Err("Invalid H.264 SPS/PPS".to_string());
    }
    let profile_idc = sps[1];
    let profile_compat = sps[2];
    let level_idc = sps[3];

    let mut b = Vec::with_capacity(16 + sps.len() + pps.len());
    b.push(1); // configurationVersion
    b.push(profile_idc);
    b.push(profile_compat);
    b.push(level_idc);
    b.push(0xFF); // 4-byte NAL length size
    b.push(0xE1); // 1 SPS
    b.extend_from_slice(&(sps.len() as u16).to_be_bytes());
    b.extend_from_slice(sps);
    b.push(1); // 1 PPS
    b.extend_from_slice(&(pps.len() as u16).to_be_bytes());
    b.extend_from_slice(pps);
    if matches!(profile_idc, 100 | 110 | 122 | 144 | 244) {
        b.push(0xFD); // chroma_format = 1 (4:2:0)
        b.push(0xF8); // bit_depth_luma_minus8 = 0
        b.push(0xF8); // bit_depth_chroma_minus8 = 0
        b.push(0x00); // numOfSequenceParameterSetExt = 0
    }
    Ok(make_box(b"avcC", &b))
}

fn strip_emulation_prevention(nal: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(nal.len());
    let mut i = 0;
    while i < nal.len() {
        if i + 2 < nal.len() && nal[i] == 0 && nal[i + 1] == 0 && nal[i + 2] == 3 {
            out.push(0);
            out.push(0);
            i += 3;
        } else {
            out.push(nal[i]);
            i += 1;
        }
    }
    out
}

fn build_hvcc(vps: &[u8], sps: &[u8], pps: &[u8]) -> Result<Vec<u8>, String> {
    if vps.len() < 2 || sps.len() < 4 || pps.is_empty() {
        return Err("Invalid HEVC VPS/SPS/PPS".to_string());
    }
    // Extract profile_tier_level (12 bytes) from SPS RBSP starting after 2-byte NAL header + 1-byte sps_video_parameter_set_id/max_sub_layers/temporal_id_nesting
    let rbsp = strip_emulation_prevention(&sps[2..]);
    let mut ptl = [0u8; 12];
    if rbsp.len() >= 13 {
        ptl.copy_from_slice(&rbsp[1..13]);
    } else {
        // Fallback Main Profile Level 4.1
        ptl[0] = 1; // general_profile_idc = 1 (Main)
        ptl[1] = 0x60;
        ptl[11] = 123; // level 4.1
    }

    let mut b = Vec::with_capacity(48 + vps.len() + sps.len() + pps.len());
    b.push(1); // configurationVersion
    b.extend_from_slice(&ptl); // general_profile_space..general_level_idc (12 bytes)
    b.extend_from_slice(&0xF000u16.to_be_bytes()); // min_spatial_segmentation_idc = 0
    b.push(0xFC); // parallelismType = 0
    b.push(0xFD); // chromaFormat = 1 (4:2:0)
    b.push(0xF8); // bitDepthLumaMinus8 = 0
    b.push(0xF8); // bitDepthChromaMinus8 = 0
    b.extend_from_slice(&0u16.to_be_bytes()); // avgFrameRate = 0
    b.push(0x0F); // constantFrameRate=0, numTemporalLayers=1, temporalIdNested=1, lengthSizeMinusOne=3 (4 bytes)
    b.push(3); // numOfArrays (VPS, SPS, PPS)

    for (nal_type, data) in [(32u8, vps), (33u8, sps), (34u8, pps)] {
        b.push(0x80 | nal_type); // array_completeness = 1
        b.extend_from_slice(&1u16.to_be_bytes());
        b.extend_from_slice(&(data.len() as u16).to_be_bytes());
        b.extend_from_slice(data);
    }

    Ok(make_box(b"hvcC", &b))
}

fn build_audio_stsd(cfg: &AudioCodecConfig) -> Vec<u8> {
    let mut entry = Vec::with_capacity(96);
    entry.extend_from_slice(&[0u8; 6]); // reserved
    entry.extend_from_slice(&1u16.to_be_bytes()); // data_reference_index
    entry.extend_from_slice(&[0u8; 8]); // reserved
    entry.extend_from_slice(&cfg.channels.to_be_bytes());
    entry.extend_from_slice(&16u16.to_be_bytes()); // sampleSize
    entry.extend_from_slice(&0u16.to_be_bytes()); // pre_defined
    entry.extend_from_slice(&0u16.to_be_bytes()); // reserved
    entry.extend_from_slice(&(cfg.sample_rate << 16).to_be_bytes());

    let audio_box = match cfg.codec {
        AudioCodec::AacLc => {
            entry.extend_from_slice(&build_esds_aac(cfg));
            make_box(b"mp4a", &entry)
        }
        AudioCodec::Opus => {
            entry.extend_from_slice(&build_dops_opus(cfg));
            make_box(b"Opus", &entry)
        }
        AudioCodec::None => make_box(b"mp4a", &entry),
    };

    let mut stsd_body = Vec::with_capacity(4 + audio_box.len());
    stsd_body.extend_from_slice(&1u32.to_be_bytes());
    stsd_body.extend_from_slice(&audio_box);
    make_full_box(b"stsd", 0, 0, &stsd_body)
}

fn aac_freq_index(sample_rate: u32) -> u8 {
    match sample_rate {
        96_000 => 0,
        88_200 => 1,
        64_000 => 2,
        48_000 => 3,
        44_100 => 4,
        32_000 => 5,
        24_000 => 6,
        22_050 => 7,
        16_000 => 8,
        _ => 3,
    }
}

fn build_esds_aac(cfg: &AudioCodecConfig) -> Vec<u8> {
    let freq_idx = aac_freq_index(cfg.sample_rate);
    let ch = (cfg.channels as u8).clamp(1, 2);
    // AudioSpecificConfig (2 bytes): objectType=2 (AAC-LC)
    let asc0 = (2u8 << 3) | (freq_idx >> 1);
    let asc1 = ((freq_idx & 1) << 7) | (ch << 3);

    let mut b = Vec::with_capacity(40);
    // ES_Descriptor (tag 0x03)
    b.push(0x03);
    b.push(25); // length
    b.extend_from_slice(&1u16.to_be_bytes()); // ES_ID
    b.push(0x00); // flags

    // DecoderConfigDescriptor (tag 0x04)
    b.push(0x04);
    b.push(17); // length
    b.push(0x40); // objectTypeIndication: Audio ISO/IEC 14496-3 (AAC)
    b.push(0x15); // streamType=5 (audio), upStream=0, reserved=1
    b.extend_from_slice(&[0x00, 0x18, 0x00]); // bufferSizeDB (6144)
    b.extend_from_slice(&cfg.bitrate_bps.to_be_bytes()); // maxBitrate
    b.extend_from_slice(&cfg.bitrate_bps.to_be_bytes()); // avgBitrate

    // DecoderSpecificInfo (tag 0x05)
    b.push(0x05);
    b.push(2);
    b.push(asc0);
    b.push(asc1);

    // SLConfigDescriptor (tag 0x06)
    b.push(0x06);
    b.push(1);
    b.push(0x02);

    make_full_box(b"esds", 0, 0, &b)
}

fn build_dops_opus(cfg: &AudioCodecConfig) -> Vec<u8> {
    let mut b = Vec::with_capacity(11);
    b.push(0); // Version
    b.push(cfg.channels.clamp(1, 2) as u8);
    b.extend_from_slice(&312u16.to_be_bytes()); // PreSkip (6.5ms @ 48kHz)
    b.extend_from_slice(&cfg.sample_rate.to_be_bytes());
    b.extend_from_slice(&0i16.to_be_bytes()); // OutputGain
    b.push(0); // ChannelMappingFamily
    make_box(b"dOps", &b)
}

fn build_stts(durations: &[u32]) -> Vec<u8> {
    let mut runs: Vec<(u32, u32)> = Vec::new();
    for &d in durations {
        if let Some(last) = runs.last_mut() {
            if last.1 == d {
                last.0 += 1;
                continue;
            }
        }
        runs.push((1, d));
    }
    let mut b = Vec::with_capacity(4 + runs.len() * 8);
    b.extend_from_slice(&(runs.len() as u32).to_be_bytes());
    for (count, delta) in runs {
        b.extend_from_slice(&count.to_be_bytes());
        b.extend_from_slice(&delta.to_be_bytes());
    }
    make_full_box(b"stts", 0, 0, &b)
}

fn build_ctts(offsets: &[i32]) -> Vec<u8> {
    let mut runs: Vec<(u32, i32)> = Vec::new();
    for &o in offsets {
        if let Some(last) = runs.last_mut() {
            if last.1 == o {
                last.0 += 1;
                continue;
            }
        }
        runs.push((1, o));
    }
    let mut b = Vec::with_capacity(4 + runs.len() * 8);
    b.extend_from_slice(&(runs.len() as u32).to_be_bytes());
    for (count, off) in runs {
        b.extend_from_slice(&count.to_be_bytes());
        b.extend_from_slice(&off.to_be_bytes());
    }
    make_full_box(b"ctts", 1, 0, &b) // version 1 allows signed offsets
}

fn build_stss(sync_samples: &[u32]) -> Vec<u8> {
    let mut b = Vec::with_capacity(4 + sync_samples.len() * 4);
    b.extend_from_slice(&(sync_samples.len() as u32).to_be_bytes());
    for &s in sync_samples {
        b.extend_from_slice(&s.to_be_bytes());
    }
    make_full_box(b"stss", 0, 0, &b)
}

fn build_stsc_one_per_chunk() -> Vec<u8> {
    let mut b = Vec::with_capacity(16);
    b.extend_from_slice(&1u32.to_be_bytes());
    b.extend_from_slice(&1u32.to_be_bytes()); // first_chunk
    b.extend_from_slice(&1u32.to_be_bytes()); // samples_per_chunk
    b.extend_from_slice(&1u32.to_be_bytes()); // sample_description_index
    make_full_box(b"stsc", 0, 0, &b)
}

fn build_stsz(sizes: &[u32]) -> Vec<u8> {
    let mut b = Vec::with_capacity(8 + sizes.len() * 4);
    b.extend_from_slice(&0u32.to_be_bytes()); // sample_size = 0 (variable)
    b.extend_from_slice(&(sizes.len() as u32).to_be_bytes());
    for &sz in sizes {
        b.extend_from_slice(&sz.to_be_bytes());
    }
    make_full_box(b"stsz", 0, 0, &b)
}

fn build_co64(offsets: &[u64]) -> Vec<u8> {
    let mut b = Vec::with_capacity(4 + offsets.len() * 8);
    b.extend_from_slice(&(offsets.len() as u32).to_be_bytes());
    for &off in offsets {
        b.extend_from_slice(&off.to_be_bytes());
    }
    make_full_box(b"co64", 0, 0, &b)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn splits_annex_b_and_extracts_h264_headers() {
        let stream: Vec<u8> = vec![
            0, 0, 0, 1, 0x67, 0x64, 0x00, 0x28, 0xAC, // SPS (High profile 100)
            0, 0, 0, 1, 0x68, 0xEE, 0x3C, 0x80, // PPS
            0, 0, 1, 0x65, 0x88, 0x84, 0x21, // IDR slice
        ];
        let mut cfg = VideoCodecConfig {
            codec: Some(VideoCodec::H264),
            width: 1920,
            height: 1080,
            fps: 60,
            ..Default::default()
        };
        let (avcc_payload, is_key) = annex_b_to_mp4_sample(VideoCodec::H264, &stream, &mut cfg);
        assert!(is_key);
        assert_eq!(cfg.sps, vec![0x67, 0x64, 0x00, 0x28, 0xAC]);
        assert_eq!(cfg.pps, vec![0x68, 0xEE, 0x3C, 0x80]);
        assert_eq!(avcc_payload, vec![0, 0, 0, 4, 0x65, 0x88, 0x84, 0x21]);
    }

    #[test]
    fn writes_valid_mp4_with_h264_and_aac() {
        let tmp = std::env::temp_dir().join("nightclient_muxer_test.mp4");
        let vcfg = VideoCodecConfig {
            codec: Some(VideoCodec::H264),
            width: 1280,
            height: 720,
            fps: 60,
            sps: vec![0x67, 0x64, 0x00, 0x28, 0xAC, 0xD9, 0x40],
            pps: vec![0x68, 0xEE, 0x3C, 0x80],
            vps: Vec::new(),
        };
        let acfg = AudioCodecConfig {
            codec: AudioCodec::AacLc,
            sample_rate: 48_000,
            channels: 2,
            bitrate_bps: 192_000,
        };
        let vsamples = vec![
            VideoSample {
                data: vec![0, 0, 0, 4, 0x65, 1, 2, 3],
                pts_us: 1_000_000,
                dts_us: 1_000_000,
                is_keyframe: true,
            },
            VideoSample {
                data: vec![0, 0, 0, 4, 0x41, 4, 5, 6],
                pts_us: 1_016_667,
                dts_us: 1_016_667,
                is_keyframe: false,
            },
        ];
        let asamples = vec![AudioSample {
            data: vec![0x21, 0x10, 0x04, 0x60],
            pts_us: 1_000_000,
            duration_samples: 1024,
        }];
        let (bytes, dur_ms) = write_mp4_file(&tmp, &vcfg, &acfg, &vsamples, &asamples).unwrap();
        assert!(bytes > 200);
        assert!(dur_ms >= 30);
        let raw = std::fs::read(&tmp).unwrap();
        assert_eq!(&raw[4..8], b"ftyp");
        assert!(raw.windows(4).any(|w| w == b"moov"));
        assert!(raw.windows(4).any(|w| w == b"avcC"));
        assert!(raw.windows(4).any(|w| w == b"colr"));
        assert!(raw.windows(4).any(|w| w == b"esds"));
        assert!(raw.windows(4).any(|w| w == b"co64"));
        let _ = std::fs::remove_file(&tmp);
    }
}
