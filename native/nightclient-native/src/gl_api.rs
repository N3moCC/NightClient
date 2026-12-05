#![allow(non_snake_case, dead_code)]

use std::ffi::{c_char, c_int, c_uint, c_void};

pub type GLenum = c_uint;
pub type GLboolean = u8;
pub type GLbitfield = c_uint;
pub type GLint = c_int;
pub type GLuint = c_uint;
pub type GLsizei = c_int;
pub type GLfloat = f32;
pub type GLsizeiptr = isize;
pub type GLintptr = isize;
pub type GLuint64 = u64;
pub type GLsync = *mut c_void;

pub const GL_FALSE: GLboolean = 0;
pub const GL_TRUE: GLboolean = 1;
pub const GL_NO_ERROR: GLenum = 0;
pub const GL_TRIANGLES: GLenum = 0x0004;
pub const GL_UNSIGNED_BYTE: GLenum = 0x1401;
pub const GL_INT: GLenum = 0x1404;
pub const GL_UNSIGNED_INT: GLenum = 0x1405;
pub const GL_FLOAT: GLenum = 0x1406;
pub const GL_RED: GLenum = 0x1903;
pub const GL_RGB: GLenum = 0x1907;
pub const GL_RGBA: GLenum = 0x1908;
pub const GL_RG: GLenum = 0x8227;
pub const GL_R8: GLenum = 0x8229;
pub const GL_RG8: GLenum = 0x822B;
pub const GL_TEXTURE_2D: GLenum = 0x0DE1;
pub const GL_TEXTURE0: GLenum = 0x84C0;
pub const GL_NEAREST: GLint = 0x2600;
pub const GL_LINEAR: GLint = 0x2601;
pub const GL_REPEAT: GLint = 0x2901;
pub const GL_CLAMP_TO_EDGE: GLint = 0x812F;
pub const GL_TEXTURE_MAG_FILTER: GLenum = 0x2800;
pub const GL_TEXTURE_MIN_FILTER: GLenum = 0x2801;
pub const GL_TEXTURE_WRAP_S: GLenum = 0x2802;
pub const GL_TEXTURE_WRAP_T: GLenum = 0x2803;

pub const GL_ARRAY_BUFFER: GLenum = 0x8892;
pub const GL_ELEMENT_ARRAY_BUFFER: GLenum = 0x8893;
pub const GL_PIXEL_PACK_BUFFER: GLenum = 0x88EB;
pub const GL_PIXEL_UNPACK_BUFFER: GLenum = 0x88EC;
pub const GL_UNIFORM_BUFFER: GLenum = 0x8A11;
pub const GL_SHADER_STORAGE_BUFFER: GLenum = 0x90D2;
pub const GL_DRAW_INDIRECT_BUFFER: GLenum = 0x8F3F;
pub const GL_COPY_READ_BUFFER: GLenum = 0x8F36;
pub const GL_COPY_WRITE_BUFFER: GLenum = 0x8F37;

pub const GL_STATIC_DRAW: GLenum = 0x88E4;
pub const GL_DYNAMIC_DRAW: GLenum = 0x88E8;
pub const GL_STREAM_DRAW: GLenum = 0x88E0;
pub const GL_STREAM_READ: GLenum = 0x88E1;

pub const GL_MAP_READ_BIT: GLbitfield = 0x0001;
pub const GL_MAP_WRITE_BIT: GLbitfield = 0x0002;
pub const GL_MAP_INVALIDATE_BUFFER_BIT: GLbitfield = 0x0008;
pub const GL_MAP_UNSYNCHRONIZED_BIT: GLbitfield = 0x0020;
pub const GL_MAP_PERSISTENT_BIT: GLbitfield = 0x0040;
pub const GL_MAP_COHERENT_BIT: GLbitfield = 0x0080;
pub const GL_DYNAMIC_STORAGE_BIT: GLbitfield = 0x0100;
pub const GL_CLIENT_STORAGE_BIT: GLbitfield = 0x0200;

pub const GL_VERTEX_SHADER: GLenum = 0x8B31;
pub const GL_FRAGMENT_SHADER: GLenum = 0x8B30;
pub const GL_COMPILE_STATUS: GLenum = 0x8B81;
pub const GL_LINK_STATUS: GLenum = 0x8B82;
pub const GL_INFO_LOG_LENGTH: GLenum = 0x8B84;

pub const GL_BLEND: GLenum = 0x0BE2;
pub const GL_CULL_FACE: GLenum = 0x0B44;
pub const GL_DEPTH_TEST: GLenum = 0x0B71;
pub const GL_SCISSOR_TEST: GLenum = 0x0C11;
pub const GL_POLYGON_OFFSET_FILL: GLenum = 0x8037;
pub const GL_LEQUAL: GLenum = 0x0203;
pub const GL_LESS: GLenum = 0x0201;
pub const GL_ALWAYS: GLenum = 0x0207;
pub const GL_SRC_ALPHA: GLenum = 0x0302;
pub const GL_ONE_MINUS_SRC_ALPHA: GLenum = 0x0303;
pub const GL_ONE: GLenum = 1;
pub const GL_ZERO: GLenum = 0;
pub const GL_BACK: GLenum = 0x0405;
pub const GL_CCW: GLenum = 0x0901;

pub const GL_FRAMEBUFFER: GLenum = 0x8D40;
pub const GL_READ_FRAMEBUFFER: GLenum = 0x8CA8;
pub const GL_DRAW_FRAMEBUFFER: GLenum = 0x8CA9;
pub const GL_DRAW_FRAMEBUFFER_BINDING: GLenum = 0x8CA6;
pub const GL_READ_FRAMEBUFFER_BINDING: GLenum = 0x8CAA;
pub const GL_COLOR_ATTACHMENT0: GLenum = 0x8CE0;
pub const GL_FRAMEBUFFER_COMPLETE: GLenum = 0x8CD5;
pub const GL_CURRENT_PROGRAM: GLenum = 0x8B8D;
pub const GL_VERTEX_ARRAY_BINDING: GLenum = 0x85B5;
pub const GL_ARRAY_BUFFER_BINDING: GLenum = 0x8894;
pub const GL_ELEMENT_ARRAY_BUFFER_BINDING: GLenum = 0x8895;
pub const GL_PIXEL_PACK_BUFFER_BINDING: GLenum = 0x88ED;
pub const GL_PIXEL_UNPACK_BUFFER_BINDING: GLenum = 0x88EF;
pub const GL_READ_BUFFER: GLenum = 0x0C02;
pub const GL_DRAW_INDIRECT_BUFFER_BINDING: GLenum = 0x8F43;
pub const GL_SHADER_STORAGE_BUFFER_BINDING: GLenum = 0x90D3;
pub const GL_UNIFORM_BUFFER_BINDING: GLenum = 0x8A28;
pub const GL_UNIFORM_BUFFER_START: GLenum = 0x8A29;
pub const GL_UNIFORM_BUFFER_SIZE: GLenum = 0x8A2A;
pub const GL_ACTIVE_TEXTURE: GLenum = 0x84E0;
pub const GL_TEXTURE_BINDING_2D: GLenum = 0x8069;
pub const GL_SAMPLER_BINDING: GLenum = 0x8919;
pub const GL_DEPTH_WRITEMASK: GLenum = 0x0B72;
pub const GL_DEPTH_FUNC: GLenum = 0x0B74;
pub const GL_BLEND_SRC_RGB: GLenum = 0x80C9;
pub const GL_BLEND_DST_RGB: GLenum = 0x80C8;
pub const GL_BLEND_SRC_ALPHA: GLenum = 0x80CB;
pub const GL_BLEND_DST_ALPHA: GLenum = 0x80CA;
pub const GL_VIEWPORT: GLenum = 0x0BA2;
pub const GL_COLOR_WRITEMASK: GLenum = 0x0C23;
pub const GL_UNPACK_ROW_LENGTH: GLenum = 0x0CF2;
pub const GL_UNPACK_SKIP_ROWS: GLenum = 0x0CF3;
pub const GL_UNPACK_SKIP_PIXELS: GLenum = 0x0CF4;
pub const GL_UNPACK_ALIGNMENT: GLenum = 0x0CF5;
pub const GL_PACK_ROW_LENGTH: GLenum = 0x0D02;
pub const GL_PACK_SKIP_ROWS: GLenum = 0x0D03;
pub const GL_PACK_SKIP_PIXELS: GLenum = 0x0D04;
pub const GL_PACK_ALIGNMENT: GLenum = 0x0D05;

pub const GL_MAJOR_VERSION: GLenum = 0x821B;
pub const GL_MINOR_VERSION: GLenum = 0x821C;

pub const GL_SYNC_GPU_COMMANDS_COMPLETE: GLenum = 0x9117;
pub const GL_SYNC_FLUSH_COMMANDS_BIT: GLbitfield = 0x0000_0001;
pub const GL_ALREADY_SIGNALED: GLenum = 0x911A;
pub const GL_TIMEOUT_EXPIRED: GLenum = 0x911B;
pub const GL_CONDITION_SATISFIED: GLenum = 0x911C;
pub const GL_WAIT_FAILED: GLenum = 0x911D;

pub const REQUIRED_FN_COUNT: usize = 66;

#[derive(Clone, Copy)]
pub struct GlApi {
    pub glGetError: unsafe extern "system" fn() -> GLenum,
    pub glGetIntegerv: unsafe extern "system" fn(GLenum, *mut GLint),
    pub glGetIntegeri_v: unsafe extern "system" fn(GLenum, GLuint, *mut GLint),
    pub glGetInteger64i_v: unsafe extern "system" fn(GLenum, GLuint, *mut i64),
    pub glGetBooleanv: unsafe extern "system" fn(GLenum, *mut GLboolean),
    pub glIsEnabled: unsafe extern "system" fn(GLenum) -> GLboolean,
    pub glEnable: unsafe extern "system" fn(GLenum),
    pub glDisable: unsafe extern "system" fn(GLenum),
    pub glDepthMask: unsafe extern "system" fn(GLboolean),
    pub glDepthFunc: unsafe extern "system" fn(GLenum),
    pub glColorMask: unsafe extern "system" fn(GLboolean, GLboolean, GLboolean, GLboolean),
    pub glBlendFuncSeparate: unsafe extern "system" fn(GLenum, GLenum, GLenum, GLenum),
    pub glPolygonOffset: unsafe extern "system" fn(GLfloat, GLfloat),
    pub glViewport: unsafe extern "system" fn(GLint, GLint, GLsizei, GLsizei),
    pub glBindFramebuffer: unsafe extern "system" fn(GLenum, GLuint),

    pub glGenVertexArrays: unsafe extern "system" fn(GLsizei, *mut GLuint),
    pub glDeleteVertexArrays: unsafe extern "system" fn(GLsizei, *const GLuint),
    pub glBindVertexArray: unsafe extern "system" fn(GLuint),

    pub glGenBuffers: unsafe extern "system" fn(GLsizei, *mut GLuint),
    pub glDeleteBuffers: unsafe extern "system" fn(GLsizei, *const GLuint),
    pub glBindBuffer: unsafe extern "system" fn(GLenum, GLuint),
    pub glBindBufferBase: unsafe extern "system" fn(GLenum, GLuint, GLuint),
    pub glBindBufferRange: unsafe extern "system" fn(GLenum, GLuint, GLuint, GLintptr, GLsizeiptr),
    pub glBufferData: unsafe extern "system" fn(GLenum, GLsizeiptr, *const c_void, GLenum),
    pub glBufferSubData: unsafe extern "system" fn(GLenum, GLintptr, GLsizeiptr, *const c_void),
    pub glCopyBufferSubData: unsafe extern "system" fn(GLenum, GLenum, GLintptr, GLintptr, GLsizeiptr),
    pub glMapBufferRange: unsafe extern "system" fn(GLenum, GLintptr, GLsizeiptr, GLbitfield) -> *mut c_void,
    pub glUnmapBuffer: unsafe extern "system" fn(GLenum) -> GLboolean,

    pub glEnableVertexAttribArray: unsafe extern "system" fn(GLuint),
    pub glVertexAttribPointer: unsafe extern "system" fn(GLuint, GLint, GLenum, GLboolean, GLsizei, *const c_void),
    pub glVertexAttribIPointer: unsafe extern "system" fn(GLuint, GLint, GLenum, GLsizei, *const c_void),
    pub glVertexAttribDivisor: unsafe extern "system" fn(GLuint, GLuint),

    pub glCreateShader: unsafe extern "system" fn(GLenum) -> GLuint,
    pub glShaderSource: unsafe extern "system" fn(GLuint, GLsizei, *const *const c_char, *const GLint),
    pub glCompileShader: unsafe extern "system" fn(GLuint),
    pub glGetShaderiv: unsafe extern "system" fn(GLuint, GLenum, *mut GLint),
    pub glGetShaderInfoLog: unsafe extern "system" fn(GLuint, GLsizei, *mut GLsizei, *mut c_char),
    pub glDeleteShader: unsafe extern "system" fn(GLuint),

    pub glCreateProgram: unsafe extern "system" fn() -> GLuint,
    pub glAttachShader: unsafe extern "system" fn(GLuint, GLuint),
    pub glLinkProgram: unsafe extern "system" fn(GLuint),
    pub glGetProgramiv: unsafe extern "system" fn(GLuint, GLenum, *mut GLint),
    pub glGetProgramInfoLog: unsafe extern "system" fn(GLuint, GLsizei, *mut GLsizei, *mut c_char),
    pub glDeleteProgram: unsafe extern "system" fn(GLuint),
    pub glUseProgram: unsafe extern "system" fn(GLuint),
    pub glGetUniformLocation: unsafe extern "system" fn(GLuint, *const c_char) -> GLint,
    pub glGetUniformBlockIndex: unsafe extern "system" fn(GLuint, *const c_char) -> GLuint,
    pub glUniformBlockBinding: unsafe extern "system" fn(GLuint, GLuint, GLuint),
    pub glUniform1i: unsafe extern "system" fn(GLint, GLint),
    pub glUniform1iv: unsafe extern "system" fn(GLint, GLsizei, *const GLint),
    pub glUniformMatrix4fv: unsafe extern "system" fn(GLint, GLsizei, GLboolean, *const GLfloat),

    pub glActiveTexture: unsafe extern "system" fn(GLenum),
    pub glBindTexture: unsafe extern "system" fn(GLenum, GLuint),
    pub glTexSubImage2D: unsafe extern "system" fn(GLenum, GLint, GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, *const c_void),
    pub glPixelStorei: unsafe extern "system" fn(GLenum, GLint),

    pub glGenSamplers: unsafe extern "system" fn(GLsizei, *mut GLuint),
    pub glDeleteSamplers: unsafe extern "system" fn(GLsizei, *const GLuint),
    pub glBindSampler: unsafe extern "system" fn(GLuint, GLuint),
    pub glSamplerParameteri: unsafe extern "system" fn(GLuint, GLenum, GLint),

    pub glFenceSync: unsafe extern "system" fn(GLenum, GLbitfield) -> GLsync,
    pub glClientWaitSync: unsafe extern "system" fn(GLsync, GLbitfield, GLuint64) -> GLenum,
    pub glDeleteSync: unsafe extern "system" fn(GLsync),

    pub glDrawElementsInstancedBaseVertex: unsafe extern "system" fn(GLenum, GLsizei, GLenum, *const c_void, GLsizei, GLint),

    pub glDrawElementsInstancedBaseVertexBaseInstance:
        Option<unsafe extern "system" fn(GLenum, GLsizei, GLenum, *const c_void, GLsizei, GLint, GLuint)>,
    pub glMultiDrawElementsIndirect:
        Option<unsafe extern "system" fn(GLenum, GLenum, *const c_void, GLsizei, GLsizei)>,
    pub glBufferStorage:
        Option<unsafe extern "system" fn(GLenum, GLsizeiptr, *const c_void, GLbitfield)>,
    pub glGetFloatv: Option<unsafe extern "system" fn(GLenum, *mut GLfloat)>,

    // Optional OpenGL 3.0+ functions used by GPU NV12 async PBO replay capture (slots 67..=79)
    pub glGenFramebuffers: Option<unsafe extern "system" fn(GLsizei, *mut GLuint)>,
    pub glDeleteFramebuffers: Option<unsafe extern "system" fn(GLsizei, *const GLuint)>,
    pub glFramebufferTexture2D: Option<unsafe extern "system" fn(GLenum, GLenum, GLenum, GLuint, GLint)>,
    pub glCheckFramebufferStatus: Option<unsafe extern "system" fn(GLenum) -> GLenum>,
    pub glGenTextures: Option<unsafe extern "system" fn(GLsizei, *mut GLuint)>,
    pub glDeleteTextures: Option<unsafe extern "system" fn(GLsizei, *const GLuint)>,
    pub glTexImage2D: Option<unsafe extern "system" fn(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, *const c_void)>,
    pub glTexParameteri: Option<unsafe extern "system" fn(GLenum, GLenum, GLint)>,
    pub glDrawArrays: Option<unsafe extern "system" fn(GLenum, GLint, GLsizei)>,
    pub glReadBuffer: Option<unsafe extern "system" fn(GLenum)>,
    pub glReadPixels: Option<unsafe extern "system" fn(GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, *mut c_void)>,
    pub glUniform2f: Option<unsafe extern "system" fn(GLint, GLfloat, GLfloat)>,
    pub glDrawBuffers: Option<unsafe extern "system" fn(GLsizei, *const GLenum)>,

    gl_major: GLint,
    gl_minor: GLint,
}

unsafe impl Send for GlApi {}
unsafe impl Sync for GlApi {}

#[inline]
fn is_valid_proc_ptr(raw: i64) -> bool {
    // Reject NULL and non-zero Windows wglGetProcAddress failure sentinels (1, 2, 3, -1).
    if matches!(raw, 0 | 1 | 2 | 3 | -1 | 0xFFFF_FFFF) {
        return false;
    }
    let p = raw as usize;
    p != 0 && p != usize::MAX
}

impl GlApi {
    #[allow(clippy::missing_transmute_annotations)]
    pub unsafe fn from_ptrs(ptrs: &[i64]) -> Option<Self> {
        if ptrs.len() < REQUIRED_FN_COUNT {
            return None;
        }
        macro_rules! req {
            ($idx:expr) => {{
                let raw = ptrs[$idx];
                if !is_valid_proc_ptr(raw) {
                    return None;
                }
                std::mem::transmute(raw as usize)
            }};
        }
        macro_rules! opt {
            ($idx:expr) => {{
                let raw = ptrs.get($idx).copied().unwrap_or(0);
                if is_valid_proc_ptr(raw) {
                    Some(std::mem::transmute(raw as usize))
                } else {
                    None
                }
            }};
        }

        let glGetError: unsafe extern "system" fn() -> GLenum = req!(0);
        let glGetIntegerv: unsafe extern "system" fn(GLenum, *mut GLint) = req!(1);
        for &raw in &ptrs[2..63] {
            if !is_valid_proc_ptr(raw) {
                return None;
            }
        }

        // Verify the active OpenGL context version instead of trusting non-null
        // context-independent GLX/EGL dispatch trampolines (e.g. libglvnd).
        for _ in 0..16 {
            if glGetError() == GL_NO_ERROR {
                break;
            }
        }
        let mut gl_major: GLint = 0;
        let mut gl_minor: GLint = 0;
        glGetIntegerv(GL_MAJOR_VERSION, &mut gl_major);
        glGetIntegerv(GL_MINOR_VERSION, &mut gl_minor);
        if glGetError() != GL_NO_ERROR || gl_minor < 0 || (gl_major, gl_minor) < (3, 2) {
            return None;
        }

        let has_gl_4_2 = (gl_major, gl_minor) >= (4, 2);
        let has_gl_4_3 = (gl_major, gl_minor) >= (4, 3);
        let has_gl_4_4 = (gl_major, gl_minor) >= (4, 4);

        Some(Self {
            glGetError,
            glGetIntegerv,
            glGetIntegeri_v: req!(2),
            glGetInteger64i_v: req!(3),
            glGetBooleanv: req!(4),
            glIsEnabled: req!(5),
            glEnable: req!(6),
            glDisable: req!(7),
            glDepthMask: req!(8),
            glDepthFunc: req!(9),
            glColorMask: req!(10),
            glBlendFuncSeparate: req!(11),
            glPolygonOffset: req!(12),
            glViewport: req!(13),
            glBindFramebuffer: req!(14),
            glGenVertexArrays: req!(15),
            glDeleteVertexArrays: req!(16),
            glBindVertexArray: req!(17),
            glGenBuffers: req!(18),
            glDeleteBuffers: req!(19),
            glBindBuffer: req!(20),
            glBindBufferBase: req!(21),
            glBindBufferRange: req!(22),
            glBufferData: req!(23),
            glBufferSubData: req!(24),
            glCopyBufferSubData: req!(25),
            glMapBufferRange: req!(26),
            glUnmapBuffer: req!(27),
            glEnableVertexAttribArray: req!(28),
            glVertexAttribPointer: req!(29),
            glVertexAttribIPointer: req!(30),
            glVertexAttribDivisor: req!(31),
            glCreateShader: req!(32),
            glShaderSource: req!(33),
            glCompileShader: req!(34),
            glGetShaderiv: req!(35),
            glGetShaderInfoLog: req!(36),
            glDeleteShader: req!(37),
            glCreateProgram: req!(38),
            glAttachShader: req!(39),
            glLinkProgram: req!(40),
            glGetProgramiv: req!(41),
            glGetProgramInfoLog: req!(42),
            glDeleteProgram: req!(43),
            glUseProgram: req!(44),
            glGetUniformLocation: req!(45),
            glGetUniformBlockIndex: req!(46),
            glUniformBlockBinding: req!(47),
            glUniform1i: req!(48),
            glUniform1iv: req!(49),
            glUniformMatrix4fv: req!(50),
            glActiveTexture: req!(51),
            glBindTexture: req!(52),
            glTexSubImage2D: req!(53),
            glPixelStorei: req!(54),
            glGenSamplers: req!(55),
            glDeleteSamplers: req!(56),
            glBindSampler: req!(57),
            glSamplerParameteri: req!(58),
            glFenceSync: req!(59),
            glClientWaitSync: req!(60),
            glDeleteSync: req!(61),
            glDrawElementsInstancedBaseVertex: req!(62),
            glDrawElementsInstancedBaseVertexBaseInstance: if has_gl_4_2 { opt!(63) } else { None },
            glMultiDrawElementsIndirect: if has_gl_4_3 { opt!(64) } else { None },
            glBufferStorage: if has_gl_4_4 { opt!(65) } else { None },
            glGetFloatv: opt!(66),
            glGenFramebuffers: opt!(67),
            glDeleteFramebuffers: opt!(68),
            glFramebufferTexture2D: opt!(69),
            glCheckFramebufferStatus: opt!(70),
            glGenTextures: opt!(71),
            glDeleteTextures: opt!(72),
            glTexImage2D: opt!(73),
            glTexParameteri: opt!(74),
            glDrawArrays: opt!(75),
            glReadBuffer: opt!(76),
            glReadPixels: opt!(77),
            glUniform2f: opt!(78),
            glDrawBuffers: opt!(79),
            gl_major,
            gl_minor,
        })
    }

    #[inline]
    pub fn supports_persistent_ssbo_mdi(&self) -> bool {
        (self.gl_major, self.gl_minor) >= (4, 4)
            && self.glBufferStorage.is_some()
            && self.glMultiDrawElementsIndirect.is_some()
            && self.glDrawElementsInstancedBaseVertexBaseInstance.is_some()
    }

    #[inline]
    pub fn supports_replay_capture(&self) -> bool {
        self.glGenFramebuffers.is_some()
            && self.glDeleteFramebuffers.is_some()
            && self.glFramebufferTexture2D.is_some()
            && self.glCheckFramebufferStatus.is_some()
            && self.glGenTextures.is_some()
            && self.glDeleteTextures.is_some()
            && self.glTexImage2D.is_some()
            && self.glTexParameteri.is_some()
            && self.glDrawArrays.is_some()
            && self.glReadBuffer.is_some()
            && self.glReadPixels.is_some()
            && self.glUniform2f.is_some()
            && self.glDrawBuffers.is_some()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::Cell;

    thread_local! {
        static MOCK_GL_STATE: Cell<(GLint, GLint, GLenum)> = const { Cell::new((4, 6, GL_NO_ERROR)) };
    }

    unsafe extern "system" fn mock_get_error() -> GLenum {
        MOCK_GL_STATE.with(|s| s.get().2)
    }

    unsafe extern "system" fn mock_get_integerv(pname: GLenum, out: *mut GLint) {
        let (maj, min, _) = MOCK_GL_STATE.with(Cell::get);
        match pname {
            GL_MAJOR_VERSION => *out = maj,
            GL_MINOR_VERSION => *out = min,
            _ => {}
        }
    }

    unsafe extern "system" fn dummy_proc() {}

    fn make_valid_ptrs() -> [i64; REQUIRED_FN_COUNT] {
        let mut ptrs = [dummy_proc as *const () as usize as i64; REQUIRED_FN_COUNT];
        ptrs[0] = mock_get_error as *const () as usize as i64;
        ptrs[1] = mock_get_integerv as *const () as usize as i64;
        ptrs
    }

    #[test]
    fn rejects_wgl_error_sentinels_in_required_and_optional_slots() {
        MOCK_GL_STATE.with(|s| s.set((4, 6, GL_NO_ERROR)));
        for sentinel in [0i64, 1, 2, 3, -1, 0xFFFF_FFFF] {
            let mut req_ptrs = make_valid_ptrs();
            req_ptrs[10] = sentinel;
            assert!(unsafe { GlApi::from_ptrs(&req_ptrs) }.is_none());

            let mut opt_ptrs = make_valid_ptrs();
            opt_ptrs[65] = sentinel;
            let api = unsafe { GlApi::from_ptrs(&opt_ptrs) }.expect("GL 4.6 should init");
            assert!(api.glBufferStorage.is_none());
            assert!(!api.supports_persistent_ssbo_mdi());
        }
    }

    #[test]
    fn gates_optional_gl4_features_by_context_version() {
        let ptrs = make_valid_ptrs();

        MOCK_GL_STATE.with(|s| s.set((3, 1, GL_NO_ERROR)));
        assert!(unsafe { GlApi::from_ptrs(&ptrs) }.is_none());

        MOCK_GL_STATE.with(|s| s.set((4, 6, 0x0500)));
        assert!(unsafe { GlApi::from_ptrs(&ptrs) }.is_none());

        MOCK_GL_STATE.with(|s| s.set((3, 2, GL_NO_ERROR)));
        let gl32 = unsafe { GlApi::from_ptrs(&ptrs) }.expect("GL 3.2 should init for PBO fallback");
        assert!(gl32.glDrawElementsInstancedBaseVertexBaseInstance.is_none());
        assert!(gl32.glMultiDrawElementsIndirect.is_none());
        assert!(gl32.glBufferStorage.is_none());
        assert!(!gl32.supports_persistent_ssbo_mdi());

        MOCK_GL_STATE.with(|s| s.set((4, 3, GL_NO_ERROR)));
        let gl43 = unsafe { GlApi::from_ptrs(&ptrs) }.expect("GL 4.3 should init");
        assert!(gl43.glDrawElementsInstancedBaseVertexBaseInstance.is_some());
        assert!(gl43.glMultiDrawElementsIndirect.is_some());
        assert!(gl43.glBufferStorage.is_none());
        assert!(!gl43.supports_persistent_ssbo_mdi());

        MOCK_GL_STATE.with(|s| s.set((4, 4, GL_NO_ERROR)));
        let gl44 = unsafe { GlApi::from_ptrs(&ptrs) }.expect("GL 4.4 should init");
        assert!(gl44.glDrawElementsInstancedBaseVertexBaseInstance.is_some());
        assert!(gl44.glMultiDrawElementsIndirect.is_some());
        assert!(gl44.glBufferStorage.is_some());
        assert!(gl44.supports_persistent_ssbo_mdi());
    }

    #[test]
    fn loads_optional_gl_get_floatv_preserving_legacy_abi_and_rejecting_sentinels() {
        MOCK_GL_STATE.with(|s| s.set((3, 2, GL_NO_ERROR)));
        let legacy_ptrs = make_valid_ptrs();
        let legacy_api =
            unsafe { GlApi::from_ptrs(&legacy_ptrs) }.expect("legacy 66-slot slice should init");
        assert!(legacy_api.glGetFloatv.is_none());

        let mut extended_ptrs = [dummy_proc as *const () as usize as i64; REQUIRED_FN_COUNT + 1];
        extended_ptrs[..REQUIRED_FN_COUNT].copy_from_slice(&legacy_ptrs);
        let extended_api =
            unsafe { GlApi::from_ptrs(&extended_ptrs) }.expect("67-slot slice should init");
        assert!(extended_api.glGetFloatv.is_some());

        MOCK_GL_STATE.with(|s| s.set((4, 6, GL_NO_ERROR)));
        for sentinel in [0i64, 1, 2, 3, -1, 0xFFFF_FFFF] {
            let mut sentinel_ptrs = extended_ptrs;
            sentinel_ptrs[66] = sentinel;
            let api = unsafe { GlApi::from_ptrs(&sentinel_ptrs) }
                .expect("invalid optional glGetFloatv should not fail init");
            assert!(api.glGetFloatv.is_none());
        }
    }
}
