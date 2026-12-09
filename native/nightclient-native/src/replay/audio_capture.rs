use parking_lot::Mutex;
use std::collections::VecDeque;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread::{self, JoinHandle};

pub struct PcmChunk {
    pub samples: Vec<i16>, // interleaved stereo 48 kHz
    pub pts_us: i64,
}

/// Captures audio EXCLUSIVELY from the current Minecraft JVM process (no Discord/browser bleed!).
///   - Windows: WASAPI Process Loopback (`AUDIOCLIENT_PROCESS_LOOPBACK_PARAMS` on `GetCurrentProcessId`)
///   - Linux:   PulseAudio / PipeWire-Pulse `pa_stream_set_monitor_stream` filtered by `application.process.id == getpid()`
///   - macOS:   CoreAudio Process Tap (`AudioHardwareCreateProcessTap` on macOS 14.2+)
pub struct GameAudioCapture {
    stop: Arc<AtomicBool>,
    active: Arc<AtomicBool>,
    queue: Arc<Mutex<VecDeque<PcmChunk>>>,
    thread: Option<JoinHandle<()>>,
}

impl GameAudioCapture {
    pub fn start(start_instant: std::time::Instant, gain: f32) -> Self {
        let stop = Arc::new(AtomicBool::new(false));
        let active = Arc::new(AtomicBool::new(false));
        let queue = Arc::new(Mutex::new(VecDeque::with_capacity(64)));

        let stop_t = Arc::clone(&stop);
        let active_t = Arc::clone(&active);
        let queue_t = Arc::clone(&queue);

        let handle = thread::Builder::new()
            .name("nightclient-replay-audio".to_string())
            .spawn(move || {
                #[cfg(target_os = "linux")]
                linux_audio::run(stop_t, active_t, queue_t, start_instant, gain);

                #[cfg(target_os = "windows")]
                windows_audio::run(stop_t, active_t, queue_t, start_instant, gain);

                #[cfg(target_os = "macos")]
                macos_audio::run(stop_t, active_t, queue_t, start_instant, gain);
            })
            .ok();

        Self {
            stop,
            active,
            queue,
            thread: handle,
        }
    }

    pub fn is_active(&self) -> bool {
        self.active.load(Ordering::Relaxed)
    }

    pub fn drain(&self, out: &mut Vec<PcmChunk>) {
        let mut q = self.queue.lock();
        while let Some(chunk) = q.pop_front() {
            out.push(chunk);
        }
    }
}

impl Drop for GameAudioCapture {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Relaxed);
        if let Some(h) = self.thread.take() {
            let _ = h.join();
        }
    }
}

#[cfg(any(target_os = "linux", target_os = "windows", target_os = "macos"))]
#[inline]
fn apply_gain_i16(samples: &mut [i16], gain: f32) {
    if (gain - 1.0).abs() < 0.005 {
        return;
    }
    for s in samples.iter_mut() {
        let v = (*s as f32) * gain;
        *s = v.clamp(i16::MIN as f32, i16::MAX as f32) as i16;
    }
}

#[cfg(any(target_os = "linux", target_os = "windows", target_os = "macos"))]
fn push_chunk(queue: &Arc<Mutex<VecDeque<PcmChunk>>>, samples: Vec<i16>, pts_us: i64) {
    let mut q = queue.lock();
    while q.len() >= 128 {
        q.pop_front();
    }
    q.push_back(PcmChunk { samples, pts_us });
}

// ==================== LINUX: PULSEAUDIO / PIPEWIRE-PULSE PER-PID MONITOR ====================
#[cfg(target_os = "linux")]
mod linux_audio {
    use super::*;
    use std::ffi::{CStr, CString, c_char, c_int, c_uint, c_void};
    use std::ptr;
    use std::time::{Duration, Instant};

    #[repr(C)]
    struct PaSampleSpec {
        format: c_int, // PA_SAMPLE_S16LE = 3
        rate: u32,
        channels: u8,
    }

    #[repr(C)]
    struct PaBufferAttr {
        maxlength: u32,
        tlength: u32,
        prebuf: u32,
        minreq: u32,
        fragsize: u32,
    }

    #[repr(C)]
    struct PaChannelMap {
        channels: u8,
        map: [c_int; 32],
    }

    #[repr(C)]
    struct PaCVolume {
        channels: u8,
        values: [u32; 32],
    }

    #[repr(C)]
    struct PaClientInfo {
        index: u32,
        name: *const c_char,
        owner_module: u32,
        driver: *const c_char,
        proplist: *mut c_void,
    }

    #[repr(C)]
    struct PaSinkInputInfo {
        index: u32,
        name: *const c_char,
        owner_module: u32,
        client: u32,
        sink: u32,
        sample_spec: PaSampleSpec,
        channel_map: PaChannelMap,
        volume: PaCVolume,
        buffer_usec: u64,
        sink_usec: u64,
        resample_method: *const c_char,
        driver: *const c_char,
        mute: c_int,
        proplist: *mut c_void,
        corked: c_int,
        has_volume: c_int,
        volume_writable: c_int,
        format: *mut c_void,
    }

    const PA_SAMPLE_S16LE: c_int = 3;
    const PA_CONTEXT_READY: c_int = 4;
    const PA_CONTEXT_FAILED: c_int = 5;
    const PA_CONTEXT_TERMINATED: c_int = 6;
    const PA_STREAM_READY: c_int = 2;
    const PA_STREAM_FAILED: c_int = 3;
    const PA_STREAM_TERMINATED: c_int = 4;
    const PA_STREAM_ADJUST_LATENCY: c_uint = 0x2000;
    const PA_INVALID_INDEX: u32 = u32::MAX;

    struct PulseLib {
        handle: *mut c_void,
        ml_new: unsafe extern "C" fn() -> *mut c_void,
        ml_free: unsafe extern "C" fn(*mut c_void),
        ml_start: unsafe extern "C" fn(*mut c_void) -> c_int,
        ml_stop: unsafe extern "C" fn(*mut c_void),
        ml_lock: unsafe extern "C" fn(*mut c_void),
        ml_unlock: unsafe extern "C" fn(*mut c_void),
        ml_wait: unsafe extern "C" fn(*mut c_void),
        ml_signal: unsafe extern "C" fn(*mut c_void, c_int),
        ml_get_api: unsafe extern "C" fn(*mut c_void) -> *mut c_void,
        ctx_new: unsafe extern "C" fn(*mut c_void, *const c_char) -> *mut c_void,
        ctx_unref: unsafe extern "C" fn(*mut c_void),
        ctx_connect: unsafe extern "C" fn(*mut c_void, *const c_char, c_int, *const c_void) -> c_int,
        ctx_disconnect: unsafe extern "C" fn(*mut c_void),
        ctx_get_state: unsafe extern "C" fn(*mut c_void) -> c_int,
        ctx_set_state_cb: unsafe extern "C" fn(
            *mut c_void,
            Option<unsafe extern "C" fn(*mut c_void, *mut c_void)>,
            *mut c_void,
        ),
        ctx_get_client_list: unsafe extern "C" fn(
            *mut c_void,
            unsafe extern "C" fn(*mut c_void, *const PaClientInfo, c_int, *mut c_void),
            *mut c_void,
        ) -> *mut c_void,
        ctx_get_sink_input_list: unsafe extern "C" fn(
            *mut c_void,
            unsafe extern "C" fn(*mut c_void, *const PaSinkInputInfo, c_int, *mut c_void),
            *mut c_void,
        ) -> *mut c_void,
        op_get_state: unsafe extern "C" fn(*mut c_void) -> c_int,
        op_cancel: unsafe extern "C" fn(*mut c_void),
        op_unref: unsafe extern "C" fn(*mut c_void),
        proplist_gets: unsafe extern "C" fn(*const c_void, *const c_char) -> *const c_char,
        stream_new: unsafe extern "C" fn(*mut c_void, *const c_char, *const PaSampleSpec, *const c_void) -> *mut c_void,
        stream_unref: unsafe extern "C" fn(*mut c_void),
        stream_disconnect: unsafe extern "C" fn(*mut c_void) -> c_int,
        stream_get_state: unsafe extern "C" fn(*mut c_void) -> c_int,
        stream_set_state_cb: unsafe extern "C" fn(
            *mut c_void,
            Option<unsafe extern "C" fn(*mut c_void, *mut c_void)>,
            *mut c_void,
        ),
        stream_set_monitor_stream: unsafe extern "C" fn(*mut c_void, u32) -> c_int,
        stream_connect_record: unsafe extern "C" fn(
            *mut c_void,
            *const c_char,
            *const PaBufferAttr,
            c_uint,
        ) -> c_int,
        stream_peek: unsafe extern "C" fn(*mut c_void, *mut *const c_void, *mut usize) -> c_int,
        stream_drop: unsafe extern "C" fn(*mut c_void) -> c_int,
    }

    impl PulseLib {
        #[allow(clippy::missing_transmute_annotations)]
        unsafe fn load() -> Option<Self> {
            let mut handle = ptr::null_mut();
            for name in ["libpulse.so.0", "libpulse.so"] {
                let cname = CString::new(name).ok()?;
                handle = libc::dlopen(cname.as_ptr(), libc::RTLD_LAZY | libc::RTLD_LOCAL);
                if !handle.is_null() {
                    break;
                }
            }
            if handle.is_null() {
                return None;
            }
            macro_rules! sym {
                ($n:expr) => {{
                    let cs = CString::new($n).ok()?;
                    let p = libc::dlsym(handle, cs.as_ptr());
                    if p.is_null() {
                        libc::dlclose(handle);
                        return None;
                    }
                    std::mem::transmute(p)
                }};
            }
            Some(Self {
                handle,
                ml_new: sym!("pa_threaded_mainloop_new"),
                ml_free: sym!("pa_threaded_mainloop_free"),
                ml_start: sym!("pa_threaded_mainloop_start"),
                ml_stop: sym!("pa_threaded_mainloop_stop"),
                ml_lock: sym!("pa_threaded_mainloop_lock"),
                ml_unlock: sym!("pa_threaded_mainloop_unlock"),
                ml_wait: sym!("pa_threaded_mainloop_wait"),
                ml_signal: sym!("pa_threaded_mainloop_signal"),
                ml_get_api: sym!("pa_threaded_mainloop_get_api"),
                ctx_new: sym!("pa_context_new"),
                ctx_unref: sym!("pa_context_unref"),
                ctx_connect: sym!("pa_context_connect"),
                ctx_disconnect: sym!("pa_context_disconnect"),
                ctx_get_state: sym!("pa_context_get_state"),
                ctx_set_state_cb: sym!("pa_context_set_state_callback"),
                ctx_get_client_list: sym!("pa_context_get_client_info_list"),
                ctx_get_sink_input_list: sym!("pa_context_get_sink_input_info_list"),
                op_get_state: sym!("pa_operation_get_state"),
                op_cancel: sym!("pa_operation_cancel"),
                op_unref: sym!("pa_operation_unref"),
                proplist_gets: sym!("pa_proplist_gets"),
                stream_new: sym!("pa_stream_new"),
                stream_unref: sym!("pa_stream_unref"),
                stream_disconnect: sym!("pa_stream_disconnect"),
                stream_get_state: sym!("pa_stream_get_state"),
                stream_set_state_cb: sym!("pa_stream_set_state_callback"),
                stream_set_monitor_stream: sym!("pa_stream_set_monitor_stream"),
                stream_connect_record: sym!("pa_stream_connect_record"),
                stream_peek: sym!("pa_stream_peek"),
                stream_drop: sym!("pa_stream_drop"),
            })
        }
    }

    impl Drop for PulseLib {
        fn drop(&mut self) {
            unsafe {
                if !self.handle.is_null() {
                    libc::dlclose(self.handle);
                }
            }
        }
    }

    struct SignalCtx {
        ml: *mut c_void,
        signal: unsafe extern "C" fn(*mut c_void, c_int),
    }

    unsafe extern "C" fn ctx_state_cb(_ctx: *mut c_void, ud: *mut c_void) {
        let s = &*(ud as *const SignalCtx);
        (s.signal)(s.ml, 0);
    }

    struct ClientSearch {
        target_pid: String,
        matching_clients: Vec<u32>,
        proplist_gets: unsafe extern "C" fn(*const c_void, *const c_char) -> *const c_char,
        ml: *mut c_void,
        signal: unsafe extern "C" fn(*mut c_void, c_int),
    }

    unsafe extern "C" fn client_info_cb(
        _ctx: *mut c_void,
        info: *const PaClientInfo,
        eol: c_int,
        ud: *mut c_void,
    ) {
        let search = &mut *(ud as *mut ClientSearch);
        if eol != 0 || info.is_null() {
            (search.signal)(search.ml, 0);
            return;
        }
        let inf = &*info;
        if !inf.proplist.is_null() {
            for key in [b"application.process.id\0".as_slice(), b"pipewire.sec.pid\0".as_slice()] {
                let val = (search.proplist_gets)(inf.proplist, key.as_ptr() as *const c_char);
                if !val.is_null() {
                    if let Ok(pid_str) = CStr::from_ptr(val).to_str() {
                        if pid_str == search.target_pid {
                            search.matching_clients.push(inf.index);
                            break;
                        }
                    }
                }
            }
        }
    }

    struct SinkInputSearch {
        target_pid: String,
        matching_clients: Vec<u32>,
        found_idx: u32,
        found_corked: bool,
        proplist_gets: unsafe extern "C" fn(*const c_void, *const c_char) -> *const c_char,
        ml: *mut c_void,
        signal: unsafe extern "C" fn(*mut c_void, c_int),
    }

    unsafe extern "C" fn sink_input_cb(
        _ctx: *mut c_void,
        info: *const PaSinkInputInfo,
        eol: c_int,
        ud: *mut c_void,
    ) {
        let search = &mut *(ud as *mut SinkInputSearch);
        if eol != 0 || info.is_null() {
            (search.signal)(search.ml, 0);
            return;
        }
        let inf = &*info;
        let mut matched = search.matching_clients.contains(&inf.client);
        if !matched && !inf.proplist.is_null() {
            for key in [b"application.process.id\0".as_slice(), b"pipewire.sec.pid\0".as_slice()] {
                let val = (search.proplist_gets)(inf.proplist, key.as_ptr() as *const c_char);
                if !val.is_null() {
                    if let Ok(pid_str) = CStr::from_ptr(val).to_str() {
                        if pid_str == search.target_pid {
                            matched = true;
                            break;
                        }
                    }
                }
            }
        }
        if matched {
            let is_corked = inf.corked != 0;
            // Prefer an uncorked stream; among uncorked streams keep the earliest (main OpenAL) index
            let should_take = search.found_idx == PA_INVALID_INDEX
                || (search.found_corked && !is_corked)
                || (search.found_corked == is_corked && inf.index < search.found_idx);
            if should_take {
                search.found_idx = inf.index;
                search.found_corked = is_corked;
            }
        }
    }

    unsafe fn wait_operation_bounded(
        pa: &PulseLib,
        ml: *mut c_void,
        op: *mut c_void,
        stop: &AtomicBool,
    ) {
        if op.is_null() {
            return;
        }
        for _ in 0..80 {
            if (pa.op_get_state)(op) != 0 || stop.load(Ordering::Relaxed) {
                break;
            }
            (pa.ml_unlock)(ml);
            thread::sleep(Duration::from_millis(5));
            (pa.ml_lock)(ml);
        }
        if (pa.op_get_state)(op) == 0 {
            (pa.op_cancel)(op);
        }
        (pa.op_unref)(op);
    }

    pub fn run(
        stop: Arc<AtomicBool>,
        active: Arc<AtomicBool>,
        queue: Arc<Mutex<VecDeque<PcmChunk>>>,
        start_instant: Instant,
        gain: f32,
    ) {
        let Some(pa) = (unsafe { PulseLib::load() }) else {
            return;
        };

        unsafe {
            let ml = (pa.ml_new)();
            if ml.is_null() {
                return;
            }
            let api = (pa.ml_get_api)(ml);
            let app_name = CString::new("NightClient Replay").unwrap();
            let ctx = (pa.ctx_new)(api, app_name.as_ptr());
            if ctx.is_null() {
                (pa.ml_free)(ml);
                return;
            }

            let sig = SignalCtx {
                ml,
                signal: pa.ml_signal,
            };
            (pa.ctx_set_state_cb)(ctx, Some(ctx_state_cb), &sig as *const _ as *mut c_void);

            if (pa.ml_start)(ml) != 0 {
                (pa.ctx_unref)(ctx);
                (pa.ml_free)(ml);
                return;
            }

            (pa.ml_lock)(ml);
            if (pa.ctx_connect)(ctx, ptr::null(), 0, ptr::null()) != 0 {
                (pa.ml_unlock)(ml);
                (pa.ml_stop)(ml);
                (pa.ctx_unref)(ctx);
                (pa.ml_free)(ml);
                return;
            }

            let mut ready = false;
            for _ in 0..100 {
                let st = (pa.ctx_get_state)(ctx);
                if st == PA_CONTEXT_READY {
                    ready = true;
                    break;
                }
                if st == PA_CONTEXT_FAILED || st == PA_CONTEXT_TERMINATED || stop.load(Ordering::Relaxed) {
                    break;
                }
                (pa.ml_unlock)(ml);
                thread::sleep(Duration::from_millis(20));
                (pa.ml_lock)(ml);
            }

            if !ready {
                (pa.ctx_disconnect)(ctx);
                (pa.ml_unlock)(ml);
                (pa.ml_stop)(ml);
                (pa.ctx_unref)(ctx);
                (pa.ml_free)(ml);
                return;
            }

            let my_pid = std::process::id().to_string();
            let mut stream: *mut c_void = ptr::null_mut();
            let mut attached_idx: u32 = PA_INVALID_INDEX;
            let mut last_probe = Instant::now() - Duration::from_secs(5);
            let mut next_silence_pts_us: i64 = start_instant.elapsed().as_micros() as i64;
            let mut carry = [0u8; 4];
            let mut carry_len = 0usize;

            while !stop.load(Ordering::Relaxed) {
                if (pa.ctx_get_state)(ctx) != PA_CONTEXT_READY {
                    break;
                }

                // Periodically probe for Minecraft's OpenAL sink-input matching our exact PID
                let need_attach = stream.is_null()
                    || matches!(
                        (pa.stream_get_state)(stream),
                        PA_STREAM_FAILED | PA_STREAM_TERMINATED
                    );

                if need_attach && last_probe.elapsed() >= Duration::from_millis(500) {
                    last_probe = Instant::now();
                    if !stream.is_null() {
                        (pa.stream_disconnect)(stream);
                        (pa.stream_unref)(stream);
                        stream = ptr::null_mut();
                        attached_idx = PA_INVALID_INDEX;
                        active.store(false, Ordering::Relaxed);
                    }

                    // Step 1: Resolve all PulseAudio / PipeWire client IDs belonging to our exact JVM PID.
                    // (On PipeWire, OpenAL-Soft sets `application.process.id` on the Client, not the SinkInput!)
                    let mut csearch = ClientSearch {
                        target_pid: my_pid.clone(),
                        matching_clients: Vec::new(),
                        proplist_gets: pa.proplist_gets,
                        ml,
                        signal: pa.ml_signal,
                    };
                    let cop = (pa.ctx_get_client_list)(
                        ctx,
                        client_info_cb,
                        &mut csearch as *mut _ as *mut c_void,
                    );
                    wait_operation_bounded(&pa, ml, cop, &stop);

                    // Step 2: Find the active SinkInput matching either our PID directly or one of our Clients
                    let mut search = SinkInputSearch {
                        target_pid: my_pid.clone(),
                        matching_clients: csearch.matching_clients,
                        found_idx: PA_INVALID_INDEX,
                        found_corked: true,
                        proplist_gets: pa.proplist_gets,
                        ml,
                        signal: pa.ml_signal,
                    };
                    let op = (pa.ctx_get_sink_input_list)(
                        ctx,
                        sink_input_cb,
                        &mut search as *mut _ as *mut c_void,
                    );
                    wait_operation_bounded(&pa, ml, op, &stop);

                    if search.found_idx != PA_INVALID_INDEX {
                        let ss = PaSampleSpec {
                            format: PA_SAMPLE_S16LE,
                            rate: 48_000,
                            channels: 2,
                        };
                        let sname = CString::new("NightClient Game Audio").unwrap();
                        let s = (pa.stream_new)(ctx, sname.as_ptr(), &ss, ptr::null());
                        if !s.is_null() {
                            (pa.stream_set_state_cb)(s, Some(ctx_state_cb), &sig as *const _ as *mut c_void);
                            let mon_ok = (pa.stream_set_monitor_stream)(s, search.found_idx) == 0;
                            let attr = PaBufferAttr {
                                maxlength: u32::MAX,
                                tlength: u32::MAX,
                                prebuf: u32::MAX,
                                minreq: u32::MAX,
                                fragsize: 960 * 4, // 20 ms stereo s16le
                            };
                            if mon_ok
                                && (pa.stream_connect_record)(
                                    s,
                                    ptr::null(),
                                    &attr,
                                    PA_STREAM_ADJUST_LATENCY,
                                ) == 0
                            {
                                let mut s_ready = false;
                                for _ in 0..50 {
                                    let st = (pa.stream_get_state)(s);
                                    if st == PA_STREAM_READY {
                                        s_ready = true;
                                        break;
                                    }
                                    if st == PA_STREAM_FAILED || st == PA_STREAM_TERMINATED {
                                        break;
                                    }
                                    (pa.ml_unlock)(ml);
                                    thread::sleep(Duration::from_millis(10));
                                    (pa.ml_lock)(ml);
                                }
                                if s_ready {
                                    stream = s;
                                    attached_idx = search.found_idx;
                                    carry_len = 0;
                                    active.store(true, Ordering::Relaxed);
                                } else {
                                    (pa.stream_disconnect)(s);
                                    (pa.stream_unref)(s);
                                }
                            } else {
                                (pa.stream_unref)(s);
                            }
                        }
                    }
                }

                let mut read_any = false;
                if !stream.is_null() && (pa.stream_get_state)(stream) == PA_STREAM_READY {
                    loop {
                        let mut data_ptr: *const c_void = ptr::null();
                        let mut nbytes: usize = 0;
                        if (pa.stream_peek)(stream, &mut data_ptr, &mut nbytes) != 0 || nbytes == 0 {
                            break;
                        }
                        let effective_bytes = if data_ptr.is_null() {
                            nbytes.min(48_000 * 4)
                        } else {
                            nbytes
                        };
                        let total = carry_len + effective_bytes;
                        let usable = total & !3;
                        let sample_count = usable / 2;
                        let mut pcm = vec![0i16; sample_count];
                        if !data_ptr.is_null() {
                            let src = std::slice::from_raw_parts(data_ptr as *const u8, nbytes);
                            if usable > 0 {
                                let dst = std::slice::from_raw_parts_mut(pcm.as_mut_ptr() as *mut u8, usable);
                                dst[..carry_len].copy_from_slice(&carry[..carry_len]);
                                let from_src = usable - carry_len;
                                dst[carry_len..usable].copy_from_slice(&src[..from_src]);
                                let rem = nbytes - from_src;
                                carry[..rem].copy_from_slice(&src[from_src..]);
                                carry_len = rem;
                            } else {
                                carry[carry_len..total].copy_from_slice(src);
                                carry_len = total;
                            }
                        } else {
                            carry_len = 0;
                        }
                        (pa.stream_drop)(stream);
                        if !pcm.is_empty() {
                            apply_gain_i16(&mut pcm, gain);
                            let pts_us = start_instant.elapsed().as_micros() as i64;
                            next_silence_pts_us = pts_us + 20_000;
                            push_chunk(&queue, pcm, pts_us);
                            read_any = true;
                        }
                    }
                } else {
                    // Emit timed silence while waiting for game audio stream so A/V clock stays continuous
                    let now_us = start_instant.elapsed().as_micros() as i64;
                    if now_us >= next_silence_pts_us {
                        push_chunk(&queue, vec![0i16; 960 * 2], next_silence_pts_us);
                        next_silence_pts_us = now_us + 20_000;
                    }
                }

                let _ = attached_idx;
                (pa.ml_unlock)(ml);
                thread::sleep(Duration::from_millis(if read_any { 4 } else { 10 }));
                (pa.ml_lock)(ml);
            }

            if !stream.is_null() {
                (pa.stream_disconnect)(stream);
                (pa.stream_unref)(stream);
            }
            active.store(false, Ordering::Relaxed);
            (pa.ctx_disconnect)(ctx);
            (pa.ml_unlock)(ml);
            (pa.ml_stop)(ml);
            (pa.ctx_unref)(ctx);
            (pa.ml_free)(ml);
        }
    }
}

// ==================== WINDOWS: WASAPI PROCESS LOOPBACK (GAME-ONLY AUDIO) ====================
#[cfg(target_os = "windows")]
mod windows_audio {
    use super::*;
    use std::ffi::c_void;
    use std::ptr;
    use std::sync::atomic::AtomicI32;
    use std::time::{Duration, Instant};

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct Guid {
        data1: u32,
        data2: u16,
        data3: u16,
        data4: [u8; 8],
    }

    const IID_IAUDIO_CLIENT: Guid = Guid {
        data1: 0x1CB9_AD4C,
        data2: 0xDBFA,
        data3: 0x4C32,
        data4: [0xB1, 0x78, 0xC2, 0xF5, 0x68, 0xA7, 0x03, 0xB2],
    };
    const IID_IAUDIO_CAPTURE_CLIENT: Guid = Guid {
        data1: 0xC8AD_BD64,
        data2: 0xE71E,
        data3: 0x48A0,
        data4: [0xA4, 0xDE, 0x18, 0x5C, 0x39, 0x5C, 0xD3, 0x17],
    };
    const IID_IUNKNOWN: Guid = Guid {
        data1: 0x0000_0000,
        data2: 0x0000,
        data3: 0x0000,
        data4: [0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46],
    };
    const IID_IAGILE_OBJECT: Guid = Guid {
        data1: 0x94EA_2B94,
        data2: 0xE9CC,
        data3: 0x49E0,
        data4: [0xC0, 0xFF, 0xEE, 0x64, 0xCA, 0x8F, 0x5B, 0x90],
    };
    const IID_ACTIVATE_HANDLER: Guid = Guid {
        data1: 0x41D9_49AB,
        data2: 0x9862,
        data3: 0x444A,
        data4: [0x80, 0xF6, 0xC2, 0x61, 0x33, 0x4D, 0xA5, 0xEB],
    };

    #[repr(C)]
    struct AudioClientProcessLoopbackParams {
        target_process_id: u32,
        process_loopback_mode: u32, // 0 = INCLUDE_TARGET_PROCESS_TREE
    }

    #[repr(C)]
    struct AudioClientActivationParams {
        activation_type: u32, // 1 = PROCESS_LOOPBACK
        process_loopback_params: AudioClientProcessLoopbackParams,
    }

    #[repr(C)]
    struct Blob {
        cb_size: u32,
        p_blob_data: *mut u8,
    }

    #[repr(C)]
    struct PropVariantBlob {
        vt: u16, // VT_BLOB = 65
        w_reserved1: u16,
        w_reserved2: u16,
        w_reserved3: u16,
        blob: Blob,
    }

    #[repr(C)]
    struct WaveFormatEx {
        w_format_tag: u16, // WAVE_FORMAT_PCM = 1
        n_channels: u16,
        n_samples_per_sec: u32,
        n_avg_bytes_per_sec: u32,
        n_block_align: u16,
        w_bits_per_sample: u16,
        cb_size: u16,
    }

    #[repr(C)]
    struct HandlerVtbl {
        qi: unsafe extern "system" fn(*mut ComHandler, *const Guid, *mut *mut c_void) -> i32,
        add_ref: unsafe extern "system" fn(*mut ComHandler) -> u32,
        release: unsafe extern "system" fn(*mut ComHandler) -> u32,
        activate_completed: unsafe extern "system" fn(*mut ComHandler, *mut c_void) -> i32,
    }

    #[repr(C)]
    struct HandlerState {
        done: AtomicBool,
        hr: AtomicI32,
        audio_client: Mutex<usize>,
        cancelled: AtomicBool,
    }

    #[repr(C)]
    struct ComHandler {
        vtbl: *const HandlerVtbl,
        ref_count: AtomicI32,
        state: Arc<HandlerState>,
    }

    static HANDLER_VTBL: HandlerVtbl = HandlerVtbl {
        qi: handler_qi,
        add_ref: handler_add_ref,
        release: handler_release,
        activate_completed: handler_activate_completed,
    };

    fn guid_eq(a: &Guid, b: &Guid) -> bool {
        a.data1 == b.data1 && a.data2 == b.data2 && a.data3 == b.data3 && a.data4 == b.data4
    }

    unsafe extern "system" fn handler_qi(
        this: *mut ComHandler,
        riid: *const Guid,
        ppv: *mut *mut c_void,
    ) -> i32 {
        if riid.is_null() || ppv.is_null() {
            return -2147467261;
        }
        let r = &*riid;
        if guid_eq(r, &IID_IUNKNOWN) || guid_eq(r, &IID_IAGILE_OBJECT) || guid_eq(r, &IID_ACTIVATE_HANDLER) {
            handler_add_ref(this);
            *ppv = this as *mut c_void;
            return 0;
        }
        *ppv = ptr::null_mut();
        -2147467262
    }

    unsafe extern "system" fn handler_add_ref(this: *mut ComHandler) -> u32 {
        ((*this).ref_count.fetch_add(1, Ordering::Relaxed) + 1) as u32
    }

    unsafe extern "system" fn handler_release(this: *mut ComHandler) -> u32 {
        let prev = (*this).ref_count.fetch_sub(1, Ordering::AcqRel);
        let remaining = (prev - 1).max(0) as u32;
        if prev == 1 {
            drop(Box::from_raw(this));
        }
        remaining
    }

    unsafe extern "system" fn handler_activate_completed(
        this: *mut ComHandler,
        op: *mut c_void,
    ) -> i32 {
        let state = &(*this).state;
        if !op.is_null() {
            let vtbl = *(op as *const *const *const c_void);
            let get_result: unsafe extern "system" fn(*mut c_void, *mut i32, *mut *mut c_void) -> i32 =
                std::mem::transmute(*vtbl.add(3));
            let mut hr_act: i32 = -1;
            let mut unk: *mut c_void = ptr::null_mut();
            let hr = get_result(op, &mut hr_act, &mut unk);
            if hr >= 0 && hr_act >= 0 && !unk.is_null() {
                let mut slot = state.audio_client.lock();
                if state.cancelled.load(Ordering::Acquire) {
                    drop(slot);
                    com_release(unk);
                } else {
                    *slot = unk as usize;
                    state.hr.store(0, Ordering::Release);
                }
            } else {
                state.hr.store(if hr < 0 { hr } else { hr_act }, Ordering::Release);
            }
        }
        state.done.store(true, Ordering::Release);
        0
    }

    unsafe extern "system" {
        fn LoadLibraryA(name: *const i8) -> *mut c_void;
        fn GetProcAddress(module: *mut c_void, name: *const i8) -> *mut c_void;
        fn GetCurrentProcessId() -> u32;
    }

    type ActivateAudioInterfaceAsyncFn = unsafe extern "system" fn(
        *const u16,
        *const Guid,
        *mut PropVariantBlob,
        *mut ComHandler,
        *mut *mut c_void,
    ) -> i32;

    #[derive(Clone, Copy)]
    struct WinAudioProcs {
        co_init: unsafe extern "system" fn(*mut c_void, u32) -> i32,
        co_uninit: unsafe extern "system" fn(),
        activate_async: ActivateAudioInterfaceAsyncFn,
    }

    #[allow(clippy::missing_transmute_annotations)]
    fn load_win_audio_procs() -> Option<WinAudioProcs> {
        static PROCS: std::sync::OnceLock<Option<WinAudioProcs>> = std::sync::OnceLock::new();
        *PROCS.get_or_init(|| unsafe {
            let ole32 = LoadLibraryA(c"ole32.dll".as_ptr().cast::<i8>());
            let mmdevapi = LoadLibraryA(c"mmdevapi.dll".as_ptr().cast::<i8>());
            if ole32.is_null() || mmdevapi.is_null() {
                return None;
            }
            let co_init_p = GetProcAddress(ole32, c"CoInitializeEx".as_ptr().cast::<i8>());
            let co_uninit_p = GetProcAddress(ole32, c"CoUninitialize".as_ptr().cast::<i8>());
            let act_p = GetProcAddress(mmdevapi, c"ActivateAudioInterfaceAsync".as_ptr().cast::<i8>());
            if co_init_p.is_null() || co_uninit_p.is_null() || act_p.is_null() {
                return None;
            }
            Some(WinAudioProcs {
                co_init: std::mem::transmute(co_init_p),
                co_uninit: std::mem::transmute(co_uninit_p),
                activate_async: std::mem::transmute(act_p),
            })
        })
    }

    unsafe fn com_release(obj: *mut c_void) {
        if !obj.is_null() {
            let vtbl = *(obj as *const *const *const c_void);
            let rel: unsafe extern "system" fn(*mut c_void) -> u32 = std::mem::transmute(*vtbl.add(2));
            rel(obj);
        }
    }

    pub fn run(
        stop: Arc<AtomicBool>,
        active: Arc<AtomicBool>,
        queue: Arc<Mutex<VecDeque<PcmChunk>>>,
        start_instant: Instant,
        gain: f32,
    ) {
        let Some(procs) = load_win_audio_procs() else {
            return;
        };
        unsafe {
            let co_hr = (procs.co_init)(ptr::null_mut(), 0);
            let did_co_init = co_hr >= 0;

            let mut params = AudioClientActivationParams {
                activation_type: 1,
                process_loopback_params: AudioClientProcessLoopbackParams {
                    target_process_id: GetCurrentProcessId(),
                    process_loopback_mode: 0,
                },
            };
            let mut prop = PropVariantBlob {
                vt: 65,
                w_reserved1: 0,
                w_reserved2: 0,
                w_reserved3: 0,
                blob: Blob {
                    cb_size: std::mem::size_of::<AudioClientActivationParams>() as u32,
                    p_blob_data: (&mut params as *mut AudioClientActivationParams) as *mut u8,
                },
            };

            let state = Arc::new(HandlerState {
                done: AtomicBool::new(false),
                hr: AtomicI32::new(-1),
                audio_client: Mutex::new(0),
                cancelled: AtomicBool::new(false),
            });
            let handler_ptr = Box::into_raw(Box::new(ComHandler {
                vtbl: &HANDLER_VTBL,
                ref_count: AtomicI32::new(1),
                state: Arc::clone(&state),
            }));

            let device_id: Vec<u16> = "VAD\\Process_Loopback\0".encode_utf16().collect();
            let mut async_op: *mut c_void = ptr::null_mut();
            let hr = (procs.activate_async)(
                device_id.as_ptr(),
                &IID_IAUDIO_CLIENT,
                &mut prop,
                handler_ptr,
                &mut async_op,
            );

            if hr >= 0 {
                let deadline = Instant::now() + Duration::from_secs(3);
                while !state.done.load(Ordering::Acquire)
                    && Instant::now() < deadline
                    && !stop.load(Ordering::Relaxed)
                {
                    thread::sleep(Duration::from_millis(5));
                }
            }
            if !async_op.is_null() {
                com_release(async_op);
            }

            let client = {
                let mut slot = state.audio_client.lock();
                if !state.done.load(Ordering::Acquire) || state.hr.load(Ordering::Acquire) < 0 {
                    state.cancelled.store(true, Ordering::Release);
                    let leaked = *slot as *mut c_void;
                    *slot = 0;
                    drop(slot);
                    if !leaked.is_null() {
                        com_release(leaked);
                    }
                    ptr::null_mut()
                } else {
                    let c = *slot as *mut c_void;
                    *slot = 0;
                    c
                }
            };
            handler_release(handler_ptr);

            if client.is_null() {
                if did_co_init {
                    (procs.co_uninit)();
                }
                return;
            }

            // Initialize IAudioClient (vtable slot 3) for 48kHz 16-bit stereo loopback with OS auto-conversion
            let wfx = WaveFormatEx {
                w_format_tag: 1,
                n_channels: 2,
                n_samples_per_sec: 48_000,
                n_avg_bytes_per_sec: 48_000 * 4,
                n_block_align: 4,
                w_bits_per_sample: 16,
                cb_size: 0,
            };
            let c_vtbl = *(client as *const *const *const c_void);
            let initialize: unsafe extern "system" fn(
                *mut c_void, u32, u32, i64, i64, *const WaveFormatEx, *const Guid,
            ) -> i32 = std::mem::transmute(*c_vtbl.add(3));
            let start_fn: unsafe extern "system" fn(*mut c_void) -> i32 =
                std::mem::transmute(*c_vtbl.add(10));
            let stop_fn: unsafe extern "system" fn(*mut c_void) -> i32 =
                std::mem::transmute(*c_vtbl.add(11));
            let get_service: unsafe extern "system" fn(*mut c_void, *const Guid, *mut *mut c_void) -> i32 =
                std::mem::transmute(*c_vtbl.add(14));

            let flags_auto: u32 = 0x0002_0000 | 0x8000_0000 | 0x0800_0000;
            let flags_plain: u32 = 0x0002_0000;
            let mut capture: *mut c_void = ptr::null_mut();
            let init_ok = initialize(client, 0, flags_auto, 2_000_000, 0, &wfx, ptr::null()) >= 0
                || initialize(client, 0, flags_plain, 2_000_000, 0, &wfx, ptr::null()) >= 0;
            if init_ok
                && get_service(client, &IID_IAUDIO_CAPTURE_CLIENT, &mut capture) >= 0
                && !capture.is_null()
                && start_fn(client) >= 0
            {
                active.store(true, Ordering::Relaxed);
                let cap_vtbl = *(capture as *const *const *const c_void);
                let get_buffer: unsafe extern "system" fn(
                    *mut c_void, *mut *mut u8, *mut u32, *mut u32, *mut u64, *mut u64,
                ) -> i32 = std::mem::transmute(*cap_vtbl.add(3));
                let release_buffer: unsafe extern "system" fn(*mut c_void, u32) -> i32 =
                    std::mem::transmute(*cap_vtbl.add(4));
                let get_next_pkt: unsafe extern "system" fn(*mut c_void, *mut u32) -> i32 =
                    std::mem::transmute(*cap_vtbl.add(5));

                while !stop.load(Ordering::Relaxed) {
                    let mut pkt_frames: u32 = 0;
                    let mut read_any = false;
                    while get_next_pkt(capture, &mut pkt_frames) >= 0 && pkt_frames > 0 {
                        let mut data_ptr: *mut u8 = ptr::null_mut();
                        let mut num_frames: u32 = 0;
                        let mut buf_flags: u32 = 0;
                        let hr_b = get_buffer(
                            capture,
                            &mut data_ptr,
                            &mut num_frames,
                            &mut buf_flags,
                            ptr::null_mut(),
                            ptr::null_mut(),
                        );
                        if hr_b < 0 {
                            break;
                        }
                        if num_frames > 0 {
                            let sample_count = (num_frames as usize) * 2;
                            let mut pcm = vec![0i16; sample_count];
                            if (buf_flags & 0x2) == 0 && !data_ptr.is_null() {
                                ptr::copy_nonoverlapping(
                                    data_ptr,
                                    pcm.as_mut_ptr() as *mut u8,
                                    sample_count * 2,
                                );
                            }
                            apply_gain_i16(&mut pcm, gain);
                            let pts_us = start_instant.elapsed().as_micros() as i64;
                            push_chunk(&queue, pcm, pts_us);
                            read_any = true;
                        }
                        let _ = release_buffer(capture, num_frames);
                    }
                    thread::sleep(Duration::from_millis(if read_any { 4 } else { 8 }));
                }
                let _ = stop_fn(client);
                com_release(capture);
            }

            active.store(false, Ordering::Relaxed);
            com_release(client);
            if did_co_init {
                (procs.co_uninit)();
            }
        }
    }
}

#[cfg(target_os = "macos")]
mod macos_audio {
    use super::*;
    use std::ffi::{CString, c_char, c_void};
    use std::ptr;
    use std::time::{Duration, Instant};

    const K_AUDIO_OBJECT_SYSTEM_OBJECT: u32 = 1;
    const K_AUDIO_OBJECT_PROPERTY_SCOPE_GLOBAL: u32 = 0x676C_6F62;
    const K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN: u32 = 0;
    const K_AUDIO_HARDWARE_PROPERTY_TRANSLATE_PID_TO_PROCESS_OBJECT: u32 = 0x6964_3270;
    const K_AUDIO_TAP_PROPERTY_UID: u32 = 0x7475_6964;
    const K_AUDIO_TAP_PROPERTY_FORMAT: u32 = 0x7466_6D74;
    const K_AUDIO_FORMAT_FLAG_IS_FLOAT: u32 = 1;
    const K_AUDIO_FORMAT_FLAG_IS_NON_INTERLEAVED: u32 = 32;
    const K_CF_STRING_ENCODING_UTF8: u32 = 0x0800_0100;

    #[repr(C)]
    struct AudioObjectPropertyAddress {
        m_selector: u32,
        m_scope: u32,
        m_element: u32,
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

    type AudioDeviceIoProc = unsafe extern "C" fn(
        u32,
        *const c_void,
        *const AudioBufferList,
        *const c_void,
        *mut AudioBufferList,
        *const c_void,
        *mut c_void,
    ) -> i32;

    struct MacLibs {
        ca: *mut c_void,
        cf: *mut c_void,
        found: *mut c_void,
        objc: *mut c_void,

        obj_get_prop: unsafe extern "C" fn(
            u32,
            *const AudioObjectPropertyAddress,
            u32,
            *const c_void,
            *mut u32,
            *mut c_void,
        ) -> i32,
        create_tap: unsafe extern "C" fn(*mut c_void, *mut u32) -> i32,
        destroy_tap: unsafe extern "C" fn(u32) -> i32,
        create_agg: unsafe extern "C" fn(*const c_void, *mut u32) -> i32,
        destroy_agg: unsafe extern "C" fn(u32) -> i32,
        create_io_proc:
            unsafe extern "C" fn(u32, AudioDeviceIoProc, *mut c_void, *mut *mut c_void) -> i32,
        destroy_io_proc: unsafe extern "C" fn(u32, *mut c_void) -> i32,
        dev_start: unsafe extern "C" fn(u32, *mut c_void) -> i32,
        dev_stop: unsafe extern "C" fn(u32, *mut c_void) -> i32,

        cf_release: unsafe extern "C" fn(*const c_void),
        cf_str_create: unsafe extern "C" fn(*const c_void, *const c_char, u32) -> *const c_void,
        cf_dict_create_mutable:
            unsafe extern "C" fn(*const c_void, isize, *const c_void, *const c_void) -> *mut c_void,
        cf_dict_set_value: unsafe extern "C" fn(*mut c_void, *const c_void, *const c_void),
        cf_array_create: unsafe extern "C" fn(
            *const c_void,
            *const *const c_void,
            isize,
            *const c_void,
        ) -> *const c_void,
        cf_dict_key_cbs: *const c_void,
        cf_dict_val_cbs: *const c_void,
        cf_array_cbs: *const c_void,
        cf_bool_true: *const c_void,
        cf_bool_false: *const c_void,

        objc_get_class: unsafe extern "C" fn(*const c_char) -> *mut c_void,
        sel_register: unsafe extern "C" fn(*const c_char) -> *mut c_void,
        objc_msg_send: *mut c_void,
        pool_push: unsafe extern "C" fn() -> *mut c_void,
        pool_pop: unsafe extern "C" fn(*mut c_void),
    }

    impl MacLibs {
        #[allow(clippy::missing_transmute_annotations)]
        unsafe fn load() -> Option<Self> {
            let open = |p: &str| -> *mut c_void {
                let Ok(cs) = CString::new(p) else {
                    return ptr::null_mut();
                };
                libc::dlopen(cs.as_ptr(), libc::RTLD_LAZY | libc::RTLD_LOCAL)
            };
            let ca = open("/System/Library/Frameworks/CoreAudio.framework/CoreAudio");
            let cf = open("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation");
            let found = open("/System/Library/Frameworks/Foundation.framework/Foundation");
            let objc = open("/usr/lib/libobjc.A.dylib");
            if ca.is_null() || cf.is_null() || found.is_null() || objc.is_null() {
                if !ca.is_null() { libc::dlclose(ca); }
                if !cf.is_null() { libc::dlclose(cf); }
                if !found.is_null() { libc::dlclose(found); }
                if !objc.is_null() { libc::dlclose(objc); }
                return None;
            }
            let close_all = || {
                libc::dlclose(ca);
                libc::dlclose(cf);
                libc::dlclose(found);
                libc::dlclose(objc);
            };
            macro_rules! sym {
                ($lib:expr, $name:expr) => {{
                    let Ok(c) = CString::new($name) else {
                        close_all();
                        return None;
                    };
                    let p = libc::dlsym($lib, c.as_ptr());
                    if p.is_null() {
                        close_all();
                        return None;
                    }
                    std::mem::transmute(p)
                }};
            }
            macro_rules! sym_raw {
                ($lib:expr, $name:expr) => {{
                    let Ok(c) = CString::new($name) else {
                        close_all();
                        return None;
                    };
                    let p = libc::dlsym($lib, c.as_ptr());
                    if p.is_null() {
                        close_all();
                        return None;
                    }
                    p
                }};
            }
            macro_rules! sym_const {
                ($lib:expr, $name:expr) => {{
                    let p = sym_raw!($lib, $name);
                    *(p as *const *const c_void)
                }};
            }

            Some(Self {
                ca,
                cf,
                found,
                objc,
                obj_get_prop: sym!(ca, "AudioObjectGetPropertyData"),
                create_tap: sym!(ca, "AudioHardwareCreateProcessTap"),
                destroy_tap: sym!(ca, "AudioHardwareDestroyProcessTap"),
                create_agg: sym!(ca, "AudioHardwareCreateAggregateDevice"),
                destroy_agg: sym!(ca, "AudioHardwareDestroyAggregateDevice"),
                create_io_proc: sym!(ca, "AudioDeviceCreateIOProcID"),
                destroy_io_proc: sym!(ca, "AudioDeviceDestroyIOProcID"),
                dev_start: sym!(ca, "AudioDeviceStart"),
                dev_stop: sym!(ca, "AudioDeviceStop"),
                cf_release: sym!(cf, "CFRelease"),
                cf_str_create: sym!(cf, "CFStringCreateWithCString"),
                cf_dict_create_mutable: sym!(cf, "CFDictionaryCreateMutable"),
                cf_dict_set_value: sym!(cf, "CFDictionarySetValue"),
                cf_array_create: sym!(cf, "CFArrayCreate"),
                cf_dict_key_cbs: sym_raw!(cf, "kCFTypeDictionaryKeyCallBacks") as *const c_void,
                cf_dict_val_cbs: sym_raw!(cf, "kCFTypeDictionaryValueCallBacks") as *const c_void,
                cf_array_cbs: sym_raw!(cf, "kCFTypeArrayCallBacks") as *const c_void,
                cf_bool_true: sym_const!(cf, "kCFBooleanTrue"),
                cf_bool_false: sym_const!(cf, "kCFBooleanFalse"),
                objc_get_class: sym!(objc, "objc_getClass"),
                sel_register: sym!(objc, "sel_registerName"),
                objc_msg_send: sym_raw!(objc, "objc_msgSend"),
                pool_push: sym!(objc, "objc_autoreleasePoolPush"),
                pool_pop: sym!(objc, "objc_autoreleasePoolPop"),
            })
        }

        unsafe fn cf_str(&self, s: &str) -> *const c_void {
            let Ok(c) = CString::new(s) else {
                return ptr::null();
            };
            (self.cf_str_create)(ptr::null(), c.as_ptr(), K_CF_STRING_ENCODING_UTF8)
        }
    }

    impl Drop for MacLibs {
        fn drop(&mut self) {
            unsafe {
                libc::dlclose(self.ca);
                libc::dlclose(self.cf);
                libc::dlclose(self.found);
                libc::dlclose(self.objc);
            }
        }
    }

    struct MacIoCtx {
        queue: Arc<Mutex<VecDeque<PcmChunk>>>,
        start_instant: Instant,
        gain: f32,
        src_rate: u32,
        channels: u32,
        is_float: bool,
        is_non_interleaved: bool,
        stop: Arc<AtomicBool>,
    }

    unsafe extern "C" fn mac_io_proc(
        _in_device: u32,
        _in_now: *const c_void,
        in_input_data: *const AudioBufferList,
        _in_input_time: *const c_void,
        _out_output_data: *mut AudioBufferList,
        _in_output_time: *const c_void,
        in_client_data: *mut c_void,
    ) -> i32 {
        if in_input_data.is_null() || in_client_data.is_null() {
            return 0;
        }
        let ctx = &*(in_client_data as *const MacIoCtx);
        if ctx.stop.load(Ordering::Relaxed) {
            return 0;
        }
        let num_bufs = (*in_input_data).m_number_buffers as usize;
        if num_bufs == 0 {
            return 0;
        }
        let bufs = std::slice::from_raw_parts((*in_input_data).m_buffers.as_ptr(), num_bufs);
        let b0 = &bufs[0];
        if b0.m_data.is_null() || b0.m_data_byte_size == 0 {
            return 0;
        }

        let mut stereo_src: Vec<(f32, f32)> = Vec::new();
        if ctx.is_float {
            if ctx.is_non_interleaved && num_bufs >= 2 && !bufs[1].m_data.is_null() {
                let n = (b0.m_data_byte_size as usize / 4).min(bufs[1].m_data_byte_size as usize / 4);
                let l = std::slice::from_raw_parts(b0.m_data as *const f32, n);
                let r = std::slice::from_raw_parts(bufs[1].m_data as *const f32, n);
                stereo_src.reserve(n);
                for i in 0..n {
                    stereo_src.push((l[i], r[i]));
                }
            } else {
                let ch = b0.m_number_channels.max(ctx.channels).max(1) as usize;
                let total_floats = b0.m_data_byte_size as usize / 4;
                let frames = total_floats / ch;
                let data = std::slice::from_raw_parts(b0.m_data as *const f32, frames * ch);
                stereo_src.reserve(frames);
                for f in 0..frames {
                    let l = data[f * ch];
                    let r = if ch >= 2 { data[f * ch + 1] } else { l };
                    stereo_src.push((l, r));
                }
            }
        } else {
            let ch = b0.m_number_channels.max(ctx.channels).max(1) as usize;
            let total_i16 = b0.m_data_byte_size as usize / 2;
            let frames = total_i16 / ch;
            let data = std::slice::from_raw_parts(b0.m_data as *const i16, frames * ch);
            stereo_src.reserve(frames);
            for f in 0..frames {
                let l = data[f * ch] as f32 / 32768.0;
                let r = if ch >= 2 { data[f * ch + 1] as f32 / 32768.0 } else { l };
                stereo_src.push((l, r));
            }
        }

        if stereo_src.is_empty() {
            return 0;
        }

        let mut pcm: Vec<i16> = if ctx.src_rate == 48_000 || ctx.src_rate == 0 {
            let mut out = Vec::with_capacity(stereo_src.len() * 2);
            for (l, r) in stereo_src {
                out.push((l.clamp(-1.0, 1.0) * 32767.0) as i16);
                out.push((r.clamp(-1.0, 1.0) * 32767.0) as i16);
            }
            out
        } else {
            let out_frames = ((stereo_src.len() as u64 * 48_000) / (ctx.src_rate as u64)).max(1) as usize;
            let mut out = Vec::with_capacity(out_frames * 2);
            let ratio = (ctx.src_rate as f64) / 48_000.0;
            let last = stereo_src.len() - 1;
            for i in 0..out_frames {
                let pos = (i as f64) * ratio;
                let idx = (pos as usize).min(last);
                let next = (idx + 1).min(last);
                let frac = (pos - idx as f64) as f32;
                let l = stereo_src[idx].0 + (stereo_src[next].0 - stereo_src[idx].0) * frac;
                let r = stereo_src[idx].1 + (stereo_src[next].1 - stereo_src[idx].1) * frac;
                out.push((l.clamp(-1.0, 1.0) * 32767.0) as i16);
                out.push((r.clamp(-1.0, 1.0) * 32767.0) as i16);
            }
            out
        };

        apply_gain_i16(&mut pcm, ctx.gain);
        let pts_us = ctx.start_instant.elapsed().as_micros() as i64;
        push_chunk(&ctx.queue, pcm, pts_us);
        0
    }

    #[allow(clippy::missing_transmute_annotations)]
    pub fn run(
        stop: Arc<AtomicBool>,
        active: Arc<AtomicBool>,
        queue: Arc<Mutex<VecDeque<PcmChunk>>>,
        start_instant: Instant,
        gain: f32,
    ) {
        let Some(libs) = (unsafe { MacLibs::load() }) else {
            active.store(false, Ordering::Relaxed);
            return;
        };

        unsafe {
            let tap_cls = (libs.objc_get_class)(c"CATapDescription".as_ptr());
            let num_cls = (libs.objc_get_class)(c"NSNumber".as_ptr());
            let arr_cls = (libs.objc_get_class)(c"NSArray".as_ptr());
            if tap_cls.is_null() || num_cls.is_null() || arr_cls.is_null() {
                active.store(false, Ordering::Relaxed);
                return;
            }

            let pid = std::process::id() as i32;
            let mut proc_obj: u32 = 0;
            let pid_addr = AudioObjectPropertyAddress {
                m_selector: K_AUDIO_HARDWARE_PROPERTY_TRANSLATE_PID_TO_PROCESS_OBJECT,
                m_scope: K_AUDIO_OBJECT_PROPERTY_SCOPE_GLOBAL,
                m_element: K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN,
            };

            while !stop.load(Ordering::Relaxed) {
                let mut sz = std::mem::size_of::<u32>() as u32;
                let st = (libs.obj_get_prop)(
                    K_AUDIO_OBJECT_SYSTEM_OBJECT,
                    &pid_addr,
                    std::mem::size_of::<i32>() as u32,
                    &pid as *const i32 as *const c_void,
                    &mut sz,
                    &mut proc_obj as *mut u32 as *mut c_void,
                );
                if st == 0 && proc_obj != 0 {
                    break;
                }
                thread::sleep(Duration::from_millis(500));
            }

            if stop.load(Ordering::Relaxed) || proc_obj == 0 {
                active.store(false, Ordering::Relaxed);
                return;
            }

            let pool = (libs.pool_push)();
            let msg_ptr_0: unsafe extern "C" fn(*mut c_void, *mut c_void) -> *mut c_void =
                std::mem::transmute(libs.objc_msg_send);
            let msg_ptr_1: unsafe extern "C" fn(*mut c_void, *mut c_void, *mut c_void) -> *mut c_void =
                std::mem::transmute(libs.objc_msg_send);
            let msg_u32: unsafe extern "C" fn(*mut c_void, *mut c_void, u32) -> *mut c_void =
                std::mem::transmute(libs.objc_msg_send);
            let msg_void_0: unsafe extern "C" fn(*mut c_void, *mut c_void) =
                std::mem::transmute(libs.objc_msg_send);
            let msg_void_bool: unsafe extern "C" fn(*mut c_void, *mut c_void, u8) =
                std::mem::transmute(libs.objc_msg_send);
            let msg_void_isize: unsafe extern "C" fn(*mut c_void, *mut c_void, isize) =
                std::mem::transmute(libs.objc_msg_send);

            let sel_alloc = (libs.sel_register)(c"alloc".as_ptr());
            let sel_release = (libs.sel_register)(c"release".as_ptr());
            let sel_num_u32 = (libs.sel_register)(c"numberWithUnsignedInt:".as_ptr());
            let sel_arr_obj = (libs.sel_register)(c"arrayWithObject:".as_ptr());
            let sel_init_mix = (libs.sel_register)(c"initStereoMixdownOfProcesses:".as_ptr());
            let sel_set_priv = (libs.sel_register)(c"setPrivate:".as_ptr());
            let sel_set_mute = (libs.sel_register)(c"setMuteBehavior:".as_ptr());

            let num = msg_u32(num_cls, sel_num_u32, proc_obj);
            let arr = if !num.is_null() { msg_ptr_1(arr_cls, sel_arr_obj, num) } else { ptr::null_mut() };
            let raw_desc = if !arr.is_null() { msg_ptr_0(tap_cls, sel_alloc) } else { ptr::null_mut() };
            let tap_desc = if !raw_desc.is_null() { msg_ptr_1(raw_desc, sel_init_mix, arr) } else { ptr::null_mut() };
            if tap_desc.is_null() {
                (libs.pool_pop)(pool);
                active.store(false, Ordering::Relaxed);
                return;
            }
            msg_void_bool(tap_desc, sel_set_priv, 1);
            msg_void_isize(tap_desc, sel_set_mute, 0);

            let mut tap_id: u32 = 0;
            let tap_st = (libs.create_tap)(tap_desc, &mut tap_id);
            msg_void_0(tap_desc, sel_release);
            (libs.pool_pop)(pool);

            if tap_st != 0 || tap_id == 0 {
                active.store(false, Ordering::Relaxed);
                return;
            }

            let mut tap_uid: *const c_void = ptr::null();
            let mut uid_sz = std::mem::size_of::<*const c_void>() as u32;
            let uid_addr = AudioObjectPropertyAddress {
                m_selector: K_AUDIO_TAP_PROPERTY_UID,
                m_scope: K_AUDIO_OBJECT_PROPERTY_SCOPE_GLOBAL,
                m_element: K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN,
            };
            let uid_st = (libs.obj_get_prop)(
                tap_id,
                &uid_addr,
                0,
                ptr::null(),
                &mut uid_sz,
                &mut tap_uid as *mut *const c_void as *mut c_void,
            );

            let mut asbd = AudioStreamBasicDescription {
                m_sample_rate: 48_000.0,
                m_format_id: 0,
                m_format_flags: K_AUDIO_FORMAT_FLAG_IS_FLOAT,
                m_bytes_per_packet: 8,
                m_frames_per_packet: 1,
                m_bytes_per_frame: 8,
                m_channels_per_frame: 2,
                m_bits_per_channel: 32,
                m_reserved: 0,
            };
            let mut fmt_sz = std::mem::size_of::<AudioStreamBasicDescription>() as u32;
            let fmt_addr = AudioObjectPropertyAddress {
                m_selector: K_AUDIO_TAP_PROPERTY_FORMAT,
                m_scope: K_AUDIO_OBJECT_PROPERTY_SCOPE_GLOBAL,
                m_element: K_AUDIO_OBJECT_PROPERTY_ELEMENT_MAIN,
            };
            let _ = (libs.obj_get_prop)(
                tap_id,
                &fmt_addr,
                0,
                ptr::null(),
                &mut fmt_sz,
                &mut asbd as *mut AudioStreamBasicDescription as *mut c_void,
            );

            if uid_st != 0 || tap_uid.is_null() {
                let _ = (libs.destroy_tap)(tap_id);
                active.store(false, Ordering::Relaxed);
                return;
            }

            let sub_dict = (libs.cf_dict_create_mutable)(
                ptr::null(),
                0,
                libs.cf_dict_key_cbs,
                libs.cf_dict_val_cbs,
            );
            let k_uid = libs.cf_str("uid");
            let k_drift = libs.cf_str("drift");
            if !sub_dict.is_null() && !k_uid.is_null() && !k_drift.is_null() {
                (libs.cf_dict_set_value)(sub_dict, k_uid, tap_uid);
                (libs.cf_dict_set_value)(sub_dict, k_drift, libs.cf_bool_true);
            }
            let sub_ref: *const c_void = sub_dict as *const c_void;
            let tap_arr = (libs.cf_array_create)(ptr::null(), &sub_ref, 1, libs.cf_array_cbs);

            let agg_dict = (libs.cf_dict_create_mutable)(
                ptr::null(),
                0,
                libs.cf_dict_key_cbs,
                libs.cf_dict_val_cbs,
            );
            let k_name = libs.cf_str("name");
            let v_name = libs.cf_str("NightClient Replay Tap");
            let v_agg_uid = libs.cf_str(&format!("dev.nightclient.replay.tap.{pid}"));
            let k_priv = libs.cf_str("private");
            let k_stacked = libs.cf_str("stacked");
            let k_autostart = libs.cf_str("tapautostart");
            let k_taps = libs.cf_str("taps");
            if !agg_dict.is_null() {
                if !k_name.is_null() && !v_name.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_name, v_name);
                }
                if !k_uid.is_null() && !v_agg_uid.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_uid, v_agg_uid);
                }
                if !k_priv.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_priv, libs.cf_bool_true);
                }
                if !k_stacked.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_stacked, libs.cf_bool_false);
                }
                if !k_autostart.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_autostart, libs.cf_bool_true);
                }
                if !k_taps.is_null() && !tap_arr.is_null() {
                    (libs.cf_dict_set_value)(agg_dict, k_taps, tap_arr);
                }
            }

            let mut agg_id: u32 = 0;
            let agg_st = if !agg_dict.is_null() {
                (libs.create_agg)(agg_dict as *const c_void, &mut agg_id)
            } else {
                -1
            };

            for cf_obj in [
                k_taps,
                k_autostart,
                k_stacked,
                k_priv,
                v_agg_uid,
                v_name,
                k_name,
                k_drift,
                k_uid,
                tap_uid,
                tap_arr,
                sub_dict as *const c_void,
                agg_dict as *const c_void,
            ] {
                if !cf_obj.is_null() {
                    (libs.cf_release)(cf_obj);
                }
            }

            if agg_st != 0 || agg_id == 0 {
                let _ = (libs.destroy_tap)(tap_id);
                active.store(false, Ordering::Relaxed);
                return;
            }

            let ctx_ptr = Box::into_raw(Box::new(MacIoCtx {
                queue,
                start_instant,
                gain,
                src_rate: asbd.m_sample_rate.round().max(8_000.0) as u32,
                channels: asbd.m_channels_per_frame.clamp(1, 2),
                is_float: (asbd.m_format_flags & K_AUDIO_FORMAT_FLAG_IS_FLOAT) != 0,
                is_non_interleaved: (asbd.m_format_flags & K_AUDIO_FORMAT_FLAG_IS_NON_INTERLEAVED) != 0,
                stop: Arc::clone(&stop),
            }));

            let mut io_proc_id: *mut c_void = ptr::null_mut();
            let reg_st = (libs.create_io_proc)(
                agg_id,
                mac_io_proc,
                ctx_ptr as *mut c_void,
                &mut io_proc_id,
            );
            if reg_st == 0 && !io_proc_id.is_null() && (libs.dev_start)(agg_id, io_proc_id) == 0 {
                active.store(true, Ordering::Relaxed);
                while !stop.load(Ordering::Relaxed) {
                    thread::sleep(Duration::from_millis(25));
                }
                let _ = (libs.dev_stop)(agg_id, io_proc_id);
            }
            if !io_proc_id.is_null() {
                let _ = (libs.destroy_io_proc)(agg_id, io_proc_id);
            }
            active.store(false, Ordering::Relaxed);
            let _ = (libs.destroy_agg)(agg_id);
            let _ = (libs.destroy_tap)(tap_id);
            drop(Box::from_raw(ctx_ptr));
        }
    }
}
