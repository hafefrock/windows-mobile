//! Titik masuk `winmobile-daemon`.
//!
//! Pemakaian: `winmobile-daemon --socket <path> --data-dir <dir>`
//! Di APK, binary ini dikemas sebagai `libwinmobile_daemon.so` di `jniLibs/<abi>/` dan
//! dijalankan dari `nativeLibraryDir` oleh aplikasi Kotlin.

use std::path::PathBuf;

fn usage() -> ! {
    eprintln!("Pemakaian: winmobile-daemon --socket <path> --data-dir <dir>\n       winmobile-daemon --version");
    std::process::exit(2);
}

fn main() {
    let mut socket: Option<PathBuf> = None;
    let mut data_dir: Option<PathBuf> = None;
    let mut args = std::env::args().skip(1);
    while let Some(a) = args.next() {
        match a.as_str() {
            "--socket" => socket = args.next().map(PathBuf::from),
            "--data-dir" => data_dir = args.next().map(PathBuf::from),
            "--version" | "-V" => {
                println!("winmobile-daemon {}", winmobile_daemon::version());
                return;
            }
            _ => usage(),
        }
    }
    let (Some(socket), Some(data_dir)) = (socket, data_dir) else { usage() };

    let rt = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .expect("tokio runtime");
    eprintln!("winmobile-daemon {} mendengarkan di {}", winmobile_daemon::version(), socket.display());
    if let Err(e) = rt.block_on(winmobile_daemon::server::serve(socket, data_dir)) {
        eprintln!("daemon berhenti dengan galat: {e}");
        std::process::exit(1);
    }
}
