use crate::replay::encoder::{AudioEncoder, VideoEncoder};
use crate::replay::mp4_muxer::{annex_b_to_mp4_sample, strip_adts_header};
use crate::replay::types::{
    AudioCodec, AudioCodecConfig, AudioSample, CodecPreference, ReplayConfig, VideoCodec,
    VideoCodecConfig, VideoSample,
};
use std::collections::VecDeque;
use std::ffi::c_void;
use std::ptr;
use std::time::{Duration, Instant};

// ==================== WINDOWS MEDIA FOUNDATION COM / MFT FFI ====================
// Uses only built-in Windows system DLLs (mfplat.dll, ole32.dll) loaded dynamically at runtime.
// Automatically leverages hardware MFTs provided by NVIDIA (NVENC), AMD (AMF), and Intel (QSV)
// for HEVC and H.264, with seamless fallback to the built-in Windows H.264 MFT and AAC-LC MFT!

#[repr(C)]
#[derive(Clone, Copy, PartialEq, Eq)]
struct Guid {
    d1: u32,
    d2: u16,
    d3: u16,
    d4: [u8; 8],
}

const fn guid(d1: u32, d2: u16, d3: u16, d4: [u8; 8]) -> Guid {
    Guid { d1, d2, d3, d4 }
}

const MF_VERSION: u32 = 0x0002_0070;
const MFSTARTUP_NOSOCKET: u32 = 1;

// Categories
const MFT_CATEGORY_VIDEO_ENCODER: Guid = guid(0xF79E_AC7D, 0xE545, 0x4387, [0xBD, 0xEE, 0xD6, 0x47, 0xD7, 0xBD, 0xE4, 0x2A]);

// Interfaces
const IID_IMF_TRANSFORM: Guid = guid(0xBF94_C121, 0x5B05, 0x4E6F, [0x80, 0x00, 0xBA, 0x59, 0x89, 0x61, 0x41, 0x4D]);
const IID_IMF_MEDIA_EVENT_GENERATOR: Guid = guid(0x2CD0_BD52, 0xBCD5, 0x4B89, [0xB6, 0x2C, 0xEA, 0xDC, 0x0C, 0x03, 0x1E, 0x7D]);
const IID_ICODEC_API: Guid = guid(0x901D_B4C7, 0x31CE, 0x41A2, [0x85, 0xDC, 0x8F, 0xA0, 0xBF, 0x41, 0xB8, 0xDA]);

// CLSIDs
const CLSID_AAC_MFT_ENCODER: Guid = guid(0x93AF_0C51, 0x2275, 0x45D2, [0xA3, 0x5B, 0xF2, 0xBA, 0x21, 0xCA, 0xED, 0x00]);

// Major media types
const MF_MEDIA_TYPE_VIDEO: Guid = guid(0x7364_6976, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);
const MF_MEDIA_TYPE_AUDIO: Guid = guid(0x7364_7561, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);

// Subtypes
const MF_VIDEO_FORMAT_NV12: Guid = guid(0x3231_564E, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);
const MF_VIDEO_FORMAT_H264: Guid = guid(0x3436_3248, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);
const MF_VIDEO_FORMAT_HEVC: Guid = guid(0x4356_4548, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);
const MF_AUDIO_FORMAT_PCM: Guid = guid(0x0000_0001, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);
const MF_AUDIO_FORMAT_AAC: Guid = guid(0x0000_1610, 0x0000, 0x0010, [0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71]);

// Media type attributes
const MF_MT_MAJOR_TYPE: Guid = guid(0x48EB_A18E, 0xF8C9, 0x4687, [0xBF, 0x11, 0x0A, 0x74, 0xC9, 0xF9, 0x6A, 0x8F]);
const MF_MT_SUBTYPE: Guid = guid(0xF7E3_4C9A, 0x42E8, 0x4714, [0xB7, 0x4B, 0xCB, 0x29, 0xD7, 0x2C, 0x35, 0xE5]);
const MF_MT_AVG_BITRATE: Guid = guid(0x2033_2624, 0xFB0D, 0x4D9E, [0xBD, 0x0D, 0xCB, 0xF6, 0x78, 0x6C, 0x10, 0x2E]);
const MF_MT_INTERLACE_MODE: Guid = guid(0xE272_4BB8, 0xE676, 0x4806, [0xB4, 0xB2, 0xA8, 0xD6, 0xEF, 0xB4, 0x4C, 0xCD]);
const MF_MT_FRAME_SIZE: Guid = guid(0x1652_C33D, 0xD6B2, 0x4012, [0xB8, 0x34, 0x72, 0x03, 0x08, 0x49, 0xA3, 0x7D]);
const MF_MT_FRAME_RATE: Guid = guid(0xC459_A2E8, 0x3D2C, 0x4E44, [0xB1, 0x32, 0xFE, 0xE5, 0x15, 0x6C, 0x7B, 0xB0]);
const MF_MT_PIXEL_ASPECT_RATIO: Guid = guid(0xC637_6A1E, 0x8D0A, 0x4027, [0xBE, 0x45, 0x6D, 0x9A, 0x0A, 0xD3, 0x9B, 0xB6]);
const MF_MT_MPEG2_PROFILE: Guid = guid(0xAD76_A80B, 0x2D5C, 0x4E0B, [0xB3, 0x75, 0x64, 0xE5, 0x20, 0x13, 0x70, 0x36]);
const MF_MT_YUV_MATRIX: Guid = guid(0x3E23_D450, 0x2C75, 0x4D25, [0xA0, 0x0E, 0xB9, 0x16, 0x70, 0xD1, 0x23, 0x27]);
const MF_MT_VIDEO_PRIMARIES: Guid = guid(0xDBFB_E4D7, 0x0740, 0x4EE0, [0x81, 0x92, 0x85, 0x0A, 0xB0, 0xE2, 0x19, 0x35]);
const MF_MT_VIDEO_NOMINAL_RANGE: Guid = guid(0xC21B_8EE5, 0xB956, 0x4071, [0x8D, 0xAF, 0x32, 0x5E, 0xDF, 0x5C, 0xAB, 0x11]);
const MF_MT_AUDIO_NUM_CHANNELS: Guid = guid(0x37E4_8BF5, 0x645E, 0x4C5B, [0x89, 0xDE, 0xAD, 0xA9, 0xE2, 0x9B, 0x69, 0x6A]);
const MF_MT_AUDIO_SAMPLES_PER_SECOND: Guid = guid(0x5FAE_EAE7, 0x0290, 0x4C31, [0x9E, 0x8A, 0xC5, 0x34, 0xF6, 0x8D, 0x9D, 0xBA]);
const MF_MT_AUDIO_BITS_PER_SAMPLE: Guid = guid(0xF2DE_B57F, 0x40FA, 0x4764, [0xAA, 0x33, 0xED, 0x4F, 0x2D, 0x1F, 0xF6, 0x69]);
const MF_MT_AUDIO_AVG_BYTES_PER_SECOND: Guid = guid(0x1AAB_75C8, 0xCFEF, 0x451C, [0xAB, 0x95, 0xAC, 0x03, 0x4B, 0x8E, 0x17, 0x31]);
const MF_MT_AUDIO_BLOCK_ALIGNMENT: Guid = guid(0x322D_E230, 0x9EEB, 0x43BD, [0xAB, 0x7A, 0xFF, 0x41, 0x22, 0x51, 0x54, 0x1D]);
const MF_MT_AAC_PAYLOAD_TYPE: Guid = guid(0xBFBA_BE79, 0x7434, 0x4D1C, [0x94, 0xF0, 0x72, 0xA3, 0xB9, 0xE1, 0x71, 0x88]);

const MF_TRANSFORM_ASYNC: Guid = guid(0xF81A_699A, 0x649A, 0x497D, [0x8C, 0x73, 0x29, 0xF8, 0xFE, 0xD6, 0xAD, 0x7A]);
const MF_TRANSFORM_ASYNC_UNLOCK: Guid = guid(0xE566_6D6B, 0x3422, 0x4EB6, [0xA4, 0x21, 0xDA, 0x7D, 0xB1, 0xF8, 0xE2, 0x07]);
const MFT_FRIENDLY_NAME_ATTRIBUTE: Guid = guid(0x314F_FBAE, 0x5B41, 0x4C95, [0x9C, 0x19, 0x4E, 0x7D, 0x58, 0x6F, 0xAC, 0xE3]);

const CODECAPI_AV_ENC_COMMON_RATE_CONTROL_MODE: Guid = guid(0x1C06_08E9, 0x370C, 0x4710, [0x8A, 0x58, 0xCB, 0x61, 0x81, 0xC4, 0x24, 0x23]);
const CODECAPI_AV_ENC_COMMON_QUALITY: Guid = guid(0xFCBF_57A3, 0x7EA5, 0x4B0C, [0x96, 0x44, 0x69, 0xB4, 0x0C, 0x39, 0xC3, 0x91]);
const CODECAPI_AV_ENC_COMMON_MEAN_BIT_RATE: Guid = guid(0xF722_2374, 0x2144, 0x4815, [0xB5, 0x50, 0xA3, 0x7F, 0x8E, 0x12, 0xEE, 0x52]);
const CODECAPI_AV_ENC_MPV_GOP_SIZE: Guid = guid(0x95F3_1B26, 0x95A4, 0x41AA, [0x93, 0x03, 0x24, 0x6A, 0x7F, 0xC6, 0xEE, 0xF1]);

// MFT enum flags & message IDs
const MFT_ENUM_FLAG_SYNCMFT: u32 = 0x0000_0001;
const MFT_ENUM_FLAG_ASYNCMFT: u32 = 0x0000_0002;
const MFT_ENUM_FLAG_HARDWARE: u32 = 0x0000_0004;
const MFT_ENUM_FLAG_SORTANDFILTER: u32 = 0x0000_0040;

const MFT_MESSAGE_COMMAND_FLUSH: u32 = 0x0000_0000;
const MFT_MESSAGE_COMMAND_DRAIN: u32 = 0x0000_0001;
const MFT_MESSAGE_NOTIFY_BEGIN_STREAMING: u32 = 0x1000_0000;
const MFT_MESSAGE_NOTIFY_START_OF_STREAM: u32 = 0x1000_0003;
const MFT_MESSAGE_NOTIFY_END_OF_STREAM: u32 = 0x1000_0002;

const MF_E_TRANSFORM_NEED_MORE_INPUT: i32 = 0xC00D_6D72u32 as i32;
const MF_E_TRANSFORM_STREAM_CHANGE: i32 = 0xC00D_6D61u32 as i32;
const MF_E_NO_EVENTS_AVAILABLE: i32 = 0xC00D_3E80u32 as i32;
const MF_EVENT_FLAG_NO_WAIT: u32 = 1;
const ME_TRANSFORM_NEED_INPUT: u32 = 601;
const ME_TRANSFORM_HAVE_OUTPUT: u32 = 602;
const ME_TRANSFORM_DRAIN_COMPLETE: u32 = 603;

#[repr(C)]
struct MftRegisterTypeInfo {
    guid_major_type: Guid,
    guid_subtype: Guid,
}

#[repr(C)]
struct MftOutputStreamInfo {
    dw_flags: u32,
    cb_size: u32,
    cb_alignment: u32,
}

#[repr(C)]
struct MftOutputDataBuffer {
    dw_stream_id: u32,
    p_sample: *mut c_void,
    dw_status: u32,
    p_events: *mut c_void,
}

#[repr(C)]
struct VariantU32 {
    vt: u16,
    r1: u16,
    r2: u16,
    r3: u16,
    val: u32,
    _pad1: u32,
    _pad2: u64,
}

unsafe extern "system" {
    fn LoadLibraryA(name: *const i8) -> *mut c_void;
    fn GetProcAddress(module: *mut c_void, name: *const i8) -> *mut c_void;
    fn FreeLibrary(module: *mut c_void) -> i32;
}

struct MfLib {
    mfplat: *mut c_void,
    ole32: *mut c_void,
    co_init: unsafe extern "system" fn(*mut c_void, u32) -> i32,
    co_uninit: unsafe extern "system" fn(),
    co_create_instance: unsafe extern "system" fn(*const Guid, *mut c_void, u32, *const Guid, *mut *mut c_void) -> i32,
    co_task_mem_free: unsafe extern "system" fn(*mut c_void),
    mf_startup: unsafe extern "system" fn(u32, u32) -> i32,
    mf_shutdown: unsafe extern "system" fn() -> i32,
    mft_enum_ex: unsafe extern "system" fn(
        Guid, u32, *const MftRegisterTypeInfo, *const MftRegisterTypeInfo,
        *mut *mut *mut c_void, *mut u32,
    ) -> i32,
    mf_create_media_type: unsafe extern "system" fn(*mut *mut c_void) -> i32,
    mf_create_sample: unsafe extern "system" fn(*mut *mut c_void) -> i32,
    mf_create_memory_buffer: unsafe extern "system" fn(u32, *mut *mut c_void) -> i32,
}

unsafe impl Send for MfLib {}

impl MfLib {
    #[allow(clippy::missing_transmute_annotations)]
    unsafe fn load() -> Result<Self, String> {
        let mfplat = LoadLibraryA(c"mfplat.dll".as_ptr().cast::<i8>());
        let ole32 = LoadLibraryA(c"ole32.dll".as_ptr().cast::<i8>());
        if mfplat.is_null() || ole32.is_null() {
            if !mfplat.is_null() { FreeLibrary(mfplat); }
            if !ole32.is_null() { FreeLibrary(ole32); }
            return Err("Failed loading mfplat.dll / ole32.dll".to_string());
        }
        macro_rules! load_sym {
            ($lib:expr, $name:expr) => {{
                let p = GetProcAddress($lib, $name.as_ptr().cast::<i8>());
                if p.is_null() {
                    FreeLibrary(mfplat);
                    FreeLibrary(ole32);
                    return Err(format!("Missing Windows symbol {:?}", $name));
                }
                std::mem::transmute(p)
            }};
        }
        Ok(Self {
            mfplat,
            ole32,
            co_init: load_sym!(ole32, c"CoInitializeEx"),
            co_uninit: load_sym!(ole32, c"CoUninitialize"),
            co_create_instance: load_sym!(ole32, c"CoCreateInstance"),
            co_task_mem_free: load_sym!(ole32, c"CoTaskMemFree"),
            mf_startup: load_sym!(mfplat, c"MFStartup"),
            mf_shutdown: load_sym!(mfplat, c"MFShutdown"),
            mft_enum_ex: load_sym!(mfplat, c"MFTEnumEx"),
            mf_create_media_type: load_sym!(mfplat, c"MFCreateMediaType"),
            mf_create_sample: load_sym!(mfplat, c"MFCreateSample"),
            mf_create_memory_buffer: load_sym!(mfplat, c"MFCreateMemoryBuffer"),
        })
    }
}

impl Drop for MfLib {
    fn drop(&mut self) {
        unsafe {
            if !self.mfplat.is_null() { FreeLibrary(self.mfplat); }
            if !self.ole32.is_null() { FreeLibrary(self.ole32); }
        }
    }
}

// Generic COM helpers
unsafe fn com_qi(obj: *mut c_void, iid: &Guid) -> *mut c_void {
    if obj.is_null() { return ptr::null_mut(); }
    let vtbl = *(obj as *const *const *const c_void);
    let qi: unsafe extern "system" fn(*mut c_void, *const Guid, *mut *mut c_void) -> i32 =
        std::mem::transmute(*vtbl.add(0));
    let mut out = ptr::null_mut();
    if qi(obj, iid, &mut out) >= 0 { out } else { ptr::null_mut() }
}

unsafe fn com_release(obj: *mut c_void) {
    if !obj.is_null() {
        let vtbl = *(obj as *const *const *const c_void);
        let rel: unsafe extern "system" fn(*mut c_void) -> u32 = std::mem::transmute(*vtbl.add(2));
        rel(obj);
    }
}

// IMFAttributes helpers (slots: GetUINT32=7, GetString=15, SetUINT32=21, SetUINT64=22, SetGUID=24)
unsafe fn attr_get_u32(attr: *mut c_void, key: &Guid) -> Option<u32> {
    let vtbl = *(attr as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *const Guid, *mut u32) -> i32 =
        std::mem::transmute(*vtbl.add(7));
    let mut val = 0u32;
    if f(attr, key, &mut val) >= 0 { Some(val) } else { None }
}

unsafe fn attr_get_string(attr: *mut c_void, key: &Guid) -> Option<String> {
    let vtbl = *(attr as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *const Guid, *mut u16, u32, *mut u32) -> i32 =
        std::mem::transmute(*vtbl.add(12));
    let mut buf = [0u16; 128];
    let mut len = 0u32;
    if f(attr, key, buf.as_mut_ptr(), buf.len() as u32, &mut len) >= 0 {
        let end = (len as usize).min(buf.len());
        Some(String::from_utf16_lossy(&buf[..end]).trim_end_matches('\0').to_string())
    } else {
        None
    }
}

unsafe fn attr_set_u32(attr: *mut c_void, key: &Guid, val: u32) -> i32 {
    let vtbl = *(attr as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *const Guid, u32) -> i32 =
        std::mem::transmute(*vtbl.add(21));
    f(attr, key, val)
}

unsafe fn attr_set_u64(attr: *mut c_void, key: &Guid, hi: u32, lo: u32) -> i32 {
    let vtbl = *(attr as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *const Guid, u64) -> i32 =
        std::mem::transmute(*vtbl.add(22));
    f(attr, key, ((hi as u64) << 32) | (lo as u64))
}

unsafe fn attr_set_guid(attr: *mut c_void, key: &Guid, val: &Guid) -> i32 {
    let vtbl = *(attr as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *const Guid, *const Guid) -> i32 =
        std::mem::transmute(*vtbl.add(24));
    f(attr, key, val)
}

// IMFTransform vtable slots:
// 7: GetOutputStreamInfo, 8: GetAttributes, 15: SetInputType, 16: SetOutputType,
// 23: ProcessMessage, 24: ProcessInput, 25: ProcessOutput
unsafe fn mft_get_attributes(mft: *mut c_void) -> *mut c_void {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 =
        std::mem::transmute(*vtbl.add(8));
    let mut a = ptr::null_mut();
    if f(mft, &mut a) >= 0 { a } else { ptr::null_mut() }
}

unsafe fn mft_get_output_stream_info(mft: *mut c_void) -> MftOutputStreamInfo {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, *mut MftOutputStreamInfo) -> i32 =
        std::mem::transmute(*vtbl.add(7));
    let mut info = MftOutputStreamInfo { dw_flags: 0, cb_size: 0, cb_alignment: 0 };
    let _ = f(mft, 0, &mut info);
    info
}

unsafe fn mft_get_output_available_type(mft: *mut c_void, idx: u32) -> *mut c_void {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, u32, *mut *mut c_void) -> i32 =
        std::mem::transmute(*vtbl.add(14));
    let mut mt = ptr::null_mut();
    if f(mft, 0, idx, &mut mt) >= 0 { mt } else { ptr::null_mut() }
}

unsafe fn mft_set_input_type(mft: *mut c_void, mt: *mut c_void) -> i32 {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, *mut c_void, u32) -> i32 =
        std::mem::transmute(*vtbl.add(15));
    f(mft, 0, mt, 0)
}

unsafe fn mft_set_output_type(mft: *mut c_void, mt: *mut c_void) -> i32 {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, *mut c_void, u32) -> i32 =
        std::mem::transmute(*vtbl.add(16));
    f(mft, 0, mt, 0)
}

unsafe fn mft_process_message(mft: *mut c_void, msg: u32) -> i32 {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, usize) -> i32 =
        std::mem::transmute(*vtbl.add(23));
    f(mft, msg, 0)
}

unsafe fn mft_process_input(mft: *mut c_void, sample: *mut c_void) -> i32 {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, *mut c_void, u32) -> i32 =
        std::mem::transmute(*vtbl.add(24));
    f(mft, 0, sample, 0)
}

unsafe fn mft_process_output(
    mft: *mut c_void,
    out_buf: &mut MftOutputDataBuffer,
) -> i32 {
    let vtbl = *(mft as *const *const *const c_void);
    let f: unsafe extern "system" fn(*mut c_void, u32, u32, *mut MftOutputDataBuffer, *mut u32) -> i32 =
        std::mem::transmute(*vtbl.add(25));
    let mut status = 0u32;
    f(mft, 0, 1, out_buf, &mut status)
}

unsafe fn codec_api_set_u32(mft: *mut c_void, prop: &Guid, val: u32) {
    let api = com_qi(mft, &IID_ICODEC_API);
    if api.is_null() { return; }
    let vtbl = *(api as *const *const *const c_void);
    let set_val: unsafe extern "system" fn(*mut c_void, *const Guid, *const VariantU32) -> i32 =
        std::mem::transmute(*vtbl.add(9));
    let v = VariantU32 { vt: 19, r1: 0, r2: 0, r3: 0, val, _pad1: 0, _pad2: 0 };
    let _ = set_val(api, prop, &v);
    com_release(api);
}

unsafe fn make_empty_output_sample(lib: &MfLib, capacity: u32) -> Result<*mut c_void, String> {
    let mut buf: *mut c_void = ptr::null_mut();
    if (lib.mf_create_memory_buffer)(capacity.max(4096), &mut buf) < 0 || buf.is_null() {
        return Err("MFCreateMemoryBuffer failed".to_string());
    }
    let mut sample: *mut c_void = ptr::null_mut();
    if (lib.mf_create_sample)(&mut sample) < 0 || sample.is_null() {
        com_release(buf);
        return Err("MFCreateSample failed".to_string());
    }
    let s_vtbl = *(sample as *const *const *const c_void);
    let add_buf: unsafe extern "system" fn(*mut c_void, *mut c_void) -> i32 = std::mem::transmute(*s_vtbl.add(42));
    let hr = add_buf(sample, buf);
    com_release(buf);
    if hr < 0 {
        com_release(sample);
        return Err("IMFSample::AddBuffer failed".to_string());
    }
    Ok(sample)
}

unsafe fn make_sample_with_bytes(
    lib: &MfLib,
    chunks: &[&[u8]],
    sample_time_100ns: i64,
    sample_dur_100ns: i64,
) -> Result<*mut c_void, String> {
    let total: usize = chunks.iter().map(|c| c.len()).sum();
    let mut buf: *mut c_void = ptr::null_mut();
    if (lib.mf_create_memory_buffer)(total as u32, &mut buf) < 0 || buf.is_null() {
        return Err("MFCreateMemoryBuffer failed".to_string());
    }
    let b_vtbl = *(buf as *const *const *const c_void);
    let lock: unsafe extern "system" fn(*mut c_void, *mut *mut u8, *mut u32, *mut u32) -> i32 =
        std::mem::transmute(*b_vtbl.add(3));
    let unlock: unsafe extern "system" fn(*mut c_void) -> i32 = std::mem::transmute(*b_vtbl.add(4));
    let set_len: unsafe extern "system" fn(*mut c_void, u32) -> i32 = std::mem::transmute(*b_vtbl.add(6));

    let mut dst: *mut u8 = ptr::null_mut();
    if lock(buf, &mut dst, ptr::null_mut(), ptr::null_mut()) < 0 || dst.is_null() {
        com_release(buf);
        return Err("IMFMediaBuffer::Lock failed".to_string());
    }
    let mut off = 0usize;
    for c in chunks {
        ptr::copy_nonoverlapping(c.as_ptr(), dst.add(off), c.len());
        off += c.len();
    }
    let _ = unlock(buf);
    let _ = set_len(buf, total as u32);

    let mut sample: *mut c_void = ptr::null_mut();
    if (lib.mf_create_sample)(&mut sample) < 0 || sample.is_null() {
        com_release(buf);
        return Err("MFCreateSample failed".to_string());
    }
    let s_vtbl = *(sample as *const *const *const c_void);
    // IMFSample: SetSampleTime=36, SetSampleDuration=38, AddBuffer=42
    let set_time: unsafe extern "system" fn(*mut c_void, i64) -> i32 = std::mem::transmute(*s_vtbl.add(36));
    let set_dur: unsafe extern "system" fn(*mut c_void, i64) -> i32 = std::mem::transmute(*s_vtbl.add(38));
    let add_buf: unsafe extern "system" fn(*mut c_void, *mut c_void) -> i32 = std::mem::transmute(*s_vtbl.add(42));
    let _ = set_time(sample, sample_time_100ns);
    let _ = set_dur(sample, sample_dur_100ns);
    let _ = add_buf(sample, buf);
    com_release(buf);
    Ok(sample)
}

unsafe fn read_sample_bytes_and_time(sample: *mut c_void) -> Option<(Vec<u8>, i64)> {
    if sample.is_null() { return None; }
    let s_vtbl = *(sample as *const *const *const c_void);
    let get_time: unsafe extern "system" fn(*mut c_void, *mut i64) -> i32 = std::mem::transmute(*s_vtbl.add(35));
    let to_contig: unsafe extern "system" fn(*mut c_void, *mut *mut c_void) -> i32 = std::mem::transmute(*s_vtbl.add(41));

    let mut ts_100ns: i64 = 0;
    let _ = get_time(sample, &mut ts_100ns);

    let mut buf: *mut c_void = ptr::null_mut();
    if to_contig(sample, &mut buf) < 0 || buf.is_null() {
        return None;
    }
    let b_vtbl = *(buf as *const *const *const c_void);
    let lock: unsafe extern "system" fn(*mut c_void, *mut *mut u8, *mut u32, *mut u32) -> i32 =
        std::mem::transmute(*b_vtbl.add(3));
    let unlock: unsafe extern "system" fn(*mut c_void) -> i32 = std::mem::transmute(*b_vtbl.add(4));

    let mut p: *mut u8 = ptr::null_mut();
    let mut cur_len: u32 = 0;
    let data = if lock(buf, &mut p, ptr::null_mut(), &mut cur_len) >= 0 && !p.is_null() && cur_len > 0 {
        let v = std::slice::from_raw_parts(p, cur_len as usize).to_vec();
        let _ = unlock(buf);
        Some(v)
    } else {
        None
    };
    com_release(buf);
    data.map(|d| (d, ts_100ns / 10)) // 100ns -> microseconds
}

pub struct MfVideoEncoder {
    lib: MfLib,
    did_co_init: bool,
    mft: *mut c_void,
    event_gen: *mut c_void, // non-null for async hardware MFTs (NVENC/AMF/QSV)
    provides_samples: bool,
    out_buf_size: u32,
    name: String,
    codec: VideoCodec,
    codec_cfg: VideoCodecConfig,
    fps: u32,
    pending_inputs: VecDeque<*mut c_void>,
    need_input_credits: u32,
}

unsafe impl Send for MfVideoEncoder {}

impl MfVideoEncoder {
    unsafe fn try_open_codec(cfg: &ReplayConfig, codec: VideoCodec, hw_only: bool) -> Result<Self, String> {
        let lib = MfLib::load()?;
        let co_hr = (lib.co_init)(ptr::null_mut(), 0);
        let did_co_init = co_hr >= 0;
        if (lib.mf_startup)(MF_VERSION, MFSTARTUP_NOSOCKET) < 0 {
            if did_co_init { (lib.co_uninit)(); }
            return Err("MFStartup failed".to_string());
        }

        let subtype = if codec == VideoCodec::Hevc { MF_VIDEO_FORMAT_HEVC } else { MF_VIDEO_FORMAT_H264 };
        let in_info = MftRegisterTypeInfo { guid_major_type: MF_MEDIA_TYPE_VIDEO, guid_subtype: MF_VIDEO_FORMAT_NV12 };
        let out_info = MftRegisterTypeInfo { guid_major_type: MF_MEDIA_TYPE_VIDEO, guid_subtype: subtype };
        let flags = if hw_only {
            MFT_ENUM_FLAG_HARDWARE | MFT_ENUM_FLAG_SORTANDFILTER
        } else {
            MFT_ENUM_FLAG_SYNCMFT | MFT_ENUM_FLAG_ASYNCMFT | MFT_ENUM_FLAG_SORTANDFILTER
        };

        let mut activates: *mut *mut c_void = ptr::null_mut();
        let mut count: u32 = 0;
        let hr = (lib.mft_enum_ex)(
            MFT_CATEGORY_VIDEO_ENCODER,
            flags,
            &in_info,
            &out_info,
            &mut activates,
            &mut count,
        );
        if hr < 0 || activates.is_null() || count == 0 {
            let _ = (lib.mf_shutdown)();
            if did_co_init { (lib.co_uninit)(); }
            return Err(format!("No Windows MF {:?} encoder found (hw_only={hw_only})", codec));
        }

        let mut chosen_mft: *mut c_void = ptr::null_mut();
        let mut chosen_name = String::new();
        let mut chosen_event_gen: *mut c_void = ptr::null_mut();

        for i in 0..count as usize {
            let act = *activates.add(i);
            if act.is_null() { continue; }
            let friendly = attr_get_string(act, &MFT_FRIENDLY_NAME_ATTRIBUTE)
                .unwrap_or_else(|| if hw_only { "MF Hardware".into() } else { "MF Software".into() });

            // IMFActivate::ActivateObject is vtable slot 33
            let a_vtbl = *(act as *const *const *const c_void);
            let activate_obj: unsafe extern "system" fn(*mut c_void, *const Guid, *mut *mut c_void) -> i32 =
                std::mem::transmute(*a_vtbl.add(33));
            let mut mft: *mut c_void = ptr::null_mut();
            if activate_obj(act, &IID_IMF_TRANSFORM, &mut mft) < 0 || mft.is_null() {
                continue;
            }

            // Unlock async hardware MFTs (required by NVIDIA NVENC / AMD AMF / Intel QSV MFTs!)
            let mut ev_gen: *mut c_void = ptr::null_mut();
            let attrs = mft_get_attributes(mft);
            if !attrs.is_null() {
                let is_async = attr_get_u32(attrs, &MF_TRANSFORM_ASYNC).unwrap_or(0) != 0;
                if is_async {
                    let _ = attr_set_u32(attrs, &MF_TRANSFORM_ASYNC_UNLOCK, 1);
                    ev_gen = com_qi(mft, &IID_IMF_MEDIA_EVENT_GENERATOR);
                }
                com_release(attrs);
            }

            if configure_video_mft(&lib, mft, cfg, codec).is_ok() {
                chosen_mft = mft;
                chosen_name = format!(
                    "{} {}",
                    friendly,
                    if codec == VideoCodec::Hevc { "HEVC" } else { "H.264" }
                );
                chosen_event_gen = ev_gen;
                break;
            } else {
                com_release(ev_gen);
                com_release(mft);
            }
        }

        for i in 0..count as usize {
            com_release(*activates.add(i));
        }
        (lib.co_task_mem_free)(activates as *mut c_void);

        if chosen_mft.is_null() {
            let _ = (lib.mf_shutdown)();
            if did_co_init { (lib.co_uninit)(); }
            return Err("Failed configuring any Windows Media Foundation video encoder".to_string());
        }

        let stream_info = mft_get_output_stream_info(chosen_mft);
        // MFT_OUTPUT_STREAM_PROVIDES_SAMPLES = 0x100 | CAN_PROVIDE_SAMPLES = 0x200
        let provides_samples = (stream_info.dw_flags & 0x300) != 0;
        let out_buf_size = stream_info.cb_size.max(cfg.width * cfg.height);

        let _ = mft_process_message(chosen_mft, MFT_MESSAGE_NOTIFY_BEGIN_STREAMING);
        let _ = mft_process_message(chosen_mft, MFT_MESSAGE_NOTIFY_START_OF_STREAM);

        Ok(Self {
            lib,
            did_co_init,
            mft: chosen_mft,
            event_gen: chosen_event_gen,
            provides_samples,
            out_buf_size,
            name: chosen_name,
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
            fps: cfg.fps,
            pending_inputs: VecDeque::with_capacity(8),
            need_input_credits: 0,
        })
    }

    unsafe fn renegotiate_output_type(&mut self) -> bool {
        let mt = mft_get_output_available_type(self.mft, 0);
        if mt.is_null() {
            return false;
        }
        let hr = mft_set_output_type(self.mft, mt);
        com_release(mt);
        if hr < 0 {
            return false;
        }
        let info = mft_get_output_stream_info(self.mft);
        self.provides_samples = (info.dw_flags & 0x300) != 0;
        if info.cb_size > 0 {
            self.out_buf_size = info.cb_size.max(self.out_buf_size);
        }
        true
    }

    unsafe fn pull_one_output(&mut self, out_samples: &mut Vec<VideoSample>) -> i32 {
        for attempt in 0..2 {
            let mut alloc_sample: *mut c_void = ptr::null_mut();
            if !self.provides_samples {
                if let Ok(s) = make_empty_output_sample(&self.lib, self.out_buf_size) {
                    alloc_sample = s;
                }
            }
            let mut odb = MftOutputDataBuffer {
                dw_stream_id: 0,
                p_sample: alloc_sample,
                dw_status: 0,
                p_events: ptr::null_mut(),
            };
            let hr = mft_process_output(self.mft, &mut odb);
            if hr >= 0 && !odb.p_sample.is_null() {
                if let Some((raw, pts_us)) = read_sample_bytes_and_time(odb.p_sample) {
                    let (payload, is_keyframe) =
                        annex_b_to_mp4_sample(self.codec, &raw, &mut self.codec_cfg);
                    if !payload.is_empty() {
                        out_samples.push(VideoSample {
                            data: payload,
                            pts_us,
                            dts_us: pts_us,
                            is_keyframe,
                        });
                    }
                }
            }
            if !odb.p_events.is_null() { com_release(odb.p_events); }
            if !odb.p_sample.is_null() { com_release(odb.p_sample); }
            else if !alloc_sample.is_null() { com_release(alloc_sample); }
            if hr == MF_E_TRANSFORM_STREAM_CHANGE && attempt == 0 && self.renegotiate_output_type() {
                continue;
            }
            return hr;
        }
        MF_E_TRANSFORM_NEED_MORE_INPUT
    }

    unsafe fn feed_pending_inputs(&mut self) {
        while self.need_input_credits > 0 {
            let Some(sample) = self.pending_inputs.pop_front() else {
                break;
            };
            self.need_input_credits -= 1;
            let _ = mft_process_input(self.mft, sample);
            com_release(sample);
        }
    }

    unsafe fn pump_async_events(&mut self, out_samples: &mut Vec<VideoSample>, max_spins: usize) -> bool {
        if self.event_gen.is_null() {
            return true;
        }
        let eg_vtbl = *(self.event_gen as *const *const *const c_void);
        let get_event: unsafe extern "system" fn(*mut c_void, u32, *mut *mut c_void) -> i32 =
            std::mem::transmute(*eg_vtbl.add(3));

        for _ in 0..max_spins {
            let mut ev: *mut c_void = ptr::null_mut();
            let hr = get_event(self.event_gen, MF_EVENT_FLAG_NO_WAIT, &mut ev);
            if hr == MF_E_NO_EVENTS_AVAILABLE || hr < 0 || ev.is_null() {
                break;
            }
            let ev_vtbl = *(ev as *const *const *const c_void);
            let get_type: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                std::mem::transmute(*ev_vtbl.add(33));
            let mut ev_type: u32 = 0;
            let _ = get_type(ev, &mut ev_type);
            com_release(ev);

            if ev_type == ME_TRANSFORM_NEED_INPUT {
                self.need_input_credits = self.need_input_credits.saturating_add(1);
                self.feed_pending_inputs();
            } else if ev_type == ME_TRANSFORM_HAVE_OUTPUT {
                let _ = self.pull_one_output(out_samples);
            } else if ev_type == ME_TRANSFORM_DRAIN_COMPLETE {
                return true;
            }
        }
        false
    }
}

unsafe fn configure_video_mft(
    lib: &MfLib,
    mft: *mut c_void,
    cfg: &ReplayConfig,
    codec: VideoCodec,
) -> Result<(), String> {
    let subtype = if codec == VideoCodec::Hevc { MF_VIDEO_FORMAT_HEVC } else { MF_VIDEO_FORMAT_H264 };

    let mut out_mt: *mut c_void = ptr::null_mut();
    if (lib.mf_create_media_type)(&mut out_mt) < 0 || out_mt.is_null() {
        return Err("MFCreateMediaType(out) failed".to_string());
    }
    let _ = attr_set_guid(out_mt, &MF_MT_MAJOR_TYPE, &MF_MEDIA_TYPE_VIDEO);
    let _ = attr_set_guid(out_mt, &MF_MT_SUBTYPE, &subtype);
    let _ = attr_set_u32(out_mt, &MF_MT_AVG_BITRATE, cfg.bitrate_kbps * 1000);
    let _ = attr_set_u32(out_mt, &MF_MT_INTERLACE_MODE, 2);
    let _ = attr_set_u64(out_mt, &MF_MT_FRAME_SIZE, cfg.width, cfg.height);
    let _ = attr_set_u64(out_mt, &MF_MT_FRAME_RATE, cfg.fps, 1);
    let _ = attr_set_u64(out_mt, &MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
    let _ = attr_set_u32(out_mt, &MF_MT_YUV_MATRIX, 1);
    let _ = attr_set_u32(out_mt, &MF_MT_VIDEO_PRIMARIES, 2);
    let _ = attr_set_u32(out_mt, &MF_MT_VIDEO_NOMINAL_RANGE, 2);
    if codec == VideoCodec::H264 {
        let _ = attr_set_u32(out_mt, &MF_MT_MPEG2_PROFILE, 100);
    }
    let mut hr_out = mft_set_output_type(mft, out_mt);
    com_release(out_mt);
    if hr_out < 0 {
        let mut min_out: *mut c_void = ptr::null_mut();
        if (lib.mf_create_media_type)(&mut min_out) >= 0 && !min_out.is_null() {
            let _ = attr_set_guid(min_out, &MF_MT_MAJOR_TYPE, &MF_MEDIA_TYPE_VIDEO);
            let _ = attr_set_guid(min_out, &MF_MT_SUBTYPE, &subtype);
            let _ = attr_set_u32(min_out, &MF_MT_AVG_BITRATE, cfg.bitrate_kbps * 1000);
            let _ = attr_set_u32(min_out, &MF_MT_INTERLACE_MODE, 2);
            let _ = attr_set_u64(min_out, &MF_MT_FRAME_SIZE, cfg.width, cfg.height);
            let _ = attr_set_u64(min_out, &MF_MT_FRAME_RATE, cfg.fps, 1);
            let _ = attr_set_u64(min_out, &MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
            hr_out = mft_set_output_type(mft, min_out);
            com_release(min_out);
        }
    }
    if hr_out < 0 {
        return Err(format!("SetOutputType failed: 0x{:08X}", hr_out as u32));
    }

    // Configure NV12 input type
    let mut in_mt: *mut c_void = ptr::null_mut();
    if (lib.mf_create_media_type)(&mut in_mt) < 0 || in_mt.is_null() {
        return Err("MFCreateMediaType(in) failed".to_string());
    }
    let _ = attr_set_guid(in_mt, &MF_MT_MAJOR_TYPE, &MF_MEDIA_TYPE_VIDEO);
    let _ = attr_set_guid(in_mt, &MF_MT_SUBTYPE, &MF_VIDEO_FORMAT_NV12);
    let _ = attr_set_u32(in_mt, &MF_MT_INTERLACE_MODE, 2);
    let _ = attr_set_u64(in_mt, &MF_MT_FRAME_SIZE, cfg.width, cfg.height);
    let _ = attr_set_u64(in_mt, &MF_MT_FRAME_RATE, cfg.fps, 1);
    let _ = attr_set_u64(in_mt, &MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
    let _ = attr_set_u32(in_mt, &MF_MT_YUV_MATRIX, 1);
    let _ = attr_set_u32(in_mt, &MF_MT_VIDEO_PRIMARIES, 2);
    let _ = attr_set_u32(in_mt, &MF_MT_VIDEO_NOMINAL_RANGE, 2);
    let hr_in = mft_set_input_type(mft, in_mt);
    com_release(in_mt);
    if hr_in < 0 {
        return Err(format!("SetInputType failed: 0x{:08X}", hr_in as u32));
    }

    // Tune high-quality VBR + 2-second GOP via ICodecAPI
    codec_api_set_u32(mft, &CODECAPI_AV_ENC_COMMON_RATE_CONTROL_MODE, 1); // PeakConstrainedVBR
    codec_api_set_u32(mft, &CODECAPI_AV_ENC_COMMON_MEAN_BIT_RATE, cfg.bitrate_kbps * 1000);
    codec_api_set_u32(mft, &CODECAPI_AV_ENC_COMMON_QUALITY, 88);
    codec_api_set_u32(mft, &CODECAPI_AV_ENC_MPV_GOP_SIZE, (cfg.fps * 2).max(30));

    Ok(())
}

impl VideoEncoder for MfVideoEncoder {
    fn name(&self) -> String {
        self.name.clone()
    }

    fn codec(&self) -> VideoCodec {
        self.codec
    }

    fn codec_config(&self) -> VideoCodecConfig {
        self.codec_cfg.clone()
    }

    fn encode_nv12(
        &mut self,
        y: &[u8],
        uv: &[u8],
        pts_us: i64,
        out_samples: &mut Vec<VideoSample>,
    ) -> Result<(), String> {
        unsafe {
            let dur_100ns = (10_000_000i64) / (self.fps.max(1) as i64);
            let sample = make_sample_with_bytes(&self.lib, &[y, uv], pts_us * 10, dur_100ns)?;
            if !self.event_gen.is_null() {
                let _ = self.pump_async_events(out_samples, 16);
                if self.need_input_credits > 0 && self.pending_inputs.is_empty() {
                    self.need_input_credits -= 1;
                    let _ = mft_process_input(self.mft, sample);
                    com_release(sample);
                } else {
                    while self.pending_inputs.len() >= 4 {
                        if let Some(old) = self.pending_inputs.pop_front() {
                            com_release(old);
                        }
                    }
                    self.pending_inputs.push_back(sample);
                    self.feed_pending_inputs();
                }
                let _ = self.pump_async_events(out_samples, 16);
            } else {
                let hr = mft_process_input(self.mft, sample);
                com_release(sample);
                if hr < 0 {
                    return Err(format!("MF ProcessInput failed: 0x{:08X}", hr as u32));
                }
                loop {
                    let ohr = self.pull_one_output(out_samples);
                    if ohr == MF_E_TRANSFORM_NEED_MORE_INPUT || ohr < 0 {
                        break;
                    }
                }
            }
        }
        Ok(())
    }

    fn flush(&mut self, out_samples: &mut Vec<VideoSample>) {
        unsafe {
            if !self.event_gen.is_null() {
                self.feed_pending_inputs();
                while let Some(s) = self.pending_inputs.pop_front() {
                    com_release(s);
                }
                self.need_input_credits = 0;
            }
            let _ = mft_process_message(self.mft, MFT_MESSAGE_NOTIFY_END_OF_STREAM);
            let _ = mft_process_message(self.mft, MFT_MESSAGE_COMMAND_DRAIN);
            if !self.event_gen.is_null() {
                let deadline = Instant::now() + Duration::from_millis(400);
                while Instant::now() < deadline {
                    let before = out_samples.len();
                    if self.pump_async_events(out_samples, 32) {
                        break;
                    }
                    if out_samples.len() == before {
                        std::thread::sleep(Duration::from_millis(2));
                    }
                }
            } else {
                for _ in 0..32 {
                    let hr = self.pull_one_output(out_samples);
                    if hr == MF_E_TRANSFORM_NEED_MORE_INPUT || hr < 0 {
                        break;
                    }
                }
            }
        }
    }
}

impl Drop for MfVideoEncoder {
    fn drop(&mut self) {
        unsafe {
            while let Some(s) = self.pending_inputs.pop_front() {
                com_release(s);
            }
            let _ = mft_process_message(self.mft, MFT_MESSAGE_COMMAND_FLUSH);
            com_release(self.event_gen);
            com_release(self.mft);
            let _ = (self.lib.mf_shutdown)();
            if self.did_co_init {
                (self.lib.co_uninit)();
            }
        }
    }
}

pub fn create_video_encoder(cfg: &ReplayConfig) -> Result<Box<dyn VideoEncoder>, String> {
    let order: Vec<(VideoCodec, bool)> = match cfg.codec_pref {
        CodecPreference::Hevc => vec![
            (VideoCodec::Hevc, true),
            (VideoCodec::H264, true),
            (VideoCodec::H264, false),
        ],
        CodecPreference::H264 => vec![(VideoCodec::H264, true), (VideoCodec::H264, false)],
        CodecPreference::Auto => vec![
            (VideoCodec::Hevc, true),
            (VideoCodec::H264, true),
            (VideoCodec::H264, false),
        ],
    };
    let mut last_err = String::from("No Windows video encoder available");
    for (codec, hw_only) in order {
        match unsafe { MfVideoEncoder::try_open_codec(cfg, codec, hw_only) } {
            Ok(enc) => return Ok(Box::new(enc)),
            Err(e) => last_err = e,
        }
    }
    Err(last_err)
}

// ==================== WINDOWS MEDIA FOUNDATION AAC-LC ENCODER ====================
pub struct MfAacEncoder {
    lib: MfLib,
    did_co_init: bool,
    mft: *mut c_void,
    out_buf_size: u32,
    pcm_accum: Vec<i16>,
    accum_pts_us: Option<i64>,
}

unsafe impl Send for MfAacEncoder {}

impl MfAacEncoder {
    unsafe fn try_open() -> Option<Self> {
        let lib = MfLib::load().ok()?;
        let co_hr = (lib.co_init)(ptr::null_mut(), 0);
        let did_co_init = co_hr >= 0;
        if (lib.mf_startup)(MF_VERSION, MFSTARTUP_NOSOCKET) < 0 {
            if did_co_init { (lib.co_uninit)(); }
            return None;
        }
        let mut mft: *mut c_void = ptr::null_mut();
        // CLSCTX_INPROC_SERVER = 1
        if (lib.co_create_instance)(&CLSID_AAC_MFT_ENCODER, ptr::null_mut(), 1, &IID_IMF_TRANSFORM, &mut mft) < 0
            || mft.is_null()
        {
            let _ = (lib.mf_shutdown)();
            if did_co_init { (lib.co_uninit)(); }
            return None;
        }

        let mut in_mt: *mut c_void = ptr::null_mut();
        let mut out_mt: *mut c_void = ptr::null_mut();
        let ok = (lib.mf_create_media_type)(&mut in_mt) >= 0
            && (lib.mf_create_media_type)(&mut out_mt) >= 0
            && !in_mt.is_null()
            && !out_mt.is_null();
        if !ok {
            com_release(in_mt);
            com_release(out_mt);
            com_release(mft);
            let _ = (lib.mf_shutdown)();
            if did_co_init { (lib.co_uninit)(); }
            return None;
        }

        let _ = attr_set_guid(in_mt, &MF_MT_MAJOR_TYPE, &MF_MEDIA_TYPE_AUDIO);
        let _ = attr_set_guid(in_mt, &MF_MT_SUBTYPE, &MF_AUDIO_FORMAT_PCM);
        let _ = attr_set_u32(in_mt, &MF_MT_AUDIO_NUM_CHANNELS, 2);
        let _ = attr_set_u32(in_mt, &MF_MT_AUDIO_SAMPLES_PER_SECOND, 48_000);
        let _ = attr_set_u32(in_mt, &MF_MT_AUDIO_BITS_PER_SAMPLE, 16);
        let _ = attr_set_u32(in_mt, &MF_MT_AUDIO_BLOCK_ALIGNMENT, 4);
        let _ = attr_set_u32(in_mt, &MF_MT_AUDIO_AVG_BYTES_PER_SECOND, 48_000 * 4);

        let _ = attr_set_guid(out_mt, &MF_MT_MAJOR_TYPE, &MF_MEDIA_TYPE_AUDIO);
        let _ = attr_set_guid(out_mt, &MF_MT_SUBTYPE, &MF_AUDIO_FORMAT_AAC);
        let _ = attr_set_u32(out_mt, &MF_MT_AUDIO_NUM_CHANNELS, 2);
        let _ = attr_set_u32(out_mt, &MF_MT_AUDIO_SAMPLES_PER_SECOND, 48_000);
        let _ = attr_set_u32(out_mt, &MF_MT_AUDIO_BITS_PER_SAMPLE, 16);
        let _ = attr_set_u32(out_mt, &MF_MT_AAC_PAYLOAD_TYPE, 0); // Raw AAC
        let _ = attr_set_u32(out_mt, &MF_MT_AUDIO_AVG_BYTES_PER_SECOND, 24_000); // 192 kbps

        let hr_in = mft_set_input_type(mft, in_mt);
        let hr_out = mft_set_output_type(mft, out_mt);
        com_release(in_mt);
        com_release(out_mt);

        if hr_in < 0 || hr_out < 0 {
            com_release(mft);
            let _ = (lib.mf_shutdown)();
            if did_co_init { (lib.co_uninit)(); }
            return None;
        }

        let info = mft_get_output_stream_info(mft);
        let _ = mft_process_message(mft, MFT_MESSAGE_NOTIFY_BEGIN_STREAMING);
        let _ = mft_process_message(mft, MFT_MESSAGE_NOTIFY_START_OF_STREAM);

        Some(Self {
            lib,
            did_co_init,
            mft,
            out_buf_size: info.cb_size.max(8192),
            pcm_accum: Vec::with_capacity(4096),
            accum_pts_us: None,
        })
    }

    unsafe fn drain_outputs(&mut self, out_samples: &mut Vec<AudioSample>) {
        let mut stream_changes = 0u32;
        while let Ok(alloc_sample) = make_empty_output_sample(&self.lib, self.out_buf_size) {
            let mut odb = MftOutputDataBuffer {
                dw_stream_id: 0,
                p_sample: alloc_sample,
                dw_status: 0,
                p_events: ptr::null_mut(),
            };
            let hr = mft_process_output(self.mft, &mut odb);
            if hr >= 0 && !odb.p_sample.is_null() {
                if let Some((raw, pts_us)) = read_sample_bytes_and_time(odb.p_sample) {
                    let clean = strip_adts_header(&raw).to_vec();
                    if !clean.is_empty() {
                        out_samples.push(AudioSample {
                            data: clean,
                            pts_us,
                            duration_samples: 1024,
                        });
                    }
                }
            }
            if !odb.p_events.is_null() { com_release(odb.p_events); }
            if !odb.p_sample.is_null() { com_release(odb.p_sample); }
            else { com_release(alloc_sample); }
            if hr == MF_E_TRANSFORM_STREAM_CHANGE && stream_changes < 2 {
                stream_changes += 1;
                let mt = mft_get_output_available_type(self.mft, 0);
                if !mt.is_null() {
                    let set_hr = mft_set_output_type(self.mft, mt);
                    com_release(mt);
                    if set_hr >= 0 {
                        let info = mft_get_output_stream_info(self.mft);
                        self.out_buf_size = info.cb_size.max(8192);
                        continue;
                    }
                }
                break;
            }
            if hr == MF_E_TRANSFORM_NEED_MORE_INPUT || hr < 0 {
                break;
            }
        }
    }
}

impl AudioEncoder for MfAacEncoder {
    fn name(&self) -> &'static str {
        "MF AAC-LC 192k"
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
        if pcm.is_empty() { return Ok(()); }
        if self.pcm_accum.is_empty() { self.accum_pts_us = Some(pts_us); }
        self.pcm_accum.extend_from_slice(pcm);

        let frame_i16 = 1024 * 2;
        let mut cursor = 0usize;
        let mut cur_pts = self.accum_pts_us.unwrap_or(pts_us);
        let dur_100ns = (1024i64 * 10_000_000) / 48_000;

        while cursor + frame_i16 <= self.pcm_accum.len() {
            unsafe {
                let bytes = std::slice::from_raw_parts(
                    self.pcm_accum[cursor..].as_ptr() as *const u8,
                    frame_i16 * 2,
                );
                if let Ok(sample) = make_sample_with_bytes(&self.lib, &[bytes], cur_pts * 10, dur_100ns) {
                    let _ = mft_process_input(self.mft, sample);
                    com_release(sample);
                    self.drain_outputs(out_samples);
                }
            }
            cursor += frame_i16;
            cur_pts += (1024 * 1_000_000) / 48_000;
        }
        if cursor > 0 {
            self.pcm_accum.drain(..cursor);
            self.accum_pts_us = if self.pcm_accum.is_empty() { None } else { Some(cur_pts) };
        }
        Ok(())
    }

    fn flush(&mut self, out_samples: &mut Vec<AudioSample>) {
        unsafe {
            let _ = mft_process_message(self.mft, MFT_MESSAGE_COMMAND_DRAIN);
            self.drain_outputs(out_samples);
        }
    }
}

impl Drop for MfAacEncoder {
    fn drop(&mut self) {
        unsafe {
            com_release(self.mft);
            let _ = (self.lib.mf_shutdown)();
            if self.did_co_init {
                (self.lib.co_uninit)();
            }
        }
    }
}

pub fn create_audio_encoder() -> Option<Box<dyn AudioEncoder>> {
    unsafe { MfAacEncoder::try_open().map(|e| Box::new(e) as Box<dyn AudioEncoder>) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mf_aac_encoder_encodes_stereo_pcm() {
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
        enc.flush(&mut out);
        assert!(!out.is_empty());
        assert!(out.iter().all(|s| !s.data.is_empty()));
    }
}
