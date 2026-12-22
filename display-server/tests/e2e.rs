//! Tes ujung-ke-ujung: klien Wayland sungguhan (wayland-client) terhubung ke compositor lewat socket.

use std::{
    io::Write,
    os::unix::net::UnixStream,
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};

use wayland_client::{
    globals::{registry_queue_init, GlobalListContents},
    protocol::{
        wl_buffer::WlBuffer,
        wl_compositor::WlCompositor,
        wl_keyboard::{self, WlKeyboard},
        wl_pointer::{self, WlPointer},
        wl_registry::WlRegistry,
        wl_seat::{self, WlSeat},
        wl_shm::{Format, WlShm},
        wl_shm_pool::WlShmPool,
        wl_surface::WlSurface,
    },
    Connection, Dispatch, EventQueue, QueueHandle, WEnum,
};
use wayland_protocols::xdg::shell::client::{
    xdg_surface::{self, XdgSurface},
    xdg_toplevel::{self, XdgToplevel},
    xdg_wm_base::{self, XdgWmBase},
};
use winmobile_display::{Command, Config, DisplayServer, FrameSink};

#[derive(Default)]
struct App {
    configure_serial: Option<u32>,
    size: (i32, i32),
    closed: bool,
    pointer: Vec<String>,
    keys: Vec<(u32, bool)>,
    keymap_seen: bool,
}

impl Dispatch<WlRegistry, GlobalListContents> for App {
    fn event(_: &mut Self, _: &WlRegistry, _: wayland_client::protocol::wl_registry::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
}
macro_rules! noop {
    ($($t:ty),*) => {$(
        impl Dispatch<$t, ()> for App {
            fn event(_: &mut Self, _: &$t, _: <$t as wayland_client::Proxy>::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {}
        }
    )*};
}
noop!(WlCompositor, WlShm, WlShmPool, WlBuffer, WlSurface);

impl Dispatch<XdgWmBase, ()> for App {
    fn event(_: &mut Self, base: &XdgWmBase, e: xdg_wm_base::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_wm_base::Event::Ping { serial } = e {
            base.pong(serial);
        }
    }
}
impl Dispatch<XdgSurface, ()> for App {
    fn event(app: &mut Self, s: &XdgSurface, e: xdg_surface::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_surface::Event::Configure { serial } = e {
            s.ack_configure(serial);
            app.configure_serial = Some(serial);
        }
    }
}
impl Dispatch<XdgToplevel, ()> for App {
    fn event(app: &mut Self, _: &XdgToplevel, e: xdg_toplevel::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match e {
            xdg_toplevel::Event::Configure { width, height, .. } => app.size = (width, height),
            xdg_toplevel::Event::Close => app.closed = true,
            _ => {}
        }
    }
}
impl Dispatch<WlSeat, ()> for App {
    fn event(_: &mut Self, seat: &WlSeat, e: wl_seat::Event, _: &(), _: &Connection, qh: &QueueHandle<Self>) {
        if let wl_seat::Event::Capabilities { capabilities: WEnum::Value(c) } = e {
            if c.contains(wl_seat::Capability::Pointer) {
                seat.get_pointer(qh, ());
            }
            if c.contains(wl_seat::Capability::Keyboard) {
                seat.get_keyboard(qh, ());
            }
        }
    }
}
impl Dispatch<WlPointer, ()> for App {
    fn event(app: &mut Self, _: &WlPointer, e: wl_pointer::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match e {
            wl_pointer::Event::Enter { surface_x, surface_y, .. } => {
                app.pointer.push(format!("enter {surface_x:.0},{surface_y:.0}"))
            }
            wl_pointer::Event::Motion { surface_x, surface_y, .. } => {
                app.pointer.push(format!("motion {surface_x:.0},{surface_y:.0}"))
            }
            wl_pointer::Event::Button { button, state, .. } => {
                app.pointer.push(format!("button {button:#x} {}", matches!(state, WEnum::Value(wl_pointer::ButtonState::Pressed))))
            }
            wl_pointer::Event::Axis { value, .. } => app.pointer.push(format!("axis {value:.0}")),
            _ => {}
        }
    }
}
impl Dispatch<WlKeyboard, ()> for App {
    fn event(app: &mut Self, _: &WlKeyboard, e: wl_keyboard::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match e {
            wl_keyboard::Event::Keymap { .. } => app.keymap_seen = true,
            wl_keyboard::Event::Key { key, state, .. } => {
                app.keys.push((key, matches!(state, WEnum::Value(wl_keyboard::KeyState::Pressed))))
            }
            _ => {}
        }
    }
}

struct Client {
    _conn: Connection,
    queue: EventQueue<App>,
    app: App,
    surface: WlSurface,
    shm: WlShm,
    toplevel: XdgToplevel,
    _xdg: XdgSurface,
}

impl Client {
    fn connect(path: &std::path::Path, title: &str, app_id: &str) -> Client {
        let stream = UnixStream::connect(path).expect("connect");
        let conn = Connection::from_socket(stream).unwrap();
        let (globals, mut queue) = registry_queue_init::<App>(&conn).unwrap();
        let qh = queue.handle();
        let compositor: WlCompositor = globals.bind(&qh, 1..=6, ()).unwrap();
        let shm: WlShm = globals.bind(&qh, 1..=1, ()).unwrap();
        let base: XdgWmBase = globals.bind(&qh, 1..=6, ()).unwrap();
        let _seat: WlSeat = globals.bind(&qh, 1..=7, ()).unwrap();
        let surface = compositor.create_surface(&qh, ());
        let xdg = base.get_xdg_surface(&surface, &qh, ());
        let toplevel = xdg.get_toplevel(&qh, ());
        toplevel.set_title(title.into());
        toplevel.set_app_id(app_id.into());
        surface.commit();
        let mut app = App::default();
        queue.roundtrip(&mut app).unwrap();
        queue.roundtrip(&mut app).unwrap();
        Client { _conn: conn, queue, app, surface, shm, toplevel, _xdg: xdg }
    }

    fn draw(&mut self, w: i32, h: i32, argb: u32) {
        let qh = self.queue.handle();
        let mut file = tempfile::tempfile().unwrap();
        let bytes: Vec<u8> = (0..w * h).flat_map(|_| argb.to_le_bytes()).collect();
        file.write_all(&bytes).unwrap();
        use std::os::fd::AsFd;
        let pool = self.shm.create_pool(file.as_fd(), w * h * 4, &qh, ());
        let buf = pool.create_buffer(0, w, h, w * 4, Format::Argb8888, &qh, ());
        self.surface.attach(Some(&buf), 0, 0);
        self.surface.damage_buffer(0, 0, w, h);
        self.surface.commit();
        self.queue.roundtrip(&mut self.app).unwrap();
    }

    fn roundtrip(&mut self) {
        self.queue.roundtrip(&mut self.app).unwrap();
    }
}

#[derive(Clone, Default)]
struct Capture(Arc<Mutex<Option<(Vec<u32>, u32, u32)>>>);
impl FrameSink for Capture {
    fn present(&mut self, pixels: &[u32], w: u32, h: u32) {
        *self.0.lock().unwrap() = Some((pixels.to_vec(), w, h));
    }
}
impl Capture {
    fn wait(&self, want: (u32, u32)) -> Vec<u32> {
        wait_until(|| matches!(&*self.0.lock().unwrap(), Some((_, w, h)) if (*w, *h) == want));
        self.0.lock().unwrap().clone().unwrap().0
    }
}

fn wait_until(mut f: impl FnMut() -> bool) {
    let t0 = Instant::now();
    while !f() {
        assert!(t0.elapsed() < Duration::from_secs(5), "timeout menunggu kondisi");
        std::thread::sleep(Duration::from_millis(10));
    }
}

fn server(scale: i32, w: i32, h: i32) -> (DisplayServer, tempfile::TempDir) {
    let dir = tempfile::tempdir().unwrap();
    let srv = DisplayServer::start(Config {
        runtime_dir: dir.path().to_path_buf(),
        socket_name: "wayland-test".into(),
        width: w,
        height: h,
        scale,
    })
    .expect("start server");
    (srv, dir)
}

#[test]
fn window_appears_and_renders_with_resize() {
    let (srv, _dir) = server(1, 300, 200);
    let mut c = Client::connect(&srv.socket_path, "Halo", "org.test.app");
    assert_eq!(c.app.size, (300, 200), "ukuran configure awal");
    c.draw(300, 200, 0xff00_00ff);

    wait_until(|| srv.windows().len() == 1 && !srv.windows()[0].title.is_empty());
    let info = srv.windows()[0].clone();
    assert_eq!((info.title.as_str(), info.app_id.as_str()), ("Halo", "org.test.app"));
    assert_eq!((info.width, info.height), (300, 200));

    let cap = Capture::default();
    srv.send(Command::SetSink(info.id, Some(Box::new(cap.clone()))));
    let px = cap.wait((300, 200));
    assert_eq!(px[100 * 300 + 150], 0xff00_00ff);

    srv.send(Command::Resize(info.id, 200, 100));
    wait_until(|| {
        c.roundtrip();
        c.app.size == (200, 100)
    });
    c.draw(200, 100, 0xffff_0000);
    let px = cap.wait((200, 100));
    wait_until(|| cap.wait((200, 100))[50 * 200 + 100] == 0xffff_0000);
    assert_eq!(px.len(), 200 * 100);
}

#[test]
fn output_scale_two_upscales_canvas() {
    let (srv, _dir) = server(2, 400, 200);
    let mut c = Client::connect(&srv.socket_path, "HiDPI", "x");
    // Logis = 200x100; klien tidak memakai buffer_scale → diperbesar 2x.
    assert_eq!(c.app.size, (200, 100));
    c.draw(200, 100, 0xff12_3456);
    wait_until(|| srv.windows().len() == 1);
    assert_eq!(srv.windows()[0].width, 400);
    let id = srv.windows()[0].id;
    let cap = Capture::default();
    srv.send(Command::SetSink(id, Some(Box::new(cap.clone()))));
    let px = cap.wait((400, 200));
    assert_eq!(px[0], 0xff12_3456);
    assert_eq!(px[399 + 199 * 400], 0xff12_3456);
}

#[test]
fn pointer_keyboard_and_text_reach_client() {
    let (srv, _dir) = server(2, 400, 200);
    let mut c = Client::connect(&srv.socket_path, "Input", "x");
    c.draw(200, 100, 0xff00_0000);
    wait_until(|| srv.windows().len() == 1);
    let id = srv.windows()[0].id;
    wait_until(|| {
        c.roundtrip();
        c.app.keymap_seen
    });

    srv.send(Command::PointerMotion(id, 100.0, 60.0)); // piksel fisik → logis 50,30
    srv.send(Command::PointerButton(winmobile_display::input::BTN_LEFT, true));
    srv.send(Command::PointerButton(winmobile_display::input::BTN_LEFT, false));
    srv.send(Command::PointerAxis(0.0, 1.0));
    srv.send(Command::Key(30, true)); // KEY_A
    srv.send(Command::Key(30, false));
    srv.send(Command::Text("a".into()));
    let t0 = Instant::now();
    while !(c.app.keys.len() >= 4 && c.app.pointer.len() >= 4) && t0.elapsed() < Duration::from_secs(3) {
        c.roundtrip();
        std::thread::sleep(Duration::from_millis(20));
    }
    eprintln!("pointer={:?} keys={:?}", c.app.pointer, c.app.keys);
    assert!(c.app.pointer.iter().any(|e| e == "enter 50,30"), "{:?}", c.app.pointer);
    assert!(c.app.pointer.iter().any(|e| e == "button 0x110 true"), "{:?}", c.app.pointer);
    assert!(c.app.pointer.iter().any(|e| e.starts_with("axis")), "{:?}", c.app.pointer);
    assert_eq!(&c.app.keys[..2], &[(30, true), (30, false)]);
}

#[test]
fn close_and_destroy_remove_window() {
    let (srv, _dir) = server(1, 300, 200);
    let mut c = Client::connect(&srv.socket_path, "Tutup", "x");
    c.draw(300, 200, 0xff00_0000);
    wait_until(|| srv.windows().len() == 1);
    let v0 = srv.windows_version();
    let id = srv.windows()[0].id;

    c.toplevel.set_title("Judul baru".into());
    c.surface.commit();
    c.roundtrip();
    wait_until(|| srv.windows()[0].title == "Judul baru");
    assert!(srv.windows_version() > v0);

    srv.send(Command::Close(id));
    wait_until(|| {
        c.roundtrip();
        c.app.closed
    });
    c.toplevel.destroy();
    c._xdg.destroy();
    c.roundtrip();
    wait_until(|| srv.windows().is_empty());
}

#[test]
fn two_windows_are_independent() {
    let (srv, _dir) = server(1, 300, 200);
    let mut a = Client::connect(&srv.socket_path, "A", "a");
    let mut b = Client::connect(&srv.socket_path, "B", "b");
    a.draw(300, 200, 0xffff_0000);
    b.draw(300, 200, 0xff00_ff00);
    wait_until(|| srv.windows().len() == 2 && srv.windows().iter().all(|x| !x.title.is_empty()));
    let w = srv.windows();
    let (ia, ib) = (w.iter().find(|x| x.title == "A").unwrap().id, w.iter().find(|x| x.title == "B").unwrap().id);
    assert_ne!(ia, ib);
    let (ca, cb) = (Capture::default(), Capture::default());
    srv.send(Command::SetSink(ia, Some(Box::new(ca.clone()))));
    srv.send(Command::SetSink(ib, Some(Box::new(cb.clone()))));
    assert_eq!(ca.wait((300, 200))[0], 0xffff_0000);
    assert_eq!(cb.wait((300, 200))[0], 0xff00_ff00);
}
