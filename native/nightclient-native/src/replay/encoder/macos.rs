use crate::replay::encoder::{AudioEncoder, VideoEncoder};
use crate::replay::types::{
    AudioCodec, AudioCodecConfig, AudioSample, CodecPreference, ReplayConfig, VideoCodec,
    VideoCodecConfig, VideoSample,
};
use parking_lot::Mutex;
use std::collections::VecDeque;
use std::ffi::{CString, c_int, c_void};
use std::ptr;
use std::sync::Arc;

// ==================== MACOS APPLE VIDEOTOOLBOX HARDWARE ENCODER ====================
// Dynamically loads VideoToolbox / CoreMedia / CoreVideo / CoreFoundation frameworks
// (built into every macOS 11+ system — zero build-time framework link flags needed!).

type CfTypeRef = *const c_void;
type CfAllocatorRef = *const c_void;
type CfStringRef = *const c_void;
type CfNumberRef = *const c_void;
type CfDictionaryRef = *const c_void;
type CfMutableDictionaryRef = *mut c_void;
type VtCompressionSessionRef = *mut c_void;
type CvPixelBufferRef = *mut c_void;
type CmSampleBufferRef = *mut c_void;
type CmBlockBufferRef = *mut c_void;
type CmFormatDescriptionRef = *const c_void;

#[repr(C)]
#[derive(Clone, Copy)]
struct CmTime {
    value: i64,
    timescale: i32,
    flags: u32,
    epoch: i64,
}

const CM_TIME_VALID: u32 = 1;
const CM_CODEC_H264: u32 = 0x6176_6331; // 'avc1'
const CM_CODEC_HEVC: u32 = 0x6876_6331; // 'hvc1'
const CV_PIXEL_FMT_NV12_VIDEO_RANGE: u32 = 0x3432_3076; // '420v'
const CF_NUMBER_SINT32: i32 = 3;

type VtOutputCallback =
    unsafe extern "C" fn(*mut c_void, *mut c_void, i32, u32, CmSampleBufferRef);
type CvReleasePlanarCallback =
    unsafe extern "C" fn(*mut c_void, *const c_void, usize, usize, *mut *const c_void);
type VtSessionCreateFn = unsafe extern "C" fn(
    CfAllocatorRef,
    i32,
    i32,
    u32,
    CfDictionaryRef,
    CfDictionaryRef,
    CfAllocatorRef,
    Option<VtOutputCallback>,
    *mut c_void,
    *mut VtCompressionSessionRef,
) -> i32;
type CvPbCreatePlanarFn = unsafe extern "C" fn(
    CfAllocatorRef,
    usize,
    usize,
    u32,
    *mut c_void,
    usize,
    usize,
    *mut *mut c_void,
    *mut usize,
    *mut usize,
    *mut usize,
    Option<CvReleasePlanarCallback>,
    *mut c_void,
    CfDictionaryRef,
    *mut CvPixelBufferRef,
) -> i32;
type CmParamSetFn = unsafe extern "C" fn(
    CmFormatDescriptionRef,
    usize,
    *mut *const u8,
    *mut usize,
    *mut usize,
    *mut c_int,
) -> i32;

struct VtLibs {
    vt: *mut c_void,
    cm: *mut c_void,
    cv: *mut c_void,
    cf: *mut c_void,

    cf_release: unsafe extern "C" fn(CfTypeRef),
    cf_number_create: unsafe extern "C" fn(CfAllocatorRef, i32, *const c_void) -> CfNumberRef,
    cf_dict_create_mutable: unsafe extern "C" fn(CfAllocatorRef, isize, *const c_void, *const c_void) -> CfMutableDictionaryRef,
    cf_dict_set_value: unsafe extern "C" fn(CfMutableDictionaryRef, *const c_void, *const c_void),
    cf_dict_key_callbacks: *const c_void,
    cf_dict_value_callbacks: *const c_void,
    cf_boolean_true: CfTypeRef,

    vt_session_create: VtSessionCreateFn,
    vt_session_set_prop: unsafe extern "C" fn(VtCompressionSessionRef, CfStringRef, CfTypeRef) -> i32,
    vt_session_prepare: unsafe extern "C" fn(VtCompressionSessionRef) -> i32,
    vt_session_encode: unsafe extern "C" fn(
        VtCompressionSessionRef, CvPixelBufferRef, CmTime, CmTime, CfDictionaryRef, *mut c_void, *mut u32,
    ) -> i32,
    vt_session_complete: unsafe extern "C" fn(VtCompressionSessionRef, CmTime) -> i32,
    vt_session_invalidate: unsafe extern "C" fn(VtCompressionSessionRef),

    cv_pb_create_planar: CvPbCreatePlanarFn,
    cv_pb_release: unsafe extern "C" fn(CvPixelBufferRef),

    cm_sb_get_data_buffer: unsafe extern "C" fn(CmSampleBufferRef) -> CmBlockBufferRef,
    cm_sb_get_format_desc: unsafe extern "C" fn(CmSampleBufferRef) -> CmFormatDescriptionRef,
    cm_sb_get_pts: unsafe extern "C" fn(CmSampleBufferRef) -> CmTime,
    cm_bb_get_data_len: unsafe extern "C" fn(CmBlockBufferRef) -> usize,
    cm_bb_copy_data: unsafe extern "C" fn(CmBlockBufferRef, usize, usize, *mut c_void) -> i32,
    cm_h264_param: CmParamSetFn,
    cm_hevc_param: Option<CmParamSetFn>,

    k_enable_hw: CfStringRef,
    k_realtime: CfStringRef,
    k_avg_bitrate: CfStringRef,
    k_max_kf_interval: CfStringRef,
    k_allow_reorder: CfStringRef,
    cf_boolean_false: CfTypeRef,
}

unsafe impl Send for VtLibs {}

impl VtLibs {
    #[allow(clippy::missing_transmute_annotations)]
    unsafe fn load() -> Result<Self, String> {
        let open = |path: &str| -> Result<*mut c_void, String> {
            let c = CString::new(path).unwrap();
            let h = libc::dlopen(c.as_ptr(), libc::RTLD_LAZY | libc::RTLD_LOCAL);
            if h.is_null() { Err(format!("Failed dlopen {path}")) } else { Ok(h) }
        };
        let vt = open("/System/Library/Frameworks/VideoToolbox.framework/VideoToolbox")?;
        let cm = open("/System/Library/Frameworks/CoreMedia.framework/CoreMedia")?;
        let cv = open("/System/Library/Frameworks/CoreVideo.framework/CoreVideo")?;
        let cf = open("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation")?;

        macro_rules! sym {
            ($lib:expr, $name:expr) => {{
                let c = CString::new($name).unwrap();
                let p = libc::dlsym($lib, c.as_ptr());
                if p.is_null() {
                    return Err(format!("Missing macOS symbol {}", $name));
                }
                std::mem::transmute(p)
            }};
        }
        macro_rules! sym_const {
            ($lib:expr, $name:expr) => {{
                let c = CString::new($name).unwrap();
                let p = libc::dlsym($lib, c.as_ptr());
                if p.is_null() {
                    return Err(format!("Missing macOS constant {}", $name));
                }
                *(p as *const CfTypeRef)
            }};
        }
        macro_rules! sym_addr {
            ($lib:expr, $name:expr) => {{
                let c = CString::new($name).unwrap();
                let p = libc::dlsym($lib, c.as_ptr());
                if p.is_null() {
                    return Err(format!("Missing macOS symbol {}", $name));
                }
                p as *const c_void
            }};
        }

        let hevc_sym = CString::new("CMVideoFormatDescriptionGetHEVCParameterSetAtIndex").unwrap();
        let hevc_ptr = libc::dlsym(cm, hevc_sym.as_ptr());
        let cm_hevc_param = if hevc_ptr.is_null() {
            None
        } else {
            Some(std::mem::transmute(hevc_ptr))
        };

        Ok(Self {
            vt, cm, cv, cf,
            cf_release: sym!(cf, "CFRelease"),
            cf_number_create: sym!(cf, "CFNumberCreate"),
            cf_dict_create_mutable: sym!(cf, "CFDictionaryCreateMutable"),
            cf_dict_set_value: sym!(cf, "CFDictionarySetValue"),
            cf_dict_key_callbacks: sym_addr!(cf, "kCFTypeDictionaryKeyCallBacks"),
            cf_dict_value_callbacks: sym_addr!(cf, "kCFTypeDictionaryValueCallBacks"),
            cf_boolean_true: sym_const!(cf, "kCFBooleanTrue"),
            cf_boolean_false: sym_const!(cf, "kCFBooleanFalse"),
            vt_session_create: sym!(vt, "VTCompressionSessionCreate"),
            vt_session_set_prop: sym!(vt, "VTSessionSetProperty"),
            vt_session_prepare: sym!(vt, "VTCompressionSessionPrepareToEncodeFrames"),
            vt_session_encode: sym!(vt, "VTCompressionSessionEncodeFrame"),
            vt_session_complete: sym!(vt, "VTCompressionSessionCompleteFrames"),
            vt_session_invalidate: sym!(vt, "VTCompressionSessionInvalidate"),
            cv_pb_create_planar: sym!(cv, "CVPixelBufferCreateWithPlanarBytes"),
            cv_pb_release: sym!(cv, "CVPixelBufferRelease"),
            cm_sb_get_data_buffer: sym!(cm, "CMSampleBufferGetDataBuffer"),
            cm_sb_get_format_desc: sym!(cm, "CMSampleBufferGetFormatDescription"),
            cm_sb_get_pts: sym!(cm, "CMSampleBufferGetPresentationTimeStamp"),
            cm_bb_get_data_len: sym!(cm, "CMBlockBufferGetDataLength"),
            cm_bb_copy_data: sym!(cm, "CMBlockBufferCopyDataBytes"),
            cm_h264_param: sym!(cm, "CMVideoFormatDescriptionGetH264ParameterSetAtIndex"),
            cm_hevc_param,
            k_enable_hw: sym_const!(vt, "kVTVideoEncoderSpecification_EnableHardwareAcceleratedVideoEncoder"),
            k_realtime: sym_const!(vt, "kVTCompressionPropertyKey_RealTime"),
            k_avg_bitrate: sym_const!(vt, "kVTCompressionPropertyKey_AverageBitRate"),
            k_max_kf_interval: sym_const!(vt, "kVTCompressionPropertyKey_MaxKeyFrameInterval"),
            k_allow_reorder: sym_const!(vt, "kVTCompressionPropertyKey_AllowFrameReordering"),
        })
    }
}

impl Drop for VtLibs {
    fn drop(&mut self) {
        unsafe {
            libc::dlclose(self.vt);
            libc::dlclose(self.cm);
            libc::dlclose(self.cv);
            libc::dlclose(self.cf);
        }
    }
}

struct VtCallbackState {
    codec: VideoCodec,
    codec_cfg: VideoCodecConfig,
    ready: VecDeque<VideoSample>,
    cm_sb_get_data_buffer: unsafe extern "C" fn(CmSampleBufferRef) -> CmBlockBufferRef,
    cm_sb_get_format_desc: unsafe extern "C" fn(CmSampleBufferRef) -> CmFormatDescriptionRef,
    cm_sb_get_pts: unsafe extern "C" fn(CmSampleBufferRef) -> CmTime,
    cm_bb_get_data_len: unsafe extern "C" fn(CmBlockBufferRef) -> usize,
    cm_bb_copy_data: unsafe extern "C" fn(CmBlockBufferRef, usize, usize, *mut c_void) -> i32,
    cm_h264_param: unsafe extern "C" fn(
        CmFormatDescriptionRef, usize, *mut *const u8, *mut usize, *mut usize, *mut c_int,
    ) -> i32,
    cm_hevc_param: Option<unsafe extern "C" fn(
        CmFormatDescriptionRef, usize, *mut *const u8, *mut usize, *mut usize, *mut c_int,
    ) -> i32>,
}

unsafe extern "C" fn vt_output_callback(
    output_ref: *mut c_void,
    _source_ref: *mut c_void,
    status: i32,
    _info_flags: u32,
    sample_buf: CmSampleBufferRef,
) {
    if status != 0 || sample_buf.is_null() || output_ref.is_null() {
        return;
    }
    let state_arc = &*(output_ref as *const Arc<Mutex<VtCallbackState>>);
    let mut st = state_arc.lock();

    // Extract VPS/SPS/PPS headers once from CMFormatDescription
    let desc = (st.cm_sb_get_format_desc)(sample_buf);
    if !desc.is_null() && !st.codec_cfg.is_ready() {
        let mut ptr_out: *const u8 = ptr::null();
        let mut sz_out: usize = 0;
        let mut cnt: usize = 0;
        let mut hdr_len: c_int = 0;
        match st.codec {
            VideoCodec::H264 => {
                if (st.cm_h264_param)(desc, 0, &mut ptr_out, &mut sz_out, &mut cnt, &mut hdr_len) == 0 && !ptr_out.is_null() {
                    st.codec_cfg.sps = std::slice::from_raw_parts(ptr_out, sz_out).to_vec();
                }
                if (st.cm_h264_param)(desc, 1, &mut ptr_out, &mut sz_out, &mut cnt, &mut hdr_len) == 0 && !ptr_out.is_null() {
                    st.codec_cfg.pps = std::slice::from_raw_parts(ptr_out, sz_out).to_vec();
                }
            }
            VideoCodec::Hevc => {
                if let Some(f) = st.cm_hevc_param {
                    if f(desc, 0, &mut ptr_out, &mut sz_out, &mut cnt, &mut hdr_len) == 0 && !ptr_out.is_null() {
                        st.codec_cfg.vps = std::slice::from_raw_parts(ptr_out, sz_out).to_vec();
                    }
                    if f(desc, 1, &mut ptr_out, &mut sz_out, &mut cnt, &mut hdr_len) == 0 && !ptr_out.is_null() {
                        st.codec_cfg.sps = std::slice::from_raw_parts(ptr_out, sz_out).to_vec();
                    }
                    if f(desc, 2, &mut ptr_out, &mut sz_out, &mut cnt, &mut hdr_len) == 0 && !ptr_out.is_null() {
                        st.codec_cfg.pps = std::slice::from_raw_parts(ptr_out, sz_out).to_vec();
                    }
                }
            }
        }
    }

    let bb = (st.cm_sb_get_data_buffer)(sample_buf);
    if bb.is_null() { return; }
    let len = (st.cm_bb_get_data_len)(bb);
    if len < 5 { return; }
    let mut data = vec![0u8; len];
    if (st.cm_bb_copy_data)(bb, 0, len, data.as_mut_ptr() as *mut c_void) != 0 {
        return;
    }

    // VideoToolbox already outputs AVCC/HVCC 4-byte length-prefixed NALs! Scan for IDR keyframe.
    let mut is_keyframe = false;
    let mut off = 0usize;
    while off + 5 <= data.len() {
        let nlen = u32::from_be_bytes([data[off], data[off + 1], data[off + 2], data[off + 3]]) as usize;
        off += 4;
        if off + nlen > data.len() { break; }
        if nlen > 0 {
            let b0 = data[off];
            match st.codec {
                VideoCodec::H264 => if (b0 & 0x1F) == 5 { is_keyframe = true; },
                VideoCodec::Hevc => if (16..=21).contains(&((b0 >> 1) & 0x3F)) { is_keyframe = true; },
            }
        }
        off += nlen;
    }

    let pts = (st.cm_sb_get_pts)(sample_buf);
    let pts_us = if pts.timescale > 0 {
        ((pts.value as i128 * 1_000_000) / pts.timescale as i128) as i64
    } else {
        0
    };
    st.ready.push_back(VideoSample {
        data,
        pts_us,
        dts_us: pts_us,
        is_keyframe,
    });
}

struct OwnedNv12 {
    _y: Vec<u8>,
    _uv: Vec<u8>,
}

unsafe extern "C" fn release_planar_bytes(
    refcon: *mut c_void,
    _data_ptr: *const c_void,
    _data_size: usize,
    _num_planes: usize,
    _plane_addrs: *mut *const c_void,
) {
    if !refcon.is_null() {
        let _ = Box::from_raw(refcon as *mut OwnedNv12);
    }
}

pub struct VideoToolboxEncoder {
    libs: VtLibs,
    session: VtCompressionSessionRef,
    cb_state_box: *mut Arc<Mutex<VtCallbackState>>,
    cb_state: Arc<Mutex<VtCallbackState>>,
    name: String,
    codec: VideoCodec,
    width: u32,
    height: u32,
    fps: u32,
}

unsafe impl Send for VideoToolboxEncoder {}

impl VideoToolboxEncoder {
    unsafe fn try_open(cfg: &ReplayConfig, codec: VideoCodec) -> Result<Self, String> {
        let libs = VtLibs::load()?;
        let cm_codec = if codec == VideoCodec::Hevc { CM_CODEC_HEVC } else { CM_CODEC_H264 };

        let spec = (libs.cf_dict_create_mutable)(
            ptr::null(),
            0,
            libs.cf_dict_key_callbacks,
            libs.cf_dict_value_callbacks,
        );
        if !spec.is_null() {
            (libs.cf_dict_set_value)(spec, libs.k_enable_hw, libs.cf_boolean_true);
        }

        let cb_state = Arc::new(Mutex::new(VtCallbackState {
            codec,
            codec_cfg: VideoCodecConfig {
                codec: Some(codec),
                width: cfg.width,
                height: cfg.height,
                fps: cfg.fps,
                sps: Vec::new(),
                pps: Vec::new(),
                vps: Vec::new(),
            },
            ready: VecDeque::with_capacity(64),
            cm_sb_get_data_buffer: libs.cm_sb_get_data_buffer,
            cm_sb_get_format_desc: libs.cm_sb_get_format_desc,
            cm_sb_get_pts: libs.cm_sb_get_pts,
            cm_bb_get_data_len: libs.cm_bb_get_data_len,
            cm_bb_copy_data: libs.cm_bb_copy_data,
            cm_h264_param: libs.cm_h264_param,
            cm_hevc_param: libs.cm_hevc_param,
        }));
        let cb_state_box = Box::into_raw(Box::new(Arc::clone(&cb_state)));

        let mut session: VtCompressionSessionRef = ptr::null_mut();
        let mut st = (libs.vt_session_create)(
            ptr::null(),
            cfg.width as i32,
            cfg.height as i32,
            cm_codec,
            spec,
            ptr::null(),
            ptr::null(),
            Some(vt_output_callback),
            cb_state_box as *mut c_void,
            &mut session,
        );
        if !spec.is_null() { (libs.cf_release)(spec); }
        if st != 0 || session.is_null() {
            session = ptr::null_mut();
            st = (libs.vt_session_create)(
                ptr::null(),
                cfg.width as i32,
                cfg.height as i32,
                cm_codec,
                ptr::null(),
                ptr::null(),
                ptr::null(),
                Some(vt_output_callback),
                cb_state_box as *mut c_void,
                &mut session,
            );
        }
        if st != 0 || session.is_null() {
            let _ = Box::from_raw(cb_state_box);
            return Err(format!("VTCompressionSessionCreate failed ({st})"));
        }

        let _ = (libs.vt_session_set_prop)(session, libs.k_realtime, libs.cf_boolean_true);
        let _ = (libs.vt_session_set_prop)(session, libs.k_allow_reorder, libs.cf_boolean_false);

        let br_bps = (cfg.bitrate_kbps * 1000) as i32;
        let br_num = (libs.cf_number_create)(ptr::null(), CF_NUMBER_SINT32, &br_bps as *const i32 as *const c_void);
        if !br_num.is_null() {
            let _ = (libs.vt_session_set_prop)(session, libs.k_avg_bitrate, br_num);
            (libs.cf_release)(br_num);
        }
        let gop = (cfg.fps * 2).max(30) as i32;
        let gop_num = (libs.cf_number_create)(ptr::null(), CF_NUMBER_SINT32, &gop as *const i32 as *const c_void);
        if !gop_num.is_null() {
            let _ = (libs.vt_session_set_prop)(session, libs.k_max_kf_interval, gop_num);
            (libs.cf_release)(gop_num);
        }

        let _ = (libs.vt_session_prepare)(session);

        Ok(Self {
            libs,
            session,
            cb_state_box,
            cb_state,
            name: format!("VideoToolbox {}", if codec == VideoCodec::Hevc { "HEVC" } else { "H.264" }),
            codec,
            width: cfg.width,
            height: cfg.height,
            fps: cfg.fps,
        })
    }
}

impl VideoEncoder for VideoToolboxEncoder {
    fn name(&self) -> String {
        self.name.clone()
    }

    fn codec(&self) -> VideoCodec {
        self.codec
    }

    fn codec_config(&self) -> VideoCodecConfig {
        self.cb_state.lock().codec_cfg.clone()
    }

    fn encode_nv12(
        &mut self,
        y: &[u8],
        uv: &[u8],
        pts_us: i64,
        out_samples: &mut Vec<VideoSample>,
    ) -> Result<(), String> {
        unsafe {
            let mut owned = Box::new(OwnedNv12 {
                _y: y.to_vec(),
                _uv: uv.to_vec(),
            });
            let mut addrs = [
                owned._y.as_mut_ptr() as *mut c_void,
                owned._uv.as_mut_ptr() as *mut c_void,
            ];
            let mut widths = [self.width as usize, (self.width / 2) as usize];
            let mut heights = [self.height as usize, (self.height / 2) as usize];
            let mut strides = [self.width as usize, self.width as usize];
            let refcon = Box::into_raw(owned) as *mut c_void;

            let mut pb: CvPixelBufferRef = ptr::null_mut();
            let st = (self.libs.cv_pb_create_planar)(
                ptr::null(),
                self.width as usize,
                self.height as usize,
                CV_PIXEL_FMT_NV12_VIDEO_RANGE,
                ptr::null_mut(),
                0,
                2,
                addrs.as_mut_ptr(),
                widths.as_mut_ptr(),
                heights.as_mut_ptr(),
                strides.as_mut_ptr(),
                Some(release_planar_bytes),
                refcon,
                ptr::null(),
                &mut pb,
            );
            if st != 0 || pb.is_null() {
                let _ = Box::from_raw(refcon as *mut OwnedNv12);
                return Err(format!("CVPixelBufferCreateWithPlanarBytes failed ({st})"));
            }

            let pts = CmTime { value: pts_us, timescale: 1_000_000, flags: CM_TIME_VALID, epoch: 0 };
            let dur = CmTime { value: (1_000_000 / self.fps.max(1)) as i64, timescale: 1_000_000, flags: CM_TIME_VALID, epoch: 0 };
            let enc_st = (self.libs.vt_session_encode)(
                self.session, pb, pts, dur, ptr::null(), ptr::null_mut(), ptr::null_mut(),
            );
            (self.libs.cv_pb_release)(pb);
            if enc_st != 0 {
                return Err(format!("VTCompressionSessionEncodeFrame failed ({enc_st})"));
            }
        }
        let mut st = self.cb_state.lock();
        while let Some(s) = st.ready.pop_front() {
            out_samples.push(s);
        }
        Ok(())
    }

    fn flush(&mut self, out_samples: &mut Vec<VideoSample>) {
        unsafe {
            let invalid_time = CmTime { value: 0, timescale: 0, flags: 0, epoch: 0 };
            let _ = (self.libs.vt_session_complete)(self.session, invalid_time);
        }
        let mut st = self.cb_state.lock();
        while let Some(s) = st.ready.pop_front() {
            out_samples.push(s);
        }
    }
}

impl Drop for VideoToolboxEncoder {
    fn drop(&mut self) {
        unsafe {
            let invalid_time = CmTime { value: 0, timescale: 0, flags: 0, epoch: 0 };
            let _ = (self.libs.vt_session_complete)(self.session, invalid_time);
            (self.libs.vt_session_invalidate)(self.session);
            (self.libs.cf_release)(self.session);
            let _ = Box::from_raw(self.cb_state_box);
        }
    }
}

pub fn create_video_encoder(cfg: &ReplayConfig) -> Result<Box<dyn VideoEncoder>, String> {
    let order = match cfg.codec_pref {
        CodecPreference::H264 => vec![VideoCodec::H264],
        CodecPreference::Hevc | CodecPreference::Auto => vec![VideoCodec::Hevc, VideoCodec::H264],
    };
    let mut last_err = String::from("No macOS VideoToolbox encoder available");
    for codec in order {
        match unsafe { VideoToolboxEncoder::try_open(cfg, codec) } {
            Ok(enc) => return Ok(Box::new(enc)),
            Err(e) => last_err = e,
        }
    }
    Err(last_err)
}

#[repr(C)]
#[derive(Clone, Copy)]
struct AudioStreamBasicDescription {
    m_sample_rate: f64,
    m_format_id: u32,
    m_format_flags: u32,
    m_bytes_per_packet: u32,
    m_frames_per_packet: u32,
    m_bytes_per_frame: u32,
    m_channels_per_frame: u32,
    m_bits_per_channel: u32,
    m_reserved: u32,
}

#[repr(C)]
struct AudioBuffer {
    m_number_channels: u32,
    m_data_byte_size: u32,
    m_data: *mut c_void,
}

#[repr(C)]
struct AudioBufferList {
    m_number_buffers: u32,
    m_buffers: [AudioBuffer; 1],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct AudioStreamPacketDescription {
    m_start_offset: i64,
    m_variable_frames_in_packet: u32,
    m_data_byte_size: u32,
}

const K_AUDIO_FORMAT_LINEAR_PCM: u32 = 0x6C70_636D;
const K_AUDIO_FORMAT_MPEG4_AAC: u32 = 0x6161_6320;
const K_AUDIO_FORMAT_FLAG_IS_SIGNED_INTEGER: u32 = 4;
const K_AUDIO_FORMAT_FLAG_IS_PACKED: u32 = 8;
const K_MPEG4_OBJECT_AAC_LC: u32 = 2;
const K_AUDIO_CONVERTER_ENCODE_BIT_RATE: u32 = 0x6272_6174;
const K_AUDIO_CONVERTER_MAX_OUTPUT_PACKET_SIZE: u32 = 0x786F_7073;
const AAC_NO_MORE_DATA_SENTINEL: i32 = 1;

type AudioConverterRef = *mut c_void;
type AudioConverterInputProc = unsafe extern "C" fn(
    AudioConverterRef,
    *mut u32,
    *mut AudioBufferList,
    *mut *mut AudioStreamPacketDescription,
    *mut c_void,
) -> i32;

struct AacInputCtx {
    ptr: *const u8,
    bytes: u32,
    consumed: bool,
}

unsafe extern "C" fn aac_input_proc(
    _converter: AudioConverterRef,
    io_number_data_packets: *mut u32,
    io_data: *mut AudioBufferList,
    _out_packet_desc: *mut *mut AudioStreamPacketDescription,
    in_user_data: *mut c_void,
) -> i32 {
    if in_user_data.is_null() || io_number_data_packets.is_null() || io_data.is_null() {
        return AAC_NO_MORE_DATA_SENTINEL;
    }
    let ctx = &mut *(in_user_data as *mut AacInputCtx);
    if ctx.consumed || ctx.bytes < 4 {
        *io_number_data_packets = 0;
        return AAC_NO_MORE_DATA_SENTINEL;
    }
    (*io_data).m_number_buffers = 1;
    (*io_data).m_buffers[0].m_number_channels = 2;
    (*io_data).m_buffers[0].m_data = ctx.ptr as *mut c_void;
    (*io_data).m_buffers[0].m_data_byte_size = ctx.bytes;
    *io_number_data_packets = ctx.bytes / 4;
    ctx.consumed = true;
    0
}

struct AudioToolboxAacEncoder {
    lib: *mut c_void,
    converter: AudioConverterRef,
    fill_complex: unsafe extern "C" fn(
        AudioConverterRef,
        AudioConverterInputProc,
        *mut c_void,
        *mut u32,
        *mut AudioBufferList,
        *mut AudioStreamPacketDescription,
    ) -> i32,
    dispose: unsafe extern "C" fn(AudioConverterRef) -> i32,
    pcm_accum: Vec<i16>,
    accum_pts_us: Option<i64>,
    packet_buf: Vec<u8>,
}

unsafe impl Send for AudioToolboxAacEncoder {}

impl AudioToolboxAacEncoder {
    #[allow(clippy::missing_transmute_annotations)]
    unsafe fn try_open() -> Option<Self> {
        let path = CString::new("/System/Library/Frameworks/AudioToolbox.framework/AudioToolbox").ok()?;
        let lib = libc::dlopen(path.as_ptr(), libc::RTLD_LAZY | libc::RTLD_LOCAL);
        if lib.is_null() {
            return None;
        }
        macro_rules! sym {
            ($name:expr) => {{
                let c = CString::new($name).ok()?;
                let p = libc::dlsym(lib, c.as_ptr());
                if p.is_null() {
                    libc::dlclose(lib);
                    return None;
                }
                std::mem::transmute(p)
            }};
        }

        let new_fn: unsafe extern "C" fn(
            *const AudioStreamBasicDescription,
            *const AudioStreamBasicDescription,
            *mut AudioConverterRef,
        ) -> i32 = sym!("AudioConverterNew");
        let set_prop: unsafe extern "C" fn(AudioConverterRef, u32, u32, *const c_void) -> i32 =
            sym!("AudioConverterSetProperty");
        let get_prop: unsafe extern "C" fn(AudioConverterRef, u32, *mut u32, *mut c_void) -> i32 =
            sym!("AudioConverterGetProperty");
        let fill_complex = sym!("AudioConverterFillComplexBuffer");
        let dispose: unsafe extern "C" fn(AudioConverterRef) -> i32 = sym!("AudioConverterDispose");

        let in_desc = AudioStreamBasicDescription {
            m_sample_rate: 48_000.0,
            m_format_id: K_AUDIO_FORMAT_LINEAR_PCM,
            m_format_flags: K_AUDIO_FORMAT_FLAG_IS_SIGNED_INTEGER | K_AUDIO_FORMAT_FLAG_IS_PACKED,
            m_bytes_per_packet: 4,
            m_frames_per_packet: 1,
            m_bytes_per_frame: 4,
            m_channels_per_frame: 2,
            m_bits_per_channel: 16,
            m_reserved: 0,
        };
        let out_desc = AudioStreamBasicDescription {
            m_sample_rate: 48_000.0,
            m_format_id: K_AUDIO_FORMAT_MPEG4_AAC,
            m_format_flags: K_MPEG4_OBJECT_AAC_LC,
            m_bytes_per_packet: 0,
            m_frames_per_packet: 1024,
            m_bytes_per_frame: 0,
            m_channels_per_frame: 2,
            m_bits_per_channel: 0,
            m_reserved: 0,
        };

        let mut converter: AudioConverterRef = ptr::null_mut();
        if new_fn(&in_desc, &out_desc, &mut converter) != 0 || converter.is_null() {
            libc::dlclose(lib);
            return None;
        }

        let bitrate: u32 = 192_000;
        let _ = set_prop(
            converter,
            K_AUDIO_CONVERTER_ENCODE_BIT_RATE,
            std::mem::size_of::<u32>() as u32,
            &bitrate as *const u32 as *const c_void,
        );

        let mut max_pkt: u32 = 4096;
        let mut sz = std::mem::size_of::<u32>() as u32;
        let _ = get_prop(
            converter,
            K_AUDIO_CONVERTER_MAX_OUTPUT_PACKET_SIZE,
            &mut sz,
            &mut max_pkt as *mut u32 as *mut c_void,
        );

        Some(Self {
            lib,
            converter,
            fill_complex,
            dispose,
            pcm_accum: Vec::with_capacity(4096),
            accum_pts_us: None,
            packet_buf: vec![0u8; (max_pkt as usize).max(4096)],
        })
    }
}

impl AudioEncoder for AudioToolboxAacEncoder {
    fn name(&self) -> &'static str {
        "AudioToolbox AAC-LC 192k"
    }

    fn config(&self) -> AudioCodecConfig {
        AudioCodecConfig {
            codec: AudioCodec::AacLc,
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
            self.accum_pts_us = Some(pts_us);
        }
        self.pcm_accum.extend_from_slice(pcm);

        let frame_i16 = 1024 * 2;
        let mut cursor = 0usize;
        let mut cur_pts = self.accum_pts_us.unwrap_or(pts_us);

        while cursor + frame_i16 <= self.pcm_accum.len() {
            let mut ctx = AacInputCtx {
                ptr: self.pcm_accum[cursor..].as_ptr() as *const u8,
                bytes: (frame_i16 * 2) as u32,
                consumed: false,
            };
            let mut out_list = AudioBufferList {
                m_number_buffers: 1,
                m_buffers: [AudioBuffer {
                    m_number_channels: 2,
                    m_data_byte_size: self.packet_buf.len() as u32,
                    m_data: self.packet_buf.as_mut_ptr() as *mut c_void,
                }],
            };
            let mut pkt_desc = AudioStreamPacketDescription {
                m_start_offset: 0,
                m_variable_frames_in_packet: 0,
                m_data_byte_size: 0,
            };
            let mut out_packets: u32 = 1;
            let st = unsafe {
                (self.fill_complex)(
                    self.converter,
                    aac_input_proc,
                    &mut ctx as *mut AacInputCtx as *mut c_void,
                    &mut out_packets,
                    &mut out_list,
                    &mut pkt_desc,
                )
            };
            if (st == 0 || st == AAC_NO_MORE_DATA_SENTINEL)
                && out_packets > 0
                && pkt_desc.m_data_byte_size > 0
            {
                let start = pkt_desc.m_start_offset.max(0) as usize;
                let len = pkt_desc.m_data_byte_size as usize;
                if start + len <= self.packet_buf.len() {
                    out_samples.push(AudioSample {
                        data: self.packet_buf[start..start + len].to_vec(),
                        pts_us: cur_pts,
                        duration_samples: 1024,
                    });
                }
            }
            cursor += frame_i16;
            cur_pts += (1024 * 1_000_000) / 48_000;
        }

        if cursor > 0 {
            self.pcm_accum.drain(..cursor);
            self.accum_pts_us = if self.pcm_accum.is_empty() {
                None
            } else {
                Some(cur_pts)
            };
        }
        Ok(())
    }

    fn flush(&mut self, _out_samples: &mut Vec<AudioSample>) {}
}

impl Drop for AudioToolboxAacEncoder {
    fn drop(&mut self) {
        unsafe {
            if !self.converter.is_null() {
                let _ = (self.dispose)(self.converter);
                self.converter = ptr::null_mut();
            }
            if !self.lib.is_null() {
                libc::dlclose(self.lib);
                self.lib = ptr::null_mut();
            }
        }
    }
}

pub fn create_audio_encoder() -> Option<Box<dyn AudioEncoder>> {
    unsafe { AudioToolboxAacEncoder::try_open().map(|e| Box::new(e) as Box<dyn AudioEncoder>) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn audiotoolbox_aac_encoder_encodes_stereo_pcm() {
        let Some(mut enc) = create_audio_encoder() else {
            return;
        };
        let mut pcm = Vec::with_capacity(1024 * 2 * 6);
        for i in 0..(1024 * 6) {
            let s = (((i as f32) * 0.08).sin() * 12000.0) as i16;
            pcm.push(s);
            pcm.push(s);
        }
        let mut out = Vec::new();
        enc.encode_pcm_i16(&pcm, 0, &mut out).unwrap();
        assert!(!out.is_empty());
        assert!(out.iter().all(|s| !s.data.is_empty()));
    }
}
