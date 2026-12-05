use iced::widget::shader::{self, Action, Viewport};
use iced::{Event, Rectangle, mouse, wgpu, window};
use openh264::decoder::{Decoder, DecoderConfig, Flush};
use openh264::formats::YUVSource;
use openh264::nal_units;
use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::{Arc, Condvar, Mutex};
use std::thread::{self, JoinHandle};
use std::time::{Duration, Instant};

pub const HOME_BG_POSTER_WEBP: &[u8] = include_bytes!("../../../assets/home-bg-poster.webp");
pub const HOME_BG_LOOP_H264: &[u8] = include_bytes!("../../../assets/home-bg-loop.h264");

const TARGET_FPS: u64 = 60;
const FRAME_INTERVAL: Duration = Duration::from_nanos(1_000_000_000 / TARGET_FPS);
const PREDECODE_QUEUE_CAP: usize = 6;
const VSYNC_60_MIN: Duration = Duration::from_millis(13);
const VSYNC_60_MAX: Duration = Duration::from_millis(22);
const FALLBACK_DETECT_THRESHOLD: u32 = 4;

static WGPU_PIPELINE_ACTIVE: AtomicBool = AtomicBool::new(false);
static WGPU_RENDERER_SEEN: AtomicBool = AtomicBool::new(false);
static SOFTWARE_FALLBACK_DETECTED: AtomicBool = AtomicBool::new(false);
static FALLBACK_PAUSED: AtomicBool = AtomicBool::new(false);
static UNPREPARED_DRAWS: AtomicU32 = AtomicU32::new(0);

pub fn is_wgpu_video_active() -> bool {
    WGPU_PIPELINE_ACTIVE.load(Ordering::Relaxed)
}

fn is_software_fallback() -> bool {
    SOFTWARE_FALLBACK_DETECTED.load(Ordering::Relaxed)
}

#[derive(Debug)]
pub struct YuvFrame {
    pub seq: u64,
    pub width: u32,
    pub height: u32,
    pub y_stride: u32,
    pub u_stride: u32,
    pub v_stride: u32,
    pub y: Vec<u8>,
    pub u: Vec<u8>,
    pub v: Vec<u8>,
}

struct VideoQueueState {
    desired_playing: bool,
    playing: bool,
    shutdown: bool,
    queue: VecDeque<Arc<YuvFrame>>,
    current: Option<Arc<YuvFrame>>,
    pool: Vec<YuvFrame>,
    last_present: Option<Instant>,
    accum: Duration,
}

impl VideoQueueState {
    fn new(desired_playing: bool, playing: bool) -> Self {
        Self {
            desired_playing,
            playing,
            shutdown: false,
            queue: VecDeque::with_capacity(PREDECODE_QUEUE_CAP),
            current: None,
            pool: Vec::with_capacity(PREDECODE_QUEUE_CAP + 2),
            last_present: None,
            accum: Duration::ZERO,
        }
    }

    fn recycle_frame(&mut self, frame: Arc<YuvFrame>) {
        if self.pool.len() < PREDECODE_QUEUE_CAP + 2
            && let Ok(owned) = Arc::try_unwrap(frame)
        {
            self.pool.push(owned);
        }
    }
}

#[derive(Clone)]
pub struct VideoFrameSource {
    state: Arc<Mutex<VideoQueueState>>,
    wake: Arc<Condvar>,
}

impl std::fmt::Debug for VideoFrameSource {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("VideoFrameSource").finish()
    }
}

impl VideoFrameSource {
    fn disable_for_software_fallback(&self) {
        if let Ok(mut st) = self.state.lock() {
            st.playing = false;
            st.current = None;
            st.queue.clear();
            st.pool.clear();
            st.last_present = None;
            st.accum = Duration::ZERO;
        }
    }

    fn restore_playback(&self) {
        if let Ok(mut st) = self.state.lock()
            && st.desired_playing
            && !st.playing
        {
            st.playing = true;
            self.wake.notify_all();
        }
    }

    pub fn frame_for_present(&self, now: Instant, animating: bool) -> Option<Arc<YuvFrame>> {
        if is_software_fallback() {
            return None;
        }
        let Ok(mut st) = self.state.lock() else {
            return None;
        };

        if !animating {
            st.last_present = None;
            st.accum = Duration::ZERO;
            return st.current.clone();
        }

        if st.current.is_none() {
            if let Some(next) = st.queue.pop_front() {
                st.current = Some(next);
                st.last_present = Some(now);
                st.accum = Duration::ZERO;
                self.wake.notify_one();
            }
            return st.current.clone();
        }

        let Some(prev) = st.last_present else {
            st.last_present = Some(now);
            st.accum = Duration::ZERO;
            return st.current.clone();
        };

        let dt = now.saturating_duration_since(prev);
        st.last_present = Some(now);

        let steps: usize = if (VSYNC_60_MIN..=VSYNC_60_MAX).contains(&dt)
            || dt > Duration::from_millis(120)
        {
            st.accum = Duration::ZERO;
            1
        } else {
            st.accum += dt;
            let mut n = 0usize;
            while st.accum >= FRAME_INTERVAL {
                st.accum -= FRAME_INTERVAL;
                n += 1;
            }
            n.min(2)
        };

        let mut popped = false;
        for _ in 0..steps {
            if let Some(next) = st.queue.pop_front() {
                if let Some(old) = st.current.replace(next) {
                    st.recycle_frame(old);
                }
                popped = true;
            } else {
                break;
            }
        }

        if popped {
            self.wake.notify_one();
        }

        st.current.clone()
    }
}

pub struct BackgroundVideoPlayer {
    source: VideoFrameSource,
    worker: Option<JoinHandle<()>>,
}

impl BackgroundVideoPlayer {
    pub fn spawn(initially_playing: bool) -> Self {
        let effective_playing = initially_playing && !is_software_fallback();
        let state = Arc::new(Mutex::new(VideoQueueState::new(
            initially_playing,
            effective_playing,
        )));
        let wake = Arc::new(Condvar::new());
        let source = VideoFrameSource {
            state: state.clone(),
            wake: wake.clone(),
        };

        let worker = thread::Builder::new()
            .name("nl-home-video".to_string())
            .spawn(move || decode_loop(HOME_BG_LOOP_H264, state, wake))
            .ok();

        Self { source, worker }
    }

    pub fn source(&self) -> VideoFrameSource {
        self.source.clone()
    }

    pub fn has_frame(&self) -> bool {
        self.source
            .state
            .lock()
            .map(|st| st.current.is_some() || !st.queue.is_empty())
            .unwrap_or(false)
    }

    pub fn set_playing(&self, playing: bool) {
        if let Ok(mut st) = self.source.state.lock() {
            st.desired_playing = playing;
            let effective_playing = playing && !is_software_fallback();
            if st.playing != effective_playing {
                st.playing = effective_playing;
                if !effective_playing {
                    st.last_present = None;
                    st.accum = Duration::ZERO;
                } else {
                    self.source.wake.notify_all();
                }
            }
        }
    }

    pub fn clear_current_frame(&self) {
        if let Ok(mut st) = self.source.state.lock() {
            if let Some(old) = st.current.take() {
                st.recycle_frame(old);
            }
            while let Some(old) = st.queue.pop_front() {
                st.recycle_frame(old);
            }
            st.last_present = None;
            st.accum = Duration::ZERO;
        }
    }
}

impl Drop for BackgroundVideoPlayer {
    fn drop(&mut self) {
        if let Ok(mut st) = self.source.state.lock() {
            st.shutdown = true;
            st.playing = false;
        }
        self.source.wake.notify_all();
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

fn collect_nal_units(bitstream: &'static [u8]) -> Vec<&'static [u8]> {
    nal_units(bitstream).collect()
}

fn decode_loop(
    bitstream: &'static [u8],
    state: Arc<Mutex<VideoQueueState>>,
    wake: Arc<Condvar>,
) {
    let nals = collect_nal_units(bitstream);
    if nals.is_empty() {
        return;
    }

    let api = openh264::OpenH264API::from_source();
    let config = DecoderConfig::new().flush_after_decode(Flush::NoFlush);
    let Ok(mut decoder) = Decoder::with_api_config(api, config) else {
        tracing::warn!("Failed to initialize OpenH264 decoder for Home background");
        return;
    };

    let mut nal_idx: usize = 0;
    let mut seq: u64 = 0;

    loop {
        let mut reusable = {
            let Ok(mut st) = state.lock() else {
                break;
            };
            while !st.shutdown && (!st.playing || st.queue.len() >= PREDECODE_QUEUE_CAP) {
                st = match wake.wait(st) {
                    Ok(g) => g,
                    Err(_) => return,
                };
            }
            if st.shutdown {
                break;
            }
            st.pool.pop()
        };

        let mut produced: Option<Arc<YuvFrame>> = None;
        let mut attempts = 0usize;
        while produced.is_none() && attempts < nals.len() + 4 {
            attempts += 1;
            let nal = nals[nal_idx];
            nal_idx += 1;
            if nal_idx >= nals.len() {
                nal_idx = 0;
            }

            match decoder.decode(nal) {
                Ok(Some(yuv)) => {
                    let (w, h) = yuv.dimensions();
                    let (ys, us, vs) = yuv.strides();
                    if w > 0 && h > 0 {
                        seq = seq.wrapping_add(1);
                        let y_src = yuv.y();
                        let u_src = yuv.u();
                        let v_src = yuv.v();

                        let frame = if let Some(mut buf) = reusable.take() {
                            buf.seq = seq;
                            buf.width = w as u32;
                            buf.height = h as u32;
                            buf.y_stride = ys as u32;
                            buf.u_stride = us as u32;
                            buf.v_stride = vs as u32;
                            buf.y.resize(y_src.len(), 0);
                            buf.y.copy_from_slice(y_src);
                            buf.u.resize(u_src.len(), 0);
                            buf.u.copy_from_slice(u_src);
                            buf.v.resize(v_src.len(), 0);
                            buf.v.copy_from_slice(v_src);
                            buf
                        } else {
                            YuvFrame {
                                seq,
                                width: w as u32,
                                height: h as u32,
                                y_stride: ys as u32,
                                u_stride: us as u32,
                                v_stride: vs as u32,
                                y: y_src.to_vec(),
                                u: u_src.to_vec(),
                                v: v_src.to_vec(),
                            }
                        };
                        produced = Some(Arc::new(frame));
                    }
                }
                Ok(None) => {}
                Err(err) => {
                    tracing::debug!("OpenH264 decode notice on NAL {nal_idx}: {err}");
                }
            }
        }

        let Some(frame) = produced else {
            break;
        };

        if let Ok(mut st) = state.lock() {
            if st.shutdown {
                break;
            }
            if !st.playing && is_software_fallback() {
                continue;
            }
            if st.current.is_none() {
                st.current = Some(frame);
            } else {
                st.queue.push_back(frame);
            }
        }
    }
}

#[derive(Debug, Clone)]
pub struct HomeVideoProgram {
    pub source: VideoFrameSource,
    pub animating: bool,
    pub corner_radius: f32,
    pub bottom_scrim: f32,
    pub top_scrim: f32,
}

impl<Message> shader::Program<Message> for HomeVideoProgram {
    type State = ();
    type Primitive = HomeVideoPrimitive;

    fn update(
        &self,
        _state: &mut Self::State,
        event: &Event,
        _bounds: Rectangle,
        _cursor: mouse::Cursor,
    ) -> Option<Action<Message>> {
        if self.animating
            && !is_software_fallback()
            && matches!(event, Event::Window(window::Event::RedrawRequested(_)))
        {
            return Some(Action::request_redraw());
        }
        None
    }

    fn draw(
        &self,
        _state: &Self::State,
        _cursor: mouse::Cursor,
        bounds: Rectangle,
    ) -> Self::Primitive {
        let wgpu_seen = WGPU_RENDERER_SEEN.load(Ordering::Relaxed);
        if wgpu_seen {
            if FALLBACK_PAUSED.swap(false, Ordering::Relaxed) {
                self.source.restore_playback();
            }
        } else if is_software_fallback() {
            return HomeVideoPrimitive {
                frame: None,
                corner_radius: self.corner_radius,
                bottom_scrim: self.bottom_scrim,
                top_scrim: self.top_scrim,
            };
        } else if bounds.width > 0.0 && bounds.height > 0.0 {
            let draws = UNPREPARED_DRAWS.fetch_add(1, Ordering::Relaxed) + 1;
            if draws >= FALLBACK_DETECT_THRESHOLD {
                if !SOFTWARE_FALLBACK_DETECTED.swap(true, Ordering::Relaxed) {
                    tracing::info!(
                        "Home background video disabled: wgpu shader pipeline inactive (software renderer fallback)"
                    );
                }
                FALLBACK_PAUSED.store(true, Ordering::Relaxed);
                self.source.disable_for_software_fallback();
                return HomeVideoPrimitive {
                    frame: None,
                    corner_radius: self.corner_radius,
                    bottom_scrim: self.bottom_scrim,
                    top_scrim: self.top_scrim,
                };
            }
        }

        let frame = self
            .source
            .frame_for_present(Instant::now(), self.animating && wgpu_seen);
        HomeVideoPrimitive {
            frame,
            corner_radius: self.corner_radius,
            bottom_scrim: self.bottom_scrim,
            top_scrim: self.top_scrim,
        }
    }
}

#[derive(Debug)]
pub struct HomeVideoPrimitive {
    frame: Option<Arc<YuvFrame>>,
    corner_radius: f32,
    bottom_scrim: f32,
    top_scrim: f32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct VideoUniforms {
    uv_scale: [f32; 2],
    uv_offset: [f32; 2],
    bounds_px: [f32; 2],
    corner_radius_px: f32,
    is_srgb: f32,
    bottom_scrim: f32,
    top_scrim: f32,
    _pad: [f32; 2],
}

impl VideoUniforms {
    fn as_bytes(&self) -> [u8; 48] {
        let mut out = [0u8; 48];
        let vals = [
            self.uv_scale[0],
            self.uv_scale[1],
            self.uv_offset[0],
            self.uv_offset[1],
            self.bounds_px[0],
            self.bounds_px[1],
            self.corner_radius_px,
            self.is_srgb,
            self.bottom_scrim,
            self.top_scrim,
            self._pad[0],
            self._pad[1],
        ];
        for (i, v) in vals.iter().enumerate() {
            out[i * 4..(i + 1) * 4].copy_from_slice(&v.to_ne_bytes());
        }
        out
    }
}

struct YuvTextures {
    width: u32,
    height: u32,
    y_tex: wgpu::Texture,
    u_tex: wgpu::Texture,
    v_tex: wgpu::Texture,
    bind_group: wgpu::BindGroup,
}

pub struct HomeVideoPipeline {
    pipeline: wgpu::RenderPipeline,
    bind_group_layout: wgpu::BindGroupLayout,
    sampler: wgpu::Sampler,
    uniform_buffer: wgpu::Buffer,
    is_srgb: bool,
    textures: Option<YuvTextures>,
    uploaded_seq: u64,
}

impl HomeVideoPipeline {
    fn ensure_textures(&mut self, device: &wgpu::Device, width: u32, height: u32) {
        if let Some(ref existing) = self.textures
            && existing.width == width
            && existing.height == height
        {
            return;
        }

        let make_plane = |label: &str, w: u32, h: u32| {
            device.create_texture(&wgpu::TextureDescriptor {
                label: Some(label),
                size: wgpu::Extent3d {
                    width: w.max(1),
                    height: h.max(1),
                    depth_or_array_layers: 1,
                },
                mip_level_count: 1,
                sample_count: 1,
                dimension: wgpu::TextureDimension::D2,
                format: wgpu::TextureFormat::R8Unorm,
                usage: wgpu::TextureUsages::TEXTURE_BINDING | wgpu::TextureUsages::COPY_DST,
                view_formats: &[],
            })
        };

        let y_tex = make_plane("home_video_y", width, height);
        let u_tex = make_plane("home_video_u", width / 2, height / 2);
        let v_tex = make_plane("home_video_v", width / 2, height / 2);

        let y_view = y_tex.create_view(&wgpu::TextureViewDescriptor::default());
        let u_view = u_tex.create_view(&wgpu::TextureViewDescriptor::default());
        let v_view = v_tex.create_view(&wgpu::TextureViewDescriptor::default());

        let bind_group = device.create_bind_group(&wgpu::BindGroupDescriptor {
            label: Some("home_video_bg"),
            layout: &self.bind_group_layout,
            entries: &[
                wgpu::BindGroupEntry {
                    binding: 0,
                    resource: self.uniform_buffer.as_entire_binding(),
                },
                wgpu::BindGroupEntry {
                    binding: 1,
                    resource: wgpu::BindingResource::Sampler(&self.sampler),
                },
                wgpu::BindGroupEntry {
                    binding: 2,
                    resource: wgpu::BindingResource::TextureView(&y_view),
                },
                wgpu::BindGroupEntry {
                    binding: 3,
                    resource: wgpu::BindingResource::TextureView(&u_view),
                },
                wgpu::BindGroupEntry {
                    binding: 4,
                    resource: wgpu::BindingResource::TextureView(&v_view),
                },
            ],
        });

        self.textures = Some(YuvTextures {
            width,
            height,
            y_tex,
            u_tex,
            v_tex,
            bind_group,
        });
        self.uploaded_seq = 0;
    }
}

impl shader::Pipeline for HomeVideoPipeline {
    fn new(device: &wgpu::Device, _queue: &wgpu::Queue, format: wgpu::TextureFormat) -> Self {
        let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
            label: Some("home_video_yuv_shader"),
            source: wgpu::ShaderSource::Wgsl(HOME_VIDEO_WGSL.into()),
        });

        let bind_group_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("home_video_bgl"),
            entries: &[
                wgpu::BindGroupLayoutEntry {
                    binding: 0,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Buffer {
                        ty: wgpu::BufferBindingType::Uniform,
                        has_dynamic_offset: false,
                        min_binding_size: None,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 1,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::Filtering),
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 2,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Texture {
                        sample_type: wgpu::TextureSampleType::Float { filterable: true },
                        view_dimension: wgpu::TextureViewDimension::D2,
                        multisampled: false,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 3,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Texture {
                        sample_type: wgpu::TextureSampleType::Float { filterable: true },
                        view_dimension: wgpu::TextureViewDimension::D2,
                        multisampled: false,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 4,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Texture {
                        sample_type: wgpu::TextureSampleType::Float { filterable: true },
                        view_dimension: wgpu::TextureViewDimension::D2,
                        multisampled: false,
                    },
                    count: None,
                },
            ],
        });

        let pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("home_video_pl"),
            bind_group_layouts: &[&bind_group_layout],
            push_constant_ranges: &[],
        });

        let pipeline = device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
            label: Some("home_video_rp"),
            layout: Some(&pipeline_layout),
            vertex: wgpu::VertexState {
                module: &shader,
                entry_point: Some("vs_main"),
                buffers: &[],
                compilation_options: Default::default(),
            },
            primitive: wgpu::PrimitiveState {
                topology: wgpu::PrimitiveTopology::TriangleList,
                strip_index_format: None,
                front_face: wgpu::FrontFace::Ccw,
                cull_mode: None,
                unclipped_depth: false,
                polygon_mode: wgpu::PolygonMode::Fill,
                conservative: false,
            },
            depth_stencil: None,
            multisample: wgpu::MultisampleState::default(),
            fragment: Some(wgpu::FragmentState {
                module: &shader,
                entry_point: Some("fs_main"),
                targets: &[Some(wgpu::ColorTargetState {
                    format,
                    blend: Some(wgpu::BlendState::PREMULTIPLIED_ALPHA_BLENDING),
                    write_mask: wgpu::ColorWrites::ALL,
                })],
                compilation_options: Default::default(),
            }),
            multiview: None,
            cache: None,
        });

        let sampler = device.create_sampler(&wgpu::SamplerDescriptor {
            label: Some("home_video_sampler"),
            address_mode_u: wgpu::AddressMode::ClampToEdge,
            address_mode_v: wgpu::AddressMode::ClampToEdge,
            address_mode_w: wgpu::AddressMode::ClampToEdge,
            mag_filter: wgpu::FilterMode::Linear,
            min_filter: wgpu::FilterMode::Linear,
            mipmap_filter: wgpu::FilterMode::Nearest,
            ..Default::default()
        });

        let uniform_buffer = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("home_video_uniforms"),
            size: 48,
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
            mapped_at_creation: false,
        });

        Self {
            pipeline,
            bind_group_layout,
            sampler,
            uniform_buffer,
            is_srgb: format.is_srgb(),
            textures: None,
            uploaded_seq: 0,
        }
    }
}

impl shader::Primitive for HomeVideoPrimitive {
    type Pipeline = HomeVideoPipeline;

    fn prepare(
        &self,
        pipeline: &mut Self::Pipeline,
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        bounds: &Rectangle,
        viewport: &Viewport,
    ) {
        WGPU_RENDERER_SEEN.store(true, Ordering::Relaxed);
        UNPREPARED_DRAWS.store(0, Ordering::Relaxed);
        SOFTWARE_FALLBACK_DETECTED.store(false, Ordering::Relaxed);

        let Some(ref f) = self.frame else {
            return;
        };
        if f.width < 2 || f.height < 2 {
            return;
        }

        WGPU_PIPELINE_ACTIVE.store(true, Ordering::Relaxed);
        pipeline.ensure_textures(device, f.width, f.height);

        if pipeline.uploaded_seq != f.seq
            && let Some(ref tex) = pipeline.textures
        {
            let upload_plane = |texture: &wgpu::Texture, data: &[u8], stride: u32, w: u32, h: u32| {
                let needed = (h as usize).saturating_sub(1) * (stride as usize) + (w as usize);
                if data.len() < needed {
                    return;
                }
                queue.write_texture(
                    wgpu::TexelCopyTextureInfo {
                        texture,
                        mip_level: 0,
                        origin: wgpu::Origin3d::ZERO,
                        aspect: wgpu::TextureAspect::All,
                    },
                    data,
                    wgpu::TexelCopyBufferLayout {
                        offset: 0,
                        bytes_per_row: Some(stride),
                        rows_per_image: Some(h),
                    },
                    wgpu::Extent3d {
                        width: w,
                        height: h,
                        depth_or_array_layers: 1,
                    },
                );
            };

            upload_plane(&tex.y_tex, &f.y, f.y_stride, f.width, f.height);
            upload_plane(&tex.u_tex, &f.u, f.u_stride, f.width / 2, f.height / 2);
            upload_plane(&tex.v_tex, &f.v, f.v_stride, f.width / 2, f.height / 2);
            pipeline.uploaded_seq = f.seq;
        }

        let scale = viewport.scale_factor();
        let bw = (bounds.width * scale).max(1.0);
        let bh = (bounds.height * scale).max(1.0);
        let view_aspect = bw / bh;
        let vid_aspect = (f.width as f32) / (f.height as f32);

        let (uv_scale, uv_offset) = if view_aspect > vid_aspect {
            let sy = vid_aspect / view_aspect;
            ([1.0, sy], [0.0, (1.0 - sy) * 0.44])
        } else {
            let sx = view_aspect / vid_aspect;
            ([sx, 1.0], [(1.0 - sx) * 0.50, 0.0])
        };

        let uniforms = VideoUniforms {
            uv_scale,
            uv_offset,
            bounds_px: [bw, bh],
            corner_radius_px: (self.corner_radius * scale).max(0.0),
            is_srgb: if pipeline.is_srgb { 1.0 } else { 0.0 },
            bottom_scrim: self.bottom_scrim,
            top_scrim: self.top_scrim,
            _pad: [0.0, 0.0],
        };
        queue.write_buffer(&pipeline.uniform_buffer, 0, &uniforms.as_bytes());
    }

    fn draw(&self, pipeline: &Self::Pipeline, render_pass: &mut wgpu::RenderPass<'_>) -> bool {
        if self.frame.is_none() {
            return true;
        }
        let Some(ref tex) = pipeline.textures else {
            return true;
        };
        render_pass.set_pipeline(&pipeline.pipeline);
        render_pass.set_bind_group(0, &tex.bind_group, &[]);
        render_pass.draw(0..3, 0..1);
        true
    }
}

const HOME_VIDEO_WGSL: &str = r#"
struct Uniforms {
    uv_scale: vec2<f32>,
    uv_offset: vec2<f32>,
    bounds_px: vec2<f32>,
    corner_radius_px: f32,
    is_srgb: f32,
    bottom_scrim: f32,
    top_scrim: f32,
    _pad: vec2<f32>,
};

@group(0) @binding(0) var<uniform> u: Uniforms;
@group(0) @binding(1) var video_sampler: sampler;
@group(0) @binding(2) var tex_y: texture_2d<f32>;
@group(0) @binding(3) var tex_u: texture_2d<f32>;
@group(0) @binding(4) var tex_v: texture_2d<f32>;

struct VsOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
};

@vertex
fn vs_main(@builtin(vertex_index) idx: u32) -> VsOut {
    var positions = array<vec2<f32>, 3>(
        vec2<f32>(-1.0, -1.0),
        vec2<f32>(3.0, -1.0),
        vec2<f32>(-1.0, 3.0),
    );
    let p = positions[idx];
    var out: VsOut;
    out.pos = vec4<f32>(p, 0.0, 1.0);
    out.uv = vec2<f32>(p.x * 0.5 + 0.5, 0.5 - p.y * 0.5);
    return out;
}

fn srgb_to_linear_ch(c: f32) -> f32 {
    if (c <= 0.04045) {
        return c / 12.92;
    }
    return pow((c + 0.055) / 1.055, 2.4);
}

@fragment
fn fs_main(in: VsOut) -> @location(0) vec4<f32> {
    let suv = in.uv * u.uv_scale + u.uv_offset;

    let y_raw = textureSample(tex_y, video_sampler, suv).r;
    let u_raw = textureSample(tex_u, video_sampler, suv).r;
    let v_raw = textureSample(tex_v, video_sampler, suv).r;

    let y = (y_raw - 16.0 / 255.0) * (255.0 / 219.0);
    let cb = (u_raw - 128.0 / 255.0) * (255.0 / 224.0);
    let cr = (v_raw - 128.0 / 255.0) * (255.0 / 224.0);

    var rgb = vec3<f32>(
        clamp(y + 1.5748 * cr, 0.0, 1.0),
        clamp(y - 0.187324 * cb - 0.468124 * cr, 0.0, 1.0),
        clamp(y + 1.8556 * cb, 0.0, 1.0),
    );

    let top_t = clamp(1.0 - in.uv.y / 0.14, 0.0, 1.0);
    let bot_t = clamp((in.uv.y - 0.56) / 0.44, 0.0, 1.0);
    let scrim = clamp(
        top_t * top_t * u.top_scrim + bot_t * bot_t * u.bottom_scrim,
        0.0,
        0.88,
    );
    rgb = rgb * (1.0 - scrim);

    if (u.is_srgb > 0.5) {
        rgb = vec3<f32>(
            srgb_to_linear_ch(rgb.r),
            srgb_to_linear_ch(rgb.g),
            srgb_to_linear_ch(rgb.b),
        );
    }

    var alpha = 1.0;
    if (u.corner_radius_px > 0.5) {
        let px = in.uv * u.bounds_px;
        let r = u.corner_radius_px;
        let rx = u.bounds_px.x - r;
        if (px.x > rx && px.y < r) {
            let d = length(px - vec2<f32>(rx, r)) - r;
            alpha = clamp(0.5 - d, 0.0, 1.0);
        } else if (px.x > rx && px.y > (u.bounds_px.y - r)) {
            let d = length(px - vec2<f32>(rx, u.bounds_px.y - r)) - r;
            alpha = clamp(0.5 - d, 0.0, 1.0);
        }
    }

    return vec4<f32>(rgb * alpha, alpha);
}
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_all_360_fullhd_frames_and_loops_cleanly() {
        let nals = collect_nal_units(HOME_BG_LOOP_H264);
        assert!(nals.len() >= 360, "expected >=360 NALs, got {}", nals.len());

        let api = openh264::OpenH264API::from_source();
        let config = DecoderConfig::new().flush_after_decode(Flush::NoFlush);
        let mut decoder = Decoder::with_api_config(api, config).expect("decoder init");

        let start = Instant::now();
        let mut decoded = 0usize;
        let mut max_ms = 0.0f64;
        let mut idx = 0usize;
        while decoded < 365 {
            let nal = nals[idx];
            idx = (idx + 1) % nals.len();
            let t0 = Instant::now();
            if let Some(yuv) = decoder.decode(nal).expect("decode NAL") {
                let dt_ms = t0.elapsed().as_secs_f64() * 1000.0;
                if dt_ms > max_ms {
                    max_ms = dt_ms;
                }
                assert_eq!(yuv.dimensions(), (1920, 1080));
                decoded += 1;
            }
        }
        let elapsed = start.elapsed();
        let ms_per_frame = elapsed.as_secs_f64() * 1000.0 / decoded as f64;
        eprintln!(
            "Decoded {decoded} Full HD frames in {:.1}ms (avg {:.2} ms/frame, max {:.2} ms/frame = {:.1} fps max)",
            elapsed.as_secs_f64() * 1000.0,
            ms_per_frame,
            max_ms,
            1000.0 / ms_per_frame
        );
    }
}
