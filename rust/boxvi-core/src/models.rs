use serde::{Deserialize, Serialize};

#[derive(Debug, thiserror::Error, uniffi::Error)]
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

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, uniffi::Enum)]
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

    pub fn from_str_loose(s: &str) -> Self {
        match s.to_lowercase().as_str() {
            "usenet" | "nzb" => ItemKind::Usenet,
            "webdl" | "web" | "webdownload" => ItemKind::Webdl,
            _ => ItemKind::Torrent,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct DeviceAuthStart {
    pub device_code: String,
    pub user_code: String,
    pub interval_secs: u64,
    pub expires_at: String,
    pub verification_url: String,
    pub short_url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct DeviceAuthPoll {
    pub status: String, // "waiting" | "approved" | "expired" | "failed"
    pub access_token: Option<String>,
    pub message: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct UserProfile {
    pub id: i64,
    pub email: String,
    pub plan: i32, // 0=Free, 1=Essential, 2=Pro, 3=Standard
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct BandwidthPoint {
    pub label: String,
    pub bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct HomeSnapshot {
    pub profile: Option<UserProfile>,
    pub library: Vec<LibraryItem>,
    pub notifications: Vec<TorboxNotificationItem>,
    pub service_status: Option<ServiceStatus>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct SubscriptionRecord {
    pub id: String,
    pub plan_name: String,
    pub status: String,
    pub provider: String,
    pub price_label: String,
    pub renews_at: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct TransactionRecord {
    pub id: String,
    pub created_at: String,
    pub amount_label: String,
    pub provider: String,
    pub status: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct ReferralData {
    pub code: String,
    pub referral_url: String,
    pub total_referred: i32,
    pub total_purchased: i32,
    pub bonus_days: i32,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct LibraryItem {
    pub id: i64,
    pub kind: ItemKind,
    pub name: String,
    pub clean_title: String,
    pub badges: Vec<String>,
    pub hash: String,
    pub alternative_hashes: Vec<String>,
    pub size_bytes: i64,
    pub progress: f64, // 0.0..1.0
    pub download_state: String,
    pub is_active: bool,
    pub download_finished: bool,
    pub download_present: bool,
    pub cached: bool,
    pub airlocked: bool,
    pub is_private: bool,
    pub long_term_seeding: bool,
    pub download_speed: i64, // bytes/sec
    pub upload_speed: i64,   // bytes/sec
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct QueuedItem {
    pub id: i64,
    pub kind: ItemKind,
    pub name: String,
    pub hash: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct CloudJob {
    pub id: i64,
    pub hash: String,
    pub provider: String,
    pub file_name: String,
    pub status: String, // pending | preparing | uploading | completed | failed
    pub progress: f64,  // 0.0..1.0
    pub detail: Option<String>,
    pub result_url: Option<String>,
    pub is_zip: bool,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct TagRecord {
    pub name: String,
    pub count: i32,
    pub total_bytes: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct TorboxNotificationItem {
    pub id: i64,
    pub title: String,
    pub message: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct HlsTrack {
    pub index: i32,
    pub label: String,
    pub language: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct HlsStreamResult {
    pub hls_url: String,
    pub presigned_token: Option<String>,
    pub audio_tracks: Vec<HlsTrack>,
    pub subtitle_tracks: Vec<HlsTrack>,
    pub resolutions: Vec<HlsTrack>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AssistantAttachment {
    pub name: String,
    pub data_bytes: Vec<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AssistantReply {
    pub session_id: String,
    pub text: String,
    pub tools_used: Vec<String>,
    pub support_id: Option<String>,
    pub usage_percent: Option<f64>,
    pub usage_reset: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AssistantUsage {
    pub used_percent: f64,
    pub reset_at: Option<String>,
    pub disabled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AssistantConversationSummary {
    pub id: String,
    pub title: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub message_count: i32,
    pub support_id: Option<String>,
    pub support_state: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AssistantStoredMessage {
    pub id: String,
    pub role: String,
    pub text: String,
    pub at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct SpeedtestServer {
    pub id: String,
    pub name: String,
    pub region: String,
    pub test_url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct ServiceStatus {
    pub api_online: bool,
    pub api_rtt_ms: i64,
    pub overall_label: String,
    pub active_incidents: Vec<String>,
    pub uptime_label: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct HosterRecord {
    pub name: String,
    pub domains: Vec<String>,
    pub status: bool,
    pub daily_limit: Option<String>,
    pub supports_versioning: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct UsenetProviderInfo {
    pub host: String,
    pub port: i32,
    pub max_connections: i32,
    pub retention_days: i32,
    pub username: Option<String>,
    pub password: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct OAuthTrackerStatus {
    pub provider: String, // trakt | anilist | mal | simkl
    pub connected: bool,
    pub username: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct ParsedRelease {
    pub raw_name: String,
    pub clean_title: String,
    pub year: Option<String>,
    pub badges: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct AddonValidation {
    pub ok: bool,
    pub blocked_for_key_leak: bool,
    pub reason: String,
    pub normalized_url: String,
    pub addon_name: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct WatchCatalogItem {
    pub imdb_id: String,
    pub external_imdb_id: Option<String>,
    pub media_type: String, // "movie" | "series"
    pub title: String,
    pub year: String,
    pub rating: String,
    pub poster_url: String,
    pub backdrop_url: String,
    pub overview: String,
    pub genres: Vec<String>,
    pub runtime: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct WatchEpisode {
    pub season: i32,
    pub episode: i32,
    pub title: String,
    pub overview: String,
    pub thumbnail_url: String,
    pub released: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct WatchDetailMeta {
    pub item: WatchCatalogItem,
    pub episodes: Vec<WatchEpisode>,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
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
    pub status: String, // queued | downloading | paused | completed | failed
    pub error_message: Option<String>,
    pub expected_md5: Option<String>,
    pub verified_ok: Option<bool>,
    pub is_video: bool,
    pub created_at_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, uniffi::Record)]
pub struct ReleaseStatus {
    pub is_update_available: bool,
    pub current_version: String,
    pub latest_version: String,
    pub tag: String,
    pub release_url: String,
    pub published_at: String,
    pub changelog: String,
}
