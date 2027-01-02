use serde::{Deserialize, Serialize};

#[derive(Debug, thiserror::Error)]
pub enum BoxviError {
    #[error("{message}")]
    Api {
        message: String,
        code: Option<String>,
        status: u16,
    },
    #[error("{message}")]
    Network { message: String },
    #[error("{message}")]
    Security { message: String },
    #[error("{message}")]
    Validation { message: String },
    #[error("{message}")]
    Io { message: String },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum ItemKind {
    Torrent,
    Usenet,
    Webdl,
}

impl ItemKind {
    pub fn api_segment(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "torrents",
            ItemKind::Usenet => "usenet",
            ItemKind::Webdl => "webdl",
        }
    }

    pub fn id_param(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "torrent_id",
            ItemKind::Usenet => "usenet_id",
            ItemKind::Webdl => "web_id",
        }
    }

    pub fn unified_type(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "torrent",
            ItemKind::Usenet => "usenet",
            ItemKind::Webdl => "webdl",
        }
    }

    pub fn unified_id_param(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "torrent_id",
            ItemKind::Usenet => "usenet_id",
            ItemKind::Webdl => "webdl_id",
        }
    }

    pub fn integration_type(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "torrent",
            ItemKind::Usenet => "usenet",
            ItemKind::Webdl => "webdownload",
        }
    }

    pub fn display_label(&self) -> &'static str {
        match self {
            ItemKind::Torrent => "Torrent",
            ItemKind::Usenet => "Usenet",
            ItemKind::Webdl => "Web",
        }
    }

    pub fn from_str_loose(s: &str) -> Self {
        match s.to_lowercase().as_str() {
            "usenet" | "nzb" => ItemKind::Usenet,
            "webdl" | "web" | "webdownload" => ItemKind::Webdl,
            _ => ItemKind::Torrent,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceAuthStart {
    pub device_code: String,
    pub user_code: String,
    pub interval_secs: u64,
    pub expires_at: String,
    pub verification_url: String,
    pub short_url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceAuthPoll {
    pub status: String,
    pub access_token: Option<String>,
    pub message: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserProfile {
    pub id: i64,
    pub email: String,
    pub plan: i32,
    pub plan_name: String,
    pub is_subscribed: bool,
    pub premium_expires_at: Option<String>,
    pub created_at: String,
    pub total_downloaded: i64,
    pub total_bytes_downloaded: i64,
    pub total_bytes_uploaded: i64,
    pub active_slots_limit: i32,
    pub additional_concurrent_slots: i32,
    pub long_term_seeding: bool,
    pub long_term_storage: bool,
    pub referral_code: Option<String>,
    pub settings_json: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BandwidthPoint {
    pub label: String,
    pub bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserStats {
    pub total_downloaded_bytes: i64,
    pub total_uploaded_bytes: i64,
    pub month_downloaded_bytes: i64,
    pub airlock_used_bytes: i64,
    pub airlock_limit_bytes: i64,
    pub airlocked_count: i32,
    pub torrents_count: i32,
    pub usenet_count: i32,
    pub webdl_count: i32,
    pub bandwidth_points: Vec<BandwidthPoint>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HomeSnapshot {
    pub profile: Option<UserProfile>,
    pub library: Vec<LibraryItem>,
    pub notifications: Vec<TorboxNotificationItem>,
    pub service_status: Option<ServiceStatus>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SubscriptionRecord {
    pub id: String,
    pub plan_name: String,
    pub status: String,
    pub provider: String,
    pub price_label: String,
    pub renews_at: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TransactionRecord {
    pub id: String,
    pub created_at: String,
    pub amount_label: String,
    pub provider: String,
    pub status: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ReferralData {
    pub code: String,
    pub referral_url: String,
    pub total_referred: i32,
    pub total_purchased: i32,
    pub bonus_days: i32,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LibraryFile {
    pub id: i64,
    pub name: String,
    pub short_name: String,
    pub size_bytes: i64,
    pub md5: Option<String>,
    pub opensubtitles_hash: Option<String>,
    pub mime_type: String,
    pub is_video: bool,
    pub is_subtitle: bool,
    pub infected: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LibraryItem {
    pub id: i64,
    pub kind: ItemKind,
    pub name: String,
    pub clean_title: String,
    pub badges: Vec<String>,
    pub hash: String,
    pub alternative_hashes: Vec<String>,
    pub size_bytes: i64,
    pub progress: f64,
    pub download_state: String,
    pub is_active: bool,
    pub download_finished: bool,
    pub download_present: bool,
    pub cached: bool,
    pub airlocked: bool,
    pub is_private: bool,
    pub long_term_seeding: bool,
    pub download_speed: i64,
    pub upload_speed: i64,
    pub total_uploaded: i64,
    pub ratio: f64,
    pub seeds: i32,
    pub peers: i32,
    pub availability: f64,
    pub eta_seconds: i64,
    pub server_node: Option<String>,
    pub tracker: Option<String>,
    pub tracker_message: Option<String>,
    pub original_url: Option<String>,
    pub rss_feed_name: Option<String>,
    pub created_at: String,
    pub cached_at: Option<String>,
    pub expires_at: Option<String>,
    pub tags: Vec<String>,
    pub files: Vec<LibraryFile>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct QueuedItem {
    pub id: i64,
    pub kind: ItemKind,
    pub name: String,
    pub hash: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CloudJob {
    pub id: i64,
    pub hash: String,
    pub provider: String,
    pub file_name: String,
    pub status: String,
    pub progress: f64,
    pub detail: Option<String>,
    pub result_url: Option<String>,
    pub is_zip: bool,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RssFeedItem {
    pub id: i64,
    pub name: String,
    pub url: String,
    pub kind: ItemKind,
    pub status: String,
    pub state: String,
    pub scan_interval: i32,
    pub do_regex: Option<String>,
    pub dont_regex: Option<String>,
    pub last_checked: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RssEntryItem {
    pub id: i64,
    pub title: String,
    pub link: String,
    pub status: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TagRecord {
    pub id: i64,
    pub name: String,
    pub count: i32,
    pub total_bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TorboxNotificationItem {
    pub id: i64,
    pub title: String,
    pub message: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HlsTrack {
    pub index: i32,
    pub label: String,
    pub language: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HlsStreamResult {
    pub hls_url: String,
    pub presigned_token: Option<String>,
    pub audio_tracks: Vec<HlsTrack>,
    pub subtitle_tracks: Vec<HlsTrack>,
    pub resolutions: Vec<HlsTrack>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantAttachment {
    pub name: String,
    pub data_bytes: Vec<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantReply {
    pub session_id: String,
    pub text: String,
    pub tools_used: Vec<String>,
    pub support_id: Option<String>,
    pub usage_percent: Option<f64>,
    pub usage_reset: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantUsage {
    pub used_percent: f64,
    pub reset_at: Option<String>,
    pub disabled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantConversationSummary {
    pub id: String,
    pub title: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub message_count: i32,
    pub support_id: Option<String>,
    pub support_state: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantStoredMessage {
    pub id: String,
    pub role: String,
    pub text: String,
    pub at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssistantConversationDetail {
    pub id: String,
    pub title: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub revision: i64,
    pub messages: Vec<AssistantStoredMessage>,
    pub support_id: Option<String>,
    pub support_state: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SpeedtestServer {
    pub id: String,
    pub name: String,
    pub region: String,
    pub test_url: String,
    pub closest: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CdnNode {
    pub code: String,
    pub name: String,
    pub group: String,
    pub flag: String,
    pub closest: bool,
    pub test_url: Option<String>,
    pub ping_ms: Option<i64>,
    pub speed_mbps: Option<f64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CdnBenchmarkResult {
    pub code: String,
    pub name: String,
    pub ping_ms: i64,
    pub speed_mbps: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ServiceStatus {
    pub api_online: bool,
    pub api_rtt_ms: i64,
    pub overall_label: String,
    pub active_incidents: Vec<String>,
    pub uptime_label: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HosterRecord {
    pub name: String,
    pub domains: Vec<String>,
    pub status: bool,
    pub daily_limit: Option<String>,
    pub supports_versioning: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UsenetProviderInfo {
    pub host: String,
    pub port: i32,
    pub max_connections: i32,
    pub retention_days: i32,
    pub username: Option<String>,
    pub password: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OAuthTrackerStatus {
    pub provider: String,
    pub connected: bool,
    pub username: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParsedRelease {
    pub raw_name: String,
    pub clean_title: String,
    pub year: Option<String>,
    pub badges: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParsedInputItem {
    pub raw_input: String,
    pub kind: ItemKind,
    pub display_name: String,
    pub cache_hash: Option<String>,
    pub sha256_hash: Option<String>,
    pub file_count: i32,
    pub total_bytes: i64,
    pub is_private: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TorrentPreviewFile {
    pub name: String,
    pub size_bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TorrentPreviewInfo {
    pub name: String,
    pub hash: String,
    pub total_bytes: i64,
    pub file_count: i32,
    pub trackers_count: i32,
    pub files: Vec<TorrentPreviewFile>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BatchDownloadLink {
    pub file_id: i64,
    pub url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AddonValidation {
    pub ok: bool,
    pub blocked_for_key_leak: bool,
    pub reason: String,
    pub normalized_url: String,
    pub addon_name: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AddonManifestInfo {
    pub name: String,
    pub description: String,
    pub version: String,
    pub supports_catalog: bool,
    pub supports_meta: bool,
    pub supports_stream: bool,
    pub supports_subtitles: bool,
    pub types: Vec<String>,
    pub id_prefixes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WatchCatalogItem {
    pub imdb_id: String,
    pub external_imdb_id: Option<String>,
    pub media_type: String,
    pub title: String,
    pub year: String,
    pub rating: String,
    pub poster_url: String,
    pub backdrop_url: String,
    pub overview: String,
    pub genres: Vec<String>,
    pub runtime: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WatchEpisode {
    pub season: i32,
    pub episode: i32,
    pub title: String,
    pub overview: String,
    pub thumbnail_url: String,
    pub released: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WatchDetailMeta {
    pub item: WatchCatalogItem,
    pub episodes: Vec<WatchEpisode>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WatchStreamCandidate {
    pub id: String,
    pub source_name: String,
    pub title: String,
    pub quality: String,
    pub size_label: String,
    pub info_hash: Option<String>,
    pub file_idx: Option<i32>,
    pub direct_url: Option<String>,
    pub cached_instant: bool,
    pub in_library_item_id: Option<i64>,
    pub in_library_file_id: Option<i64>,
    pub kind: ItemKind,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceDownloadTask {
    pub id: String,
    pub item_id: i64,
    pub file_id: i64,
    pub kind: ItemKind,
    pub file_name: String,
    pub dest_path: String,
    pub total_bytes: i64,
    pub downloaded_bytes: i64,
    pub speed_bytes_sec: i64,
    pub eta_seconds: i64,
    pub status: String,
    pub error_message: Option<String>,
    pub expected_md5: Option<String>,
    pub verified_ok: Option<bool>,
    pub is_video: bool,
    pub created_at_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ReleaseStatus {
    pub is_update_available: bool,
    pub current_version: String,
    pub latest_version: String,
    pub tag: String,
    pub release_url: String,
    pub published_at: String,
    pub changelog: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum DownloadStateTone {
    Active,
    Warn,
    Paused,
    Ready,
    Danger,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DownloadStateBadge {
    pub label: String,
    pub tone: DownloadStateTone,
    pub is_stuck_candidate: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserWatchAddon {
    pub id: String,
    pub name: String,
    pub manifest_url: String,
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub supports_catalog: bool,
    #[serde(default)]
    pub supports_meta: bool,
    #[serde(default = "default_true")]
    pub supports_stream: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ContinueWatchingEntry {
    pub id: String,
    pub title: String,
    pub subtitle: String,
    #[serde(default)]
    pub poster_url: String,
    #[serde(default = "default_cw_progress")]
    pub progress: f32,
    #[serde(default = "default_media_type")]
    pub media_type: String,
    #[serde(default)]
    pub imdb_id: String,
    #[serde(default)]
    pub item_id: i64,
    #[serde(default)]
    pub file_id: i64,
}

fn default_true() -> bool {
    true
}
fn default_cw_progress() -> f32 {
    0.35
}
fn default_media_type() -> String {
    "movie".to_string()
}
fn default_palette() -> String {
    "default".to_string()
}
fn default_max_concurrent() -> i32 {
    2
}
fn default_cdn() -> String {
    "auto".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppPreferences {
    #[serde(default = "default_palette")]
    pub palette: String,
    #[serde(default = "default_true")]
    pub watch_enabled: bool,
    #[serde(default)]
    pub clean_titles: bool,
    #[serde(default = "default_true")]
    pub haptics_enabled: bool,
    #[serde(default)]
    pub biometric_lock: bool,
    #[serde(default)]
    pub hide_in_recents: bool,
    #[serde(default)]
    pub speed_limit_mbps: i32,
    #[serde(default = "default_true")]
    pub wifi_only: bool,
    #[serde(default)]
    pub charging_only: bool,
    #[serde(default)]
    pub night_schedule: bool,
    #[serde(default = "default_true")]
    pub auto_verify_md5: bool,
    #[serde(default = "default_max_concurrent")]
    pub max_concurrent: i32,
    #[serde(default = "default_cdn")]
    pub preferred_cdn: String,
    #[serde(default)]
    pub battery_banner_dismissed: bool,
    #[serde(default = "default_true")]
    pub cinemeta_enabled: bool,
    #[serde(default = "default_true")]
    pub phone_cloud_alerts: bool,
    #[serde(default = "default_true")]
    pub phone_device_alerts: bool,
    #[serde(default)]
    pub user_watch_addons: Vec<UserWatchAddon>,
    #[serde(default)]
    pub continue_watching: Vec<ContinueWatchingEntry>,
}

impl Default for AppPreferences {
    fn default() -> Self {
        Self {
            palette: "default".into(),
            watch_enabled: true,
            clean_titles: false,
            haptics_enabled: true,
            biometric_lock: false,
            hide_in_recents: false,
            speed_limit_mbps: 0,
            wifi_only: true,
            charging_only: false,
            night_schedule: false,
            auto_verify_md5: true,
            max_concurrent: 2,
            preferred_cdn: "auto".into(),
            battery_banner_dismissed: false,
            cinemeta_enabled: true,
            phone_cloud_alerts: true,
            phone_device_alerts: true,
            user_watch_addons: Vec::new(),
            continue_watching: Vec::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SpeedTelemetrySnapshot {
    pub tb_down_hist: Vec<f32>,
    pub tb_up_hist: Vec<f32>,
    pub dev_down_hist: Vec<f32>,
    pub has_non_zero: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TransferAlertKind {
    Completed,
    Failed,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TransferAlert {
    pub key: String,
    pub item_id: i64,
    pub item_kind: ItemKind,
    pub title: String,
    pub detail: String,
    pub kind: TransferAlertKind,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TorboxSettingsView {
    pub cdn_selection: String,
    pub seed_torrents: i32,
    pub allow_zipped: bool,
    pub append_filename_to_links: bool,
    pub show_tracker_info: bool,
    pub disable_ai: bool,
    pub email_notifications: bool,
    pub rss_notifications: bool,
    pub telegram_id: String,
    pub discord_id: String,
    pub webhook_url: String,
    pub google_drive_folder_id: String,
    pub onedrive_save_path: String,
    pub gofile_api_key: String,
    pub pixeldrain_api_key: String,
    pub onefichier_api_key: String,
    pub webdav_flatten: bool,
    pub webdav_use_folder_view: bool,
    pub webdav_use_local_files: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LibrarySummary {
    pub active_count: i32,
    pub ready_count: i32,
    pub rss_count: i32,
    pub airlock_count: i32,
    pub total_down_bps: i64,
    pub total_up_bps: i64,
    pub is_flowing: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StatisticsSummary {
    pub active_count: i32,
    pub down_bps: i64,
    pub up_bps: i64,
    pub shown_downloaded_bytes: i64,
    pub shown_uploaded_bytes: i64,
    pub shown_ratio: f64,
    pub torrents_count: i32,
    pub usenet_count: i32,
    pub webdl_count: i32,
    pub avg_bandwidth_bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DownloadsSummary {
    pub active_count: i32,
    pub completed_count: i32,
    pub any_active: bool,
    pub total_speed_bps: i64,
    pub total_remaining_bytes: i64,
    pub total_downloaded_bytes: i64,
    pub eta_seconds: i64,
    pub peak_speed_mbps: f64,
    pub low_space_warning: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum MarkdownSpanKind {
    Plain,
    Bold,
    Italic,
    Code,
    Link,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MarkdownSpan {
    pub kind: MarkdownSpanKind,
    pub text: String,
    pub url: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum MarkdownBlockKind {
    Heading,
    Paragraph,
    Bullet,
    Numbered,
    CodeBlock,
    Quote,
    Divider,
    TableRow,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MarkdownBlock {
    pub kind: MarkdownBlockKind,
    pub level: i32,
    pub prefix: String,
    pub language: String,
    pub raw_text: String,
    pub spans: Vec<MarkdownSpan>,
    pub cells: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InvoiceFormatted {
    pub provider_label: String,
    pub subtitle: String,
    pub status_label: String,
    pub status_tone: i32, // 1 = paid, 0 = pending, -1 = failed/other
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct M3uEntry {
    pub title: String,
    pub url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackgroundAlertResult {
    pub alerts: Vec<TransferAlert>,
    pub has_active_transfers: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PollTickResult {
    pub library: Vec<LibraryItem>,
    pub telemetry: SpeedTelemetrySnapshot,
    pub alerts: Vec<TransferAlert>,
    pub has_active_transfers: bool,
}
