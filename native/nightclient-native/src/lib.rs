#![allow(non_snake_case, clippy::missing_safety_doc)]

mod audio_decoder;
mod gl_api;
mod gpu_fences;
mod gpu_instancer;
mod occlusion_simd;
mod packet_codec;
mod pbo_uploader;
mod replay;

use gl_api::{GLint, GLsizei, GLuint, GlApi, REQUIRED_FN_COUNT};
use gpu_instancer::{
    ENTITY_DRAW_CALLS, ENTITY_INSTANCES_DRAWN, EntityInstance, EntityVertex, FramePassParams,
    GpuInstancer, TEXT_DRAW_CALLS, TEXT_INSTANCES_DRAWN, TextInstance, TextVertex,
};
use packet_codec::{BYTES_DEFLATED, BYTES_INFLATED, PACKETS_DEFLATED, PACKETS_INFLATED};
use parking_lot::Mutex;
use pbo_uploader::{PBO_BYTES, PBO_UPLOADS, PboUploader};
use std::ffi::c_void;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::atomic::Ordering;
use std::time::Duration;

macro_rules! jni_guard {
    ($fallback:expr, $body:block) => {
        match catch_unwind(AssertUnwindSafe(|| $body)) {
            Ok(v) => v,
            Err(_) => $fallback,
        }
    };
}

pub type JniEnv = *mut c_void;
pub type JClass = *mut c_void;
pub type JObject = *mut c_void;
pub type JBoolean = u8;
pub type JInt = i32;
pub type JLong = i64;

const ABI_VERSION: JInt = 5;
const JNI_GET_DIRECT_BUFFER_ADDRESS_SLOT: usize = 230;

struct GlEngineState {
    gl: GlApi,
    instancer: Option<GpuInstancer>,
    pbo: Option<PboUploader>,
}

static GL_STATE: Mutex<Option<GlEngineState>> = Mutex::new(None);
static REPLAY_STATE: Mutex<Option<replay::ReplayEngine>> = Mutex::new(None);

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nAbiVersion(
    _env: JniEnv,
    _cls: JClass,
) -> JInt {
    ABI_VERSION
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nInitGl(
    _env: JniEnv,
    _cls: JClass,
    fn_ptrs_addr: JLong,
    fn_count: JInt,
) -> JInt {
    jni_guard!(0, {
        if fn_ptrs_addr == 0 || fn_count <= 0 || (fn_count as usize) < REQUIRED_FN_COUNT {
            return 0;
        }
        let ptrs = std::slice::from_raw_parts(fn_ptrs_addr as *const i64, fn_count as usize);
        let Some(gl) = GlApi::from_ptrs(ptrs) else {
            return 0;
        };

        let mut guard = GL_STATE.lock();
        if let Some(mut old) = guard.take() {
            if let Some(ref mut inst) = old.instancer {
                inst.destroy(&old.gl);
            }
            if let Some(ref mut pbo) = old.pbo {
                pbo.destroy(&old.gl);
            }
        }

        let pbo = PboUploader::new(&gl);
        let instancer = match GpuInstancer::new(&gl) {
            Ok(i) => Some(i),
            Err(err) => {
                eprintln!("[NightNative] GPU instancer disabled (falling back cleanly): {err}");
                None
            }
        };

        let mut caps: JInt = 1;
        if pbo.is_some() {
            caps |= 2;
        }
        if instancer.is_some() {
            caps |= 4;
        }
        if gl.supports_replay_capture() {
            caps |= 8;
        }
        *guard = Some(GlEngineState { gl, instancer, pbo });
        caps
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nResetGpuMeshes(
    _env: JniEnv,
    _cls: JClass,
) {
    jni_guard!((), {
        let mut guard = GL_STATE.lock();
        if let Some(ref mut st) = *guard {
            if let Some(ref mut inst) = st.instancer {
                inst.reset_meshes();
            }
        }
    });
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nShutdownGl(
    _env: JniEnv,
    _cls: JClass,
) {
    jni_guard!((), {
        let mut guard = GL_STATE.lock();
        if let Some(mut old) = guard.take() {
            if let Some(mut rep) = REPLAY_STATE.lock().take() {
                rep.shutdown(Some(&old.gl));
            }
            replay::wait_for_async_stops(Duration::from_secs(2));
            if let Some(ref mut inst) = old.instancer {
                inst.destroy(&old.gl);
            }
            if let Some(ref mut pbo) = old.pbo {
                pbo.destroy(&old.gl);
            }
        } else {
            if let Some(mut rep) = REPLAY_STATE.lock().take() {
                rep.shutdown(None);
            }
            replay::wait_for_async_stops(Duration::from_secs(2));
        }
    });
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nRegisterEntityMesh(
    _env: JniEnv,
    _cls: JClass,
    verts_addr: JLong,
    vert_count: JInt,
) -> JInt {
    jni_guard!(0, {
        if verts_addr == 0 || vert_count <= 0 || (vert_count & 3) != 0 {
            return 0;
        }
        let mut guard = GL_STATE.lock();
        let Some(ref mut st) = *guard else {
            return 0;
        };
        let Some(ref mut inst) = st.instancer else {
            return 0;
        };
        let verts = std::slice::from_raw_parts(verts_addr as *const EntityVertex, vert_count as usize);
        inst.register_entity_mesh(&st.gl, verts)
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nRegisterTextMesh(
    _env: JniEnv,
    _cls: JClass,
    verts_addr: JLong,
    vert_count: JInt,
) -> JInt {
    jni_guard!(0, {
        if verts_addr == 0 || vert_count <= 0 || (vert_count & 3) != 0 {
            return 0;
        }
        let mut guard = GL_STATE.lock();
        let Some(ref mut st) = *guard else {
            return 0;
        };
        let Some(ref mut inst) = st.instancer else {
            return 0;
        };
        let verts = std::slice::from_raw_parts(verts_addr as *const TextVertex, vert_count as usize);
        inst.register_text_mesh(&st.gl, verts)
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nTryReserveGpuFrame(
    _env: JniEnv,
    _cls: JClass,
) -> JBoolean {
    jni_guard!(0, {
        let mut guard = GL_STATE.lock();
        let Some(ref mut st) = *guard else {
            return 0;
        };
        let Some(ref mut inst) = st.instancer else {
            return 0;
        };
        inst.try_reserve_frame(&st.gl) as JBoolean
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nFlushFrame(
    _env: JniEnv,
    _cls: JClass,
    params_addr: JLong,
    entities_addr: JLong,
    entity_count: JInt,
    texts_addr: JLong,
    text_count: JInt,
) {
    jni_guard!((), {
        if params_addr == 0 || (entity_count <= 0 && text_count <= 0) {
            return;
        }
        let mut guard = GL_STATE.lock();
        let Some(ref mut st) = *guard else {
            return;
        };
        let Some(ref mut inst) = st.instancer else {
            return;
        };

        let params = &*(params_addr as *const FramePassParams);
        let entities = if entity_count > 0 && entities_addr != 0 {
            std::slice::from_raw_parts(entities_addr as *const EntityInstance, entity_count as usize)
        } else {
            &[]
        };
        let texts = if text_count > 0 && texts_addr != 0 {
            std::slice::from_raw_parts(texts_addr as *const TextInstance, text_count as usize)
        } else {
            &[]
        };
        inst.flush_frame(&st.gl, params, entities, texts);
    });
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nUploadTexture2dPbo(
    _env: JniEnv,
    _cls: JClass,
    gl_tex_id: JInt,
    mip_level: JInt,
    dst_x: JInt,
    dst_y: JInt,
    width: JInt,
    height: JInt,
    src_ptr: JLong,
    src_stride_px: JInt,
    src_x: JInt,
    src_y: JInt,
    components: JInt,
) -> JBoolean {
    jni_guard!(0, {
        if src_ptr == 0
            || gl_tex_id <= 0
            || mip_level < 0
            || dst_x < 0
            || dst_y < 0
            || width <= 0
            || height <= 0
            || src_stride_px <= 0
            || src_x < 0
            || src_y < 0
            || components <= 0
        {
            return 0;
        }
        let mut guard = GL_STATE.lock();
        let Some(ref mut st) = *guard else {
            return 0;
        };
        let Some(ref mut pbo) = st.pbo else {
            return 0;
        };
        let ok = pbo.upload_tex_sub_image_2d(
            &st.gl,
            gl_tex_id as GLuint,
            mip_level as GLint,
            dst_x as GLint,
            dst_y as GLint,
            width as GLsizei,
            height as GLsizei,
            src_ptr as *const u8,
            src_stride_px as usize,
            src_x.max(0) as usize,
            src_y.max(0) as usize,
            components.max(0) as usize,
        );
        u8::from(ok)
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nZlibInflate(
    _env: JniEnv,
    _cls: JClass,
    src_addr: JLong,
    src_len: JInt,
    dst_addr: JLong,
    dst_len: JInt,
) -> JInt {
    jni_guard!(-1, {
        if src_addr == 0 || dst_addr == 0 || src_len <= 0 || dst_len <= 0 {
            return -1;
        }
        let src = std::slice::from_raw_parts(src_addr as *const u8, src_len as usize);
        let dst = std::slice::from_raw_parts_mut(dst_addr as *mut u8, dst_len as usize);
        packet_codec::inflate_zlib_into(src, dst)
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nZlibDeflate(
    _env: JniEnv,
    _cls: JClass,
    src_addr: JLong,
    src_len: JInt,
    dst_addr: JLong,
    dst_cap: JInt,
    level: JInt,
) -> JInt {
    jni_guard!(-1, {
        if src_addr == 0 || dst_addr == 0 || src_len <= 0 || dst_cap <= 0 {
            return -1;
        }
        let src = std::slice::from_raw_parts(src_addr as *const u8, src_len as usize);
        let dst = std::slice::from_raw_parts_mut(dst_addr as *mut u8, dst_cap as usize);
        packet_codec::deflate_zlib_into(src, dst, level.clamp(1, 9) as u32)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nZlibCompressBound(
    _env: JniEnv,
    _cls: JClass,
    src_len: JInt,
) -> JInt {
    jni_guard!(64, {
        if src_len <= 0 {
            return 64;
        }
        packet_codec::compress_bound(src_len as usize).min(i32::MAX as usize) as JInt
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nFrustumCullSpheres(
    _env: JniEnv,
    _cls: JClass,
    planes_addr: JLong,
    spheres_addr: JLong,
    count: JInt,
    out_vis_addr: JLong,
) -> JInt {
    jni_guard!(0, {
        if planes_addr == 0 || spheres_addr == 0 || out_vis_addr == 0 || count <= 0 {
            return 0;
        }
        let planes = &*(planes_addr as *const [f32; 24]);
        let spheres = std::slice::from_raw_parts(spheres_addr as *const f32, (count as usize) * 4);
        let out = std::slice::from_raw_parts_mut(out_vis_addr as *mut u8, count as usize);
        occlusion_simd::frustum_cull_batch_spheres(planes, spheres, out) as JInt
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReadStats(
    _env: JniEnv,
    _cls: JClass,
    out_longs_addr: JLong,
    len: JInt,
) {
    jni_guard!((), {
        if out_longs_addr == 0 || len < 10 {
            return;
        }
        let out = std::slice::from_raw_parts_mut(out_longs_addr as *mut i64, len as usize);
        out[0] = ENTITY_INSTANCES_DRAWN.load(Ordering::Relaxed) as i64;
        out[1] = ENTITY_DRAW_CALLS.load(Ordering::Relaxed) as i64;
        out[2] = TEXT_INSTANCES_DRAWN.load(Ordering::Relaxed) as i64;
        out[3] = TEXT_DRAW_CALLS.load(Ordering::Relaxed) as i64;
        out[4] = PBO_UPLOADS.load(Ordering::Relaxed) as i64;
        out[5] = PBO_BYTES.load(Ordering::Relaxed) as i64;
        out[6] = PACKETS_INFLATED.load(Ordering::Relaxed) as i64;
        out[7] = BYTES_INFLATED.load(Ordering::Relaxed) as i64;
        out[8] = PACKETS_DEFLATED.load(Ordering::Relaxed) as i64;
        out[9] = BYTES_DEFLATED.load(Ordering::Relaxed) as i64;
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nResetStats(
    _env: JniEnv,
    _cls: JClass,
) {
    jni_guard!((), {
        ENTITY_INSTANCES_DRAWN.store(0, Ordering::Relaxed);
        ENTITY_DRAW_CALLS.store(0, Ordering::Relaxed);
        TEXT_INSTANCES_DRAWN.store(0, Ordering::Relaxed);
        TEXT_DRAW_CALLS.store(0, Ordering::Relaxed);
        PBO_UPLOADS.store(0, Ordering::Relaxed);
        PBO_BYTES.store(0, Ordering::Relaxed);
        PACKETS_INFLATED.store(0, Ordering::Relaxed);
        BYTES_INFLATED.store(0, Ordering::Relaxed);
        PACKETS_DEFLATED.store(0, Ordering::Relaxed);
        BYTES_DEFLATED.store(0, Ordering::Relaxed);
    });
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nAudioOpen(
    _env: JniEnv,
    _cls: JClass,
    init_addr: JLong,
    init_len: JInt,
    seg_addr: JLong,
    seg_len: JInt,
    format_hint: JInt,
    out_meta_addr: JLong,
) -> JLong {
    jni_guard!(0, {
        let init_slice: &[u8] = if init_addr != 0 && init_len > 0 {
            std::slice::from_raw_parts(init_addr as *const u8, init_len as usize)
        } else {
            &[]
        };
        let seg_slice: &[u8] = if seg_addr != 0 && seg_len > 0 {
            std::slice::from_raw_parts(seg_addr as *const u8, seg_len as usize)
        } else {
            &[]
        };
        let Some((handle, meta)) = audio_decoder::open_stream(init_slice, seg_slice, format_hint) else {
            return 0;
        };
        if out_meta_addr != 0 {
            let out_meta = std::slice::from_raw_parts_mut(out_meta_addr as *mut i32, 2);
            out_meta[0] = meta.sample_rate as i32;
            out_meta[1] = meta.channels as i32;
        }
        handle
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nAudioRead(
    _env: JniEnv,
    _cls: JClass,
    handle: JLong,
    out_pcm_addr: JLong,
    out_pcm_cap: JInt,
) -> JInt {
    jni_guard!(-1, {
        if handle <= 0 || out_pcm_addr == 0 || out_pcm_cap <= 0 {
            return -1;
        }
        let out = std::slice::from_raw_parts_mut(out_pcm_addr as *mut u8, out_pcm_cap as usize);
        audio_decoder::read_pcm(handle, out)
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nDirectBufferAddress(
    env: JniEnv,
    _cls: JClass,
    buf: JObject,
) -> JLong {
    jni_guard!(0, {
        if env.is_null() || buf.is_null() {
            return 0;
        }
        let vtable = *(env as *const *const *const c_void);
        if vtable.is_null() {
            return 0;
        }
        let fn_ptr = *vtable.add(JNI_GET_DIRECT_BUFFER_ADDRESS_SLOT);
        if fn_ptr.is_null() {
            return 0;
        }
        let get_addr: unsafe extern "system" fn(JniEnv, JObject) -> *mut c_void =
            std::mem::transmute(fn_ptr);
        get_addr(env, buf) as usize as JLong
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nAudioClose(
    _env: JniEnv,
    _cls: JClass,
    handle: JLong,
) {
    jni_guard!((), {
        audio_decoder::close_stream(handle);
    });
}

// ==================== INSTANT REPLAY JNI EXPORTS (ABI >= 5) ====================

unsafe fn read_utf8_from_addr(addr: JLong, len: JInt) -> String {
    if addr == 0 || len <= 0 {
        return String::new();
    }
    let slice = std::slice::from_raw_parts(addr as *const u8, (len as usize).min(4096));
    String::from_utf8_lossy(slice).into_owned()
}

unsafe fn write_utf8_to_addr(text: &str, addr: JLong, cap: JInt) -> usize {
    if addr == 0 || cap <= 0 {
        return 0;
    }
    let bytes = text.as_bytes();
    let n = bytes.len().min(cap as usize);
    if n > 0 {
        std::ptr::copy_nonoverlapping(bytes.as_ptr(), addr as *mut u8, n);
    }
    n
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplayStart(
    _env: JniEnv,
    _cls: JClass,
    width: JInt,
    height: JInt,
    fps: JInt,
    bitrate_kbps: JInt,
    duration_sec: JInt,
    codec_pref: JInt,
    storage_mode: JInt,
    capture_game_audio: JBoolean,
    audio_gain_bits: JInt,
    out_dir_addr: JLong,
    out_dir_len: JInt,
    err_out_addr: JLong,
    err_out_cap: JInt,
) -> JInt {
    jni_guard!(-1, {
        let cfg = replay::types::ReplayConfig {
            width: width.max(320) as u32,
            height: height.max(180) as u32,
            fps: fps.max(24) as u32,
            bitrate_kbps: bitrate_kbps.max(4_000) as u32,
            duration_sec: duration_sec.max(10) as u32,
            codec_pref: replay::types::CodecPreference::from_i32(codec_pref),
            storage_mode: replay::types::StorageMode::from_i32(storage_mode),
            capture_game_audio: capture_game_audio != 0,
            audio_gain: f32::from_bits(audio_gain_bits as u32),
            output_dir: read_utf8_from_addr(out_dir_addr, out_dir_len),
        };

        replay::wait_for_async_stops(Duration::from_millis(800));

        match replay::ReplayEngine::start(cfg) {
            Ok(engine) => {
                let old = REPLAY_STATE.lock().replace(engine);
                if let Some(prev) = old {
                    prev.shutdown_async();
                }
                1
            }
            Err(err) => {
                let n = write_utf8_to_addr(&err, err_out_addr, err_out_cap);
                -(n as JInt) - 1
            }
        }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplayStop(
    _env: JniEnv,
    _cls: JClass,
) {
    jni_guard!((), {
        let old = REPLAY_STATE.lock().take();
        if let Some(mut old) = old {
            if let Some(ref gl_st) = *GL_STATE.lock() {
                old.destroy_gl(&gl_st.gl);
            }
            old.shutdown_async();
        }
    });
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplaySubmitGlFrame(
    _env: JniEnv,
    _cls: JClass,
    tex_id: JInt,
    src_w: JInt,
    src_h: JInt,
) -> JInt {
    jni_guard!(0, {
        if tex_id <= 0 || src_w <= 0 || src_h <= 0 {
            return 0;
        }
        let gl_guard = GL_STATE.lock();
        let Some(ref gl_st) = *gl_guard else {
            return 0;
        };
        let mut r_guard = REPLAY_STATE.lock();
        let Some(ref mut rep) = *r_guard else {
            return 0;
        };
        if rep.submit_gl_frame(&gl_st.gl, tex_id as GLuint, src_w as u32, src_h as u32) {
            1
        } else {
            0
        }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplaySubmitRgbaFrame(
    _env: JniEnv,
    _cls: JClass,
    rgba_addr: JLong,
    src_w: JInt,
    src_h: JInt,
    flip_y: JBoolean,
) -> JInt {
    jni_guard!(0, {
        if rgba_addr == 0 || src_w <= 0 || src_h <= 0 {
            return 0;
        }
        let Some(byte_len) = (src_w as usize)
            .checked_mul(src_h as usize)
            .and_then(|px| px.checked_mul(4))
        else {
            return 0;
        };
        let rgba = std::slice::from_raw_parts(rgba_addr as *const u8, byte_len);
        let mut r_guard = REPLAY_STATE.lock();
        let Some(ref mut rep) = *r_guard else {
            return 0;
        };
        if rep.submit_rgba_frame(rgba, src_w as u32, src_h as u32, flip_y != 0, None) {
            1
        } else {
            0
        }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplaySave(
    _env: JniEnv,
    _cls: JClass,
    requested_sec: JInt,
    tag_addr: JLong,
    tag_len: JInt,
) -> JInt {
    jni_guard!(0, {
        let r_guard = REPLAY_STATE.lock();
        let Some(ref rep) = *r_guard else {
            return 0;
        };
        let tag = read_utf8_from_addr(tag_addr, tag_len);
        let tag_opt = if tag.is_empty() { None } else { Some(tag.as_str()) };
        if rep.trigger_save(requested_sec.max(0) as u32, tag_opt) {
            1
        } else {
            0
        }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplayReadStatus(
    _env: JniEnv,
    _cls: JClass,
    out_longs_addr: JLong,
    out_text_addr: JLong,
    out_text_cap: JInt,
) -> JInt {
    jni_guard!(0, {
        if out_longs_addr == 0 {
            return 0;
        }
        let out = std::slice::from_raw_parts_mut(out_longs_addr as *mut i64, 8);
        let r_guard = REPLAY_STATE.lock();
        let Some(ref rep) = *r_guard else {
            for v in out.iter_mut() {
                *v = 0;
            }
            return 0;
        };
        let st = rep.status();
        let mut flags: i64 = 0;
        if st.running { flags |= 1; }
        if st.saving { flags |= 2; }
        if st.audio_active { flags |= 4; }
        if st.using_disk_ring { flags |= 8; }
        out[0] = flags;
        out[1] = st.buffered_ms as i64;
        out[2] = st.buffered_bytes as i64;
        out[3] = st.encoded_frames as i64;
        out[4] = st.dropped_frames as i64;

        let cap = out_text_cap.max(0) as usize;
        let enc_n = write_utf8_to_addr(&st.encoder_name, out_text_addr, cap as JInt);
        let rem = cap.saturating_sub(enc_n);
        let err_n = if rem > 0 && out_text_addr != 0 {
            write_utf8_to_addr(&st.last_error, out_text_addr + enc_n as JLong, rem as JInt)
        } else {
            0
        };
        out[5] = enc_n as i64;
        out[6] = err_n as i64;
        out[7] = 0;
        1
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_nightclient_platform_opt_NightNative_nReplayPollSaveResult(
    _env: JniEnv,
    _cls: JClass,
    out_longs_addr: JLong,
    out_text_addr: JLong,
    out_text_cap: JInt,
) -> JInt {
    jni_guard!(0, {
        if out_longs_addr == 0 {
            return 0;
        }
        let r_guard = REPLAY_STATE.lock();
        let Some(ref rep) = *r_guard else {
            return 0;
        };
        let Some(res) = rep.take_save_result() else {
            return 0;
        };
        let out = std::slice::from_raw_parts_mut(out_longs_addr as *mut i64, 4);
        out[0] = res.duration_ms as i64;
        out[1] = res.bytes as i64;
        let msg = if res.ok { &res.path } else { &res.error };
        let n = write_utf8_to_addr(msg, out_text_addr, out_text_cap);
        out[2] = n as i64;
        out[3] = 0;
        if res.ok { 1 } else { -1 }
    })
}
