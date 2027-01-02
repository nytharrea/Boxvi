use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use futures_util::StreamExt;
use md5::{Digest as Md5Digest, Md5};
use reqwest::header::RANGE;
use tokio::fs::{self, OpenOptions};
use tokio::io::{AsyncReadExt, AsyncWriteExt};

use crate::client::ApiClients;
use crate::models::{BoxviError, DeviceDownloadTask, ItemKind};
use crate::parser::{is_video_filename, sanitize_filename};

struct TaskControl {
    pause_flag: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
}

pub struct DownloadManager {
    tasks: Arc<Mutex<Vec<DeviceDownloadTask>>>,
    controls: Arc<Mutex<HashMap<String, TaskControl>>>,
    speed_limit_bps: Arc<AtomicI64>, // 0 = unlimited
    rt: tokio::runtime::Runtime,
}

impl DownloadManager {
    pub fn new() -> Self {
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("failed to build download tokio runtime");
        Self {
            tasks: Arc::new(Mutex::new(Vec::new())),
            controls: Arc::new(Mutex::new(HashMap::new())),
            speed_limit_bps: Arc::new(AtomicI64::new(0)),
            rt,
        }
    }

    pub fn set_speed_limit_mbps(&self, mb_per_sec: i32) {
        let bps = if mb_per_sec <= 0 {
            0
        } else {
            (mb_per_sec as i64) * 1_000_000
        };
        self.speed_limit_bps.store(bps, Ordering::Relaxed);
    }

    pub fn list_tasks(&self) -> Vec<DeviceDownloadTask> {
        self.tasks.lock().map(|g| g.clone()).unwrap_or_default()
    }

    #[allow(clippy::too_many_arguments)]
    pub fn enqueue(
        &self,
        clients: Arc<ApiClients>,
        kind: ItemKind,
        item_id: i64,
        file_id: i64,
        file_name: String,
        total_bytes: i64,
        dest_dir: String,
        expected_md5: Option<String>,
        direct_url: Option<String>,
    ) -> Result<DeviceDownloadTask, BoxviError> {
        let safe_name = sanitize_filename(&file_name);
        let dest_path = PathBuf::from(&dest_dir).join(&safe_name);
        let id = format!(
            "dl-{}-{}-{}",
            item_id,
            file_id,
            SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap_or_default()
                .as_millis()
        );
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as i64;

        let task = DeviceDownloadTask {
            id: id.clone(),
            item_id,
            file_id,
            kind,
            file_name: safe_name.clone(),
            dest_path: dest_path.to_string_lossy().to_string(),
            total_bytes: total_bytes.max(0),
            downloaded_bytes: 0,
            speed_bytes_sec: 0,
            eta_seconds: 0,
            status: "downloading".into(),
            error_message: None,
            expected_md5,
            verified_ok: None,
            is_video: is_video_filename(&safe_name),
            created_at_ms: now_ms,
        };

        if let Ok(mut g) = self.tasks.lock() {
            g.insert(0, task.clone());
        }

        self.spawn_worker(clients, task.clone(), direct_url);
        Ok(task)
    }

    pub fn pause_task(&self, id: &str) {
        if let Ok(c) = self.controls.lock()
            && let Some(ctrl) = c.get(id)
        {
            ctrl.pause_flag.store(true, Ordering::SeqCst);
        }
        if let Ok(mut g) = self.tasks.lock()
            && let Some(t) = g.iter_mut().find(|x| x.id == id)
            && (t.status == "downloading" || t.status == "queued")
        {
            t.status = "paused".into();
            t.speed_bytes_sec = 0;
            t.eta_seconds = 0;
        }
    }

    pub fn resume_task(&self, clients: Arc<ApiClients>, id: &str) {
        let task_opt = {
            let Ok(mut g) = self.tasks.lock() else { return };
            let Some(t) = g.iter_mut().find(|x| x.id == id) else {
                return;
            };
            if t.status == "downloading" || t.status == "completed" {
                return;
            }
            t.status = "downloading".into();
            t.error_message = None;
            Some(t.clone())
        };
        if let Some(task) = task_opt {
            self.spawn_worker(clients, task, None);
        }
    }

    pub fn pause_all(&self) {
        let ids: Vec<String> = self
            .tasks
            .lock()
            .map(|g| {
                g.iter()
                    .filter(|t| t.status == "downloading")
                    .map(|t| t.id.clone())
                    .collect()
            })
            .unwrap_or_default();
        for id in ids {
            self.pause_task(&id);
        }
    }

    pub fn resume_all(&self, clients: Arc<ApiClients>) {
        let ids: Vec<String> = self
            .tasks
            .lock()
            .map(|g| {
                g.iter()
                    .filter(|t| t.status == "paused" || t.status == "failed")
                    .map(|t| t.id.clone())
                    .collect()
            })
            .unwrap_or_default();
        for id in ids {
            self.resume_task(clients.clone(), &id);
        }
    }

    /// Removes a download entry from the app list ONLY — NEVER deletes completed files on device!
    pub fn remove_from_list(&self, id: &str) {
        if let Ok(mut c) = self.controls.lock()
            && let Some(ctrl) = c.remove(id)
        {
            ctrl.cancel_flag.store(true, Ordering::SeqCst);
        }
        if let Ok(mut g) = self.tasks.lock() {
            g.retain(|t| t.id != id);
        }
    }

    pub fn clear_completed_from_list(&self) {
        if let Ok(mut g) = self.tasks.lock() {
            g.retain(|t| t.status != "completed");
        }
    }

    fn spawn_worker(
        &self,
        clients: Arc<ApiClients>,
        task: DeviceDownloadTask,
        direct_url: Option<String>,
    ) {
        let pause_flag = Arc::new(AtomicBool::new(false));
        let cancel_flag = Arc::new(AtomicBool::new(false));
        if let Ok(mut c) = self.controls.lock() {
            c.insert(
                task.id.clone(),
                TaskControl {
                    pause_flag: pause_flag.clone(),
                    cancel_flag: cancel_flag.clone(),
                },
            );
        }

        let tasks_ref = self.tasks.clone();
        let speed_limit = self.speed_limit_bps.clone();
        let task_id = task.id.clone();

        self.rt.spawn(async move {
            let res = run_download_loop(
                clients,
                &task,
                direct_url,
                tasks_ref.clone(),
                pause_flag.clone(),
                cancel_flag.clone(),
                speed_limit,
            )
            .await;

            if cancel_flag.load(Ordering::SeqCst) {
                return;
            }
            if pause_flag.load(Ordering::SeqCst) {
                update_task(&tasks_ref, &task_id, |t| {
                    t.status = "paused".into();
                    t.speed_bytes_sec = 0;
                    t.eta_seconds = 0;
                });
                return;
            }
            match res {
                Ok(()) => {
                    update_task(&tasks_ref, &task_id, |t| {
                        t.status = "completed".into();
                        if t.total_bytes > 0 {
                            t.downloaded_bytes = t.total_bytes;
                        }
                        t.speed_bytes_sec = 0;
                        t.eta_seconds = 0;
                        t.error_message = None;
                    });
                }
                Err(e) => {
                    update_task(&tasks_ref, &task_id, |t| {
                        t.status = "failed".into();
                        t.speed_bytes_sec = 0;
                        t.eta_seconds = 0;
                        t.error_message = Some(e);
                    });
                }
            }
        });
    }
}

async fn run_download_loop(
    clients: Arc<ApiClients>,
    task: &DeviceDownloadTask,
    direct_url: Option<String>,
    tasks_ref: Arc<Mutex<Vec<DeviceDownloadTask>>>,
    pause_flag: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
    speed_limit: Arc<AtomicI64>,
) -> Result<(), String> {
    let url = match direct_url {
        Some(u) if !u.is_empty() => u,
        _ => clients
            .request_download_link(
                task.kind,
                task.item_id,
                if task.file_id > 0 {
                    Some(task.file_id)
                } else {
                    None
                },
                task.file_id <= 0,
                false,
                true,
            )
            .await
            .map_err(|e| e.to_string())?,
    };

    let dest = PathBuf::from(&task.dest_path);
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent)
            .await
            .map_err(|e| format!("Cannot create folder: {e}"))?;
    }
    let part_path = PathBuf::from(format!("{}.boxvi.part", task.dest_path));
    let mut existing_len: u64 = fs::metadata(&part_path).await.map(|m| m.len()).unwrap_or(0);

    let mut req = clients.public_client().get(&url);
    if existing_len > 0 {
        req = req.header(RANGE, format!("bytes={existing_len}-"));
    }
    let resp = req
        .send()
        .await
        .map_err(|e| format!("Network error: {e}"))?;

    let status = resp.status().as_u16();
    if status >= 400 {
        return Err(format!("Server returned HTTP {status}"));
    }

    // If server ignored Range (200 instead of 206), start fresh
    let append = status == 206 && existing_len > 0;
    if !append {
        existing_len = 0;
    }

    let content_len = resp.content_length().unwrap_or(0);
    let total_bytes = if content_len > 0 {
        (existing_len + content_len) as i64
    } else {
        task.total_bytes
    };

    update_task(&tasks_ref, &task.id, |t| {
        t.total_bytes = total_bytes;
        t.downloaded_bytes = existing_len as i64;
    });

    let mut file = if append {
        OpenOptions::new()
            .create(true)
            .append(true)
            .open(&part_path)
            .await
            .map_err(|e| format!("File open error: {e}"))?
    } else {
        OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(&part_path)
            .await
            .map_err(|e| format!("File create error: {e}"))?
    };

    let mut stream = resp.bytes_stream();
    let mut downloaded = existing_len as i64;
    let mut window_bytes: i64 = 0;
    let mut window_start = Instant::now();
    let mut ewma_speed: f64 = 0.0;

    while let Some(chunk_res) = stream.next().await {
        if cancel_flag.load(Ordering::SeqCst) || pause_flag.load(Ordering::SeqCst) {
            let _ = file.flush().await;
            return Ok(());
        }
        let chunk = chunk_res.map_err(|e| format!("Stream interrupted: {e}"))?;
        file.write_all(&chunk)
            .await
            .map_err(|e| format!("Storage write error: {e}"))?;

        let n = chunk.len() as i64;
        downloaded += n;
        window_bytes += n;

        // Enforce optional speed limit cleanly
        let cap = speed_limit.load(Ordering::Relaxed);
        if cap > 0 {
            let expected_secs = (window_bytes as f64) / (cap as f64);
            let actual_secs = window_start.elapsed().as_secs_f64();
            if expected_secs > actual_secs {
                let sleep_ms = ((expected_secs - actual_secs) * 1000.0).min(400.0) as u64;
                if sleep_ms > 5 {
                    tokio::time::sleep(Duration::from_millis(sleep_ms)).await;
                }
            }
        }

        let elapsed = window_start.elapsed();
        if elapsed >= Duration::from_millis(500) {
            let inst_speed = (window_bytes as f64) / elapsed.as_secs_f64().max(0.05);
            ewma_speed = if ewma_speed <= 0.0 {
                inst_speed
            } else {
                ewma_speed * 0.65 + inst_speed * 0.35
            };
            let rem = (total_bytes - downloaded).max(0);
            let eta = if ewma_speed > 100.0 {
                (rem as f64 / ewma_speed) as i64
            } else {
                0
            };
            update_task(&tasks_ref, &task.id, |t| {
                t.downloaded_bytes = downloaded;
                t.speed_bytes_sec = ewma_speed as i64;
                t.eta_seconds = eta;
            });
            window_bytes = 0;
            window_start = Instant::now();
        }
    }

    file.flush()
        .await
        .map_err(|e| format!("Flush error: {e}"))?;
    drop(file);

    // Atomic rename .boxvi.part -> final file (handle conflict via auto-rename)
    let final_dest = resolve_unique_path(&dest);
    fs::rename(&part_path, &final_dest)
        .await
        .map_err(|e| format!("Rename error: {e}"))?;

    update_task(&tasks_ref, &task.id, |t| {
        t.dest_path = final_dest.to_string_lossy().to_string();
        t.downloaded_bytes = downloaded;
        if t.total_bytes <= 0 {
            t.total_bytes = downloaded;
        }
    });
    Ok(())
}

fn resolve_unique_path(dest: &Path) -> PathBuf {
    if !dest.exists() {
        return dest.to_path_buf();
    }
    let stem = dest.file_stem().and_then(|s| s.to_str()).unwrap_or("file");
    let ext = dest.extension().and_then(|s| s.to_str());
    let parent = dest.parent().unwrap_or_else(|| Path::new("."));
    for idx in 1..500 {
        let name = match ext {
            Some(e) => format!("{stem} ({idx}).{e}"),
            None => format!("{stem} ({idx})"),
        };
        let candidate = parent.join(name);
        if !candidate.exists() {
            return candidate;
        }
    }
    dest.to_path_buf()
}

fn update_task<F: FnOnce(&mut DeviceDownloadTask)>(
    tasks: &Arc<Mutex<Vec<DeviceDownloadTask>>>,
    id: &str,
    f: F,
) {
    if let Ok(mut g) = tasks.lock()
        && let Some(t) = g.iter_mut().find(|x| x.id == id)
    {
        f(t);
    }
}

pub async fn compute_file_md5(path: &str) -> Result<String, BoxviError> {
    let mut file = fs::File::open(path).await.map_err(|e| BoxviError::Io {
        message: format!("Cannot open file: {e}"),
    })?;
    let mut hasher = Md5::new();
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = file.read(&mut buf).await.map_err(|e| BoxviError::Io {
            message: e.to_string(),
        })?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}
