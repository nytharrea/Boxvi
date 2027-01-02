use boxvi_domain as d;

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

impl From<d::BoxviError> for BoxviError {
    fn from(e: d::BoxviError) -> Self {
        match e {
            d::BoxviError::Api {
                message,
                code,
                status,
            } => Self::Api {
                message,
                code,
                status,
            },
            d::BoxviError::Network { message } => Self::Network { message },
            d::BoxviError::Security { message } => Self::Security { message },
            d::BoxviError::Validation { message } => Self::Validation { message },
            d::BoxviError::Io { message } => Self::Io { message },
        }
    }
}

pub(crate) fn map_vec<A, B: From<A>>(items: Vec<A>) -> Vec<B> {
    items.into_iter().map(B::from).collect()
}

pub(crate) fn map_opt<A, B: From<A>>(item: Option<A>) -> Option<B> {
    item.map(B::from)
}

macro_rules! ffi_enum {
    ($name:ident { $($variant:ident),* $(,)? }) => {
        #[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
        pub enum $name {
            $($variant),*
        }

        impl From<d::$name> for $name {
            fn from(v: d::$name) -> Self {
                match v {
                    $(d::$name::$variant => Self::$variant),*
                }
            }
        }

        impl From<$name> for d::$name {
            fn from(v: $name) -> Self {
                match v {
                    $($name::$variant => Self::$variant),*
                }
            }
        }
    };
}

macro_rules! conv_field {
    ($val:expr, plain) => {
        $val
    };
    ($val:expr, into) => {
        $val.into()
    };
    ($val:expr, vec) => {
        map_vec($val)
    };
    ($val:expr, opt) => {
        map_opt($val)
    };
}

macro_rules! ffi_record {
    ($name:ident { $($field:ident : $ty:ty => $mode:ident),* $(,)? }) => {
        #[derive(Debug, Clone, uniffi::Record)]
        pub struct $name {
            $(pub $field: $ty),*
        }

        impl From<d::$name> for $name {
            fn from(v: d::$name) -> Self {
                Self {
                    $($field: conv_field!(v.$field, $mode)),*
                }
            }
        }

        impl From<$name> for d::$name {
            fn from(v: $name) -> Self {
                Self {
                    $($field: conv_field!(v.$field, $mode)),*
                }
            }
        }
    };
}

ffi_enum!(ItemKind {
    Torrent,
    Usenet,
    Webdl,
});

ffi_enum!(DownloadStateTone {
    Active,
    Warn,
    Paused,
    Ready,
    Danger,
});

ffi_enum!(TransferAlertKind { Completed, Failed });

ffi_enum!(MarkdownSpanKind {
    Plain,
    Bold,
    Italic,
    Code,
    Link,
});

ffi_enum!(MarkdownBlockKind {
    Heading,
    Paragraph,
    Bullet,
    Numbered,
    CodeBlock,
    Quote,
    Divider,
    TableRow,
});

ffi_record!(DeviceAuthStart {
    device_code: String => plain,
    user_code: String => plain,
    interval_secs: u64 => plain,
    expires_at: String => plain,
    verification_url: String => plain,
    short_url: String => plain,
});

ffi_record!(DeviceAuthPoll {
    status: String => plain,
    access_token: Option<String> => plain,
    message: Option<String> => plain,
});

ffi_record!(UserProfile {
    id: i64 => plain,
    email: String => plain,
    plan: i32 => plain,
    plan_name: String => plain,
    is_subscribed: bool => plain,
    premium_expires_at: Option<String> => plain,
    created_at: String => plain,
    total_downloaded: i64 => plain,
    total_bytes_downloaded: i64 => plain,
    total_bytes_uploaded: i64 => plain,
    active_slots_limit: i32 => plain,
    additional_concurrent_slots: i32 => plain,
    long_term_seeding: bool => plain,
    long_term_storage: bool => plain,
    referral_code: Option<String> => plain,
    settings_json: String => plain,
});

ffi_record!(BandwidthPoint {
    label: String => plain,
    bytes: i64 => plain,
});

ffi_record!(UserStats {
    total_downloaded_bytes: i64 => plain,
    total_uploaded_bytes: i64 => plain,
    month_downloaded_bytes: i64 => plain,
    airlock_used_bytes: i64 => plain,
    airlock_limit_bytes: i64 => plain,
    airlocked_count: i32 => plain,
    torrents_count: i32 => plain,
    usenet_count: i32 => plain,
    webdl_count: i32 => plain,
    bandwidth_points: Vec<BandwidthPoint> => vec,
});

ffi_record!(TorboxNotificationItem {
    id: i64 => plain,
    title: String => plain,
    message: String => plain,
    created_at: String => plain,
});

ffi_record!(ServiceStatus {
    api_online: bool => plain,
    api_rtt_ms: i64 => plain,
    overall_label: String => plain,
    active_incidents: Vec<String> => plain,
    uptime_label: String => plain,
});

ffi_record!(LibraryFile {
    id: i64 => plain,
    name: String => plain,
    short_name: String => plain,
    size_bytes: i64 => plain,
    md5: Option<String> => plain,
    opensubtitles_hash: Option<String> => plain,
    mime_type: String => plain,
    is_video: bool => plain,
    is_subtitle: bool => plain,
    infected: bool => plain,
});

ffi_record!(LibraryItem {
    id: i64 => plain,
    kind: ItemKind => into,
    name: String => plain,
    clean_title: String => plain,
    badges: Vec<String> => plain,
    hash: String => plain,
    alternative_hashes: Vec<String> => plain,
    size_bytes: i64 => plain,
    progress: f64 => plain,
    download_state: String => plain,
    is_active: bool => plain,
    download_finished: bool => plain,
    download_present: bool => plain,
    cached: bool => plain,
    airlocked: bool => plain,
    is_private: bool => plain,
    long_term_seeding: bool => plain,
    download_speed: i64 => plain,
    upload_speed: i64 => plain,
    total_uploaded: i64 => plain,
    ratio: f64 => plain,
    seeds: i32 => plain,
    peers: i32 => plain,
    availability: f64 => plain,
    eta_seconds: i64 => plain,
    server_node: Option<String> => plain,
    tracker: Option<String> => plain,
    tracker_message: Option<String> => plain,
    original_url: Option<String> => plain,
    rss_feed_name: Option<String> => plain,
    created_at: String => plain,
    cached_at: Option<String> => plain,
    expires_at: Option<String> => plain,
    tags: Vec<String> => plain,
    files: Vec<LibraryFile> => vec,
});

ffi_record!(HomeSnapshot {
    profile: Option<UserProfile> => opt,
    library: Vec<LibraryItem> => vec,
    notifications: Vec<TorboxNotificationItem> => vec,
    service_status: Option<ServiceStatus> => opt,
});

ffi_record!(SubscriptionRecord {
    id: String => plain,
    plan_name: String => plain,
    status: String => plain,
    provider: String => plain,
    price_label: String => plain,
    renews_at: Option<String> => plain,
});

ffi_record!(TransactionRecord {
    id: String => plain,
    created_at: String => plain,
    amount_label: String => plain,
    provider: String => plain,
    status: String => plain,
});

ffi_record!(ReferralData {
    code: String => plain,
    referral_url: String => plain,
    total_referred: i32 => plain,
    total_purchased: i32 => plain,
    bonus_days: i32 => plain,
});

ffi_record!(QueuedItem {
    id: i64 => plain,
    kind: ItemKind => into,
    name: String => plain,
    hash: String => plain,
    created_at: String => plain,
});

ffi_record!(CloudJob {
    id: i64 => plain,
    hash: String => plain,
    provider: String => plain,
    file_name: String => plain,
    status: String => plain,
    progress: f64 => plain,
    detail: Option<String> => plain,
    result_url: Option<String> => plain,
    is_zip: bool => plain,
    created_at: String => plain,
});

ffi_record!(RssFeedItem {
    id: i64 => plain,
    name: String => plain,
    url: String => plain,
    kind: ItemKind => into,
    status: String => plain,
    state: String => plain,
    scan_interval: i32 => plain,
    do_regex: Option<String> => plain,
    dont_regex: Option<String> => plain,
    last_checked: Option<String> => plain,
});

ffi_record!(RssEntryItem {
    id: i64 => plain,
    title: String => plain,
    link: String => plain,
    status: String => plain,
    created_at: String => plain,
});

ffi_record!(TagRecord {
    id: i64 => plain,
    name: String => plain,
    count: i32 => plain,
    total_bytes: i64 => plain,
});

ffi_record!(HlsTrack {
    index: i32 => plain,
    label: String => plain,
    language: String => plain,
});

ffi_record!(HlsStreamResult {
    hls_url: String => plain,
    presigned_token: Option<String> => plain,
    audio_tracks: Vec<HlsTrack> => vec,
    subtitle_tracks: Vec<HlsTrack> => vec,
    resolutions: Vec<HlsTrack> => vec,
});

ffi_record!(AssistantAttachment {
    name: String => plain,
    data_bytes: Vec<u8> => plain,
});

ffi_record!(AssistantReply {
    session_id: String => plain,
    text: String => plain,
    tools_used: Vec<String> => plain,
    support_id: Option<String> => plain,
    usage_percent: Option<f64> => plain,
    usage_reset: Option<String> => plain,
});

ffi_record!(AssistantUsage {
    used_percent: f64 => plain,
    reset_at: Option<String> => plain,
    disabled: bool => plain,
});

ffi_record!(AssistantConversationSummary {
    id: String => plain,
    title: String => plain,
    created_at: i64 => plain,
    updated_at: i64 => plain,
    message_count: i32 => plain,
    support_id: Option<String> => plain,
    support_state: Option<String> => plain,
});

ffi_record!(AssistantStoredMessage {
    id: String => plain,
    role: String => plain,
    text: String => plain,
    at: i64 => plain,
});

ffi_record!(AssistantConversationDetail {
    id: String => plain,
    title: String => plain,
    created_at: i64 => plain,
    updated_at: i64 => plain,
    revision: i64 => plain,
    messages: Vec<AssistantStoredMessage> => vec,
    support_id: Option<String> => plain,
    support_state: Option<String> => plain,
});

ffi_record!(SpeedtestServer {
    id: String => plain,
    name: String => plain,
    region: String => plain,
    test_url: String => plain,
    closest: bool => plain,
});

ffi_record!(CdnNode {
    code: String => plain,
    name: String => plain,
    group: String => plain,
    flag: String => plain,
    closest: bool => plain,
    test_url: Option<String> => plain,
    ping_ms: Option<i64> => plain,
    speed_mbps: Option<f64> => plain,
});

ffi_record!(CdnBenchmarkResult {
    code: String => plain,
    name: String => plain,
    ping_ms: i64 => plain,
    speed_mbps: f64 => plain,
});

ffi_record!(HosterRecord {
    name: String => plain,
    domains: Vec<String> => plain,
    status: bool => plain,
    daily_limit: Option<String> => plain,
    supports_versioning: bool => plain,
});

ffi_record!(UsenetProviderInfo {
    host: String => plain,
    port: i32 => plain,
    max_connections: i32 => plain,
    retention_days: i32 => plain,
    username: Option<String> => plain,
    password: Option<String> => plain,
});

ffi_record!(OAuthTrackerStatus {
    provider: String => plain,
    connected: bool => plain,
    username: Option<String> => plain,
});

ffi_record!(ParsedRelease {
    raw_name: String => plain,
    clean_title: String => plain,
    year: Option<String> => plain,
    badges: Vec<String> => plain,
});

ffi_record!(ParsedInputItem {
    raw_input: String => plain,
    kind: ItemKind => into,
    display_name: String => plain,
    cache_hash: Option<String> => plain,
    sha256_hash: Option<String> => plain,
    file_count: i32 => plain,
    total_bytes: i64 => plain,
    is_private: bool => plain,
});

ffi_record!(TorrentPreviewFile {
    name: String => plain,
    size_bytes: i64 => plain,
});

ffi_record!(TorrentPreviewInfo {
    name: String => plain,
    hash: String => plain,
    total_bytes: i64 => plain,
    file_count: i32 => plain,
    trackers_count: i32 => plain,
    files: Vec<TorrentPreviewFile> => vec,
});

ffi_record!(BatchDownloadLink {
    file_id: i64 => plain,
    url: String => plain,
});

ffi_record!(AddonValidation {
    ok: bool => plain,
    blocked_for_key_leak: bool => plain,
    reason: String => plain,
    normalized_url: String => plain,
    addon_name: Option<String> => plain,
});

ffi_record!(AddonManifestInfo {
    name: String => plain,
    description: String => plain,
    version: String => plain,
    supports_catalog: bool => plain,
    supports_meta: bool => plain,
    supports_stream: bool => plain,
    supports_subtitles: bool => plain,
    types: Vec<String> => plain,
    id_prefixes: Vec<String> => plain,
});

ffi_record!(WatchCatalogItem {
    imdb_id: String => plain,
    external_imdb_id: Option<String> => plain,
    media_type: String => plain,
    title: String => plain,
    year: String => plain,
    rating: String => plain,
    poster_url: String => plain,
    backdrop_url: String => plain,
    overview: String => plain,
    genres: Vec<String> => plain,
    runtime: String => plain,
});

ffi_record!(WatchEpisode {
    season: i32 => plain,
    episode: i32 => plain,
    title: String => plain,
    overview: String => plain,
    thumbnail_url: String => plain,
    released: String => plain,
});

ffi_record!(WatchDetailMeta {
    item: WatchCatalogItem => into,
    episodes: Vec<WatchEpisode> => vec,
});

ffi_record!(WatchStreamCandidate {
    id: String => plain,
    source_name: String => plain,
    title: String => plain,
    quality: String => plain,
    size_label: String => plain,
    info_hash: Option<String> => plain,
    file_idx: Option<i32> => plain,
    direct_url: Option<String> => plain,
    cached_instant: bool => plain,
    in_library_item_id: Option<i64> => plain,
    in_library_file_id: Option<i64> => plain,
    kind: ItemKind => into,
});

ffi_record!(DeviceDownloadTask {
    id: String => plain,
    item_id: i64 => plain,
    file_id: i64 => plain,
    kind: ItemKind => into,
    file_name: String => plain,
    dest_path: String => plain,
    total_bytes: i64 => plain,
    downloaded_bytes: i64 => plain,
    speed_bytes_sec: i64 => plain,
    eta_seconds: i64 => plain,
    status: String => plain,
    error_message: Option<String> => plain,
    expected_md5: Option<String> => plain,
    verified_ok: Option<bool> => plain,
    is_video: bool => plain,
    created_at_ms: i64 => plain,
});

ffi_record!(ReleaseStatus {
    is_update_available: bool => plain,
    current_version: String => plain,
    latest_version: String => plain,
    tag: String => plain,
    release_url: String => plain,
    published_at: String => plain,
    changelog: String => plain,
});

ffi_record!(DownloadStateBadge {
    label: String => plain,
    tone: DownloadStateTone => into,
    is_stuck_candidate: bool => plain,
});

ffi_record!(UserWatchAddon {
    id: String => plain,
    name: String => plain,
    manifest_url: String => plain,
    enabled: bool => plain,
    description: String => plain,
    supports_catalog: bool => plain,
    supports_meta: bool => plain,
    supports_stream: bool => plain,
});

ffi_record!(ContinueWatchingEntry {
    id: String => plain,
    title: String => plain,
    subtitle: String => plain,
    poster_url: String => plain,
    progress: f32 => plain,
    media_type: String => plain,
    imdb_id: String => plain,
    item_id: i64 => plain,
    file_id: i64 => plain,
});

ffi_record!(AppPreferences {
    palette: String => plain,
    watch_enabled: bool => plain,
    clean_titles: bool => plain,
    haptics_enabled: bool => plain,
    biometric_lock: bool => plain,
    hide_in_recents: bool => plain,
    speed_limit_mbps: i32 => plain,
    wifi_only: bool => plain,
    charging_only: bool => plain,
    night_schedule: bool => plain,
    auto_verify_md5: bool => plain,
    max_concurrent: i32 => plain,
    preferred_cdn: String => plain,
    battery_banner_dismissed: bool => plain,
    cinemeta_enabled: bool => plain,
    phone_cloud_alerts: bool => plain,
    phone_device_alerts: bool => plain,
    user_watch_addons: Vec<UserWatchAddon> => vec,
    continue_watching: Vec<ContinueWatchingEntry> => vec,
});

ffi_record!(SpeedTelemetrySnapshot {
    tb_down_hist: Vec<f32> => plain,
    tb_up_hist: Vec<f32> => plain,
    dev_down_hist: Vec<f32> => plain,
    has_non_zero: bool => plain,
});

ffi_record!(TransferAlert {
    key: String => plain,
    item_id: i64 => plain,
    item_kind: ItemKind => into,
    title: String => plain,
    detail: String => plain,
    kind: TransferAlertKind => into,
});

ffi_record!(TorboxSettingsView {
    cdn_selection: String => plain,
    seed_torrents: i32 => plain,
    allow_zipped: bool => plain,
    append_filename_to_links: bool => plain,
    show_tracker_info: bool => plain,
    disable_ai: bool => plain,
    email_notifications: bool => plain,
    rss_notifications: bool => plain,
    telegram_id: String => plain,
    discord_id: String => plain,
    webhook_url: String => plain,
    google_drive_folder_id: String => plain,
    onedrive_save_path: String => plain,
    gofile_api_key: String => plain,
    pixeldrain_api_key: String => plain,
    onefichier_api_key: String => plain,
    webdav_flatten: bool => plain,
    webdav_use_folder_view: bool => plain,
    webdav_use_local_files: bool => plain,
});

ffi_record!(LibrarySummary {
    active_count: i32 => plain,
    ready_count: i32 => plain,
    rss_count: i32 => plain,
    airlock_count: i32 => plain,
    total_down_bps: i64 => plain,
    total_up_bps: i64 => plain,
    is_flowing: bool => plain,
});

ffi_record!(StatisticsSummary {
    active_count: i32 => plain,
    down_bps: i64 => plain,
    up_bps: i64 => plain,
    shown_downloaded_bytes: i64 => plain,
    shown_uploaded_bytes: i64 => plain,
    shown_ratio: f64 => plain,
    torrents_count: i32 => plain,
    usenet_count: i32 => plain,
    webdl_count: i32 => plain,
    avg_bandwidth_bytes: i64 => plain,
});

ffi_record!(DownloadsSummary {
    active_count: i32 => plain,
    completed_count: i32 => plain,
    any_active: bool => plain,
    total_speed_bps: i64 => plain,
    total_remaining_bytes: i64 => plain,
    total_downloaded_bytes: i64 => plain,
    eta_seconds: i64 => plain,
    peak_speed_mbps: f64 => plain,
    low_space_warning: bool => plain,
});

ffi_record!(MarkdownSpan {
    kind: MarkdownSpanKind => into,
    text: String => plain,
    url: Option<String> => plain,
});

ffi_record!(MarkdownBlock {
    kind: MarkdownBlockKind => into,
    level: i32 => plain,
    prefix: String => plain,
    language: String => plain,
    raw_text: String => plain,
    spans: Vec<MarkdownSpan> => vec,
    cells: Vec<String> => plain,
});

ffi_record!(InvoiceFormatted {
    provider_label: String => plain,
    subtitle: String => plain,
    status_label: String => plain,
    status_tone: i32 => plain,
});

ffi_record!(M3uEntry {
    title: String => plain,
    url: String => plain,
});

ffi_record!(BackgroundAlertResult {
    alerts: Vec<TransferAlert> => vec,
    has_active_transfers: bool => plain,
});

ffi_record!(PollTickResult {
    library: Vec<LibraryItem> => vec,
    telemetry: SpeedTelemetrySnapshot => into,
    alerts: Vec<TransferAlert> => vec,
    has_active_transfers: bool => plain,
});
