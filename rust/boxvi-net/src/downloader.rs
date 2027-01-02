use std::collections::HashMap;
use std::io::SeekFrom;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use boxvi_domain::{
    BoxviError, DeviceDownloadTask, ItemKind, is_video_filename, sanitize_filename,
};
use futures_util::StreamExt;
use md5::{Digest as Md5Digest, Md5};
use reqwest::header::{ACCEPT_RANGES, RANGE};
use serde::{Deserialize, Serialize};
use tokio::fs::{self, OpenOptions};
use tokio::io::{AsyncReadExt, AsyncSeekExt, AsyncWriteExt};

use crate::client::ApiClients;

/// Files >= 8 MB on CDNs advertising `Accept-Ranges: bytes` (including TorBox Hyperdrive v9.4.1)
/// automatically stream across 4 parallel HTTP Range chunks for maximum mobile throughput.
const MULTIPART_MIN_BYTES: u64 = 8 * 1024 * 1024;
const MULTIPART_CHUNKS: usize = 4;

#[derive(Debug, Clone, Serialize, Deserialize)]
struct ChunkState {
    start: u64,
    end: u64,
    downloaded: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MultipartMeta {
    total_bytes: u64,
    chunks: Vec<ChunkState>,
}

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

impl Default for DownloadManager {
    fn default() -> Self {
        Self::new()
    }
}

impl DownloadManager {
    pub fn new() -> Self {
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(4)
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
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as i64;
        let id = format!("dl-{item_id}-{file_id}-{now_ms}");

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
    let meta_path = PathBuf::from(format!("{}.boxvi.ranges", task.dest_path));

    let existing_part_len: u64 = fs::metadata(&part_path).await.map(|m| m.len()).unwrap_or(0);
    let saved_meta: Option<MultipartMeta> = if meta_path.exists() {
        fs::read(&meta_path)
            .await
            .ok()
            .and_then(|b| serde_json::from_slice::<MultipartMeta>(&b).ok())
            .filter(|m| m.total_bytes == existing_part_len && !m.chunks.is_empty())
    } else {
        None
    };

    // Prefer 4-chunk parallel multipart-range streaming when resuming a multipart file
    // OR starting fresh on a >= 8 MB file hosted on an Accept-Ranges: bytes CDN.
    if let Some(meta) = saved_meta {
        return run_multipart_download(
            clients,
            task,
            &url,
            &dest,
            &part_path,
            &meta_path,
            meta,
            tasks_ref,
            pause_flag,
            cancel_flag,
            speed_limit,
        )
        .await;
    }

    if existing_part_len == 0
        && let Some(total) = probe_range_support(clients.public_client(), &url).await
        && total >= MULTIPART_MIN_BYTES
    {
        let meta = build_multipart_plan(total, MULTIPART_CHUNKS);
        if let Ok(file) = OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(&part_path)
            .await
            && file.set_len(total).await.is_ok()
        {
            drop(file);
            save_multipart_meta(&meta_path, &meta).await;
            return run_multipart_download(
                clients,
                task,
                &url,
                &dest,
                &part_path,
                &meta_path,
                meta,
                tasks_ref,
                pause_flag,
                cancel_flag,
                speed_limit,
            )
            .await;
        }
    }

    // Fallback: single-stream sequential HTTP download with seamless Range resume.
    run_single_stream_download(
        clients,
        task,
        &url,
        &dest,
        &part_path,
        existing_part_len,
        tasks_ref,
        pause_flag,
        cancel_flag,
        speed_limit,
    )
    .await
}

async fn probe_range_support(client: &reqwest::Client, url: &str) -> Option<u64> {
    let resp = client
        .head(url)
        .timeout(Duration::from_secs(10))
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let accepts_bytes = resp
        .headers()
        .get(ACCEPT_RANGES)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.to_ascii_lowercase().contains("bytes"))
        .unwrap_or(false);
    if !accepts_bytes {
        return None;
    }
    resp.content_length()
        .filter(|&len| len >= MULTIPART_MIN_BYTES)
}

fn build_multipart_plan(total_bytes: u64, parts: usize) -> MultipartMeta {
    let count = parts.max(1) as u64;
    let base_chunk = total_bytes / count;
    let mut chunks = Vec::with_capacity(parts);
    let mut offset = 0u64;
    for i in 0..count {
        let end = if i + 1 == count {
            total_bytes - 1
        } else {
            offset + base_chunk - 1
        };
        chunks.push(ChunkState {
            start: offset,
            end,
            downloaded: 0,
        });
        offset = end + 1;
    }
    MultipartMeta {
        total_bytes,
        chunks,
    }
}

async fn save_multipart_meta(meta_path: &Path, meta: &MultipartMeta) {
    if let Ok(bytes) = serde_json::to_vec(meta) {
        let _ = fs::write(meta_path, bytes).await;
    }
}

#[allow(clippy::too_many_arguments)]
async fn run_multipart_download(
    clients: Arc<ApiClients>,
    task: &DeviceDownloadTask,
    url: &str,
    dest: &Path,
    part_path: &Path,
    meta_path: &Path,
    meta: MultipartMeta,
    tasks_ref: Arc<Mutex<Vec<DeviceDownloadTask>>>,
    pause_flag: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
    speed_limit: Arc<AtomicI64>,
) -> Result<(), String> {
    let total_bytes = meta.total_bytes;
    let initial_done: u64 = meta.chunks.iter().map(|c| c.downloaded).sum();
    let total_downloaded = Arc::new(AtomicU64::new(initial_done));
    let chunk_progress: Arc<Vec<AtomicU64>> = Arc::new(
        meta.chunks
            .iter()
            .map(|c| AtomicU64::new(c.downloaded))
            .collect(),
    );
    let abort_flag = Arc::new(AtomicBool::new(false));
    let num_chunks = meta.chunks.len().max(1) as i64;

    update_task(&tasks_ref, &task.id, |t| {
        t.total_bytes = total_bytes as i64;
        t.downloaded_bytes = initial_done as i64;
    });

    // Background telemetry reporter updating speed/ETA & checkpointing chunk offsets
    let reporter_done = total_downloaded.clone();
    let reporter_chunks = chunk_progress.clone();
    let reporter_tasks = tasks_ref.clone();
    let reporter_pause = pause_flag.clone();
    let reporter_cancel = cancel_flag.clone();
    let reporter_abort = abort_flag.clone();
    let reporter_task_id = task.id.clone();
    let reporter_meta_path = meta_path.to_path_buf();
    let meta_template = meta.clone();

    let reporter_handle = tokio::spawn(async move {
        let mut last_bytes = initial_done;
        let mut last_tick = Instant::now();
        let mut ewma_speed: f64 = 0.0;
        let mut checkpoint_ticks: u32 = 0;

        loop {
            tokio::time::sleep(Duration::from_millis(500)).await;
            if reporter_abort.load(Ordering::SeqCst)
                || reporter_pause.load(Ordering::SeqCst)
                || reporter_cancel.load(Ordering::SeqCst)
            {
                break;
            }
            let cur = reporter_done.load(Ordering::Relaxed);
            let elapsed = last_tick.elapsed().as_secs_f64().max(0.05);
            let delta = cur.saturating_sub(last_bytes);
            let inst_speed = delta as f64 / elapsed;
            ewma_speed = if ewma_speed <= 0.0 {
                inst_speed
            } else {
                ewma_speed * 0.65 + inst_speed * 0.35
            };
            let rem = total_bytes.saturating_sub(cur);
            let eta = if ewma_speed > 100.0 {
                (rem as f64 / ewma_speed) as i64
            } else {
                0
            };
            update_task(&reporter_tasks, &reporter_task_id, |t| {
                t.downloaded_bytes = cur as i64;
                t.speed_bytes_sec = ewma_speed as i64;
                t.eta_seconds = eta;
            });
            last_bytes = cur;
            last_tick = Instant::now();

            checkpoint_ticks += 1;
            if checkpoint_ticks.is_multiple_of(4) {
                let mut snap = meta_template.clone();
                for (i, c) in snap.chunks.iter_mut().enumerate() {
                    c.downloaded = reporter_chunks[i].load(Ordering::Relaxed);
                }
                save_multipart_meta(&reporter_meta_path, &snap).await;
            }
        }
    });

    // Spawn parallel chunk workers writing to disjoint byte offsets in the pre-allocated .boxvi.part
    let mut handles = Vec::with_capacity(meta.chunks.len());
    for (idx, chunk) in meta.chunks.iter().cloned().enumerate() {
        let client = clients.public_client().clone();
        let url_owned = url.to_string();
        let path_owned = part_path.to_path_buf();
        let done_counter = total_downloaded.clone();
        let chunk_counter = chunk_progress.clone();
        let pause_f = pause_flag.clone();
        let cancel_f = cancel_flag.clone();
        let abort_f = abort_flag.clone();
        let cap_ref = speed_limit.clone();

        handles.push(tokio::spawn(async move {
            let chunk_len = chunk.end - chunk.start + 1;
            if chunk.downloaded >= chunk_len {
                return Ok(());
            }
            let resume_start = chunk.start + chunk.downloaded;
            let resp = client
                .get(&url_owned)
                .header(RANGE, format!("bytes={resume_start}-{}", chunk.end))
                .send()
                .await
                .map_err(|e| format!("Range chunk {idx} failed: {e}"))?;

            let status = resp.status().as_u16();
            if status != 206
                && !(status == 200 && resume_start == 0 && chunk.end + 1 == total_bytes)
            {
                return Err(format!("Range chunk {idx} returned HTTP {status}"));
            }

            let mut file = OpenOptions::new()
                .write(true)
                .open(&path_owned)
                .await
                .map_err(|e| format!("Part open error: {e}"))?;
            file.seek(SeekFrom::Start(resume_start))
                .await
                .map_err(|e| format!("Part seek error: {e}"))?;

            let mut stream = resp.bytes_stream();
            let mut written_in_chunk = chunk.downloaded;
            let mut win_bytes: i64 = 0;
            let mut win_start = Instant::now();

            while let Some(res) = stream.next().await {
                if cancel_f.load(Ordering::SeqCst)
                    || pause_f.load(Ordering::SeqCst)
                    || abort_f.load(Ordering::SeqCst)
                {
                    let _ = file.flush().await;
                    return Ok(());
                }
                let bytes = res.map_err(|e| format!("Chunk {idx} stream interrupted: {e}"))?;
                let remaining = chunk_len.saturating_sub(written_in_chunk) as usize;
                let slice = if bytes.len() > remaining {
                    &bytes[..remaining]
                } else {
                    &bytes[..]
                };
                if slice.is_empty() {
                    break;
                }
                file.write_all(slice)
                    .await
                    .map_err(|e| format!("Storage write error: {e}"))?;

                let n = slice.len() as u64;
                written_in_chunk += n;
                chunk_counter[idx].store(written_in_chunk, Ordering::Relaxed);
                done_counter.fetch_add(n, Ordering::Relaxed);
                win_bytes += n as i64;

                let cap = cap_ref.load(Ordering::Relaxed);
                if cap > 0 {
                    let per_worker_cap = (cap / num_chunks).max(16_384);
                    let expected_secs = win_bytes as f64 / per_worker_cap as f64;
                    let actual_secs = win_start.elapsed().as_secs_f64();
                    if expected_secs > actual_secs {
                        let sleep_ms = ((expected_secs - actual_secs) * 1000.0).min(300.0) as u64;
                        if sleep_ms > 5 {
                            tokio::time::sleep(Duration::from_millis(sleep_ms)).await;
                        }
                    }
                    if win_start.elapsed() >= Duration::from_secs(1) {
                        win_bytes = 0;
                        win_start = Instant::now();
                    }
                }
            }

            file.flush()
                .await
                .map_err(|e| format!("Flush error: {e}"))?;
            Ok(())
        }));
    }

    let mut first_err: Option<String> = None;
    for handle in handles {
        match handle.await {
            Ok(Ok(())) => {}
            Ok(Err(e)) => {
                abort_flag.store(true, Ordering::SeqCst);
                if first_err.is_none() {
                    first_err = Some(e);
                }
            }
            Err(e) => {
                abort_flag.store(true, Ordering::SeqCst);
                if first_err.is_none() {
                    first_err = Some(format!("Worker panicked: {e}"));
                }
            }
        }
    }

    abort_flag.store(true, Ordering::SeqCst);
    let _ = reporter_handle.await;

    // Save exact chunk offsets on pause or error so resume picks up every chunk cleanly!
    let mut final_meta = meta;
    for (i, c) in final_meta.chunks.iter_mut().enumerate() {
        c.downloaded = chunk_progress[i].load(Ordering::Relaxed);
    }

    if cancel_flag.load(Ordering::SeqCst) {
        let _ = fs::remove_file(meta_path).await;
        let _ = fs::remove_file(part_path).await;
        return Ok(());
    }
    if pause_flag.load(Ordering::SeqCst) {
        save_multipart_meta(meta_path, &final_meta).await;
        return Ok(());
    }
    if let Some(err) = first_err {
        save_multipart_meta(meta_path, &final_meta).await;
        return Err(err);
    }

    let _ = fs::remove_file(meta_path).await;
    let final_dest = resolve_unique_path(dest);
    fs::rename(part_path, &final_dest)
        .await
        .map_err(|e| format!("Rename error: {e}"))?;

    update_task(&tasks_ref, &task.id, |t| {
        t.dest_path = final_dest.to_string_lossy().to_string();
        t.downloaded_bytes = total_bytes as i64;
        t.total_bytes = total_bytes as i64;
    });
    Ok(())
}

#[allow(clippy::too_many_arguments)]
async fn run_single_stream_download(
    clients: Arc<ApiClients>,
    task: &DeviceDownloadTask,
    url: &str,
    dest: &Path,
    part_path: &Path,
    mut existing_len: u64,
    tasks_ref: Arc<Mutex<Vec<DeviceDownloadTask>>>,
    pause_flag: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
    speed_limit: Arc<AtomicI64>,
) -> Result<(), String> {
    let mut req = clients.public_client().get(url);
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
            .open(part_path)
            .await
            .map_err(|e| format!("File open error: {e}"))?
    } else {
        OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(part_path)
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

    let final_dest = resolve_unique_path(dest);
    fs::rename(part_path, &final_dest)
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn multipart_plan_covers_exact_file_range() {
        let plan = build_multipart_plan(100_000_003, 4);
        assert_eq!(plan.chunks.len(), 4);
        assert_eq!(plan.chunks[0].start, 0);
        assert_eq!(plan.chunks[3].end, 100_000_002);
        let sum: u64 = plan.chunks.iter().map(|c| c.end - c.start + 1).sum();
        assert_eq!(sum, 100_000_003);
        for w in plan.chunks.windows(2) {
            assert_eq!(w[0].end + 1, w[1].start);
        }
    }
}
