//! Keadaan compositor Wayland (Smithay): handler protokol, daftar jendela, komposisi, dan injeksi input.

use std::{
    os::unix::io::OwnedFd,
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc, Mutex,
    },
    time::Instant,
};

use serde::Serialize;
use smithay::{
    delegate_compositor, delegate_data_device, delegate_output, delegate_seat, delegate_shm,
    delegate_xdg_decoration, delegate_xdg_shell,
    desktop::{PopupKind, PopupManager},
    input::{
        keyboard::{FilterResult, Keycode, XkbConfig},
        pointer::{AxisFrame, ButtonEvent, CursorImageStatus, MotionEvent},
        Seat, SeatHandler, SeatState,
    },
    output::{Mode, Output, PhysicalProperties, Subpixel},
    reexports::{
        calloop::LoopSignal,
        wayland_protocols::xdg::{
            decoration::zv1::server::zxdg_toplevel_decoration_v1::Mode as DecoMode,
            shell::server::xdg_toplevel::State as XdgState,
        },
        wayland_server::{
            backend::{ClientData, ClientId, DisconnectReason},
            protocol::{wl_buffer, wl_seat, wl_shm, wl_surface::WlSurface},
            Client, DisplayHandle, Resource,
        },
    },
    utils::{Logical, Point, Serial, Size, Transform, SERIAL_COUNTER},
    wayland::{
        buffer::BufferHandler,
        compositor::{
            with_states, with_surface_tree_downward, BufferAssignment, CompositorClientState,
            CompositorHandler, CompositorState, SurfaceAttributes, TraversalAction,
        },
        output::OutputHandler,
        selection::{
            data_device::{
                request_data_device_client_selection, set_data_device_focus,
                set_data_device_selection, ClientDndGrabHandler, DataDeviceHandler,
                DataDeviceState, ServerDndGrabHandler,
            },
            SelectionHandler, SelectionSource, SelectionTarget,
        },
        shell::xdg::{
            decoration::{XdgDecorationHandler, XdgDecorationState},
            PopupSurface, PositionerState, ToplevelSurface, XdgShellHandler, XdgShellState,
            XdgToplevelSurfaceData,
        },
        shm::{with_buffer_contents, ShmHandler, ShmState},
    },
};

use crate::render::{convert_row, Canvas, Tex};

/// Tujuan keluaran satu jendela (mis. `ANativeWindow`). Dipanggil dari thread compositor.
pub trait FrameSink: Send {
    fn present(&mut self, pixels: &[u32], width: u32, height: u32);
}

/// Info jendela untuk UI (di-serialisasi ke JSON).
#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub struct WindowInfo {
    pub id: u32,
    pub title: String,
    pub app_id: String,
    /// Ukuran dalam piksel fisik (logis × skala).
    pub width: i32,
    pub height: i32,
}

/// Data yang dibagi antara thread compositor dan thread UI/JNI.
#[derive(Default)]
pub struct Shared {
    pub windows: Mutex<Vec<WindowInfo>>,
    /// Naik setiap daftar jendela berubah (buka/tutup/judul/ukuran).
    pub windows_version: AtomicU64,
    /// Teks clipboard terakhir yang disalin klien Linux.
    pub clipboard: Mutex<Option<String>>,
    pub clipboard_version: AtomicU64,
    pub last_error: Mutex<String>,
}

impl Shared {
    pub fn set_error(&self, msg: impl Into<String>) {
        if let Ok(mut e) = self.last_error.lock() {
            *e = msg.into();
        }
    }
}

pub struct ClientState {
    pub compositor_state: CompositorClientState,
}

impl ClientData for ClientState {
    fn initialized(&self, _client_id: ClientId) {}
    fn disconnected(&self, _client_id: ClientId, _reason: DisconnectReason) {}
}

/// Tekstur permukaan yang disimpan di `data_map` tiap `wl_surface`.
#[derive(Default)]
struct SurfaceTex {
    tex: Tex,
    scale: i32,
}

pub struct WindowEntry {
    pub id: u32,
    pub toplevel: ToplevelSurface,
    /// Ukuran logis yang diminta ke klien.
    pub size: (i32, i32),
    pub sink: Option<Box<dyn FrameSink>>,
    pub dirty: bool,
    last_info: Option<WindowInfo>,
}

pub struct State {
    pub dh: DisplayHandle,
    pub start: Instant,
    pub loop_signal: Option<LoopSignal>,
    pub shared: Arc<Shared>,

    pub compositor_state: CompositorState,
    pub shm_state: ShmState,
    pub xdg_shell_state: XdgShellState,
    pub xdg_decoration_state: XdgDecorationState,
    pub seat_state: SeatState<State>,
    pub data_device_state: DataDeviceState,
    pub popups: PopupManager,

    pub seat: Seat<State>,
    pub output: Output,
    pub scale: i32,

    pub windows: Vec<WindowEntry>,
    next_id: u32,
    pub focus: Option<u32>,
    /// Teks clipboard dari Android yang ditawarkan ke klien Linux.
    pub android_clipboard: Option<Arc<String>>,
}

fn now_ms(start: &Instant) -> u32 {
    start.elapsed().as_millis() as u32
}

impl State {
    pub fn new(
        dh: &DisplayHandle,
        shared: Arc<Shared>,
        size_px: (i32, i32),
        scale: i32,
    ) -> Result<Self, String> {
        let scale = scale.max(1);
        let compositor_state = CompositorState::new::<State>(dh);
        let shm_state = ShmState::new::<State>(
            dh,
            vec![
                wl_shm::Format::Abgr8888,
                wl_shm::Format::Xbgr8888,
            ],
        );
        let xdg_shell_state = XdgShellState::new::<State>(dh);
        let xdg_decoration_state = XdgDecorationState::new::<State>(dh);
        let data_device_state = DataDeviceState::new::<State>(dh);
        smithay::wayland::output::OutputManagerState::new_with_xdg_output::<State>(dh);

        let mut seat_state = SeatState::new();
        let mut seat = seat_state.new_wl_seat(dh, "seat0");
        seat.add_keyboard(XkbConfig::default(), 400, 30)
            .map_err(|e| format!("keyboard/xkb gagal: {e:?} (cek XKB_CONFIG_ROOT)"))?;
        seat.add_pointer();

        let output = Output::new(
            "WM-1".to_string(),
            PhysicalProperties {
                size: (0, 0).into(),
                subpixel: Subpixel::Unknown,
                make: "WinMobile".into(),
                model: "Virtual".into(),
            },
        );
        let _global = output.create_global::<State>(dh);
        let mode = Mode {
            size: (size_px.0.max(1), size_px.1.max(1)).into(),
            refresh: 60_000,
        };
        output.change_current_state(
            Some(mode),
            Some(Transform::Normal),
            Some(smithay::output::Scale::Integer(scale)),
            Some((0, 0).into()),
        );
        output.set_preferred(mode);

        Ok(State {
            dh: dh.clone(),
            start: Instant::now(),
            loop_signal: None,
            shared,
            compositor_state,
            shm_state,
            xdg_shell_state,
            xdg_decoration_state,
            seat_state,
            data_device_state,
            popups: PopupManager::default(),
            seat,
            output,
            scale,
            windows: Vec::new(),
            next_id: 1,
            focus: None,
            android_clipboard: None,
        })
    }

    // ---------------------------------------------------------------- jendela

    fn window_index(&self, id: u32) -> Option<usize> {
        self.windows.iter().position(|w| w.id == id)
    }

    fn logical_size(&self, w_px: i32, h_px: i32) -> (i32, i32) {
        ((w_px / self.scale).max(1), (h_px / self.scale).max(1))
    }

    fn configure(&mut self, idx: usize) {
        let (w, h) = self.windows[idx].size;
        let active = self.focus == Some(self.windows[idx].id);
        let top = &self.windows[idx].toplevel;
        top.with_pending_state(|s| {
            s.size = Some(Size::from((w, h)));
            s.decoration_mode = Some(DecoMode::ServerSide);
            if active {
                s.states.set(XdgState::Activated);
            } else {
                s.states.unset(XdgState::Activated);
            }
        });
        top.send_configure();
    }

    /// Ubah ukuran jendela (piksel fisik) dan beri tahu klien.
    pub fn resize_window(&mut self, id: u32, w_px: i32, h_px: i32) {
        if let Some(idx) = self.window_index(id) {
            let size = self.logical_size(w_px, h_px);
            if self.windows[idx].size != size {
                self.windows[idx].size = size;
                self.configure(idx);
            }
            self.windows[idx].dirty = true;
            self.refresh_infos();
        }
    }

    pub fn set_sink(&mut self, id: u32, sink: Option<Box<dyn FrameSink>>) {
        if let Some(idx) = self.window_index(id) {
            self.windows[idx].sink = sink;
            self.windows[idx].dirty = true;
        }
    }

    pub fn close_window(&mut self, id: u32) {
        if let Some(idx) = self.window_index(id) {
            self.windows[idx].toplevel.send_close();
        }
    }

    pub fn focus_window(&mut self, id: u32) {
        let Some(idx) = self.window_index(id) else { return };
        if self.focus == Some(id) {
            return;
        }
        let old = self.focus;
        self.focus = Some(id);
        let surface = self.windows[idx].toplevel.wl_surface().clone();
        let kb = self.seat.get_keyboard().unwrap();
        kb.set_focus(self, Some(surface), SERIAL_COUNTER.next_serial());
        if let Some(o) = old.and_then(|o| self.window_index(o)) {
            self.configure(o);
        }
        if let Some(n) = self.window_index(id) {
            self.configure(n);
        }
    }

    fn read_title_app(surface: &WlSurface) -> (String, String) {
        with_states(surface, |states| {
            states
                .data_map
                .get::<XdgToplevelSurfaceData>()
                .map(|d| {
                    let d = d.lock().unwrap();
                    (
                        d.title.clone().unwrap_or_default(),
                        d.app_id.clone().unwrap_or_default(),
                    )
                })
                .unwrap_or_default()
        })
    }

    /// Hitung ulang daftar info jendela; naikkan versi bila berubah.
    pub fn refresh_infos(&mut self) {
        let scale = self.scale;
        let mut changed = false;
        let mut list = Vec::with_capacity(self.windows.len());
        for w in self.windows.iter_mut() {
            let (title, app_id) = Self::read_title_app(w.toplevel.wl_surface());
            let info = WindowInfo {
                id: w.id,
                title,
                app_id,
                width: w.size.0 * scale,
                height: w.size.1 * scale,
            };
            if w.last_info.as_ref() != Some(&info) {
                changed = true;
                w.last_info = Some(info.clone());
            }
            list.push(info);
        }
        let mut guard = self.shared.windows.lock().unwrap();
        if guard.len() != list.len() {
            changed = true;
        }
        if changed {
            *guard = list;
            self.shared.windows_version.fetch_add(1, Ordering::SeqCst);
        }
    }

    // ------------------------------------------------------- komposisi & frame

    fn compose(&self, idx: usize) -> Canvas {
        let w = &self.windows[idx];
        let scale = self.scale;
        let (cw, ch) = ((w.size.0 * scale) as usize, (w.size.1 * scale) as usize);
        let mut canvas = Canvas::new(cw, ch, 0xff1e_1e1e);
        let root = w.toplevel.wl_surface().clone();
        draw_tree(&mut canvas, &root, (0, 0), scale);
        for (popup, offset) in PopupManager::popups_for_surface(&root) {
            let surface = popup.wl_surface().clone();
            let loc = (offset.x, offset.y);
            draw_tree(&mut canvas, &surface, loc, scale);
        }
        canvas
    }

    /// Dipanggil periodik (~60 Hz): gambar jendela yang kotor dan kirim frame callback.
    pub fn tick(&mut self) {
        let time = now_ms(&self.start);
        for idx in 0..self.windows.len() {
            if self.windows[idx].dirty && self.windows[idx].sink.is_some() {
                let canvas = self.compose(idx);
                let (w, h) = (canvas.w as u32, canvas.h as u32);
                if let Some(sink) = self.windows[idx].sink.as_mut() {
                    sink.present(&canvas.px, w, h);
                }
                self.windows[idx].dirty = false;
            }
            let root = self.windows[idx].toplevel.wl_surface().clone();
            send_frames(&root, time);
            for (popup, _) in PopupManager::popups_for_surface(&root) {
                send_frames(popup.wl_surface(), time);
            }
        }
        self.refresh_infos();
        let _ = self.dh.clone().flush_clients();
    }

    fn mark_all_dirty(&mut self) {
        for w in self.windows.iter_mut() {
            w.dirty = true;
        }
    }

    // ------------------------------------------------------------------ input

    fn surface_under(
        &self,
        id: u32,
        pos: Point<f64, Logical>,
    ) -> Option<(WlSurface, Point<f64, Logical>)> {
        let idx = self.window_index(id)?;
        let root = self.windows[idx].toplevel.wl_surface().clone();
        // Popup berada di atas permukaan utama.
        for (popup, offset) in PopupManager::popups_for_surface(&root) {
            let s = popup.wl_surface().clone();
            if let Some(hit) = hit_test(&s, (offset.x, offset.y), pos) {
                return Some(hit);
            }
        }
        hit_test(&root, (0, 0), pos)
    }

    /// Koordinat piksel fisik di dalam jendela `id`.
    pub fn pointer_motion(&mut self, id: u32, x_px: f64, y_px: f64) {
        let pos: Point<f64, Logical> = (x_px / self.scale as f64, y_px / self.scale as f64).into();
        let focus = self.surface_under(id, pos);
        let pointer = self.seat.get_pointer().unwrap();
        let time = now_ms(&self.start);
        pointer.motion(
            self,
            focus,
            &MotionEvent {
                location: pos,
                serial: SERIAL_COUNTER.next_serial(),
                time,
            },
        );
        pointer.frame(self);
    }

    pub fn pointer_button(&mut self, button: u32, pressed: bool) {
        let pointer = self.seat.get_pointer().unwrap();
        let time = now_ms(&self.start);
        pointer.button(
            self,
            &ButtonEvent {
                button,
                state: if pressed {
                    smithay::backend::input::ButtonState::Pressed
                } else {
                    smithay::backend::input::ButtonState::Released
                },
                serial: SERIAL_COUNTER.next_serial(),
                time,
            },
        );
        pointer.frame(self);
    }

    /// `dx`/`dy` dalam satuan "langkah" roda (1.0 = satu takik).
    pub fn pointer_axis(&mut self, dx: f64, dy: f64) {
        let pointer = self.seat.get_pointer().unwrap();
        let time = now_ms(&self.start);
        let mut frame = AxisFrame::new(time).source(smithay::backend::input::AxisSource::Wheel);
        if dy != 0.0 {
            frame = frame
                .value(smithay::backend::input::Axis::Vertical, dy * 15.0)
                .v120(smithay::backend::input::Axis::Vertical, (dy * 120.0) as i32);
        }
        if dx != 0.0 {
            frame = frame
                .value(smithay::backend::input::Axis::Horizontal, dx * 15.0)
                .v120(smithay::backend::input::Axis::Horizontal, (dx * 120.0) as i32);
        }
        pointer.axis(self, frame);
        pointer.frame(self);
    }

    pub fn key_evdev(&mut self, evdev: u32, pressed: bool) {
        let kb = self.seat.get_keyboard().unwrap();
        let time = now_ms(&self.start);
        let _ = kb.input::<(), _>(
            self,
            Keycode::new(evdev + 8),
            if pressed {
                smithay::backend::input::KeyState::Pressed
            } else {
                smithay::backend::input::KeyState::Released
            },
            SERIAL_COUNTER.next_serial(),
            time,
            |_, _, _| FilterResult::Forward,
        );
    }

    /// Ketik teks ASCII sebagai rangkaian tombol (layout US). Karakter lain dilewati.
    pub fn type_text(&mut self, text: &str) {
        for c in text.chars() {
            if let Some((code, shift)) = crate::input::char_to_evdev(c) {
                if shift {
                    self.key_evdev(crate::input::KEY_LEFTSHIFT, true);
                }
                self.key_evdev(code, true);
                self.key_evdev(code, false);
                if shift {
                    self.key_evdev(crate::input::KEY_LEFTSHIFT, false);
                }
            }
        }
    }

    // -------------------------------------------------------------- clipboard

    /// Teks dari Android → tawarkan ke klien Linux sebagai pilihan clipboard.
    pub fn set_android_clipboard(&mut self, text: String) {
        let data = Arc::new(text);
        self.android_clipboard = Some(data.clone());
        let seat = self.seat.clone();
        set_data_device_selection::<State>(
            &self.dh,
            &seat,
            vec![
                "text/plain;charset=utf-8".to_string(),
                "text/plain".to_string(),
                "UTF8_STRING".to_string(),
            ],
            data,
        );
    }
}

// ------------------------------------------------------------ fungsi bantu

fn sub_offset(states: &smithay::wayland::compositor::SurfaceData) -> (i32, i32) {
    if states.role == Some("subsurface") {
        let mut guard = states
            .cached_state
            .get::<smithay::wayland::compositor::SubsurfaceCachedState>();
        let loc = guard.current().location;
        (loc.x, loc.y)
    } else {
        (0, 0)
    }
}

fn draw_tree(canvas: &mut Canvas, root: &WlSurface, origin: (i32, i32), out_scale: i32) {
    with_surface_tree_downward(
        root,
        origin,
        |_surface, states, parent| {
            let off = sub_offset(states);
            TraversalAction::DoChildren((parent.0 + off.0, parent.1 + off.1))
        },
        |_surface, states, parent| {
            let off = sub_offset(states);
            let pos = (parent.0 + off.0, parent.1 + off.1);
            if let Some(cell) = states.data_map.get::<Mutex<SurfaceTex>>() {
                let st = cell.lock().unwrap();
                if !st.tex.is_empty() {
                    let buf_scale = st.scale.max(1);
                    canvas.blit(&st.tex, pos.0 * out_scale, pos.1 * out_scale, out_scale, buf_scale);
                }
            }
        },
        |_, _, _| true,
    );
}

/// Cari permukaan paling atas pada titik `p` (koordinat logis jendela). Mengembalikan permukaan
/// beserta posisi asalnya. Region input klien belum diperhitungkan.
fn hit_test(
    root: &WlSurface,
    origin: (i32, i32),
    p: Point<f64, Logical>,
) -> Option<(WlSurface, Point<f64, Logical>)> {
    let mut found: Option<(WlSurface, (i32, i32))> = None;
    with_surface_tree_downward(
        root,
        origin,
        |_surface, states, parent| {
            let off = sub_offset(states);
            TraversalAction::DoChildren((parent.0 + off.0, parent.1 + off.1))
        },
        |surface, states, parent| {
            let off = sub_offset(states);
            let pos = (parent.0 + off.0, parent.1 + off.1);
            if let Some(cell) = states.data_map.get::<Mutex<SurfaceTex>>() {
                let st = cell.lock().unwrap();
                if !st.tex.is_empty() {
                    let sc = st.scale.max(1);
                    let (w, h) = (st.tex.w as i32 / sc, st.tex.h as i32 / sc);
                    if p.x >= pos.0 as f64
                        && p.y >= pos.1 as f64
                        && p.x < (pos.0 + w) as f64
                        && p.y < (pos.1 + h) as f64
                    {
                        found = Some((surface.clone(), pos));
                    }
                }
            }
        },
        |_, _, _| true,
    );
    found.map(|(s, pos)| (s, Point::from((pos.0 as f64, pos.1 as f64))))
}

fn send_frames(root: &WlSurface, time: u32) {
    with_surface_tree_downward(
        root,
        (),
        |_, _, _| TraversalAction::DoChildren(()),
        |_surface, states, _| {
            let mut guard = states.cached_state.get::<SurfaceAttributes>();
            for cb in guard.current().frame_callbacks.drain(..) {
                cb.done(time);
            }
        },
        |_, _, _| true,
    );
}

fn import_buffer(buffer: &wl_buffer::WlBuffer) -> Option<(Tex, i32)> {
    let result = with_buffer_contents(buffer, |ptr, len, data| {
        let (w, h) = (data.width.max(0) as usize, data.height.max(0) as usize);
        let stride = data.stride.max(0) as usize;
        let offset = data.offset.max(0) as usize;
        let fmt = match data.format {
            wl_shm::Format::Argb8888 => 0u8,
            wl_shm::Format::Xrgb8888 => 1,
            wl_shm::Format::Abgr8888 => 2,
            wl_shm::Format::Xbgr8888 => 3,
            _ => return None,
        };
        if w == 0 || h == 0 || stride < w * 4 || offset + stride * (h - 1) + w * 4 > len {
            return None;
        }
        // SAFETY: with_buffer_contents menjamin [ptr, ptr+len) terpetakan selama closure berjalan.
        let bytes = unsafe { std::slice::from_raw_parts(ptr as *const u8, len) };
        let mut px = vec![0u32; w * h];
        for y in 0..h {
            let row = &bytes[offset + y * stride..offset + y * stride + w * 4];
            convert_row(row, fmt, &mut px[y * w..y * w + w]);
        }
        Some(Tex { w, h, px })
    });
    match result {
        Ok(Some(tex)) => Some((tex, 1)),
        _ => None,
    }
}

// ----------------------------------------------------------------- handler

impl CompositorHandler for State {
    fn compositor_state(&mut self) -> &mut CompositorState {
        &mut self.compositor_state
    }

    fn client_compositor_state<'a>(&self, client: &'a Client) -> &'a CompositorClientState {
        &client.get_data::<ClientState>().unwrap().compositor_state
    }

    fn commit(&mut self, surface: &WlSurface) {
        // Ambil buffer baru (bila ada), salin isinya, lalu lepaskan buffer ke klien.
        let (assignment, scale) = with_states(surface, |states| {
            let mut guard = states.cached_state.get::<SurfaceAttributes>();
            let cur = guard.current();
            (cur.buffer.take(), cur.buffer_scale)
        });
        match assignment {
            Some(BufferAssignment::NewBuffer(buffer)) => {
                let imported = import_buffer(&buffer);
                if imported.is_none() {
                    self.shared.set_error("format wl_shm tidak didukung atau buffer rusak");
                }
                with_states(surface, |states| {
                    let cell = states
                        .data_map
                        .get_or_insert_threadsafe(|| Mutex::new(SurfaceTex::default()));
                    let mut st = cell.lock().unwrap();
                    if let Some((tex, _)) = imported {
                        st.tex = tex;
                        st.scale = scale;
                    }
                });
                buffer.release();
            }
            Some(BufferAssignment::Removed) => {
                with_states(surface, |states| {
                    if let Some(cell) = states.data_map.get::<Mutex<SurfaceTex>>() {
                        cell.lock().unwrap().tex = Tex::default();
                    }
                });
            }
            None => {}
        }
        self.popups.commit(surface);
        self.mark_all_dirty();
    }
}

impl BufferHandler for State {
    fn buffer_destroyed(&mut self, _buffer: &wl_buffer::WlBuffer) {}
}

impl ShmHandler for State {
    fn shm_state(&self) -> &ShmState {
        &self.shm_state
    }
}

impl OutputHandler for State {}

impl XdgShellHandler for State {
    fn xdg_shell_state(&mut self) -> &mut XdgShellState {
        &mut self.xdg_shell_state
    }

    fn new_toplevel(&mut self, surface: ToplevelSurface) {
        let id = self.next_id;
        self.next_id += 1;
        let mode = self.output.current_mode().map(|m| m.size).unwrap_or((800, 600).into());
        let size = self.logical_size(mode.w, mode.h);
        self.windows.push(WindowEntry {
            id,
            toplevel: surface,
            size,
            sink: None,
            dirty: true,
            last_info: None,
        });
        let idx = self.windows.len() - 1;
        self.configure(idx);
        self.focus_window(id);
        self.refresh_infos();
    }

    fn new_popup(&mut self, surface: PopupSurface, positioner: PositionerState) {
        surface.with_pending_state(|s| {
            s.geometry = positioner.get_geometry();
        });
        let _ = self.popups.track_popup(PopupKind::Xdg(surface));
    }

    fn reposition_request(&mut self, surface: PopupSurface, positioner: PositionerState, token: u32) {
        surface.with_pending_state(|s| {
            s.geometry = positioner.get_geometry();
            s.positioner = positioner;
        });
        surface.send_repositioned(token);
    }

    fn grab(&mut self, _surface: PopupSurface, _seat: wl_seat::WlSeat, _serial: Serial) {}

    fn toplevel_destroyed(&mut self, surface: ToplevelSurface) {
        if let Some(idx) = self
            .windows
            .iter()
            .position(|w| w.toplevel.wl_surface() == surface.wl_surface())
        {
            let id = self.windows[idx].id;
            self.windows.remove(idx);
            if self.focus == Some(id) {
                self.focus = None;
                if let Some(next) = self.windows.last().map(|w| w.id) {
                    self.focus_window(next);
                }
            }
        }
        self.refresh_infos();
    }
}

impl XdgDecorationHandler for State {
    fn new_decoration(&mut self, toplevel: ToplevelSurface) {
        toplevel.with_pending_state(|s| s.decoration_mode = Some(DecoMode::ServerSide));
        toplevel.send_configure();
    }
    fn request_mode(&mut self, toplevel: ToplevelSurface, _mode: DecoMode) {
        toplevel.with_pending_state(|s| s.decoration_mode = Some(DecoMode::ServerSide));
        toplevel.send_configure();
    }
    fn unset_mode(&mut self, toplevel: ToplevelSurface) {
        toplevel.with_pending_state(|s| s.decoration_mode = Some(DecoMode::ServerSide));
        toplevel.send_configure();
    }
}

impl SeatHandler for State {
    type KeyboardFocus = WlSurface;
    type PointerFocus = WlSurface;
    type TouchFocus = WlSurface;

    fn seat_state(&mut self) -> &mut SeatState<State> {
        &mut self.seat_state
    }

    fn focus_changed(&mut self, seat: &Seat<State>, focused: Option<&WlSurface>) {
        let dh = self.dh.clone();
        let client = focused.and_then(|s| dh.get_client(s.id()).ok());
        set_data_device_focus(&dh, seat, client);
    }

    fn cursor_image(&mut self, _seat: &Seat<State>, _image: CursorImageStatus) {}
}

impl SelectionHandler for State {
    type SelectionUserData = Arc<String>;

    fn new_selection(
        &mut self,
        ty: SelectionTarget,
        source: Option<SelectionSource>,
        seat: Seat<State>,
    ) {
        if ty != SelectionTarget::Clipboard {
            return;
        }
        let Some(source) = source else { return };
        let mimes = source.mime_types();
        let Some(mime) = ["text/plain;charset=utf-8", "UTF8_STRING", "text/plain"]
            .into_iter()
            .find(|m| mimes.iter().any(|x| x == m))
        else {
            return;
        };
        let mut fds = [0i32; 2];
        // SAFETY: pipe2 mengisi dua fd yang valid bila berhasil.
        if unsafe { libc::pipe2(fds.as_mut_ptr(), libc::O_CLOEXEC) } != 0 {
            return;
        }
        use std::os::unix::io::FromRawFd;
        // SAFETY: fd baru dari pipe2, dimiliki sepenuhnya di sini.
        let (rd, wr) = unsafe { (OwnedFd::from_raw_fd(fds[0]), OwnedFd::from_raw_fd(fds[1])) };
        if request_data_device_client_selection::<State>(&seat, mime.to_string(), wr).is_err() {
            return;
        }
        let shared = self.shared.clone();
        std::thread::spawn(move || {
            use std::io::Read;
            let mut file = std::fs::File::from(rd);
            let mut buf = Vec::new();
            // Batasi 4 MiB agar klien nakal tidak menghabiskan memori.
            let _ = (&mut file).take(4 * 1024 * 1024).read_to_end(&mut buf);
            if let Ok(text) = String::from_utf8(buf) {
                *shared.clipboard.lock().unwrap() = Some(text);
                shared.clipboard_version.fetch_add(1, Ordering::SeqCst);
            }
        });
    }

    fn send_selection(
        &mut self,
        _ty: SelectionTarget,
        _mime_type: String,
        fd: OwnedFd,
        _seat: Seat<State>,
        user_data: &Arc<String>,
    ) {
        let data = user_data.clone();
        std::thread::spawn(move || {
            use std::io::Write;
            let mut file = std::fs::File::from(fd);
            let _ = file.write_all(data.as_bytes());
        });
    }
}

impl DataDeviceHandler for State {
    fn data_device_state(&self) -> &DataDeviceState {
        &self.data_device_state
    }
}
impl ClientDndGrabHandler for State {}
impl ServerDndGrabHandler for State {}

delegate_compositor!(State);
delegate_shm!(State);
delegate_output!(State);
delegate_seat!(State);
delegate_xdg_shell!(State);
delegate_xdg_decoration!(State);
delegate_data_device!(State);
