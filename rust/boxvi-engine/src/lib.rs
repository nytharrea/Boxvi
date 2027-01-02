#![forbid(unsafe_code)]

use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant};

use boxvi_domain::*;
use boxvi_net::{ApiClients, DownloadManager, check_latest_release, compute_file_md5};
use boxvi_storage::LocalStore;

const LINK_CACHE_TTL: Duration = Duration::from_secs(12 * 60);

pub struct CoreEngine {
    clients: Arc<ApiClients>,
    downloads: Arc<DownloadManager>,
    store: Arc<LocalStore>,
    telemetry: Mutex<SpeedTelemetry>,
    link_cache: Mutex<HashMap<String, (Instant, String)>>,
    speedtest_servers: RwLock<Vec<SpeedtestServer>>,
    cdn_benchmarks: RwLock<HashMap<String, CdnBenchmarkResult>>,
    cached_library: RwLock<Vec<LibraryItem>>,
}

impl CoreEngine {
    pub fn new() -> Result<Self, BoxviError> {
        Ok(Self {
            clients: Arc::new(ApiClients::new()?),
            downloads: Arc::new(DownloadManager::new()),
            store: Arc::new(LocalStore::new()),
            telemetry: Mutex::new(SpeedTelemetry::new()),
            link_cache: Mutex::new(HashMap::new()),
            speedtest_servers: RwLock::new(Vec::new()),
            cdn_benchmarks: RwLock::new(HashMap::new()),
            cached_library: RwLock::new(Vec::new()),
        })
    }

    pub fn init_storage(&self, data_dir: &str) -> Result<AppPreferences, BoxviError> {
        self.store.set_root_dir(data_dir)?;
        let prefs = self.store.load_prefs();
        self.downloads.set_speed_limit_mbps(prefs.speed_limit_mbps);
        if let Some(snap) = self.store.load_home_snapshot()
            && let Ok(mut guard) = self.cached_library.write()
        {
            *guard = snap.library;
        }
        Ok(prefs)
    }

    pub fn set_api_key(&self, api_key: Option<String>) {
        self.clients.set_api_key(api_key);
        self.clear_link_cache();
    }

    pub fn clear_link_cache(&self) {
        if let Ok(mut cache) = self.link_cache.lock() {
            cache.clear();
        }
    }

    // =========================================================================
    // PERSISTENT PREFERENCES, SNAPSHOTS & SESSION LIFECYCLE
    // =========================================================================

    pub fn load_prefs(&self) -> AppPreferences {
        self.store.load_prefs()
    }

    pub fn save_prefs(&self, prefs: &AppPreferences) -> Result<(), BoxviError> {
        self.downloads.set_speed_limit_mbps(prefs.speed_limit_mbps);
        self.store.save_prefs(prefs)
    }

    pub fn bootstrap_snapshot(&self) -> Option<HomeSnapshot> {
        let snap = self.store.load_home_snapshot()?;
        if let Ok(mut guard) = self.cached_library.write() {
            *guard = snap.library.clone();
        }
        Some(snap)
    }

    pub fn save_snapshot(&self, snapshot: &HomeSnapshot) -> Result<(), BoxviError> {
        if let Ok(mut guard) = self.cached_library.write() {
            *guard = snapshot.library.clone();
        }
        self.store.save_home_snapshot(snapshot)
    }

    pub fn wipe_session(&self) {
        self.clients.set_api_key(None);
        self.clear_link_cache();
        self.store.wipe_session_data();
        if let Ok(mut g) = self.cached_library.write() {
            g.clear();
        }
        if let Ok(mut t) = self.telemetry.lock() {
            t.reset();
        }
    }

    pub fn record_continue_watching(
        &self,
        entry: ContinueWatchingEntry,
    ) -> Result<AppPreferences, BoxviError> {
        let mut prefs = self.store.load_prefs();
        prefs.continue_watching.retain(|e| e.id != entry.id);
        prefs.continue_watching.insert(0, entry);
        prefs.continue_watching.truncate(12);
        self.store.save_prefs(&prefs)?;
        Ok(prefs)
    }

    pub fn add_watch_addon(&self, addon: UserWatchAddon) -> Result<AppPreferences, BoxviError> {
        let mut prefs = self.store.load_prefs();
        prefs
            .user_watch_addons
            .retain(|a| !a.manifest_url.eq_ignore_ascii_case(&addon.manifest_url));
        prefs.user_watch_addons.push(addon);
        self.store.save_prefs(&prefs)?;
        Ok(prefs)
    }

    pub fn toggle_watch_addon(
        &self,
        id: &str,
        enabled: bool,
    ) -> Result<AppPreferences, BoxviError> {
        let mut prefs = self.store.load_prefs();
        for a in &mut prefs.user_watch_addons {
            if a.id == id {
                a.enabled = enabled;
            }
        }
        self.store.save_prefs(&prefs)?;
        Ok(prefs)
    }

    pub fn move_watch_addon(&self, id: &str, delta: i32) -> Result<AppPreferences, BoxviError> {
        let mut prefs = self.store.load_prefs();
        if let Some(idx) = prefs.user_watch_addons.iter().position(|a| a.id == id) {
            let target = (idx as i32 + delta)
                .clamp(0, prefs.user_watch_addons.len().saturating_sub(1) as i32)
                as usize;
            if target != idx {
                let item = prefs.user_watch_addons.remove(idx);
                prefs.user_watch_addons.insert(target, item);
                self.store.save_prefs(&prefs)?;
            }
        }
        Ok(prefs)
    }

    pub fn remove_watch_addon(&self, id: &str) -> Result<AppPreferences, BoxviError> {
        let mut prefs = self.store.load_prefs();
        prefs.user_watch_addons.retain(|a| a.id != id);
        self.store.save_prefs(&prefs)?;
        Ok(prefs)
    }

    // =========================================================================
    // LIBRARY SYNC, FAST ACTIVE POLLING, TELEMETRY & CLOUD ALERTS
    // =========================================================================

    fn record_telemetry_and_alerts(&self, library: &[LibraryItem]) -> PollTickResult {
        let prefs = self.store.load_prefs();
        let down_bps: i64 = library
            .iter()
            .filter(|i| i.is_active)
            .map(|i| i.download_speed.max(0))
            .sum();
        let up_bps: i64 = library.iter().map(|i| i.upload_speed.max(0)).sum();
        let dev_bps: i64 = self
            .downloads
            .list_tasks()
            .iter()
            .filter(|t| t.status == "downloading")
            .map(|t| t.speed_bytes_sec.max(0))
            .sum();

        let telemetry = if let Ok(mut t) = self.telemetry.lock() {
            t.push_torbox_bps(down_bps, up_bps);
            t.push_device_bps(dev_bps);
            t.snapshot()
        } else {
            SpeedTelemetry::new().snapshot()
        };

        let mut tracker = self.store.load_alert_tracker();
        let raw_alerts = diff_transfer_alerts(&mut tracker, library, prefs.clean_titles);
        let _ = self.store.save_alert_tracker(&tracker);
        let alerts = if prefs.phone_cloud_alerts {
            raw_alerts
        } else {
            Vec::new()
        };
        let has_active_transfers = library.iter().any(|i| i.is_active);

        PollTickResult {
            library: library.to_vec(),
            telemetry,
            alerts,
            has_active_transfers,
        }
    }

    pub fn push_device_telemetry_tick(&self) -> SpeedTelemetrySnapshot {
        let dev_bps: i64 = self
            .downloads
            .list_tasks()
            .iter()
            .filter(|t| t.status == "downloading")
            .map(|t| t.speed_bytes_sec.max(0))
            .sum();
        if let Ok(mut t) = self.telemetry.lock() {
            t.push_device_bps(dev_bps);
            t.snapshot()
        } else {
            SpeedTelemetry::new().snapshot()
        }
    }

    pub fn get_telemetry_snapshot(&self) -> SpeedTelemetrySnapshot {
        self.telemetry
            .lock()
            .map(|t| t.snapshot())
            .unwrap_or_else(|_| SpeedTelemetry::new().snapshot())
    }

    pub async fn sync_full_library(
        &self,
        bypass_cache: bool,
    ) -> Result<PollTickResult, BoxviError> {
        let library = self.clients.get_unified_library(bypass_cache).await?;
        if let Ok(mut guard) = self.cached_library.write() {
            *guard = library.clone();
        }
        Ok(self.record_telemetry_and_alerts(&library))
    }

    /// Lightweight live polling tick: queries `active=true&files=false` first and merges
    /// updates into the cached library. If any previously active item finished or disappeared
    /// from the active set, automatically fetches a full refresh to populate files and emit alerts.
    pub async fn poll_active_tick(&self) -> Result<PollTickResult, BoxviError> {
        let prev_library = self
            .cached_library
            .read()
            .map(|g| g.clone())
            .unwrap_or_default();
        if prev_library.is_empty() {
            return self.sync_full_library(true).await;
        }

        let prev_active_keys: HashSet<(ItemKind, i64)> = prev_library
            .iter()
            .filter(|i| i.is_active)
            .map(|i| (i.kind, i.id))
            .collect();

        let active_light = self.clients.get_active_library_light().await?;
        let active_map: HashMap<(ItemKind, i64), LibraryItem> = active_light
            .into_iter()
            .map(|item| ((item.kind, item.id), item))
            .collect();

        // Did any previously active transfer finish or drop out of active list?
        let any_finished = prev_active_keys.iter().any(|k| !active_map.contains_key(k));
        if any_finished {
            return self.sync_full_library(true).await;
        }

        // Merge fresh active progress/speeds into cached library while preserving full `files` arrays
        let mut merged = prev_library;
        let mut seen: HashSet<(ItemKind, i64)> = HashSet::new();
        for existing in &mut merged {
            let key = (existing.kind, existing.id);
            if let Some(fresh) = active_map.get(&key) {
                seen.insert(key);
                let preserved_files = existing.files.clone();
                *existing = fresh.clone();
                if existing.files.is_empty() {
                    existing.files = preserved_files;
                }
            }
        }
        // Any brand-new active item added externally?
        let mut added_new = false;
        for (key, fresh) in active_map {
            if !seen.contains(&key) {
                merged.insert(0, fresh);
                added_new = true;
            }
        }
        if added_new {
            merged.sort_by(|a, b| b.created_at.cmp(&a.created_at));
        }
        if let Ok(mut guard) = self.cached_library.write() {
            *guard = merged.clone();
        }
        Ok(self.record_telemetry_and_alerts(&merged))
    }

    /// Background-safe check invoked by Android `JobScheduler` (`CloudTransferCheckJobService`).
    /// Never uses Google FCM. Returns newly completed/failed transfer alerts and whether
    /// any active transfers remain (so the OS job automatically cancels itself when idle).
    pub async fn check_background_alerts(&self) -> Result<BackgroundAlertResult, BoxviError> {
        let prefs = self.store.load_prefs();
        if !prefs.phone_cloud_alerts || self.clients.get_api_key().is_none() {
            return Ok(BackgroundAlertResult {
                alerts: Vec::new(),
                has_active_transfers: false,
            });
        }

        let mut tracker = self.store.load_alert_tracker();
        let active_light = self.clients.get_active_library_light().await?;
        let active_keys_now: HashSet<String> = active_light.iter().map(item_alert_key).collect();

        // If every previously tracked active transfer is still active, avoid fetching full list!
        let any_completed_candidate = tracker.initialized
            && tracker
                .active_keys
                .iter()
                .any(|k| !active_keys_now.contains(k));

        if !any_completed_candidate {
            tracker.initialized = true;
            tracker.active_keys = active_light.iter().map(item_alert_key).collect();
            let _ = self.store.save_alert_tracker(&tracker);
            return Ok(BackgroundAlertResult {
                alerts: Vec::new(),
                has_active_transfers: !active_light.is_empty(),
            });
        }

        // At least one active transfer finished/errored — fetch full library to confirm status & title!
        let library = self.clients.get_unified_library(true).await?;
        let alerts = diff_transfer_alerts(&mut tracker, &library, prefs.clean_titles);
        let _ = self.store.save_alert_tracker(&tracker);
        let has_active_transfers = library.iter().any(|i| i.is_active);
        Ok(BackgroundAlertResult {
            alerts,
            has_active_transfers,
        })
    }

    // =========================================================================
    // CDN MANAGEMENT & LIVE BENCHMARKING (All 20 TorBox Hyperdrive Nodes)
    // =========================================================================

    pub async fn get_cdn_nodes(&self, force_refresh: bool) -> Result<Vec<CdnNode>, BoxviError> {
        let mut servers = self
            .speedtest_servers
            .read()
            .map(|g| g.clone())
            .unwrap_or_default();
        if (force_refresh || servers.is_empty())
            && let Ok(live) = self.clients.get_speedtest_servers().await
        {
            if let Ok(mut guard) = self.speedtest_servers.write() {
                *guard = live.clone();
            }
            servers = live;
        }
        let mut nodes = merge_cdn_nodes(&servers);
        if let Ok(bench) = self.cdn_benchmarks.read() {
            for node in &mut nodes {
                let norm = normalize_cdn_code(&node.code);
                if let Some(res) = bench.get(&norm) {
                    node.ping_ms = Some(res.ping_ms);
                    node.speed_mbps = Some(res.speed_mbps);
                }
            }
        }
        Ok(nodes)
    }

    pub async fn select_cdn(&self, region_code: &str) -> Result<String, BoxviError> {
        let norm = normalize_cdn_code(region_code);
        let patch = build_cdn_setting_patch(&norm);
        let detail = self.clients.update_user_settings_json(&patch).await?;
        self.clear_link_cache();
        let mut prefs = self.store.load_prefs();
        prefs.preferred_cdn = norm;
        let _ = self.store.save_prefs(&prefs);
        Ok(detail)
    }

    pub async fn benchmark_cdn(&self, region_code: &str) -> Result<CdnBenchmarkResult, BoxviError> {
        let norm = normalize_cdn_code(region_code);
        let nodes = self.get_cdn_nodes(false).await?;
        let target = nodes
            .iter()
            .find(|n| n.code.eq_ignore_ascii_case(&norm))
            .cloned();
        let name = target
            .as_ref()
            .map(|n| n.name.clone())
            .unwrap_or_else(|| cdn_short_label(&norm));

        let test_url = match target.and_then(|n| n.test_url) {
            Some(u) if !u.is_empty() => u,
            _ => self
                .clients
                .resolve_region_speedtest_url(&norm)
                .await
                .ok_or_else(|| BoxviError::Network {
                    message: format!("No speedtest endpoint available for {name}."),
                })?,
        };

        let result = self
            .clients
            .benchmark_cdn_node(&norm, &name, &test_url)
            .await?;
        if let Ok(mut guard) = self.cdn_benchmarks.write() {
            guard.insert(norm, result.clone());
        }
        Ok(result)
    }

    // =========================================================================
    // CACHED DOWNLOAD LINKS & BATCH LINKS
    // =========================================================================

    pub async fn get_cached_download_link(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_id: Option<i64>,
        zip_link: bool,
        redirect_permalink: bool,
        append_name: bool,
    ) -> Result<String, BoxviError> {
        if redirect_permalink {
            return self
                .clients
                .request_download_link(kind, item_id, file_id, zip_link, true, append_name)
                .await;
        }
        let cache_key = format!(
            "{}:{}:{}:{}:{}",
            kind.unified_type(),
            item_id,
            file_id.unwrap_or(-1),
            zip_link,
            append_name
        );
        if let Ok(cache) = self.link_cache.lock()
            && let Some((ts, url)) = cache.get(&cache_key)
            && ts.elapsed() < LINK_CACHE_TTL
        {
            return Ok(url.clone());
        }
        let url = self
            .clients
            .request_download_link(kind, item_id, file_id, zip_link, false, append_name)
            .await?;
        if let Ok(mut cache) = self.link_cache.lock() {
            cache.insert(cache_key, (Instant::now(), url.clone()));
        }
        Ok(url)
    }

    pub async fn get_batch_download_links(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_ids: Vec<i64>,
    ) -> Result<Vec<BatchDownloadLink>, BoxviError> {
        let links = self
            .clients
            .request_batch_download_links(kind, item_id, file_ids)
            .await?;
        if let Ok(mut cache) = self.link_cache.lock() {
            let now = Instant::now();
            for entry in &links {
                let k = format!(
                    "{}:{}:{}:false:true",
                    kind.unified_type(),
                    item_id,
                    entry.file_id
                );
                cache.insert(k, (now, entry.url.clone()));
            }
        }
        Ok(links)
    }

    // =========================================================================
    // DELEGATED TORBOX, WATCH, AI, DOWNLOADER & RELEASE OPERATIONS
    // =========================================================================

    pub async fn start_device_auth(&self) -> Result<DeviceAuthStart, BoxviError> {
        self.clients.start_device_auth().await
    }

    pub async fn poll_device_auth(&self, device_code: &str) -> Result<DeviceAuthPoll, BoxviError> {
        self.clients.poll_device_auth(device_code).await
    }

    pub async fn verify_and_get_profile(
        &self,
        api_key: Option<String>,
    ) -> Result<UserProfile, BoxviError> {
        let prof = self.clients.get_user_me(api_key.clone()).await?;
        if let Some(k) = api_key {
            self.set_api_key(Some(k));
        }
        // Keep local CDN preference synced with authoritative TorBox settings
        let tb = parse_torbox_settings(&prof.settings_json);
        let mut prefs = self.store.load_prefs();
        if prefs.preferred_cdn != tb.cdn_selection {
            prefs.preferred_cdn = tb.cdn_selection;
            let _ = self.store.save_prefs(&prefs);
        }
        Ok(prof)
    }

    pub async fn get_user_stats(&self, grouping: &str) -> Result<UserStats, BoxviError> {
        self.clients.get_user_stats(grouping).await
    }

    pub async fn get_subscriptions(&self) -> Result<Vec<SubscriptionRecord>, BoxviError> {
        self.clients.get_subscriptions().await
    }

    pub async fn get_transactions(&self) -> Result<Vec<TransactionRecord>, BoxviError> {
        self.clients.get_transactions().await
    }

    pub async fn get_transaction_pdf(&self, transaction_id: &str) -> Result<Vec<u8>, BoxviError> {
        self.clients.get_transaction_pdf(transaction_id).await
    }

    pub async fn get_referral_data(&self) -> Result<ReferralData, BoxviError> {
        self.clients.get_referral_data().await
    }

    pub async fn add_referral_code(&self, code: &str) -> Result<String, BoxviError> {
        self.clients.add_referral_code(code).await
    }

    pub async fn update_user_settings_json(&self, patch_json: &str) -> Result<String, BoxviError> {
        if patch_json.contains("cdn_selection") {
            self.clear_link_cache();
        }
        self.clients.update_user_settings_json(patch_json).await
    }

    pub async fn request_confirmation_code(&self) -> Result<String, BoxviError> {
        self.clients.request_confirmation_code().await
    }

    pub async fn delete_account(&self, confirmation_code: &str) -> Result<String, BoxviError> {
        let msg = self.clients.delete_account(confirmation_code).await?;
        self.wipe_session();
        Ok(msg)
    }

    pub async fn get_unified_library(
        &self,
        bypass_cache: bool,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        let items = self.clients.get_unified_library(bypass_cache).await?;
        if let Ok(mut guard) = self.cached_library.write() {
            *guard = items.clone();
        }
        Ok(items)
    }

    pub async fn search_downloads(
        &self,
        query: &str,
        kind_filter: Option<ItemKind>,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        self.clients.search_downloads(query, kind_filter).await
    }

    pub async fn get_item_detail(
        &self,
        kind: ItemKind,
        id: i64,
    ) -> Result<LibraryItem, BoxviError> {
        self.clients.get_item_detail(kind, id).await
    }

    pub async fn get_queued_downloads(&self) -> Result<Vec<QueuedItem>, BoxviError> {
        self.clients.get_queued_downloads().await
    }

    pub async fn check_cached(
        &self,
        kind: ItemKind,
        hashes: Vec<String>,
    ) -> Result<Vec<String>, BoxviError> {
        self.clients.check_cached(kind, hashes).await
    }

    pub async fn get_torrent_info(
        &self,
        hash_or_magnet: &str,
    ) -> Result<TorrentPreviewInfo, BoxviError> {
        self.clients.get_torrent_info(hash_or_magnet).await
    }

    pub async fn magnet_to_torrent_file(&self, magnet: &str) -> Result<Vec<u8>, BoxviError> {
        self.clients.magnet_to_torrent_file(magnet).await
    }

    pub async fn create_torrent_magnet(
        &self,
        magnet: &str,
        name: Option<String>,
        seed: i32,
        allow_zip: bool,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_torrent_magnet(magnet, name, seed, allow_zip, as_queued, add_only_if_cached)
            .await
    }

    pub async fn create_torrent_file(
        &self,
        bytes: Vec<u8>,
        filename: &str,
        seed: i32,
        allow_zip: bool,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_torrent_file(
                bytes,
                filename,
                seed,
                allow_zip,
                as_queued,
                add_only_if_cached,
            )
            .await
    }

    pub async fn create_webdl(
        &self,
        link: &str,
        password: Option<String>,
        name: Option<String>,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_webdl(link, password, name, as_queued, add_only_if_cached)
            .await
    }

    pub async fn create_usenet_link(
        &self,
        link: &str,
        password: Option<String>,
        name: Option<String>,
        post_processing: i32,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_usenet_link(
                link,
                password,
                name,
                post_processing,
                as_queued,
                add_only_if_cached,
            )
            .await
    }

    pub async fn create_usenet_file(
        &self,
        bytes: Vec<u8>,
        filename: &str,
        password: Option<String>,
        post_processing: i32,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_usenet_file(
                bytes,
                filename,
                password,
                post_processing,
                as_queued,
                add_only_if_cached,
            )
            .await
    }

    pub async fn control_item(
        &self,
        kind: ItemKind,
        id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        self.clients.control_item(kind, id, operation).await
    }

    pub async fn control_queued(
        &self,
        queued_id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        self.clients.control_queued(queued_id, operation).await
    }

    pub async fn edit_item(
        &self,
        kind: ItemKind,
        id: i64,
        name: Option<String>,
        tags: Option<Vec<String>>,
        airlocked: Option<bool>,
    ) -> Result<String, BoxviError> {
        self.clients
            .edit_item(kind, id, name, tags, airlocked)
            .await
    }

    pub async fn report_item(
        &self,
        kind: ItemKind,
        id: i64,
        reason: &str,
        comment: Option<String>,
    ) -> Result<String, BoxviError> {
        self.clients.report_item(kind, id, reason, comment).await
    }

    pub async fn export_torrent_magnet(&self, torrent_id: i64) -> Result<String, BoxviError> {
        self.clients.export_torrent_magnet(torrent_id).await
    }

    #[allow(clippy::too_many_arguments)]
    pub async fn create_hls_stream(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_id: i64,
        audio_index: i32,
        subtitle_index: Option<i32>,
        resolution_index: Option<i32>,
        scrobble: bool,
    ) -> Result<HlsStreamResult, BoxviError> {
        self.clients
            .create_hls_stream(
                kind,
                item_id,
                file_id,
                audio_index,
                subtitle_index,
                resolution_index,
                scrobble,
            )
            .await
    }

    pub async fn get_cloud_jobs(&self) -> Result<Vec<CloudJob>, BoxviError> {
        self.clients.get_cloud_jobs().await
    }

    pub async fn cancel_cloud_job(&self, job_id: i64) -> Result<String, BoxviError> {
        self.clients.cancel_cloud_job(job_id).await
    }

    pub async fn send_to_cloud(
        &self,
        provider: &str,
        kind: ItemKind,
        item_id: i64,
        file_id: Option<i64>,
        zip: bool,
        provider_token: Option<String>,
    ) -> Result<String, BoxviError> {
        self.clients
            .send_to_cloud(provider, kind, item_id, file_id, zip, provider_token)
            .await
    }

    pub async fn get_oauth_trackers(&self) -> Result<Vec<OAuthTrackerStatus>, BoxviError> {
        self.clients.get_oauth_trackers().await
    }

    pub async fn disconnect_oauth_tracker(&self, provider: &str) -> Result<String, BoxviError> {
        self.clients.disconnect_oauth_tracker(provider).await
    }

    pub async fn get_rss_feeds(&self) -> Result<Vec<RssFeedItem>, BoxviError> {
        self.clients.get_rss_feeds().await
    }

    pub async fn add_rss_feed(
        &self,
        url: &str,
        name: &str,
        do_regex: Option<String>,
        dont_regex: Option<String>,
        scan_interval: i32,
        kind: ItemKind,
    ) -> Result<String, BoxviError> {
        self.clients
            .add_rss_feed(url, name, do_regex, dont_regex, scan_interval, kind)
            .await
    }

    pub async fn modify_rss_feed(
        &self,
        rss_feed_id: i64,
        name: Option<String>,
        do_regex: Option<String>,
        dont_regex: Option<String>,
        scan_interval: Option<i32>,
        kind: ItemKind,
    ) -> Result<String, BoxviError> {
        self.clients
            .modify_rss_feed(rss_feed_id, name, do_regex, dont_regex, scan_interval, kind)
            .await
    }

    pub async fn get_rss_feed_items(
        &self,
        rss_feed_id: i64,
    ) -> Result<Vec<RssEntryItem>, BoxviError> {
        self.clients.get_rss_feed_items(rss_feed_id).await
    }

    pub async fn control_rss_feed(
        &self,
        rss_feed_id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        self.clients.control_rss_feed(rss_feed_id, operation).await
    }

    pub async fn get_tags(&self) -> Result<Vec<TagRecord>, BoxviError> {
        self.clients.get_tags().await
    }

    pub async fn edit_tag(&self, tag_id: i64, new_name: &str) -> Result<String, BoxviError> {
        self.clients.edit_tag(tag_id, new_name).await
    }

    pub async fn delete_tag(&self, tag_id: i64) -> Result<String, BoxviError> {
        self.clients.delete_tag(tag_id).await
    }

    pub async fn get_notifications(&self) -> Result<Vec<TorboxNotificationItem>, BoxviError> {
        self.clients.get_notifications().await
    }

    pub async fn clear_notifications(
        &self,
        notification_id: Option<i64>,
    ) -> Result<String, BoxviError> {
        self.clients.clear_notifications(notification_id).await
    }

    pub async fn send_test_notification(&self) -> Result<String, BoxviError> {
        self.clients.send_test_notification().await
    }

    pub async fn get_assistant_usage(&self) -> Result<AssistantUsage, BoxviError> {
        self.clients.get_assistant_usage().await
    }

    pub async fn list_assistant_conversations(
        &self,
    ) -> Result<Vec<AssistantConversationSummary>, BoxviError> {
        self.clients.list_assistant_conversations().await
    }

    pub async fn get_assistant_conversation(
        &self,
        session_id: &str,
        since: Option<i64>,
    ) -> Result<Option<AssistantConversationDetail>, BoxviError> {
        self.clients
            .get_assistant_conversation(session_id, since)
            .await
    }

    pub async fn delete_assistant_conversation(
        &self,
        session_id: &str,
    ) -> Result<String, BoxviError> {
        self.clients.delete_assistant_conversation(session_id).await
    }

    pub async fn delete_all_assistant_conversations(&self) -> Result<i32, BoxviError> {
        self.clients.delete_all_assistant_conversations().await
    }

    #[allow(clippy::too_many_arguments)]
    pub async fn chat_assistant_stream<FSession, FTool, FDelta, FSupport, FUsage>(
        &self,
        message: &str,
        session_id: Option<String>,
        files: Vec<AssistantAttachment>,
        on_session: FSession,
        on_tool: FTool,
        on_delta: FDelta,
        on_support: FSupport,
        on_usage: FUsage,
    ) -> Result<AssistantReply, BoxviError>
    where
        FSession: Fn(String),
        FTool: Fn(String),
        FDelta: Fn(String),
        FSupport: Fn(String),
        FUsage: Fn(f64, Option<String>),
    {
        self.clients
            .chat_assistant_stream(
                message, session_id, files, on_session, on_tool, on_delta, on_support, on_usage,
            )
            .await
    }

    pub async fn get_speedtest_servers(&self) -> Result<Vec<SpeedtestServer>, BoxviError> {
        self.clients.get_speedtest_servers().await
    }

    pub async fn run_cdn_speedtest(&self, test_url: &str) -> Result<f64, BoxviError> {
        self.clients.run_cdn_speedtest(test_url).await
    }

    pub async fn get_service_status(&self) -> Result<ServiceStatus, BoxviError> {
        self.clients.get_service_status().await
    }

    pub async fn get_hosters(&self) -> Result<Vec<HosterRecord>, BoxviError> {
        self.clients.get_hosters().await
    }

    pub async fn get_usenet_provider_info(&self) -> Result<UsenetProviderInfo, BoxviError> {
        self.clients.get_usenet_provider_info().await
    }

    pub async fn reset_usenet_password(&self) -> Result<String, BoxviError> {
        self.clients.reset_usenet_password().await
    }

    pub async fn fetch_watch_catalog(
        &self,
        media_type: &str,
        search_query: Option<String>,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<Vec<WatchCatalogItem>, BoxviError> {
        self.clients
            .fetch_watch_catalog(media_type, search_query, addon_urls, cinemeta_enabled)
            .await
    }

    pub async fn fetch_watch_detail(
        &self,
        media_type: &str,
        content_id: &str,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<WatchDetailMeta, BoxviError> {
        self.clients
            .fetch_watch_detail(media_type, content_id, addon_urls, cinemeta_enabled)
            .await
    }

    pub async fn fetch_addon_manifest(
        &self,
        manifest_url: &str,
    ) -> Result<AddonManifestInfo, BoxviError> {
        self.clients.fetch_addon_manifest(manifest_url).await
    }

    pub async fn query_user_watch_addons(
        &self,
        addon_urls: Vec<String>,
        media_type: &str,
        content_id: &str,
        external_imdb_id: Option<&str>,
        season: i32,
        episode: i32,
    ) -> Result<Vec<WatchStreamCandidate>, BoxviError> {
        self.clients
            .query_user_watch_addons(
                addon_urls,
                media_type,
                content_id,
                external_imdb_id,
                season,
                episode,
            )
            .await
    }

    pub fn set_download_speed_limit_mbps(&self, mb_per_sec: i32) {
        self.downloads.set_speed_limit_mbps(mb_per_sec);
    }

    pub fn list_device_downloads(&self) -> Vec<DeviceDownloadTask> {
        self.downloads.list_tasks()
    }

    #[allow(clippy::too_many_arguments)]
    pub fn enqueue_device_download(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_id: i64,
        file_name: String,
        total_bytes: i64,
        dest_dir: String,
        expected_md5: Option<String>,
        direct_url: Option<String>,
    ) -> Result<DeviceDownloadTask, BoxviError> {
        self.downloads.enqueue(
            self.clients.clone(),
            kind,
            item_id,
            file_id,
            file_name,
            total_bytes,
            dest_dir,
            expected_md5,
            direct_url,
        )
    }

    pub fn pause_device_download(&self, id: &str) {
        self.downloads.pause_task(id);
    }

    pub fn resume_device_download(&self, id: &str) {
        self.downloads.resume_task(self.clients.clone(), id);
    }

    pub fn pause_all_device_downloads(&self) {
        self.downloads.pause_all();
    }

    pub fn resume_all_device_downloads(&self) {
        self.downloads.resume_all(self.clients.clone());
    }

    pub fn remove_device_download_from_list(&self, id: &str) {
        self.downloads.remove_from_list(id);
    }

    pub fn clear_completed_device_downloads(&self) {
        self.downloads.clear_completed_from_list();
    }

    pub async fn verify_local_file_md5(&self, path: &str) -> Result<String, BoxviError> {
        compute_file_md5(path).await
    }

    pub async fn check_release_status(
        &self,
        current_version: &str,
    ) -> Result<ReleaseStatus, BoxviError> {
        check_latest_release(current_version).await
    }
}
