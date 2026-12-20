//! Server IPC: Unix Domain Socket + tokio, protokol JSON per baris (lihat [`crate::protocol`]).
//!
//! - Socket dibuat dengan izin `0600` (hanya UID aplikasi yang bisa terhubung).
//! - Tiap koneksi boleh mengirim banyak permintaan; tiap permintaan diproses paralel di
//!   thread blocking dan membalas dengan nol atau lebih `progress` + tepat satu `result`.

use crate::dispatch::{handle, Ctx};
use crate::protocol::{err_line, ok_line, progress_line, Envelope, Request};
use std::os::unix::fs::PermissionsExt;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};
use tokio::net::{UnixListener, UnixStream};
use tokio::sync::{mpsc, Notify};

/// Penanda pembatalan operasi karena koneksi klien terputus.
struct Cancelled;

pub async fn serve(socket: PathBuf, data_dir: PathBuf) -> std::io::Result<()> {
    serve_with_ready(socket, data_dir, None).await
}

/// Sama seperti [`serve`]; `ready` (bila ada) dinotifikasi setelah socket siap menerima koneksi.
pub async fn serve_with_ready(
    socket: PathBuf,
    data_dir: PathBuf,
    ready: Option<Arc<Notify>>,
) -> std::io::Result<()> {
    std::fs::create_dir_all(&data_dir)?;
    if let Some(parent) = socket.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let _ = std::fs::remove_file(&socket); // sisa socket dari proses sebelumnya
    let listener = UnixListener::bind(&socket)?;
    std::fs::set_permissions(&socket, std::fs::Permissions::from_mode(0o600))?;
    if let Some(r) = ready {
        r.notify_one();
    }
    let stop = Arc::new(Notify::new());
    loop {
        tokio::select! {
            _ = stop.notified() => break,
            _ = tokio::signal::ctrl_c() => break,
            acc = listener.accept() => {
                match acc {
                    Ok((stream, _)) => {
                        tokio::spawn(connection(stream, data_dir.clone(), stop.clone()));
                    }
                    Err(e) => eprintln!("accept: {e}"),
                }
            }
        }
    }
    let _ = std::fs::remove_file(&socket);
    Ok(())
}

async fn connection(stream: UnixStream, data_dir: PathBuf, stop: Arc<Notify>) {
    let (rd, mut wr) = stream.into_split();
    let (tx, mut rx) = mpsc::unbounded_channel::<String>();
    let writer = tokio::spawn(async move {
        while let Some(mut line) = rx.recv().await {
            line.push('\n');
            if wr.write_all(line.as_bytes()).await.is_err() {
                break;
            }
        }
        let _ = wr.shutdown().await;
    });

    let mut lines = BufReader::new(rd).lines();
    while let Ok(Some(line)) = lines.next_line().await {
        if line.trim().is_empty() {
            continue;
        }
        let env: Envelope = match serde_json::from_str(&line) {
            Ok(e) => e,
            Err(e) => {
                // coba selamatkan id agar klien bisa mencocokkan galatnya
                let id = serde_json::from_str::<serde_json::Value>(&line)
                    .ok()
                    .and_then(|v| v["id"].as_u64())
                    .unwrap_or(0);
                let _ = tx.send(err_line(id, &format!("permintaan tidak valid: {e}")));
                continue;
            }
        };
        let id = env.id;
        let is_shutdown = env.req == Request::Shutdown;
        let tx2 = tx.clone();
        let tx_panic = tx.clone();
        let dd = data_dir.clone();
        let stop2 = stop.clone();
        tokio::spawn(async move {
            let res = tokio::task::spawn_blocking(move || {
                let txp = tx2.clone();
                let progress = move |stage: &str, done: u64, total: u64| {
                    // Klien memutus koneksi (mis. tombol Batal): hentikan operasi panjang dengan
                    // unwinding tanpa pesan panik. Kerja sebagian dibiarkan apa adanya (unduhan
                    // .part tetap bisa dilanjutkan; pemanggil membersihkan hasil ekstraksi).
                    if txp.send(progress_line(id, stage, done, total)).is_err() {
                        std::panic::resume_unwind(Box::new(Cancelled));
                    }
                };
                let ctx = Ctx { data_dir: dd, progress: &progress };
                let out = handle(env.req, &ctx);
                (out, tx2)
            })
            .await;
            match res {
                Ok((out, tx2)) => {
                    let line = match out {
                        Ok(v) => ok_line(id, v),
                        Err(e) => err_line(id, &e),
                    };
                    let _ = tx2.send(line);
                    if is_shutdown {
                        // beri waktu pesan hasil terkirim sebelum server berhenti
                        tokio::time::sleep(std::time::Duration::from_millis(100)).await;
                        stop2.notify_one();
                    }
                }
                Err(e) => {
                    // Pembatalan karena klien memutus koneksi bukan galat; selain itu panik sungguhan.
                    let cancelled = e.is_panic() && e.into_panic().is::<Cancelled>();
                    if !cancelled {
                        eprintln!("handler panik");
                        let _ = tx_panic.send(err_line(id, "galat internal daemon (handler panik)"));
                    }
                }
            }
        });
    }
    drop(tx);
    let _ = writer.await;
}
