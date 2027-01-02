mod client;
mod downloader;
pub mod models;
mod parser;
mod updates;

use std::sync::Arc;

use client::ApiClients;
use downloader::DownloadManager;
pub use models::*;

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
    clients: Arc<ApiClients>,
    downloads: Arc<DownloadManager>,
}

#[uniffi::export(async_runtime = "tokio")]
impl BoxviEngine {
    #[uniffi::constructor]
    pub fn new() -> Result<Arc<Self>, BoxviError> {
        let clients = Arc::new(ApiClients::new()?);
        let downloads = Arc::new(DownloadManager::new());
        Ok(Arc::new(Self { clients, downloads }))
    }

    pub fn set_api_key(&self, api_key: Option<String>) {
        self.clients.set_api_key(api_key);
    }

    // ---- Auth ----
    pub async fn start_device_auth(&self) -> Result<DeviceAuthStart, BoxviError> {
        self.clients.start_device_auth().await
    }

    pub async fn poll_device_auth(
        &self,
        device_code: String,
    ) -> Result<DeviceAuthPoll, BoxviError> {
        self.clients.poll_device_auth(&device_code).await
    }

    pub async fn verify_and_get_profile(
        &self,
        api_key: Option<String>,
    ) -> Result<UserProfile, BoxviError> {
        let prof = self.clients.get_user_me(api_key.clone()).await?;
        if let Some(k) = api_key {
            self.clients.set_api_key(Some(k));
        }
        Ok(prof)
    }

    // ---- Account & Stats ----
    pub async fn get_user_stats(&self, grouping: String) -> Result<UserStats, BoxviError> {
        self.clients.get_user_stats(&grouping).await
    }

    pub async fn get_subscriptions(&self) -> Result<Vec<SubscriptionRecord>, BoxviError> {
        self.clients.get_subscriptions().await
    }

    pub async fn get_transactions(&self) -> Result<Vec<TransactionRecord>, BoxviError> {
        self.clients.get_transactions().await
    }

    pub async fn get_referral_data(&self) -> Result<ReferralData, BoxviError> {
        self.clients.get_referral_data().await
    }

    pub async fn update_user_settings_json(
        &self,
        patch_json: String,
    ) -> Result<String, BoxviError> {
        self.clients.update_user_settings_json(&patch_json).await
    }

    pub async fn refresh_api_token(&self) -> Result<String, BoxviError> {
        self.clients.refresh_api_token().await
    }

    pub async fn request_confirmation_code(&self) -> Result<String, BoxviError> {
        self.clients.request_confirmation_code().await
    }

    pub async fn delete_account(&self, confirmation_code: String) -> Result<String, BoxviError> {
        self.clients.delete_account(&confirmation_code).await
    }

    // ---- Library, Queued, Details ----
    pub async fn get_unified_library(
        &self,
        bypass_cache: bool,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        self.clients.get_unified_library(bypass_cache).await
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

    // ---- Add & Cache ----
    pub async fn check_cached(
        &self,
        kind: ItemKind,
        hashes: Vec<String>,
    ) -> Result<Vec<String>, BoxviError> {
        self.clients.check_cached(kind, hashes).await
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
        self.clients
            .create_torrent_magnet(
                &magnet,
                name,
                seed,
                allow_zip,
                as_queued,
                add_only_if_cached,
            )
            .await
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
        self.clients
            .create_torrent_file(
                bytes,
                &filename,
                seed,
                allow_zip,
                as_queued,
                add_only_if_cached,
            )
            .await
    }

    pub async fn create_webdl(
        &self,
        link: String,
        password: Option<String>,
        name: Option<String>,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_webdl(&link, password, name, as_queued, add_only_if_cached)
            .await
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
        self.clients
            .create_usenet_link(
                &link,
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
        filename: String,
        password: Option<String>,
        post_processing: i32,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        self.clients
            .create_usenet_file(
                bytes,
                &filename,
                password,
                post_processing,
                as_queued,
                add_only_if_cached,
            )
            .await
    }

    // ---- Control, Edit, Links, Stream ----
    pub async fn control_item(
        &self,
        kind: ItemKind,
        id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        self.clients.control_item(kind, id, &operation).await
    }

    pub async fn control_queued(
        &self,
        queued_id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        self.clients.control_queued(queued_id, &operation).await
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
        reason: String,
        comment: Option<String>,
    ) -> Result<String, BoxviError> {
        self.clients.report_item(kind, id, &reason, comment).await
    }

    pub async fn export_torrent_magnet(&self, torrent_id: i64) -> Result<String, BoxviError> {
        self.clients.export_torrent_magnet(torrent_id).await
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
        self.clients
            .request_download_link(
                kind,
                item_id,
                file_id,
                zip_link,
                redirect_permalink,
                append_name,
            )
            .await
    }

    pub async fn request_batch_download_links(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_ids: Vec<i64>,
    ) -> Result<Vec<String>, BoxviError> {
        self.clients
            .request_batch_download_links(kind, item_id, file_ids)
            .await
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

    // ---- Cloud Integrations, Trackers ----
    pub async fn get_cloud_jobs(&self) -> Result<Vec<CloudJob>, BoxviError> {
        self.clients.get_cloud_jobs().await
    }

    pub async fn cancel_cloud_job(&self, job_id: i64) -> Result<String, BoxviError> {
        self.clients.cancel_cloud_job(job_id).await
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
        self.clients
            .send_to_cloud(&provider, kind, item_id, file_id, zip, provider_token)
            .await
    }

    pub async fn get_oauth_trackers(&self) -> Result<Vec<OAuthTrackerStatus>, BoxviError> {
        self.clients.get_oauth_trackers().await
    }

    pub async fn disconnect_oauth_tracker(&self, provider: String) -> Result<String, BoxviError> {
        self.clients.disconnect_oauth_tracker(&provider).await
    }

    // ---- RSS, Tags, Notifications, AI, Speedtest, Usenet Pro, Status ----
    pub async fn get_rss_feeds(&self) -> Result<Vec<RssFeedItem>, BoxviError> {
        self.clients.get_rss_feeds().await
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
        self.clients
            .add_rss_feed(&url, &name, do_regex, dont_regex, scan_interval, kind)
            .await
    }

    pub async fn control_rss_feed(
        &self,
        rss_feed_id: i64,
        operation: String,
    ) -> Result<String, BoxviError> {
        self.clients.control_rss_feed(rss_feed_id, &operation).await
    }

    pub async fn get_tags(&self) -> Result<Vec<TagRecord>, BoxviError> {
        self.clients.get_tags().await
    }

    pub async fn delete_tag(&self, tag: String) -> Result<String, BoxviError> {
        self.clients.delete_tag(&tag).await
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
        session_id: String,
        since: Option<i64>,
    ) -> Result<Option<AssistantConversationDetail>, BoxviError> {
        self.clients
            .get_assistant_conversation(&session_id, since)
            .await
    }

    pub async fn delete_assistant_conversation(
        &self,
        session_id: String,
    ) -> Result<String, BoxviError> {
        self.clients
            .delete_assistant_conversation(&session_id)
            .await
    }

    pub async fn delete_all_assistant_conversations(&self) -> Result<i32, BoxviError> {
        self.clients.delete_all_assistant_conversations().await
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
        self.clients
            .chat_assistant_stream(
                &message,
                session_id,
                files,
                move |sid| c1.on_session(sid),
                move |tool| c2.on_tool(tool),
                move |delta| c3.on_text_delta(delta),
                move |sup| c4.on_support(sup),
                move |pct, rst| c5.on_usage(pct, rst),
            )
            .await
    }

    pub async fn get_speedtest_servers(&self) -> Result<Vec<SpeedtestServer>, BoxviError> {
        self.clients.get_speedtest_servers().await
    }

    pub async fn run_cdn_speedtest(&self, test_url: String) -> Result<f64, BoxviError> {
        self.clients.run_cdn_speedtest(&test_url).await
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

    // ---- Watch Catalog, Meta & Anonymous Stremio/Nuvio Addons ----
    pub async fn fetch_watch_catalog(
        &self,
        media_type: String,
        search_query: Option<String>,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<Vec<WatchCatalogItem>, BoxviError> {
        self.clients
            .fetch_watch_catalog(&media_type, search_query, addon_urls, cinemeta_enabled)
            .await
    }

    pub async fn fetch_watch_detail(
        &self,
        media_type: String,
        content_id: String,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<WatchDetailMeta, BoxviError> {
        self.clients
            .fetch_watch_detail(&media_type, &content_id, addon_urls, cinemeta_enabled)
            .await
    }

    pub async fn fetch_addon_manifest(
        &self,
        manifest_url: String,
    ) -> Result<AddonManifestInfo, BoxviError> {
        self.clients.fetch_addon_manifest(&manifest_url).await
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
        self.clients
            .query_user_watch_addons(
                addon_urls,
                &media_type,
                &content_id,
                external_imdb_id.as_deref(),
                season,
                episode,
            )
            .await
    }

    // ---- Rust Device Downloader ----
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

    pub fn pause_device_download(&self, id: String) {
        self.downloads.pause_task(&id);
    }

    pub fn resume_device_download(&self, id: String) {
        self.downloads.resume_task(self.clients.clone(), &id);
    }

    pub fn pause_all_device_downloads(&self) {
        self.downloads.pause_all();
    }

    pub fn resume_all_device_downloads(&self) {
        self.downloads.resume_all(self.clients.clone());
    }

    pub fn remove_device_download_from_list(&self, id: String) {
        self.downloads.remove_from_list(&id);
    }

    pub fn clear_completed_device_downloads(&self) {
        self.downloads.clear_completed_from_list();
    }

    pub async fn verify_local_file_md5(&self, path: String) -> Result<String, BoxviError> {
        downloader::compute_file_md5(&path).await
    }

    pub async fn check_release_status(
        &self,
        current_version: String,
    ) -> Result<ReleaseStatus, BoxviError> {
        updates::check_latest_release(&current_version).await
    }
}

// =========================================================================
// PURE SYNCHRONOUS HELPER & DISK SNAPSHOT EXPORTS
// =========================================================================

#[uniffi::export]
pub fn save_home_snapshot(path: String, snapshot: HomeSnapshot) -> Result<(), BoxviError> {
    let bytes = serde_json::to_vec(&snapshot).map_err(|e| BoxviError::Io {
        message: format!("Snapshot encode failed: {e}"),
    })?;
    let tmp = format!("{path}.tmp");
    std::fs::write(&tmp, &bytes).map_err(|e| BoxviError::Io {
        message: format!("Snapshot write failed: {e}"),
    })?;
    if std::fs::rename(&tmp, &path).is_err() {
        std::fs::write(&path, &bytes).map_err(|e| BoxviError::Io {
            message: format!("Snapshot write fallback failed: {e}"),
        })?;
        let _ = std::fs::remove_file(&tmp);
    }
    Ok(())
}

#[uniffi::export]
pub fn load_home_snapshot(path: String) -> Option<HomeSnapshot> {
    let bytes = std::fs::read(&path).ok()?;
    serde_json::from_slice::<HomeSnapshot>(&bytes).ok()
}

#[uniffi::export]
pub fn clear_home_snapshot(path: String) {
    let _ = std::fs::remove_file(&path);
    let _ = std::fs::remove_file(format!("{path}.tmp"));
}

#[uniffi::export]
pub fn parse_links_input(raw_text: String) -> Vec<ParsedInputItem> {
    parser::parse_user_links(&raw_text)
}

#[uniffi::export]
pub fn parse_torrent_file_bytes(data: Vec<u8>, fallback_name: String) -> ParsedInputItem {
    parser::parse_torrent_bytes(&data, &fallback_name)
}

#[uniffi::export]
pub fn parse_nzb_file_bytes(data: Vec<u8>, fallback_name: String) -> ParsedInputItem {
    parser::parse_nzb_bytes(&data, &fallback_name)
}

#[uniffi::export]
pub fn validate_watch_addon_url(
    raw_url: String,
    active_api_key: Option<String>,
) -> AddonValidation {
    parser::validate_addon_url(&raw_url, active_api_key.as_deref())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semver_ordering_handles_stable_and_prereleases() {
        assert!(updates::is_newer_semver("1.0.0", "1.0.1"));
        assert!(updates::is_newer_semver("v1.0.0", "v1.1.0"));
        assert!(updates::is_newer_semver("1.2.0", "1.10.0"));
        assert!(updates::is_newer_semver("1.0.0-alpha.1", "1.0.0-beta.1"));
        assert!(updates::is_newer_semver("1.0.0-rc.2", "1.0.0"));
        assert!(!updates::is_newer_semver("1.0.0", "1.0.0"));
        assert!(!updates::is_newer_semver("1.0.2", "1.0.1"));
        assert!(!updates::is_newer_semver("1.0.0", "1.0.0-rc.9"));
        assert!(!updates::is_newer_semver("1.0.0", "not-a-semver"));
    }

    #[test]
    fn addon_url_validator_blocks_torbox_api_key_leaks() {
        let secret = "12345678-90ab-cdef-1234-567890abcdef";
        let leaked = validate_watch_addon_url(
            format!("https://example.org/{secret}/manifest.json"),
            Some(secret.to_string()),
        );
        assert!(!leaked.ok);
        assert!(leaked.blocked_for_key_leak);

        let leaked_query = validate_watch_addon_url(
            format!("https://example.org/manifest.json?apikey={secret}"),
            Some(secret.to_string()),
        );
        assert!(!leaked_query.ok);
        assert!(leaked_query.blocked_for_key_leak);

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

    #[test]
    fn home_snapshot_atomic_round_trip() {
        let dir = std::env::temp_dir();
        let path = dir.join(format!("boxvi-snapshot-test-{}.json", std::process::id()));
        let path_str = path.to_string_lossy().to_string();

        let snap = HomeSnapshot {
            profile: None,
            library: vec![],
            notifications: vec![],
            service_status: None,
        };
        save_home_snapshot(path_str.clone(), snap).expect("save snapshot");
        let loaded = load_home_snapshot(path_str.clone()).expect("load snapshot");
        assert!(loaded.library.is_empty());
        assert!(loaded.notifications.is_empty());
        clear_home_snapshot(path_str.clone());
        assert!(load_home_snapshot(path_str).is_none());
    }
}
