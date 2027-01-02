//! Thin UniFFI FFI bridge over the pure-Rust Boxvi workspace (`boxvi-domain`, `boxvi-storage`,
//! `boxvi-net`, `boxvi-engine`). All business logic, orchestration, storage, networking, and
//! domain formatting live inside the `#![forbid(unsafe_code)]` workspace crates.

pub mod ffi_models;

use std::sync::Arc;

use boxvi_domain as d;
use boxvi_engine::CoreEngine;
pub use ffi_models::*;

uniffi::setup_scaffolding!();

#[uniffi::export(callback_interface)]
pub trait AssistantStreamCallback: Send + Sync {
    fn on_session(&self, session_id: String);
    fn on_tool(&self, tool_name: String);
    fn on_text_delta(&self, delta: String);
    fn on_support(&self, support_id: String);
    fn on_usage(&self, used_percent: f64, resets_at: Option<String>);
}

#[derive(uniffi::Object)]
pub struct BoxviEngine {
    inner: CoreEngine,
}

#[uniffi::export(async_runtime = "tokio")]
impl BoxviEngine {
    #[uniffi::constructor]
    pub fn new() -> Result<Arc<Self>, BoxviError> {
        Ok(Arc::new(Self {
            inner: CoreEngine::new()?,
        }))
    }

    pub fn init_storage(&self, data_dir: String) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.init_storage(&data_dir)?.into())
    }

    pub fn set_api_key(&self, api_key: Option<String>) {
        self.inner.set_api_key(api_key);
    }

    pub fn clear_link_cache(&self) {
        self.inner.clear_link_cache();
    }

    // ---- Preferences, Snapshots & Session ----
    pub fn load_prefs(&self) -> AppPreferences {
        self.inner.load_prefs().into()
    }

    pub fn save_prefs(&self, prefs: AppPreferences) -> Result<(), BoxviError> {
        let dom: d::AppPreferences = prefs.into();
        Ok(self.inner.save_prefs(&dom)?)
    }

    pub fn bootstrap_snapshot(&self) -> Option<HomeSnapshot> {
        self.inner.bootstrap_snapshot().map(Into::into)
    }

    pub fn save_snapshot(&self, snapshot: HomeSnapshot) -> Result<(), BoxviError> {
        let dom: d::HomeSnapshot = snapshot.into();
        Ok(self.inner.save_snapshot(&dom)?)
    }

    pub fn wipe_session(&self) {
        self.inner.wipe_session();
    }

    pub fn record_continue_watching(
        &self,
        entry: ContinueWatchingEntry,
    ) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.record_continue_watching(entry.into())?.into())
    }

    pub fn add_watch_addon(&self, addon: UserWatchAddon) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.add_watch_addon(addon.into())?.into())
    }

    pub fn toggle_watch_addon(
        &self,
        id: String,
        enabled: bool,
    ) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.toggle_watch_addon(&id, enabled)?.into())
    }

    pub fn move_watch_addon(&self, id: String, delta: i32) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.move_watch_addon(&id, delta)?.into())
    }

    pub fn remove_watch_addon(&self, id: String) -> Result<AppPreferences, BoxviError> {
        Ok(self.inner.remove_watch_addon(&id)?.into())
    }

    // ---- Library Sync, Polling, Telemetry & Background Alerts ----
    pub async fn sync_full_library(
        &self,
        bypass_cache: bool,
    ) -> Result<PollTickResult, BoxviError> {
        Ok(self.inner.sync_full_library(bypass_cache).await?.into())
    }

    pub async fn poll_active_tick(&self) -> Result<PollTickResult, BoxviError> {
        Ok(self.inner.poll_active_tick().await?.into())
    }

    pub async fn check_background_alerts(&self) -> Result<BackgroundAlertResult, BoxviError> {
        Ok(self.inner.check_background_alerts().await?.into())
    }

    pub fn push_device_telemetry_tick(&self) -> SpeedTelemetrySnapshot {
        self.inner.push_device_telemetry_tick().into()
    }

    pub fn get_telemetry_snapshot(&self) -> SpeedTelemetrySnapshot {
        self.inner.get_telemetry_snapshot().into()
    }

    // ---- CDN Selection & Live Benchmarking ----
    pub async fn get_cdn_nodes(&self, force_refresh: bool) -> Result<Vec<CdnNode>, BoxviError> {
        Ok(map_vec(self.inner.get_cdn_nodes(force_refresh).await?))
    }

    pub async fn select_cdn(&self, region_code: String) -> Result<String, BoxviError> {
        Ok(self.inner.select_cdn(&region_code).await?)
    }

    pub async fn benchmark_cdn(
        &self,
        region_code: String,
    ) -> Result<CdnBenchmarkResult, BoxviError> {
        Ok(self.inner.benchmark_cdn(&region_code).await?.into())
    }

    // ---- Auth ----
    pub async fn start_device_auth(&self) -> Result<DeviceAuthStart, BoxviError> {
        Ok(self.inner.start_device_auth().await?.into())
    }

    pub async fn poll_device_auth(
        &self,
        device_code: String,
    ) -> Result<DeviceAuthPoll, BoxviError> {
        Ok(self.inner.poll_device_auth(&device_code).await?.into())
    }

    pub async fn verify_and_get_profile(
        &self,
        api_key: Option<String>,
    ) -> Result<UserProfile, BoxviError> {
        Ok(self.inner.verify_and_get_profile(api_key).await?.into())
    }

    // ---- Account, Billing & Stats ----
    pub async fn get_user_stats(&self, grouping: String) -> Result<UserStats, BoxviError> {
        Ok(self.inner.get_user_stats(&grouping).await?.into())
    }

    pub async fn get_subscriptions(&self) -> Result<Vec<SubscriptionRecord>, BoxviError> {
        Ok(map_vec(self.inner.get_subscriptions().await?))
    }

    pub async fn get_transactions(&self) -> Result<Vec<TransactionRecord>, BoxviError> {
        Ok(map_vec(self.inner.get_transactions().await?))
    }

    pub async fn get_transaction_pdf(&self, transaction_id: String) -> Result<Vec<u8>, BoxviError> {
        Ok(self.inner.get_transaction_pdf(&transaction_id).await?)
    }

    pub async fn get_referral_data(&self) -> Result<ReferralData, BoxviError> {
        Ok(self.inner.get_referral_data().await?.into())
    }

    pub async fn add_referral_code(&self, code: String) -> Result<String, BoxviError> {
        Ok(self.inner.add_referral_code(&code).await?)
    }

    pub async fn update_user_settings_json(
        &self,
        patch_json: String,
    ) -> Result<String, BoxviError> {
        Ok(self.inner.update_user_settings_json(&patch_json).await?)
    }

    pub async fn request_confirmation_code(&self) -> Result<String, BoxviError> {
        Ok(self.inner.request_confirmation_code().await?)
    }

    pub async fn delete_account(&self, confirmation_code: String) -> Result<String, BoxviError> {
        Ok(self.inner.delete_account(&confirmation_code).await?)
    }

    // ---- Library, Search, Queued, Details ----
    pub async fn get_unified_library(
        &self,
        bypass_cache: bool,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        Ok(map_vec(self.inner.get_unified_library(bypass_cache).await?))
    }

    pub async fn search_downloads(
        &self,
        query: String,
        kind_filter: Option<ItemKind>,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        Ok(map_vec(
            self.inner
                .search_downloads(&query, map_opt(kind_filter))
                .await?,
        ))
    }

    pub async fn get_item_detail(
        &self,
        kind: ItemKind,
        id: i64,
    ) -> Result<LibraryItem, BoxviError> {
        Ok(self.inner.get_item_detail(kind.into(), id).await?.into())
    }

    pub async fn get_queued_downloads(&self) -> Result<Vec<QueuedItem>, BoxviError> {
        Ok(map_vec(self.inner.get_queued_downloads().await?))
    }

    // ---- Add, Preview & Cache ----
    pub async fn check_cached(
        &self,
        kind: ItemKind,
        hashes: Vec<String>,
    ) -> Result<Vec<String>, BoxviError> {
        Ok(self.inner.check_cached(kind.into(), hashes).await?)
    }

    pub async fn get_torrent_info(
        &self,
        hash_or_magnet: String,
    ) -> Result<TorrentPreviewInfo, BoxviError> {
        Ok(self.inner.get_torrent_info(&hash_or_magnet).await?.into())
    }

    pub async fn magnet_to_torrent_file(&self, magnet: String) -> Result<Vec<u8>, BoxviError> {
        Ok(self.inner.magnet_to_torrent_file(&magnet).await?)
    }

    pub async fn create_torrent_magnet(
        &self,
        magnet: String,
        name: Option<String>,
        seed: i32,
        allow_zip: bool,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .create_torrent_magnet(
                &magnet,
                name,
                seed,
                allow_zip,
                as_queued,
                add_only_if_cached,
            )
            .await?)
    }

    pub async fn create_torrent_file(
        &self,
        bytes: Vec<u8>,
        filename: String,
        seed: i32,
        allow_zip: bool,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .create_torrent_file(
                bytes,
                &filename,
                seed,
                allow_zip,
                as_queued,
                add_only_if_cached,
            )
            .await?)
    }

    pub async fn create_webdl(
        &self,
        link: String,
        password: Option<String>,
        name: Option<String>,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .create_webdl(&link, password, name, as_queued, add_only_if_cached)
            .await?)
    }

    pub async fn create_usenet_link(
        &self,
        link: String,
        password: Option<String>,
        name: Option<String>,
        post_processing: i32,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .create_usenet_link(
                &link,
                password,
                name,
                post_processing,
                as_queued,
                add_only_if_cached,
            )
            .await?)
    }

    pub async fn create_usenet_file(
        &self,
        bytes: Vec<u8>,
        filename: String,
        password: Option<String>,
        post_processing: i32,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .create_usenet_file(
                bytes,
                &filename,
                password,
                post_processing,
                as_queued,
                add_only_if_cached,
            )
            .await?)
    }

    // ---- Control, Edit, Links, Stream ----
    pub async fn control_item(
        &self,
        kind: ItemKind,
        id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        Ok(self.inner.control_item(kind.into(), id, &operation).await?)
    }

    pub async fn control_queued(
        &self,
        queued_id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        Ok(self.inner.control_queued(queued_id, &operation).await?)
    }

    pub async fn edit_item(
        &self,
        kind: ItemKind,
        id: i64,
        name: Option<String>,
        tags: Option<Vec<String>>,
        airlocked: Option<bool>,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .edit_item(kind.into(), id, name, tags, airlocked)
            .await?)
    }

    pub async fn report_item(
        &self,
        kind: ItemKind,
        id: i64,
        reason: String,
        comment: Option<String>,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .report_item(kind.into(), id, &reason, comment)
            .await?)
    }

    pub async fn export_torrent_magnet(&self, torrent_id: i64) -> Result<String, BoxviError> {
        Ok(self.inner.export_torrent_magnet(torrent_id).await?)
    }

    pub async fn request_download_link(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_id: Option<i64>,
        zip_link: bool,
        redirect_permalink: bool,
        append_name: bool,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .get_cached_download_link(
                kind.into(),
                item_id,
                file_id,
                zip_link,
                redirect_permalink,
                append_name,
            )
            .await?)
    }

    pub async fn request_batch_download_links(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_ids: Vec<i64>,
    ) -> Result<Vec<BatchDownloadLink>, BoxviError> {
        Ok(map_vec(
            self.inner
                .get_batch_download_links(kind.into(), item_id, file_ids)
                .await?,
        ))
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
        Ok(self
            .inner
            .create_hls_stream(
                kind.into(),
                item_id,
                file_id,
                audio_index,
                subtitle_index,
                resolution_index,
                scrobble,
            )
            .await?
            .into())
    }

    // ---- Cloud Integrations, Trackers ----
    pub async fn get_cloud_jobs(&self) -> Result<Vec<CloudJob>, BoxviError> {
        Ok(map_vec(self.inner.get_cloud_jobs().await?))
    }

    pub async fn cancel_cloud_job(&self, job_id: i64) -> Result<String, BoxviError> {
        Ok(self.inner.cancel_cloud_job(job_id).await?)
    }

    pub async fn send_to_cloud(
        &self,
        provider: String,
        kind: ItemKind,
        item_id: i64,
        file_id: Option<i64>,
        zip: bool,
        provider_token: Option<String>,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .send_to_cloud(
                &provider,
                kind.into(),
                item_id,
                file_id,
                zip,
                provider_token,
            )
            .await?)
    }

    pub async fn get_oauth_trackers(&self) -> Result<Vec<OAuthTrackerStatus>, BoxviError> {
        Ok(map_vec(self.inner.get_oauth_trackers().await?))
    }

    pub async fn disconnect_oauth_tracker(&self, provider: String) -> Result<String, BoxviError> {
        Ok(self.inner.disconnect_oauth_tracker(&provider).await?)
    }

    // ---- RSS, Tags, Notifications, AI, Speedtest, Usenet Pro, Status ----
    pub async fn get_rss_feeds(&self) -> Result<Vec<RssFeedItem>, BoxviError> {
        Ok(map_vec(self.inner.get_rss_feeds().await?))
    }

    pub async fn add_rss_feed(
        &self,
        url: String,
        name: String,
        do_regex: Option<String>,
        dont_regex: Option<String>,
        scan_interval: i32,
        kind: ItemKind,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .add_rss_feed(
                &url,
                &name,
                do_regex,
                dont_regex,
                scan_interval,
                kind.into(),
            )
            .await?)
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
        Ok(self
            .inner
            .modify_rss_feed(
                rss_feed_id,
                name,
                do_regex,
                dont_regex,
                scan_interval,
                kind.into(),
            )
            .await?)
    }

    pub async fn get_rss_feed_items(
        &self,
        rss_feed_id: i64,
    ) -> Result<Vec<RssEntryItem>, BoxviError> {
        Ok(map_vec(self.inner.get_rss_feed_items(rss_feed_id).await?))
    }

    pub async fn control_rss_feed(
        &self,
        rss_feed_id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        Ok(self.inner.control_rss_feed(rss_feed_id, &operation).await?)
    }

    pub async fn get_tags(&self) -> Result<Vec<TagRecord>, BoxviError> {
        Ok(map_vec(self.inner.get_tags().await?))
    }

    pub async fn edit_tag(&self, tag_id: i64, new_name: String) -> Result<String, BoxviError> {
        Ok(self.inner.edit_tag(tag_id, &new_name).await?)
    }

    pub async fn delete_tag(&self, tag_id: i64) -> Result<String, BoxviError> {
        Ok(self.inner.delete_tag(tag_id).await?)
    }

    pub async fn get_notifications(&self) -> Result<Vec<TorboxNotificationItem>, BoxviError> {
        Ok(map_vec(self.inner.get_notifications().await?))
    }

    pub async fn clear_notifications(
        &self,
        notification_id: Option<i64>,
    ) -> Result<String, BoxviError> {
        Ok(self.inner.clear_notifications(notification_id).await?)
    }

    pub async fn send_test_notification(&self) -> Result<String, BoxviError> {
        Ok(self.inner.send_test_notification().await?)
    }

    pub async fn get_assistant_usage(&self) -> Result<AssistantUsage, BoxviError> {
        Ok(self.inner.get_assistant_usage().await?.into())
    }

    pub async fn list_assistant_conversations(
        &self,
    ) -> Result<Vec<AssistantConversationSummary>, BoxviError> {
        Ok(map_vec(self.inner.list_assistant_conversations().await?))
    }

    pub async fn get_assistant_conversation(
        &self,
        session_id: String,
        since: Option<i64>,
    ) -> Result<Option<AssistantConversationDetail>, BoxviError> {
        Ok(map_opt(
            self.inner
                .get_assistant_conversation(&session_id, since)
                .await?,
        ))
    }

    pub async fn delete_assistant_conversation(
        &self,
        session_id: String,
    ) -> Result<String, BoxviError> {
        Ok(self
            .inner
            .delete_assistant_conversation(&session_id)
            .await?)
    }

    pub async fn delete_all_assistant_conversations(&self) -> Result<i32, BoxviError> {
        Ok(self.inner.delete_all_assistant_conversations().await?)
    }

    pub async fn chat_assistant_stream(
        &self,
        message: String,
        session_id: Option<String>,
        files: Vec<AssistantAttachment>,
        callback: Box<dyn AssistantStreamCallback>,
    ) -> Result<AssistantReply, BoxviError> {
        let cb: Arc<dyn AssistantStreamCallback> = Arc::from(callback);
        let c1 = cb.clone();
        let c2 = cb.clone();
        let c3 = cb.clone();
        let c4 = cb.clone();
        let c5 = cb.clone();
        let dom_files: Vec<d::AssistantAttachment> = map_vec(files);
        Ok(self
            .inner
            .chat_assistant_stream(
                &message,
                session_id,
                dom_files,
                move |sid| c1.on_session(sid),
                move |tool| c2.on_tool(tool),
                move |delta| c3.on_text_delta(delta),
                move |sup| c4.on_support(sup),
                move |pct, rst| c5.on_usage(pct, rst),
            )
            .await?
            .into())
    }

    pub async fn get_speedtest_servers(&self) -> Result<Vec<SpeedtestServer>, BoxviError> {
        Ok(map_vec(self.inner.get_speedtest_servers().await?))
    }

    pub async fn run_cdn_speedtest(&self, test_url: String) -> Result<f64, BoxviError> {
        Ok(self.inner.run_cdn_speedtest(&test_url).await?)
    }

    pub async fn get_service_status(&self) -> Result<ServiceStatus, BoxviError> {
        Ok(self.inner.get_service_status().await?.into())
    }

    pub async fn get_hosters(&self) -> Result<Vec<HosterRecord>, BoxviError> {
        Ok(map_vec(self.inner.get_hosters().await?))
    }

    pub async fn get_usenet_provider_info(&self) -> Result<UsenetProviderInfo, BoxviError> {
        Ok(self.inner.get_usenet_provider_info().await?.into())
    }

    pub async fn reset_usenet_password(&self) -> Result<String, BoxviError> {
        Ok(self.inner.reset_usenet_password().await?)
    }

    // ---- Watch Catalog, Meta & Anonymous Stremio/Nuvio Addons ----
    pub async fn fetch_watch_catalog(
        &self,
        media_type: String,
        search_query: Option<String>,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<Vec<WatchCatalogItem>, BoxviError> {
        Ok(map_vec(
            self.inner
                .fetch_watch_catalog(&media_type, search_query, addon_urls, cinemeta_enabled)
                .await?,
        ))
    }

    pub async fn fetch_watch_detail(
        &self,
        media_type: String,
        content_id: String,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<WatchDetailMeta, BoxviError> {
        Ok(self
            .inner
            .fetch_watch_detail(&media_type, &content_id, addon_urls, cinemeta_enabled)
            .await?
            .into())
    }

    pub async fn fetch_addon_manifest(
        &self,
        manifest_url: String,
    ) -> Result<AddonManifestInfo, BoxviError> {
        Ok(self.inner.fetch_addon_manifest(&manifest_url).await?.into())
    }

    pub async fn query_user_watch_addons(
        &self,
        addon_urls: Vec<String>,
        media_type: String,
        content_id: String,
        external_imdb_id: Option<String>,
        season: i32,
        episode: i32,
    ) -> Result<Vec<WatchStreamCandidate>, BoxviError> {
        Ok(map_vec(
            self.inner
                .query_user_watch_addons(
                    addon_urls,
                    &media_type,
                    &content_id,
                    external_imdb_id.as_deref(),
                    season,
                    episode,
                )
                .await?,
        ))
    }

    // ---- Rust Device Downloader ----
    pub fn set_download_speed_limit_mbps(&self, mb_per_sec: i32) {
        self.inner.set_download_speed_limit_mbps(mb_per_sec);
    }

    pub fn list_device_downloads(&self) -> Vec<DeviceDownloadTask> {
        map_vec(self.inner.list_device_downloads())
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
        Ok(self
            .inner
            .enqueue_device_download(
                kind.into(),
                item_id,
                file_id,
                file_name,
                total_bytes,
                dest_dir,
                expected_md5,
                direct_url,
            )?
            .into())
    }

    pub fn pause_device_download(&self, id: String) {
        self.inner.pause_device_download(&id);
    }

    pub fn resume_device_download(&self, id: String) {
        self.inner.resume_device_download(&id);
    }

    pub fn pause_all_device_downloads(&self) {
        self.inner.pause_all_device_downloads();
    }

    pub fn resume_all_device_downloads(&self) {
        self.inner.resume_all_device_downloads();
    }

    pub fn remove_device_download_from_list(&self, id: String) {
        self.inner.remove_device_download_from_list(&id);
    }

    pub fn clear_completed_device_downloads(&self) {
        self.inner.clear_completed_device_downloads();
    }

    pub async fn verify_local_file_md5(&self, path: String) -> Result<String, BoxviError> {
        Ok(self.inner.verify_local_file_md5(&path).await?)
    }

    pub async fn check_release_status(
        &self,
        current_version: String,
    ) -> Result<ReleaseStatus, BoxviError> {
        Ok(self
            .inner
            .check_release_status(&current_version)
            .await?
            .into())
    }
}

// =========================================================================
// PURE SYNCHRONOUS DOMAIN HELPERS EXPORTED TO KOTLIN UI
// =========================================================================

#[uniffi::export]
pub fn parse_links_input(raw_text: String) -> Vec<ParsedInputItem> {
    map_vec(d::parse_user_links(&raw_text))
}

#[uniffi::export]
pub fn parse_torrent_file_bytes(data: Vec<u8>, fallback_name: String) -> ParsedInputItem {
    d::parse_torrent_bytes(&data, &fallback_name).into()
}

#[uniffi::export]
pub fn parse_nzb_file_bytes(data: Vec<u8>, fallback_name: String) -> ParsedInputItem {
    d::parse_nzb_bytes(&data, &fallback_name).into()
}

#[uniffi::export]
pub fn validate_watch_addon_url(
    raw_url: String,
    active_api_key: Option<String>,
) -> AddonValidation {
    d::validate_addon_url(&raw_url, active_api_key.as_deref()).into()
}

#[uniffi::export]
pub fn format_bytes(bytes: i64) -> String {
    d::format_bytes(bytes)
}

#[uniffi::export]
pub fn format_speed(bytes_per_sec: i64) -> String {
    d::format_speed(bytes_per_sec)
}

#[uniffi::export]
pub fn format_decimal(value: f64, decimals: i32) -> String {
    d::format_decimal(value, decimals)
}

#[uniffi::export]
pub fn format_eta(seconds: i64) -> String {
    d::format_eta(seconds)
}

#[uniffi::export]
pub fn format_added_ago(iso: Option<String>) -> String {
    d::format_added_ago(iso.as_deref())
}

#[uniffi::export]
pub fn days_until_iso(iso: Option<String>) -> Option<String> {
    d::days_until_iso(iso.as_deref())
}

#[uniffi::export]
pub fn smart_wrap_name(raw: String) -> String {
    d::smart_wrap_name(&raw)
}

#[uniffi::export]
pub fn mask_api_key(raw: String) -> String {
    d::mask_api_key(&raw)
}

#[uniffi::export]
pub fn resolve_download_state_badge(
    raw_state: String,
    is_active: bool,
    is_seeding: bool,
    cached: bool,
) -> DownloadStateBadge {
    d::resolve_download_state_badge(&raw_state, is_active, is_seeding, cached).into()
}

#[uniffi::export]
pub fn format_transaction(tx: TransactionRecord) -> InvoiceFormatted {
    let dom: d::TransactionRecord = tx.into();
    d::format_transaction(&dom).into()
}

#[uniffi::export]
pub fn format_ai_reset_subtitle(raw: Option<String>) -> Option<String> {
    d::format_ai_reset_subtitle(raw.as_deref())
}

#[uniffi::export]
pub fn format_ai_usage_label(used_percent: f64) -> String {
    d::format_ai_usage_label(used_percent)
}

#[uniffi::export]
pub fn seed_mode_label(seed_torrents: i32) -> String {
    d::seed_mode_label(seed_torrents).to_string()
}

#[uniffi::export]
pub fn normalize_cdn_code(code: String) -> String {
    d::normalize_cdn_code(&code)
}

#[uniffi::export]
pub fn parse_ai_markdown(raw: String) -> Vec<MarkdownBlock> {
    map_vec(d::parse_ai_markdown(&raw))
}

#[uniffi::export]
pub fn build_m3u_playlist(entries: Vec<M3uEntry>) -> String {
    let dom: Vec<d::M3uEntry> = map_vec(entries);
    d::build_m3u_playlist(&dom)
}

#[uniffi::export]
pub fn filter_and_sort_library(
    items: Vec<LibraryItem>,
    filter_key: String,
    sort_key: String,
    search_query: String,
    clean_titles: bool,
) -> Vec<LibraryItem> {
    let dom: Vec<d::LibraryItem> = map_vec(items);
    map_vec(d::filter_and_sort_library(
        &dom,
        &filter_key,
        &sort_key,
        &search_query,
        clean_titles,
    ))
}

#[uniffi::export]
pub fn summarize_library(items: Vec<LibraryItem>) -> LibrarySummary {
    let dom: Vec<d::LibraryItem> = map_vec(items);
    d::summarize_library(&dom).into()
}

#[uniffi::export]
pub fn summarize_statistics(
    profile: Option<UserProfile>,
    stats: Option<UserStats>,
    library: Vec<LibraryItem>,
    range_30d: bool,
) -> StatisticsSummary {
    let dp: Option<d::UserProfile> = map_opt(profile);
    let ds: Option<d::UserStats> = map_opt(stats);
    let dl: Vec<d::LibraryItem> = map_vec(library);
    d::summarize_statistics(dp.as_ref(), ds.as_ref(), &dl, range_30d).into()
}

#[uniffi::export]
pub fn summarize_downloads(
    tasks: Vec<DeviceDownloadTask>,
    dev_down_hist: Vec<f32>,
    free_storage_bytes: i64,
) -> DownloadsSummary {
    let dt: Vec<d::DeviceDownloadTask> = map_vec(tasks);
    d::summarize_downloads(&dt, &dev_down_hist, free_storage_bytes).into()
}

#[uniffi::export]
pub fn parse_torbox_settings(settings_json: String) -> TorboxSettingsView {
    d::parse_torbox_settings(&settings_json).into()
}

#[uniffi::export]
pub fn count_active_notification_channels(
    settings_json: String,
    phone_cloud_alerts: bool,
    phone_device_alerts: bool,
) -> i32 {
    d::count_active_notification_channels(&settings_json, phone_cloud_alerts, phone_device_alerts)
}

#[uniffi::export]
pub fn count_linked_cloud_providers(settings_json: String) -> i32 {
    d::count_linked_cloud_providers(&settings_json)
}

#[uniffi::export]
pub fn cdn_display_label(code: String) -> String {
    d::cdn_display_label(&code)
}

#[uniffi::export]
pub fn cdn_short_label(code: String) -> String {
    d::cdn_short_label(&code)
}

#[uniffi::export]
pub fn build_bool_setting_patch(key: String, value: bool) -> String {
    d::build_bool_setting_patch(&key, value)
}

#[uniffi::export]
pub fn build_int_setting_patch(key: String, value: i32) -> String {
    d::build_int_setting_patch(&key, value)
}

#[uniffi::export]
pub fn build_string_setting_patch(key: String, value: String) -> String {
    d::build_string_setting_patch(&key, &value)
}

#[uniffi::export]
pub fn build_notification_channel_patch(channel: String, value: String) -> String {
    d::build_notification_channel_patch(&channel, &value)
}

#[uniffi::export]
pub fn build_mega_credentials_patch(email: String, password: String) -> String {
    d::build_mega_credentials_patch(&email, &password)
}

#[uniffi::export]
pub fn strip_addon_url_secrets(raw_url: String) -> String {
    d::strip_addon_url_secrets(&raw_url)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn addon_url_validator_blocks_torbox_api_key_leaks() {
        let secret = "12345678-90ab-cdef-1234-567890abcdef";
        let leaked = validate_watch_addon_url(
            format!("https://example.org/{secret}/manifest.json"),
            Some(secret.to_string()),
        );
        assert!(!leaked.ok);
        assert!(leaked.blocked_for_key_leak);

        let clean = validate_watch_addon_url(
            "https://v3-cinemeta.strem.io/manifest.json".to_string(),
            Some(secret.to_string()),
        );
        assert!(clean.ok);
        assert!(!clean.blocked_for_key_leak);
    }

    #[test]
    fn magnet_link_parser_extracts_info_hash() {
        let magnet =
            "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Ubuntu+26.04+LTS";
        let parsed = parse_links_input(magnet.to_string());
        assert_eq!(parsed.len(), 1);
        assert_eq!(parsed[0].kind, ItemKind::Torrent);
        assert_eq!(
            parsed[0].cache_hash.as_deref(),
            Some("0123456789abcdef0123456789abcdef01234567")
        );
    }
}
