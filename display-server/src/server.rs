//! Thread compositor: socket Wayland, event loop (calloop), dan antarmuka perintah untuk UI.

use std::{
    path::PathBuf,
    sync::{mpsc, Arc},
    thread::JoinHandle,
    time::Duration,
};

use smithay::reexports::{
    calloop::{
        channel::{self, Channel, Sender},
        generic::Generic,
        timer::{TimeoutAction, Timer},
        EventLoop, Interest, Mode, PostAction,
    },
    wayland_server::{Display, ListeningSocket},
};

use crate::state::{ClientState, FrameSink, Shared, State, WindowInfo};

#[derive(Clone, Debug)]
pub struct Config {
    /// Direktori socket (dibuat bila belum ada, izin 0700). Harus dapat dibaca proses Linux
    /// (di Android: berada di dalam rootfs distro, terlihat di PRoot sebagai `XDG_RUNTIME_DIR`).
    pub runtime_dir: PathBuf,
    /// Nama socket, mis. `wayland-0`.
    pub socket_name: String,
    /// Ukuran keluaran awal (piksel fisik).
    pub width: i32,
    pub height: i32,
    /// Skala keluaran bulat (1, 2, 3...). Ukuran logis = piksel / skala.
    pub scale: i32,
}

/// Perintah dari thread UI ke thread compositor.
pub enum Command {
    SetSink(u32, Option<Box<dyn FrameSink>>),
    Resize(u32, i32, i32),
    PointerMotion(u32, f64, f64),
    PointerRelative(f64, f64),
    PointerButton(u32, bool),
    PointerAxis(f64, f64),
    Key(u32, bool),
    Text(String),
    Focus(u32),
    Close(u32),
    SetClipboard(String),
    Shutdown,
}

pub struct DisplayServer {
    tx: Sender<Command>,
    pub shared: Arc<Shared>,
    pub socket_path: PathBuf,
    join: Option<JoinHandle<()>>,
}

impl DisplayServer {
    /// Mulai thread compositor. Mengembalikan galat bila socket/xkb gagal disiapkan.
    pub fn start(cfg: Config) -> Result<Self, String> {
        // libxkbcommon bisa crash (SIGSEGV) bila data XKB tidak ada, jadi periksa dulu.
        let xkb_root = std::env::var("XKB_CONFIG_ROOT").unwrap_or_else(|_| "/usr/share/X11/xkb".into());
        if !std::path::Path::new(&xkb_root).join("rules/evdev").is_file() {
            return Err(format!(
                "data keymap XKB tidak ditemukan di {xkb_root} (rules/evdev). Salin aset xkb dan set XKB_CONFIG_ROOT."
            ));
        }
        std::fs::create_dir_all(&cfg.runtime_dir)
            .map_err(|e| format!("buat {}: {e}", cfg.runtime_dir.display()))?;
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = std::fs::set_permissions(&cfg.runtime_dir, std::fs::Permissions::from_mode(0o700));
        }
        let socket_path = cfg.runtime_dir.join(&cfg.socket_name);
        let shared = Arc::new(Shared::default());
        let (tx, rx) = channel::channel::<Command>();
        let (ready_tx, ready_rx) = mpsc::channel::<Result<(), String>>();

        let shared_t = shared.clone();
        let path_t = socket_path.clone();
        let join = std::thread::Builder::new()
            .name("wm-display".into())
            .spawn(move || run(cfg, path_t, shared_t, rx, ready_tx))
            .map_err(|e| format!("thread: {e}"))?;

        match ready_rx.recv_timeout(Duration::from_secs(10)) {
            Ok(Ok(())) => Ok(DisplayServer { tx, shared, socket_path, join: Some(join) }),
            Ok(Err(e)) => {
                let _ = join.join();
                Err(e)
            }
            Err(_) => Err("compositor tidak merespons".into()),
        }
    }

    pub fn send(&self, cmd: Command) {
        let _ = self.tx.send(cmd);
    }

    pub fn windows(&self) -> Vec<WindowInfo> {
        self.shared.windows.lock().map(|g| g.clone()).unwrap_or_default()
    }

    pub fn windows_version(&self) -> u64 {
        self.shared.windows_version.load(std::sync::atomic::Ordering::SeqCst)
    }

    pub fn stop(&mut self) {
        let _ = self.tx.send(Command::Shutdown);
        if let Some(j) = self.join.take() {
            let _ = j.join();
        }
    }
}

impl Drop for DisplayServer {
    fn drop(&mut self) {
        self.stop();
    }
}

fn run(
    cfg: Config,
    socket_path: PathBuf,
    shared: Arc<Shared>,
    rx: Channel<Command>,
    ready: mpsc::Sender<Result<(), String>>,
) {
    let fail = |msg: String, ready: &mpsc::Sender<Result<(), String>>, shared: &Shared| {
        shared.set_error(msg.clone());
        let _ = ready.send(Err(msg));
    };

    let mut event_loop: EventLoop<State> = match EventLoop::try_new() {
        Ok(l) => l,
        Err(e) => return fail(format!("event loop: {e}"), &ready, &shared),
    };
    let display: Display<State> = match Display::new() {
        Ok(d) => d,
        Err(e) => return fail(format!("display: {e}"), &ready, &shared),
    };
    let dh = display.handle();
    let mut state = match State::new(&dh, shared.clone(), (cfg.width, cfg.height), cfg.scale) {
        Ok(s) => s,
        Err(e) => return fail(e, &ready, &shared),
    };
    state.loop_signal = Some(event_loop.get_signal());
    crate::pointer::register(&dh);

    // Socket Wayland: hapus sisa socket lama lalu bind.
    let _ = std::fs::remove_file(&socket_path);
    let mut lock = socket_path.clone().into_os_string();
    lock.push(".lock");
    let _ = std::fs::remove_file(&lock);
    let socket = match ListeningSocket::bind_absolute(socket_path.clone()) {
        Ok(s) => s,
        Err(e) => return fail(format!("bind {}: {e}", socket_path.display()), &ready, &shared),
    };

    let handle = event_loop.handle();
    let dh_accept = dh.clone();
    if let Err(e) = handle.insert_source(
        Generic::new(socket, Interest::READ, Mode::Level),
        move |_, socket, _state| {
            let mut dh = dh_accept.clone();
            while let Ok(Some(stream)) = socket.accept() {
                let _ = dh.insert_client(
                    stream,
                    Arc::new(ClientState {
                        compositor_state: Default::default(),
                    }),
                );
            }
            Ok(PostAction::Continue)
        },
    ) {
        return fail(format!("socket source: {e}"), &ready, &shared);
    }

    if let Err(e) = handle.insert_source(
        Generic::new(display, Interest::READ, Mode::Level),
        |_, display, state| {
            // SAFETY: display tidak di-drop selama source hidup.
            let _ = unsafe { display.get_mut().dispatch_clients(state) };
            Ok(PostAction::Continue)
        },
    ) {
        return fail(format!("display source: {e}"), &ready, &shared);
    }

    if let Err(e) = handle.insert_source(rx, |event, _, state| {
        if let channel::Event::Msg(cmd) = event {
            apply(state, cmd);
        }
    }) {
        return fail(format!("channel: {e}"), &ready, &shared);
    }

    let tick = Duration::from_millis(16);
    if let Err(e) = handle.insert_source(Timer::from_duration(tick), move |_, _, state| {
        state.tick();
        TimeoutAction::ToDuration(tick)
    }) {
        return fail(format!("timer: {e}"), &ready, &shared);
    }

    let _ = ready.send(Ok(()));
    let _ = event_loop.run(Some(Duration::from_millis(100)), &mut state, |state| {
        let _ = state.dh.clone().flush_clients();
    });
    let _ = std::fs::remove_file(&socket_path);
    let _ = std::fs::remove_file(&lock);
}

fn apply(state: &mut State, cmd: Command) {
    match cmd {
        Command::SetSink(id, sink) => state.set_sink(id, sink),
        Command::Resize(id, w, h) => state.resize_window(id, w, h),
        Command::PointerMotion(id, x, y) => state.pointer_absolute(id, x, y),
        Command::PointerRelative(dx, dy) => state.pointer_relative(dx, dy),
        Command::PointerButton(b, p) => state.pointer_button(b, p),
        Command::PointerAxis(dx, dy) => state.pointer_axis(dx, dy),
        Command::Key(code, pressed) => state.key_evdev(code, pressed),
        Command::Text(t) => state.type_unicode(&t),
        Command::Focus(id) => state.focus_window(id),
        Command::Close(id) => state.close_window(id),
        Command::SetClipboard(t) => state.set_android_clipboard(t),
        Command::Shutdown => {
            if let Some(sig) = &state.loop_signal {
                sig.stop();
            }
        }
    }
}
