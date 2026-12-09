use crate::gl_api::*;
use crate::replay::types::Nv12Frame;
use std::ffi::{CStr, CString, c_char, c_void};
use std::ptr;
use std::sync::Arc;
use std::sync::atomic::{AtomicU8, Ordering};
use std::time::{Duration, Instant};

const PBO_SLOTS: usize = 6;
pub const SLOT_FREE: u8 = 0;
pub const SLOT_GPU_IN_FLIGHT: u8 = 1;
pub const SLOT_WORKER_READING: u8 = 2;

/// Zero-copy view of a persistent-coherent PBO slot handed off to the encoder worker thread.
/// Dropping this handle atomically releases the PBO slot back to the GL capture ring.
pub struct PboFrameRef {
    pub width: u32,
    pub height: u32,
    pub pts_us: i64,
    mapped_ptr: usize,
    y_size: usize,
    uv_size: usize,
    slot_state: Arc<AtomicU8>,
}

impl PboFrameRef {
    #[inline]
    pub unsafe fn planes(&self) -> (&[u8], &[u8]) {
        let base = self.mapped_ptr as *const u8;
        let y = std::slice::from_raw_parts(base, self.y_size);
        let uv = std::slice::from_raw_parts(base.add(self.y_size), self.uv_size);
        (y, uv)
    }
}

impl Drop for PboFrameRef {
    fn drop(&mut self) {
        self.slot_state.store(SLOT_FREE, Ordering::Release);
    }
}

pub enum CapturedFrame {
    Owned(Nv12Frame),
    Pbo(PboFrameRef),
    Rgba {
        rgba: Vec<u8>,
        src_w: u32,
        src_h: u32,
        flip_y: bool,
        pts_us: i64,
    },
}

const FULLSCREEN_VSH: &str = r#"#version 150 core
out vec2 vUv;
void main() {
    vec2 pos = vec2((gl_VertexID == 1) ? 3.0 : -1.0, (gl_VertexID == 2) ? 3.0 : -1.0);
    vUv = pos * 0.5 + 0.5;
    gl_Position = vec4(pos, 0.0, 1.0);
}
"#;

// BT.709 Studio/Limited-range Luma (Y) with vertical flip (OpenGL bottom-up -> video top-down)
const NV12_Y_FSH: &str = r#"#version 150 core
uniform sampler2D uSrc;
in vec2 vUv;
out float oY;
void main() {
    vec2 uv = vec2(vUv.x, 1.0 - vUv.y);
    vec3 rgb = clamp(texture(uSrc, uv).rgb, 0.0, 1.0);
    oY = 0.0627451 + dot(rgb, vec3(0.182586, 0.614231, 0.062007));
}
"#;

// BT.709 Studio/Limited-range Chroma (Cb, Cr) with 4-tap 2x2 subpixel box filter
// to eliminate chromatic aliasing on thin Minecraft text & HUD lines.
const NV12_UV_FSH: &str = r#"#version 150 core
uniform sampler2D uSrc;
uniform vec2 uTexel;
in vec2 vUv;
out vec2 oUV;
void main() {
    vec2 uv = vec2(vUv.x, 1.0 - vUv.y);
    vec2 h = uTexel * 0.5;
    vec3 rgb = (
        texture(uSrc, uv + vec2(-h.x, -h.y)).rgb +
        texture(uSrc, uv + vec2( h.x, -h.y)).rgb +
        texture(uSrc, uv + vec2(-h.x,  h.y)).rgb +
        texture(uSrc, uv + vec2( h.x,  h.y)).rgb
    ) * 0.25;
    rgb = clamp(rgb, 0.0, 1.0);
    float u = 0.5019608 + dot(rgb, vec3(-0.100644, -0.338572,  0.439216));
    float v = 0.5019608 + dot(rgb, vec3( 0.439216, -0.398942, -0.040274));
    oUV = vec2(u, v);
}
"#;

struct PboSlot {
    pbo: GLuint,
    mapped: *const u8,
    persistent: bool,
    fence: GLsync,
    pts_us: i64,
    state: Arc<AtomicU8>,
}

impl PboSlot {
    fn new_empty() -> Self {
        Self {
            pbo: 0,
            mapped: ptr::null(),
            persistent: false,
            fence: ptr::null_mut(),
            pts_us: 0,
            state: Arc::new(AtomicU8::new(SLOT_FREE)),
        }
    }
}

/// Zero-stall GPU RGBA -> BT.709 NV12 shader + 6-slot persistent async PBO readback ring.
pub struct GlNv12Capture {
    width: u32,
    height: u32,
    y_size: usize,
    uv_size: usize,

    vao: GLuint,
    prog_y: GLuint,
    prog_uv: GLuint,
    sampler: GLuint,

    fbo_y: GLuint,
    tex_y: GLuint,
    fbo_uv: GLuint,
    tex_uv: GLuint,

    slots: [PboSlot; PBO_SLOTS],
    write_idx: usize,
    read_idx: usize,
    in_flight_count: usize,
}

unsafe impl Send for GlNv12Capture {}

impl GlNv12Capture {
    pub unsafe fn new(gl: &GlApi, width: u32, height: u32) -> Result<Self, String> {
        if !gl.supports_replay_capture() {
            return Err("OpenGL context lacks FBO/ReadPixels capture pointers".to_string());
        }
        let w = (width & !1).max(320);
        let h = (height & !1).max(180);
        let y_size = (w as usize) * (h as usize);
        let uv_size = ((w as usize) / 2) * ((h as usize) / 2) * 2;
        let total_size = y_size + uv_size;

        let mut prev_vao = 0;
        let mut prev_fbo_draw = 0;
        let mut prev_fbo_read = 0;
        let mut prev_tex = 0;
        let mut prev_pbo = 0;
        let mut prev_prog = 0;
        (gl.glGetIntegerv)(GL_VERTEX_ARRAY_BINDING, &mut prev_vao);
        (gl.glGetIntegerv)(GL_DRAW_FRAMEBUFFER_BINDING, &mut prev_fbo_draw);
        (gl.glGetIntegerv)(GL_READ_FRAMEBUFFER_BINDING, &mut prev_fbo_read);
        (gl.glGetIntegerv)(GL_TEXTURE_BINDING_2D, &mut prev_tex);
        (gl.glGetIntegerv)(GL_PIXEL_PACK_BUFFER_BINDING, &mut prev_pbo);
        (gl.glGetIntegerv)(GL_CURRENT_PROGRAM, &mut prev_prog);

        let prog_y = compile_program(gl, FULLSCREEN_VSH, NV12_Y_FSH)?;
        let prog_uv = match compile_program(gl, FULLSCREEN_VSH, NV12_UV_FSH) {
            Ok(p) => p,
            Err(e) => {
                (gl.glDeleteProgram)(prog_y);
                return Err(e);
            }
        };

        // Bind invariant shader uniforms once at initialization instead of every captured frame.
        let u_src_name = CString::new("uSrc").unwrap();
        let u_texel_name = CString::new("uTexel").unwrap();
        let loc_y_src = (gl.glGetUniformLocation)(prog_y, u_src_name.as_ptr());
        let loc_uv_src = (gl.glGetUniformLocation)(prog_uv, u_src_name.as_ptr());
        let loc_uv_texel = (gl.glGetUniformLocation)(prog_uv, u_texel_name.as_ptr());
        (gl.glUseProgram)(prog_y);
        (gl.glUniform1i)(loc_y_src, 0);
        (gl.glUseProgram)(prog_uv);
        (gl.glUniform1i)(loc_uv_src, 0);
        if let Some(gl_uniform2f) = gl.glUniform2f {
            gl_uniform2f(loc_uv_texel, 1.0 / (w as f32), 1.0 / (h as f32));
        }
        (gl.glUseProgram)(prev_prog as GLuint);

        let mut vao: GLuint = 0;
        (gl.glGenVertexArrays)(1, &mut vao);

        let mut sampler: GLuint = 0;
        (gl.glGenSamplers)(1, &mut sampler);
        (gl.glSamplerParameteri)(sampler, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        (gl.glSamplerParameteri)(sampler, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        (gl.glSamplerParameteri)(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        (gl.glSamplerParameteri)(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

        let (fbo_y, tex_y) = match create_color_target(gl, w as GLsizei, h as GLsizei, GL_R8 as GLint, GL_RED) {
            Ok(pair) => pair,
            Err(e) => {
                (gl.glDeleteSamplers)(1, &sampler);
                (gl.glDeleteVertexArrays)(1, &vao);
                (gl.glDeleteProgram)(prog_y);
                (gl.glDeleteProgram)(prog_uv);
                (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, prev_pbo as GLuint);
                (gl.glBindVertexArray)(prev_vao as GLuint);
                (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, prev_fbo_draw as GLuint);
                (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, prev_fbo_read as GLuint);
                (gl.glBindTexture)(GL_TEXTURE_2D, prev_tex as GLuint);
                return Err(e);
            }
        };
        let (fbo_uv, tex_uv) = match create_color_target(
            gl,
            (w / 2) as GLsizei,
            (h / 2) as GLsizei,
            GL_RG8 as GLint,
            GL_RG,
        ) {
            Ok(pair) => pair,
            Err(e) => {
                (gl.glDeleteFramebuffers.unwrap())(1, &fbo_y);
                (gl.glDeleteTextures.unwrap())(1, &tex_y);
                (gl.glDeleteSamplers)(1, &sampler);
                (gl.glDeleteVertexArrays)(1, &vao);
                (gl.glDeleteProgram)(prog_y);
                (gl.glDeleteProgram)(prog_uv);
                (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, prev_pbo as GLuint);
                (gl.glBindVertexArray)(prev_vao as GLuint);
                (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, prev_fbo_draw as GLuint);
                (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, prev_fbo_read as GLuint);
                (gl.glBindTexture)(GL_TEXTURE_2D, prev_tex as GLuint);
                return Err(e);
            }
        };

        let mut slots = [
            PboSlot::new_empty(),
            PboSlot::new_empty(),
            PboSlot::new_empty(),
            PboSlot::new_empty(),
            PboSlot::new_empty(),
            PboSlot::new_empty(),
        ];
        for slot in &mut slots {
            let mut pbo: GLuint = 0;
            (gl.glGenBuffers)(1, &mut pbo);
            (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, pbo);

            let mut mapped: *const u8 = ptr::null();
            let mut persistent = false;
            if let Some(buf_storage) = gl.glBufferStorage {
                for _ in 0..16 {
                    if (gl.glGetError)() == GL_NO_ERROR {
                        break;
                    }
                }
                let storage_flags = GL_MAP_READ_BIT
                    | GL_MAP_PERSISTENT_BIT
                    | GL_MAP_COHERENT_BIT
                    | GL_CLIENT_STORAGE_BIT;
                buf_storage(
                    GL_PIXEL_PACK_BUFFER,
                    total_size as GLsizeiptr,
                    ptr::null(),
                    storage_flags,
                );
                if (gl.glGetError)() == GL_NO_ERROR {
                    let map_flags = GL_MAP_READ_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;
                    let p = (gl.glMapBufferRange)(
                        GL_PIXEL_PACK_BUFFER,
                        0,
                        total_size as GLsizeiptr,
                        map_flags,
                    );
                    if !p.is_null() {
                        mapped = p as *const u8;
                        persistent = true;
                    }
                }
            }
            if !persistent {
                (gl.glBufferData)(
                    GL_PIXEL_PACK_BUFFER,
                    total_size as GLsizeiptr,
                    ptr::null(),
                    GL_STREAM_READ,
                );
            }
            slot.pbo = pbo;
            slot.mapped = mapped;
            slot.persistent = persistent;
        }

        (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, prev_pbo as GLuint);
        (gl.glBindTexture)(GL_TEXTURE_2D, prev_tex as GLuint);
        (gl.glBindVertexArray)(prev_vao as GLuint);
        (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, prev_fbo_draw as GLuint);
        (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, prev_fbo_read as GLuint);

        Ok(Self {
            width: w,
            height: h,
            y_size,
            uv_size,
            vao,
            prog_y,
            prog_uv,
            sampler,
            fbo_y,
            tex_y,
            fbo_uv,
            tex_uv,
            slots,
            write_idx: 0,
            read_idx: 0,
            in_flight_count: 0,
        })
    }

    pub fn dims(&self) -> (u32, u32) {
        (self.width, self.height)
    }

    /// Polls any GPU-completed PBO slots (non-blocking, timeout=0) into `ready_out`,
    /// then schedules GPU RGBA->NV12 conversion + async DMA PBO readback for `src_tex_id`.
    /// Returns `true` if a new frame was scheduled, `false` if the ring is full (graceful drop).
    #[allow(clippy::too_many_arguments)]
    pub unsafe fn capture_async(
        &mut self,
        gl: &GlApi,
        src_tex_id: GLuint,
        src_width: u32,
        src_height: u32,
        pts_us: i64,
        ready_out: &mut Vec<CapturedFrame>,
        free_pool: &mut Vec<(Vec<u8>, Vec<u8>)>,
    ) -> bool {
        if src_tex_id == 0 || src_width == 0 || src_height == 0 {
            return false;
        }

        // 1. Harvest completed PBO slots in chronological order without ever blocking the GPU!
        self.poll_completed_slots(gl, ready_out, free_pool);

        // 2. If the next write slot is still in GPU flight or being encoded, drop instead of stalling FPS
        if self.in_flight_count >= PBO_SLOTS
            || self.slots[self.write_idx].state.load(Ordering::Acquire) != SLOT_FREE
        {
            return false;
        }

        // Save every touched GL state so Sodium, Iris, and Vanilla pipelines stay 100% untouched
        let state = SavedGlState::save(gl);

        (gl.glDisable)(GL_BLEND);
        (gl.glDisable)(GL_DEPTH_TEST);
        (gl.glDisable)(GL_CULL_FACE);
        (gl.glDisable)(GL_SCISSOR_TEST);
        (gl.glDepthMask)(GL_FALSE);
        (gl.glColorMask)(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);

        (gl.glActiveTexture)(GL_TEXTURE0);
        (gl.glBindTexture)(GL_TEXTURE_2D, src_tex_id);
        (gl.glBindSampler)(0, self.sampler);
        (gl.glBindVertexArray)(self.vao);

        let gl_draw_arrays = gl.glDrawArrays.unwrap();
        let gl_read_pixels = gl.glReadPixels.unwrap();

        // Pass 1: Render Luma (Y) plane (uniforms & FBO draw/read buffers pre-configured at init)
        (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, self.fbo_y);
        (gl.glViewport)(0, 0, self.width as GLsizei, self.height as GLsizei);
        (gl.glUseProgram)(self.prog_y);
        gl_draw_arrays(GL_TRIANGLES, 0, 3);

        // Pass 2: Render interleaved Chroma (UV) plane at half resolution
        let cw = (self.width / 2) as GLsizei;
        let ch = (self.height / 2) as GLsizei;
        (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, self.fbo_uv);
        (gl.glViewport)(0, 0, cw, ch);
        (gl.glUseProgram)(self.prog_uv);
        gl_draw_arrays(GL_TRIANGLES, 0, 3);

        // Pass 3: Asynchronous DMA readback into PBO slot (non-blocking!)
        let slot = &mut self.slots[self.write_idx];
        (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, slot.pbo);
        if state.pack_row_len != 0 {
            (gl.glPixelStorei)(GL_PACK_ROW_LENGTH, 0);
        }
        if state.pack_skip_rows != 0 {
            (gl.glPixelStorei)(GL_PACK_SKIP_ROWS, 0);
        }
        if state.pack_skip_pixels != 0 {
            (gl.glPixelStorei)(GL_PACK_SKIP_PIXELS, 0);
        }
        if state.pack_align != 1 {
            (gl.glPixelStorei)(GL_PACK_ALIGNMENT, 1);
        }

        (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, self.fbo_y);
        gl_read_pixels(
            0,
            0,
            self.width as GLsizei,
            self.height as GLsizei,
            GL_RED,
            GL_UNSIGNED_BYTE,
            ptr::null_mut(),
        );

        (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, self.fbo_uv);
        gl_read_pixels(
            0,
            0,
            cw,
            ch,
            GL_RG,
            GL_UNSIGNED_BYTE,
            self.y_size as *mut c_void,
        );

        if !slot.fence.is_null() {
            (gl.glDeleteSync)(slot.fence);
        }
        slot.fence = (gl.glFenceSync)(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        slot.pts_us = pts_us;
        slot.state.store(SLOT_GPU_IN_FLIGHT, Ordering::Release);

        self.write_idx = (self.write_idx + 1) % PBO_SLOTS;
        self.in_flight_count += 1;

        state.restore(gl);
        true
    }

    pub unsafe fn poll_completed_slots(
        &mut self,
        gl: &GlApi,
        ready_out: &mut Vec<CapturedFrame>,
        free_pool: &mut Vec<(Vec<u8>, Vec<u8>)>,
    ) {
        while self.in_flight_count > 0 {
            let slot = &mut self.slots[self.read_idx];
            if slot.state.load(Ordering::Acquire) != SLOT_GPU_IN_FLIGHT {
                self.read_idx = (self.read_idx + 1) % PBO_SLOTS;
                self.in_flight_count -= 1;
                continue;
            }
            if slot.fence.is_null() {
                slot.state.store(SLOT_FREE, Ordering::Release);
                self.read_idx = (self.read_idx + 1) % PBO_SLOTS;
                self.in_flight_count -= 1;
                continue;
            }
            let wait = (gl.glClientWaitSync)(slot.fence, 0, 0);
            if wait == GL_TIMEOUT_EXPIRED {
                break;
            }
            if wait != GL_ALREADY_SIGNALED && wait != GL_CONDITION_SATISFIED {
                (gl.glDeleteSync)(slot.fence);
                slot.fence = ptr::null_mut();
                slot.state.store(SLOT_FREE, Ordering::Release);
                self.read_idx = (self.read_idx + 1) % PBO_SLOTS;
                self.in_flight_count -= 1;
                continue;
            }
            (gl.glDeleteSync)(slot.fence);
            slot.fence = ptr::null_mut();

            if slot.persistent && !slot.mapped.is_null() {
                // Zero-copy handoff: worker reads persistent-coherent PBO directly off the render thread!
                slot.state.store(SLOT_WORKER_READING, Ordering::Release);
                ready_out.push(CapturedFrame::Pbo(PboFrameRef {
                    width: self.width,
                    height: self.height,
                    pts_us: slot.pts_us,
                    mapped_ptr: slot.mapped as usize,
                    y_size: self.y_size,
                    uv_size: self.uv_size,
                    slot_state: Arc::clone(&slot.state),
                }));
            } else {
                let total_size = self.y_size + self.uv_size;
                let (mut y, mut uv) = take_pooled_buffers(free_pool, self.y_size, self.uv_size);
                let mut prev_pbo = 0;
                (gl.glGetIntegerv)(GL_PIXEL_PACK_BUFFER_BINDING, &mut prev_pbo);
                (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, slot.pbo);
                let ptr_void = (gl.glMapBufferRange)(
                    GL_PIXEL_PACK_BUFFER,
                    0,
                    total_size as GLsizeiptr,
                    GL_MAP_READ_BIT,
                );
                if !ptr_void.is_null() {
                    let src = ptr_void as *const u8;
                    ptr::copy_nonoverlapping(src, y.as_mut_ptr(), self.y_size);
                    ptr::copy_nonoverlapping(src.add(self.y_size), uv.as_mut_ptr(), self.uv_size);
                    (gl.glUnmapBuffer)(GL_PIXEL_PACK_BUFFER);
                    ready_out.push(CapturedFrame::Owned(Nv12Frame {
                        width: self.width,
                        height: self.height,
                        pts_us: slot.pts_us,
                        y,
                        uv,
                    }));
                } else if free_pool.len() < 4 {
                    free_pool.push((y, uv));
                }
                (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, prev_pbo as GLuint);
                slot.state.store(SLOT_FREE, Ordering::Release);
            }

            self.read_idx = (self.read_idx + 1) % PBO_SLOTS;
            self.in_flight_count -= 1;
        }
    }

    /// Waits briefly for at most one active encoder call to finish reading persistent PBO memory
    /// before unmapping/deleting PBO handles on shutdown.
    pub fn wait_for_worker_slots(&self, max_wait: Duration) -> bool {
        let deadline = Instant::now() + max_wait;
        loop {
            let busy = self
                .slots
                .iter()
                .any(|s| s.state.load(Ordering::Acquire) == SLOT_WORKER_READING);
            if !busy {
                return true;
            }
            if Instant::now() >= deadline {
                return false;
            }
            std::thread::sleep(Duration::from_micros(500));
        }
    }

    pub unsafe fn destroy(&mut self, gl: &GlApi) {
        let mut prev_pbo = 0;
        (gl.glGetIntegerv)(GL_PIXEL_PACK_BUFFER_BINDING, &mut prev_pbo);
        for slot in &mut self.slots {
            if !slot.fence.is_null() {
                (gl.glDeleteSync)(slot.fence);
                slot.fence = ptr::null_mut();
            }
            let worker_busy = slot.state.load(Ordering::Acquire) == SLOT_WORKER_READING;
            if slot.pbo != 0 && !worker_busy {
                if slot.persistent && !slot.mapped.is_null() {
                    (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, slot.pbo);
                    (gl.glUnmapBuffer)(GL_PIXEL_PACK_BUFFER);
                    slot.mapped = ptr::null();
                }
                (gl.glDeleteBuffers)(1, &slot.pbo);
                slot.pbo = 0;
            }
            if !worker_busy {
                slot.state.store(SLOT_FREE, Ordering::Release);
            }
        }
        self.in_flight_count = 0;
        (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, prev_pbo as GLuint);

        if let Some(del_fbo) = gl.glDeleteFramebuffers {
            if self.fbo_y != 0 {
                del_fbo(1, &self.fbo_y);
                self.fbo_y = 0;
            }
            if self.fbo_uv != 0 {
                del_fbo(1, &self.fbo_uv);
                self.fbo_uv = 0;
            }
        }
        if let Some(del_tex) = gl.glDeleteTextures {
            if self.tex_y != 0 {
                del_tex(1, &self.tex_y);
                self.tex_y = 0;
            }
            if self.tex_uv != 0 {
                del_tex(1, &self.tex_uv);
                self.tex_uv = 0;
            }
        }
        if self.sampler != 0 {
            (gl.glDeleteSamplers)(1, &self.sampler);
            self.sampler = 0;
        }
        if self.vao != 0 {
            (gl.glDeleteVertexArrays)(1, &self.vao);
            self.vao = 0;
        }
        if self.prog_y != 0 {
            (gl.glDeleteProgram)(self.prog_y);
            self.prog_y = 0;
        }
        if self.prog_uv != 0 {
            (gl.glDeleteProgram)(self.prog_uv);
            self.prog_uv = 0;
        }
    }
}

/// CPU fallback converter (RGBA8 -> BT.709 limited-range NV12) for non-OpenGL / RenderPearl / tests.
pub fn rgba_to_nv12_bt709(
    rgba: &[u8],
    src_w: u32,
    src_h: u32,
    dst_w: u32,
    dst_h: u32,
    flip_y: bool,
) -> (Vec<u8>, Vec<u8>) {
    let dw = (dst_w & !1).max(2) as usize;
    let dh = (dst_h & !1).max(2) as usize;
    let sw = src_w.max(1) as usize;
    let sh = src_h.max(1) as usize;
    let mut y_plane = vec![16u8; dw * dh];
    let mut uv_plane = vec![128u8; (dw / 2) * (dh / 2) * 2];

    if rgba.len() < sw * sh * 4 {
        return (y_plane, uv_plane);
    }

    for dy in 0..dh {
        let sy_raw = (dy * sh) / dh;
        let sy = if flip_y { sh - 1 - sy_raw } else { sy_raw };
        let row_off = sy * sw * 4;
        let y_row = dy * dw;
        for dx in 0..dw {
            let sx = (dx * sw) / dw;
            let p = row_off + sx * 4;
            let r = rgba[p] as i32;
            let g = rgba[p + 1] as i32;
            let b = rgba[p + 2] as i32;
            // BT.709 limited range fixed-point (scaled by 256)
            let y = 16 + ((47 * r + 157 * g + 16 * b + 128) >> 8);
            y_plane[y_row + dx] = y.clamp(16, 235) as u8;
        }
    }

    let cw = dw / 2;
    let ch = dh / 2;
    for cy in 0..ch {
        let dy0 = cy * 2;
        let dy1 = dy0 + 1;
        let sy0_raw = (dy0 * sh) / dh;
        let sy1_raw = (dy1 * sh) / dh;
        let sy0 = if flip_y { sh - 1 - sy0_raw } else { sy0_raw };
        let sy1 = if flip_y { sh - 1 - sy1_raw } else { sy1_raw };
        let r0 = sy0 * sw * 4;
        let r1 = sy1 * sw * 4;
        let uv_row = cy * cw * 2;
        for cx in 0..cw {
            let sx0 = ((cx * 2) * sw) / dw;
            let sx1 = ((cx * 2 + 1) * sw) / dw;
            let p00 = r0 + sx0 * 4;
            let p10 = r0 + sx1 * 4;
            let p01 = r1 + sx0 * 4;
            let p11 = r1 + sx1 * 4;
            let r = (rgba[p00] as i32 + rgba[p10] as i32 + rgba[p01] as i32 + rgba[p11] as i32 + 2) >> 2;
            let g = (rgba[p00 + 1] as i32 + rgba[p10 + 1] as i32 + rgba[p01 + 1] as i32 + rgba[p11 + 1] as i32 + 2) >> 2;
            let b = (rgba[p00 + 2] as i32 + rgba[p10 + 2] as i32 + rgba[p01 + 2] as i32 + rgba[p11 + 2] as i32 + 2) >> 2;
            let u = 128 + ((-26 * r - 87 * g + 112 * b + 128) >> 8);
            let v = 128 + ((112 * r - 102 * g - 10 * b + 128) >> 8);
            uv_plane[uv_row + cx * 2] = u.clamp(16, 240) as u8;
            uv_plane[uv_row + cx * 2 + 1] = v.clamp(16, 240) as u8;
        }
    }

    (y_plane, uv_plane)
}

unsafe fn create_color_target(
    gl: &GlApi,
    w: GLsizei,
    h: GLsizei,
    internal_fmt: GLint,
    fmt: GLenum,
) -> Result<(GLuint, GLuint), String> {
    let mut tex: GLuint = 0;
    let mut fbo: GLuint = 0;
    (gl.glGenTextures.unwrap())(1, &mut tex);
    (gl.glBindTexture)(GL_TEXTURE_2D, tex);
    (gl.glTexImage2D.unwrap())(
        GL_TEXTURE_2D,
        0,
        internal_fmt,
        w,
        h,
        0,
        fmt,
        GL_UNSIGNED_BYTE,
        ptr::null(),
    );
    (gl.glTexParameteri.unwrap())(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    (gl.glTexParameteri.unwrap())(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    (gl.glTexParameteri.unwrap())(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    (gl.glTexParameteri.unwrap())(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    (gl.glGenFramebuffers.unwrap())(1, &mut fbo);
    (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, fbo);
    (gl.glFramebufferTexture2D.unwrap())(
        GL_DRAW_FRAMEBUFFER,
        GL_COLOR_ATTACHMENT0,
        GL_TEXTURE_2D,
        tex,
        0,
    );
    let status = (gl.glCheckFramebufferStatus.unwrap())(GL_DRAW_FRAMEBUFFER);
    if status != GL_FRAMEBUFFER_COMPLETE {
        (gl.glDeleteFramebuffers.unwrap())(1, &fbo);
        (gl.glDeleteTextures.unwrap())(1, &tex);
        return Err(format!("Incomplete NV12 FBO status=0x{status:X}"));
    }
    // Draw/read buffer attachment is per-FBO state in OpenGL 3+: configure once at init.
    let draw_buf = GL_COLOR_ATTACHMENT0;
    if let Some(gl_draw_buffers) = gl.glDrawBuffers {
        gl_draw_buffers(1, &draw_buf);
    }
    if let Some(gl_read_buffer) = gl.glReadBuffer {
        (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, fbo);
        gl_read_buffer(GL_COLOR_ATTACHMENT0);
    }
    Ok((fbo, tex))
}

unsafe fn take_pooled_buffers(
    pool: &mut Vec<(Vec<u8>, Vec<u8>)>,
    y_size: usize,
    uv_size: usize,
) -> (Vec<u8>, Vec<u8>) {
    while let Some((mut y, mut uv)) = pool.pop() {
        if y.capacity() >= y_size && uv.capacity() >= uv_size {
            y.set_len(y_size);
            uv.set_len(uv_size);
            return (y, uv);
        }
    }
    // Uninitialized allocation is safe because caller immediately overwrites all bytes via copy_nonoverlapping.
    let mut y = Vec::with_capacity(y_size);
    let mut uv = Vec::with_capacity(uv_size);
    y.set_len(y_size);
    uv.set_len(uv_size);
    (y, uv)
}

unsafe fn compile_program(gl: &GlApi, vsh_src: &str, fsh_src: &str) -> Result<GLuint, String> {
    let vs = compile_shader(gl, GL_VERTEX_SHADER, vsh_src)?;
    let fs = match compile_shader(gl, GL_FRAGMENT_SHADER, fsh_src) {
        Ok(s) => s,
        Err(e) => {
            (gl.glDeleteShader)(vs);
            return Err(e);
        }
    };
    let prog = (gl.glCreateProgram)();
    (gl.glAttachShader)(prog, vs);
    (gl.glAttachShader)(prog, fs);
    (gl.glLinkProgram)(prog);
    (gl.glDeleteShader)(vs);
    (gl.glDeleteShader)(fs);

    let mut ok: GLint = 0;
    (gl.glGetProgramiv)(prog, GL_LINK_STATUS, &mut ok);
    if ok == 0 {
        let mut len: GLint = 0;
        (gl.glGetProgramiv)(prog, GL_INFO_LOG_LENGTH, &mut len);
        let mut buf = vec![0u8; len.max(1) as usize];
        let mut written: GLsizei = 0;
        (gl.glGetProgramInfoLog)(
            prog,
            buf.len() as GLsizei,
            &mut written,
            buf.as_mut_ptr() as *mut c_char,
        );
        (gl.glDeleteProgram)(prog);
        let msg = CStr::from_bytes_until_nul(&buf)
            .map(|c| c.to_string_lossy().into_owned())
            .unwrap_or_else(|_| String::from_utf8_lossy(&buf).into_owned());
        return Err(format!("NV12 program link failed: {msg}"));
    }
    Ok(prog)
}

unsafe fn compile_shader(gl: &GlApi, kind: GLenum, src: &str) -> Result<GLuint, String> {
    let shader = (gl.glCreateShader)(kind);
    let csrc = CString::new(src).unwrap();
    let ptr = csrc.as_ptr();
    (gl.glShaderSource)(shader, 1, &ptr, ptr::null());
    (gl.glCompileShader)(shader);
    let mut ok: GLint = 0;
    (gl.glGetShaderiv)(shader, GL_COMPILE_STATUS, &mut ok);
    if ok == 0 {
        let mut len: GLint = 0;
        (gl.glGetShaderiv)(shader, GL_INFO_LOG_LENGTH, &mut len);
        let mut buf = vec![0u8; len.max(1) as usize];
        let mut written: GLsizei = 0;
        (gl.glGetShaderInfoLog)(
            shader,
            buf.len() as GLsizei,
            &mut written,
            buf.as_mut_ptr() as *mut c_char,
        );
        (gl.glDeleteShader)(shader);
        let msg = CStr::from_bytes_until_nul(&buf)
            .map(|c| c.to_string_lossy().into_owned())
            .unwrap_or_else(|_| String::from_utf8_lossy(&buf).into_owned());
        return Err(format!("NV12 shader compile failed: {msg}"));
    }
    Ok(shader)
}

struct SavedGlState {
    draw_fbo: GLint,
    read_fbo: GLint,
    prog: GLint,
    vao: GLint,
    active_tex: GLint,
    tex0: GLint,
    sampler0: GLint,
    pack_pbo: GLint,
    pack_row_len: GLint,
    pack_skip_rows: GLint,
    pack_skip_pixels: GLint,
    pack_align: GLint,
    viewport: [GLint; 4],
    blend: GLboolean,
    depth_test: GLboolean,
    cull_face: GLboolean,
    scissor_test: GLboolean,
    depth_mask: GLboolean,
    color_mask: [GLboolean; 4],
}

impl SavedGlState {
    unsafe fn save(gl: &GlApi) -> Self {
        let mut s = Self {
            draw_fbo: 0,
            read_fbo: 0,
            prog: 0,
            vao: 0,
            active_tex: GL_TEXTURE0 as GLint,
            tex0: 0,
            sampler0: 0,
            pack_pbo: 0,
            pack_row_len: 0,
            pack_skip_rows: 0,
            pack_skip_pixels: 0,
            pack_align: 4,
            viewport: [0; 4],
            blend: 0,
            depth_test: 0,
            cull_face: 0,
            scissor_test: 0,
            depth_mask: 1,
            color_mask: [1; 4],
        };
        (gl.glGetIntegerv)(GL_DRAW_FRAMEBUFFER_BINDING, &mut s.draw_fbo);
        (gl.glGetIntegerv)(GL_READ_FRAMEBUFFER_BINDING, &mut s.read_fbo);
        (gl.glGetIntegerv)(GL_CURRENT_PROGRAM, &mut s.prog);
        (gl.glGetIntegerv)(GL_VERTEX_ARRAY_BINDING, &mut s.vao);
        (gl.glGetIntegerv)(GL_ACTIVE_TEXTURE, &mut s.active_tex);
        (gl.glActiveTexture)(GL_TEXTURE0);
        (gl.glGetIntegerv)(GL_TEXTURE_BINDING_2D, &mut s.tex0);
        (gl.glGetIntegerv)(GL_SAMPLER_BINDING, &mut s.sampler0);
        (gl.glGetIntegerv)(GL_PIXEL_PACK_BUFFER_BINDING, &mut s.pack_pbo);
        (gl.glGetIntegerv)(GL_PACK_ROW_LENGTH, &mut s.pack_row_len);
        (gl.glGetIntegerv)(GL_PACK_SKIP_ROWS, &mut s.pack_skip_rows);
        (gl.glGetIntegerv)(GL_PACK_SKIP_PIXELS, &mut s.pack_skip_pixels);
        (gl.glGetIntegerv)(GL_PACK_ALIGNMENT, &mut s.pack_align);
        (gl.glGetIntegerv)(GL_VIEWPORT, s.viewport.as_mut_ptr());
        s.blend = (gl.glIsEnabled)(GL_BLEND);
        s.depth_test = (gl.glIsEnabled)(GL_DEPTH_TEST);
        s.cull_face = (gl.glIsEnabled)(GL_CULL_FACE);
        s.scissor_test = (gl.glIsEnabled)(GL_SCISSOR_TEST);
        (gl.glGetBooleanv)(GL_DEPTH_WRITEMASK, &mut s.depth_mask);
        (gl.glGetBooleanv)(GL_COLOR_WRITEMASK, s.color_mask.as_mut_ptr());
        s
    }

    unsafe fn restore(&self, gl: &GlApi) {
        (gl.glBindBuffer)(GL_PIXEL_PACK_BUFFER, self.pack_pbo as GLuint);
        if self.pack_row_len != 0 {
            (gl.glPixelStorei)(GL_PACK_ROW_LENGTH, self.pack_row_len);
        }
        if self.pack_skip_rows != 0 {
            (gl.glPixelStorei)(GL_PACK_SKIP_ROWS, self.pack_skip_rows);
        }
        if self.pack_skip_pixels != 0 {
            (gl.glPixelStorei)(GL_PACK_SKIP_PIXELS, self.pack_skip_pixels);
        }
        if self.pack_align != 1 {
            (gl.glPixelStorei)(GL_PACK_ALIGNMENT, self.pack_align);
        }

        (gl.glBindFramebuffer)(GL_DRAW_FRAMEBUFFER, self.draw_fbo as GLuint);
        (gl.glBindFramebuffer)(GL_READ_FRAMEBUFFER, self.read_fbo as GLuint);
        (gl.glViewport)(
            self.viewport[0],
            self.viewport[1],
            self.viewport[2],
            self.viewport[3],
        );
        (gl.glUseProgram)(self.prog as GLuint);
        (gl.glBindVertexArray)(self.vao as GLuint);
        (gl.glActiveTexture)(GL_TEXTURE0);
        (gl.glBindTexture)(GL_TEXTURE_2D, self.tex0 as GLuint);
        (gl.glBindSampler)(0, self.sampler0 as GLuint);
        (gl.glActiveTexture)(self.active_tex as GLenum);

        if self.depth_mask != 0 {
            (gl.glDepthMask)(self.depth_mask);
        }
        if self.color_mask != [1, 1, 1, 1] {
            (gl.glColorMask)(
                self.color_mask[0],
                self.color_mask[1],
                self.color_mask[2],
                self.color_mask[3],
            );
        }
        if self.blend != 0 { (gl.glEnable)(GL_BLEND); }
        if self.depth_test != 0 { (gl.glEnable)(GL_DEPTH_TEST); }
        if self.cull_face != 0 { (gl.glEnable)(GL_CULL_FACE); }
        if self.scissor_test != 0 { (gl.glEnable)(GL_SCISSOR_TEST); }
    }
}
