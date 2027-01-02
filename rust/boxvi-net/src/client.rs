use std::collections::{HashMap, HashSet};
use std::sync::RwLock;
use std::time::{Duration, Instant};

use base64::{Engine as _, engine::general_purpose::STANDARD as BASE64_STD};
use futures_util::StreamExt;
use reqwest::header::{ACCEPT, AUTHORIZATION, USER_AGENT};
use reqwest::{Client, Method, multipart, redirect};
use serde_json::{Value, json};

use boxvi_domain::*;

const TORBOX_API_BASE: &str = "https://api.torbox.app";
const TORBOX_API_HOST: &str = "api.torbox.app";
const CINEMETA_BASE: &str = "https://v3-cinemeta.strem.io";
const BOXVI_UA: &str = "Boxvi/1.0.0 (Android; RustCore)";

#[derive(Debug, Clone)]
struct StremioCatalogDef {
    media_type: String,
    id: String,
    supports_search: bool,
    search_required: bool,
    has_other_required_extra: bool,
}

#[derive(Debug, Clone)]
struct ParsedStremioManifest {
    info: AddonManifestInfo,
    catalogs: Vec<StremioCatalogDef>,
    meta_types: Vec<String>,
    meta_id_prefixes: Vec<String>,
    stream_types: Vec<String>,
    stream_id_prefixes: Vec<String>,
}

#[derive(Debug, Clone)]
struct LiveCacheEntry {
    item: LibraryItem,
    updated_at: Instant,
    stale_ticks: u8,
}

pub struct ApiClients {
    /// Authenticated client: strictly pinned to api.torbox.app, redirects disabled on API calls
    /// so Authorization headers can NEVER be forwarded to third-party hosts.
    torbox: Client,
    /// Separate unauthenticated client for Cinemeta, user-added Watch addons, and health checks.
    /// Structurally has ZERO access to the user's TorBox API key.
    public: Client,
    api_key: RwLock<Option<String>>,
    /// Session cache for parsed Stremio/Nuvio addon manifests (manifest_url -> parsed capabilities).
    manifest_cache: RwLock<HashMap<String, ParsedStremioManifest>>,
    /// Anti-stale live telemetry cache for active downloads so transient TorBox DB cache glitches
    /// (e.g. 0% / 0 B/s / eta=8640000 for 1-2 ticks) never wipe live progress or spike the chart.
    live_cache: RwLock<HashMap<(ItemKind, i64), LiveCacheEntry>>,
}

impl ApiClients {
    pub fn new() -> Result<Self, BoxviError> {
        let torbox = Client::builder()
            .user_agent(BOXVI_UA)
            .https_only(true)
            .redirect(redirect::Policy::none())
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(45))
            .build()
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;

        let public = Client::builder()
            .user_agent(BOXVI_UA)
            .redirect(redirect::Policy::limited(5))
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(30))
            .build()
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;

        Ok(Self {
            torbox,
            public,
            api_key: RwLock::new(None),
            manifest_cache: RwLock::new(HashMap::new()),
            live_cache: RwLock::new(HashMap::new()),
        })
    }

    pub fn set_api_key(&self, key: Option<String>) {
        if let Ok(mut guard) = self.api_key.write() {
            *guard = key.map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        }
        if let Ok(mut lc) = self.live_cache.write() {
            lc.clear();
        }
    }

    pub fn get_api_key(&self) -> Option<String> {
        self.api_key.read().ok().and_then(|g| g.clone())
    }

    fn require_key(&self) -> Result<String, BoxviError> {
        self.get_api_key().ok_or_else(|| BoxviError::Security {
            message: "Not signed in to TorBox.".into(),
        })
    }

    fn build_torbox_url(&self, path: &str) -> Result<reqwest::Url, BoxviError> {
        let full = if path.starts_with('/') {
            format!("{TORBOX_API_BASE}{path}")
        } else {
            format!("{TORBOX_API_BASE}/{path}")
        };
        let url = reqwest::Url::parse(&full).map_err(|e| BoxviError::Validation {
            message: e.to_string(),
        })?;
        if url.scheme() != "https" || url.host_str() != Some(TORBOX_API_HOST) {
            return Err(BoxviError::Security {
                message: "Blocked request outside api.torbox.app".into(),
            });
        }
        Ok(url)
    }

    async fn torbox_json(
        &self,
        method: Method,
        path: &str,
        query: &[(&str, String)],
        body: Option<Value>,
        auth_required: bool,
        key_override: Option<&str>,
    ) -> Result<Value, BoxviError> {
        let mut url = self.build_torbox_url(path)?;
        if !query.is_empty() {
            let mut pairs = url.query_pairs_mut();
            for (k, v) in query {
                pairs.append_pair(k, v);
            }
        }
        let mut req = self
            .torbox
            .request(method, url)
            .header(USER_AGENT, BOXVI_UA);
        if auth_required {
            let key = match key_override {
                Some(k) => k.trim().to_string(),
                None => self.require_key()?,
            };
            req = req.header(AUTHORIZATION, format!("Bearer {key}"));
        }
        if let Some(b) = body {
            req = req.json(&b);
        }
        let resp = req.send().await.map_err(|e| BoxviError::Network {
            message: format!("Connection error: {e}"),
        })?;
        let status = resp.status().as_u16();
        let text = resp.text().await.map_err(|e| BoxviError::Network {
            message: e.to_string(),
        })?;
        let val: Value = serde_json::from_str(&text).unwrap_or_else(|_| {
            json!({ "success": status < 300, "detail": text.chars().take(200).collect::<String>() })
        });
        let ok = val
            .get("success")
            .and_then(|v| v.as_bool())
            .unwrap_or(status < 300);
        if !ok || status >= 400 {
            let msg = val
                .get("detail")
                .and_then(|v| v.as_str())
                .or_else(|| val.get("error").and_then(|v| v.as_str()))
                .unwrap_or("TorBox request failed")
                .to_string();
            let code = val
                .get("error")
                .and_then(|v| v.as_str())
                .map(|s| s.to_string());
            return Err(BoxviError::Api {
                message: msg,
                code,
                status,
            });
        }
        Ok(val)
    }

    // =========================================================================
    // AUTH & USER
    // =========================================================================

    pub async fn start_device_auth(&self) -> Result<DeviceAuthStart, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/auth/device/start",
                &[("app", "Boxvi".into())],
                None,
                false,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let device_code = s_str(d, "device_code");
        let user_code = s_str(d, "code");
        if device_code.is_empty() || user_code.is_empty() {
            return Err(BoxviError::Api {
                message: "TorBox did not return a device code.".into(),
                code: None,
                status: 500,
            });
        }
        let interval = s_i64(d, "interval").max(5) as u64;
        let expires_at = s_str(d, "expires_at");
        let verification_url = s_opt_str(d, "verification_url_complete")
            .unwrap_or_else(|| "https://torbox.app/oauth/device?app=Boxvi".into());
        let short_url = s_opt_str(d, "friendly_verification_url")
            .map(|s| s.replace("https://", ""))
            .unwrap_or_else(|| "torbox.app/device".into());
        Ok(DeviceAuthStart {
            device_code,
            user_code,
            interval_secs: interval,
            expires_at,
            verification_url,
            short_url,
        })
    }

    pub async fn poll_device_auth(&self, device_code: &str) -> Result<DeviceAuthPoll, BoxviError> {
        let url = self.build_torbox_url("/v1/api/user/auth/device/token")?;
        let resp = self
            .torbox
            .post(url)
            .header(USER_AGENT, BOXVI_UA)
            .json(&json!({ "device_code": device_code }))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        let text = resp.text().await.unwrap_or_default();
        let val: Value = serde_json::from_str(&text).unwrap_or(Value::Null);
        if val.get("success").and_then(|v| v.as_bool()) == Some(true)
            && let Some(tok) = val.pointer("/data/access_token").and_then(|v| v.as_str())
            && !tok.is_empty()
        {
            return Ok(DeviceAuthPoll {
                status: "approved".into(),
                access_token: Some(tok.to_string()),
                message: None,
            });
        }
        let err = val.get("error").and_then(|v| v.as_str()).unwrap_or("");
        let detail = val
            .get("detail")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string());
        match err {
            "DEVICE_CODE_NOT_USED" | "AUTHORIZATION_PENDING" => Ok(DeviceAuthPoll {
                status: "waiting".into(),
                access_token: None,
                message: None,
            }),
            "ITEM_NOT_FOUND" | "EXPIRED_TOKEN" => Ok(DeviceAuthPoll {
                status: "expired".into(),
                access_token: None,
                message: detail.or_else(|| Some("Code expired. Generate a new code.".into())),
            }),
            _ => Ok(DeviceAuthPoll {
                status: "waiting".into(),
                access_token: None,
                message: detail,
            }),
        }
    }

    pub async fn get_user_me(
        &self,
        key_override: Option<String>,
    ) -> Result<UserProfile, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/me",
                &[
                    ("settings", "true".into()),
                    ("download_stats", "true".into()),
                    ("referral", "true".into()),
                ],
                None,
                true,
                key_override.as_deref(),
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let plan = s_i64(d, "plan") as i32;
        let plan_name = match plan {
            1 => "Essential",
            2 => "Pro",
            3 => "Standard",
            _ => "Free",
        }
        .to_string();
        let extra_slots = s_i64(d, "additional_concurrent_slots") as i32;
        let base_slots = match plan {
            1 => 3,
            3 => 5,
            2 => 10,
            _ => 1,
        };
        let settings_json = d
            .get("settings")
            .map(|v| v.to_string())
            .unwrap_or_else(|| "{}".into());

        Ok(UserProfile {
            id: s_i64(d, "id"),
            email: s_str(d, "email"),
            plan,
            plan_name,
            is_subscribed: s_bool(d, "is_subscribed"),
            premium_expires_at: s_opt_str(d, "premium_expires_at"),
            created_at: s_str(d, "created_at"),
            total_downloaded: s_i64(d, "total_downloaded"),
            total_bytes_downloaded: s_i64(d, "total_bytes_downloaded"),
            total_bytes_uploaded: s_i64(d, "total_bytes_uploaded"),
            active_slots_limit: base_slots + extra_slots,
            additional_concurrent_slots: extra_slots,
            long_term_seeding: s_bool(d, "long_term_seeding"),
            long_term_storage: s_bool(d, "long_term_storage"),
            referral_code: s_opt_str(d, "user_referral"),
            settings_json,
        })
    }

    pub async fn get_user_stats(&self, grouping: &str) -> Result<UserStats, BoxviError> {
        let g = match grouping {
            "hour" | "day" | "week" | "month" => grouping,
            _ => "day",
        };
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/stats",
                &[
                    ("general", "true".into()),
                    ("bandwidth", "true".into()),
                    ("bandwidth_grouping", g.into()),
                ],
                None,
                true,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let general = d.get("general").unwrap_or(d);
        let bw_arr = d
            .get("bandwidth")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        let mut points = Vec::new();
        let mut month_sum = 0i64;
        for pt in bw_arr {
            let bytes = s_i64(&pt, "bytes_downloaded")
                .max(s_i64(&pt, "bytes"))
                .max(s_i64(&pt, "total_bytes"));
            month_sum += bytes;
            let label = s_opt_str(&pt, "date")
                .or_else(|| s_opt_str(&pt, "label"))
                .unwrap_or_default();
            points.push(BandwidthPoint { label, bytes });
        }
        Ok(UserStats {
            total_downloaded_bytes: s_i64(general, "total_bytes_downloaded").max(month_sum),
            total_uploaded_bytes: s_i64(general, "total_bytes_uploaded"),
            month_downloaded_bytes: month_sum,
            airlock_used_bytes: s_i64(general, "airlocked_downloads_size")
                .max(s_i64(general, "airlock_used")),
            airlock_limit_bytes: s_i64(general, "airlock_storage_limit"),
            airlocked_count: s_i64(general, "airlocked_downloads") as i32,
            torrents_count: s_i64(general, "torrents_downloaded") as i32,
            usenet_count: s_i64(general, "usenet_downloads") as i32,
            webdl_count: s_i64(general, "web_downloads_downloaded") as i32,
            bandwidth_points: points,
        })
    }

    pub async fn get_subscriptions(&self) -> Result<Vec<SubscriptionRecord>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/subscriptions",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .map(|s| {
                let plan_id = s_i64(&s, "plan");
                let plan_name = match plan_id {
                    1 => "Essential",
                    2 => "Pro",
                    3 => "Standard",
                    _ => "Plan",
                }
                .to_string();
                let amount = s.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
                let price_label = if amount > 0.0 {
                    format!("${:.2}", amount / 100.0)
                } else {
                    "—".into()
                };
                SubscriptionRecord {
                    id: s_str(&s, "id"),
                    plan_name,
                    status: s_opt_str(&s, "status").unwrap_or_else(|| "Active".into()),
                    provider: s_opt_str(&s, "provider").unwrap_or_else(|| "TorBox".into()),
                    price_label,
                    renews_at: s_opt_str(&s, "expires_at").or_else(|| s_opt_str(&s, "renews_at")),
                }
            })
            .collect())
    }

    pub async fn get_transactions(&self) -> Result<Vec<TransactionRecord>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/transactions",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .map(|t| {
                let amount = t.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
                let price = if amount > 100.0 {
                    format!("${:.2}", amount / 100.0)
                } else if amount > 0.0 {
                    format!("${:.2}", amount)
                } else {
                    "$0.00".into()
                };
                TransactionRecord {
                    id: s_str(&t, "id"),
                    created_at: s_str(&t, "created_at"),
                    amount_label: price,
                    provider: s_opt_str(&t, "provider").unwrap_or_else(|| "Card".into()),
                    status: s_opt_str(&t, "status").unwrap_or_else(|| "Paid".into()),
                }
            })
            .collect())
    }

    pub async fn get_referral_data(&self) -> Result<ReferralData, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/referraldata",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let code = s_opt_str(d, "referral_code")
            .or_else(|| s_opt_str(d, "code"))
            .unwrap_or_default();
        let arr_len = d.as_array().map(|a| a.len() as i32).unwrap_or(0);
        let total_referred = s_i64(d, "total_referred").max(arr_len as i64) as i32;
        let total_purchased = s_i64(d, "total_purchased") as i32;
        let bonus_days = s_i64(d, "bonus_days").max((total_purchased * 7) as i64) as i32;
        let referral_url = if code.is_empty() {
            "https://torbox.app/subscription".into()
        } else {
            format!("https://torbox.app/subscription?referral={code}")
        };
        Ok(ReferralData {
            code,
            referral_url,
            total_referred,
            total_purchased,
            bonus_days,
        })
    }

    pub async fn update_user_settings_json(&self, patch_json: &str) -> Result<String, BoxviError> {
        let body: Value = serde_json::from_str(patch_json).map_err(|e| BoxviError::Validation {
            message: e.to_string(),
        })?;
        let val = self
            .torbox_json(
                Method::PUT,
                "/v1/api/user/settings/editsettings",
                &[],
                Some(body),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Settings updated".into()))
    }

    pub async fn get_transaction_pdf(&self, transaction_id: &str) -> Result<Vec<u8>, BoxviError> {
        let tx_id = transaction_id.trim();
        if tx_id.is_empty() {
            return Err(BoxviError::Validation {
                message: "Transaction ID is required.".into(),
            });
        }
        let key = self.require_key()?;
        let mut url = self.build_torbox_url("/v1/api/user/transaction/pdf")?;
        url.query_pairs_mut().append_pair("transaction_id", tx_id);
        let resp = self
            .torbox
            .get(url)
            .header(USER_AGENT, BOXVI_UA)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: format!("Connection error: {e}"),
            })?;
        let status = resp.status().as_u16();
        let bytes = resp.bytes().await.map_err(|e| BoxviError::Network {
            message: e.to_string(),
        })?;
        if status >= 400 {
            let msg = serde_json::from_slice::<Value>(&bytes)
                .ok()
                .and_then(|v| s_opt_str(&v, "detail"))
                .unwrap_or_else(|| format!("Could not fetch invoice PDF (HTTP {status})"));
            return Err(BoxviError::Api {
                message: msg,
                code: None,
                status,
            });
        }
        if bytes.is_empty() {
            return Err(BoxviError::Api {
                message: "Invoice PDF was empty.".into(),
                code: None,
                status: 500,
            });
        }
        Ok(bytes.to_vec())
    }

    pub async fn add_referral_code(&self, referral_code: &str) -> Result<String, BoxviError> {
        let code = referral_code.trim();
        if code.is_empty() {
            return Err(BoxviError::Validation {
                message: "Enter a TorBox referral code.".into(),
            });
        }
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/user/addreferral",
                &[("referral", code.to_string())],
                Some(json!({})),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Referral code applied".into()))
    }

    pub async fn request_confirmation_code(&self) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/user/getconfirmation",
                &[],
                None,
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail")
            .unwrap_or_else(|| "Confirmation code sent to your email".into()))
    }

    pub async fn delete_account(&self, confirmation_code: &str) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::DELETE,
                "/v1/api/user/deleteme",
                &[("confirmation_code", confirmation_code.trim().to_string())],
                None,
                true,
                None,
            )
            .await?;
        self.set_api_key(None);
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Account deleted".into()))
    }

    // =========================================================================
    // UNIFIED LIBRARY, DETAILS, QUEUED
    // =========================================================================

    fn merge_item_snapshots(live: LibraryItem, detail: LibraryItem) -> LibraryItem {
        let prefer_detail = (detail.download_finished && !live.download_finished)
            || (!live.download_finished
                && (detail.progress > live.progress + 0.005
                    || (detail.download_speed > 0
                        && live.download_speed == 0
                        && detail.progress >= live.progress)));

        let (mut base, enrich) = if prefer_detail {
            (detail, live)
        } else {
            (live, detail)
        };

        if base.server_node.is_none() {
            base.server_node = enrich.server_node;
        }
        if base.tracker.is_none() {
            base.tracker = enrich.tracker;
        }
        if base.tracker_message.is_none() {
            base.tracker_message = enrich.tracker_message;
        }
        if base.original_url.is_none() {
            base.original_url = enrich.original_url;
        }
        if base.rss_feed_name.is_none() {
            base.rss_feed_name = enrich.rss_feed_name;
        }
        if base.cached_at.is_none() {
            base.cached_at = enrich.cached_at;
        }
        if base.expires_at.is_none() {
            base.expires_at = enrich.expires_at;
        }
        base.long_term_seeding = base.long_term_seeding || enrich.long_term_seeding;
        base.size_bytes = base.size_bytes.max(enrich.size_bytes);
        base.total_uploaded = base.total_uploaded.max(enrich.total_uploaded);
        base.ratio = base.ratio.max(enrich.ratio);
        if base.files.is_empty() && !enrich.files.is_empty() {
            base.files = enrich.files;
        }
        if base.tags.is_empty() && !enrich.tags.is_empty() {
            base.tags = enrich.tags;
        }
        if base.alternative_hashes.is_empty() && !enrich.alternative_hashes.is_empty() {
            base.alternative_hashes = enrich.alternative_hashes;
        }
        base
    }

    fn stabilize_live_item(&self, mut item: LibraryItem) -> LibraryItem {
        let key = (item.kind, item.id);
        let now = Instant::now();

        if item.download_finished || !item.is_active {
            if let Ok(mut lc) = self.live_cache.write() {
                lc.remove(&key);
            }
            return item;
        }

        let is_paused = item.download_state.to_lowercase().contains("pause");
        let is_stale_zero_blip = !is_paused
            && item.progress <= 0.0005
            && item.download_speed == 0
            && (item.eta_seconds <= 0 || item.eta_seconds >= 8_640_000);

        if let Ok(mut lc) = self.live_cache.write() {
            if let Some(prev) = lc.get_mut(&key) {
                let same_hash = prev.item.hash.is_empty()
                    || item.hash.is_empty()
                    || prev.item.hash.eq_ignore_ascii_case(&item.hash);
                let fresh_enough = now.duration_since(prev.updated_at) <= Duration::from_secs(90);
                let prev_had_live_data = prev.item.progress >= 0.01 || prev.item.download_speed > 0;

                if same_hash
                    && fresh_enough
                    && prev_had_live_data
                    && is_stale_zero_blip
                    && prev.stale_ticks < 4
                {
                    prev.stale_ticks = prev.stale_ticks.saturating_add(1);
                    let mut kept = prev.item.clone();
                    kept.size_bytes = kept.size_bytes.max(item.size_bytes);
                    kept.airlocked = item.airlocked;
                    if kept.server_node.is_none() {
                        kept.server_node = item.server_node;
                    }
                    if kept.tracker.is_none() {
                        kept.tracker = item.tracker;
                    }
                    if kept.tracker_message.is_none() {
                        kept.tracker_message = item.tracker_message;
                    }
                    if !item.tags.is_empty() {
                        kept.tags = item.tags;
                    }
                    return kept;
                }

                if same_hash && item.size_bytes == 0 && prev.item.size_bytes > 0 {
                    item.size_bytes = prev.item.size_bytes;
                }
            }

            lc.insert(
                key,
                LiveCacheEntry {
                    item: item.clone(),
                    updated_at: now,
                    stale_ticks: 0,
                },
            );
        }

        item
    }

    fn stabilize_library(&self, items: Vec<LibraryItem>) -> Vec<LibraryItem> {
        let active_keys: HashSet<(ItemKind, i64)> = items
            .iter()
            .filter(|i| i.is_active && !i.download_finished)
            .map(|i| (i.kind, i.id))
            .collect();
        if let Ok(mut lc) = self.live_cache.write() {
            lc.retain(|k, _| active_keys.contains(k));
        }
        items
            .into_iter()
            .map(|it| self.stabilize_live_item(it))
            .collect()
    }

    pub async fn get_unified_library(
        &self,
        bypass_cache: bool,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        let bc = if bypass_cache { "true" } else { "false" };
        // Primary: live unified downloads/mylist
        if let Ok(val) = self
            .torbox_json(
                Method::GET,
                "/v1/api/downloads/mylist",
                &[
                    ("bypass_cache", bc.into()),
                    ("limit", "1000".into()),
                    ("files", "true".into()),
                ],
                None,
                true,
                None,
            )
            .await
        {
            let data = val.get("data").unwrap_or(&Value::Null);
            let mut items = Vec::new();
            if let Some(arr) = data.as_array() {
                for raw in arr {
                    let k = ItemKind::from_str_loose(&s_str(raw, "download_type"));
                    items.push(parse_library_item(raw, k));
                }
                if !items.is_empty() {
                    return Ok(self.stabilize_library(items));
                }
            } else if let Some(obj) = data.as_object() {
                for (key, kind) in [
                    ("torrents", ItemKind::Torrent),
                    ("usenet", ItemKind::Usenet),
                    ("webdl", ItemKind::Webdl),
                    ("webdownloads", ItemKind::Webdl),
                ] {
                    if let Some(arr) = obj.get(key).and_then(|v| v.as_array()) {
                        for raw in arr {
                            items.push(parse_library_item(raw, kind));
                        }
                    }
                }
                if !items.is_empty() {
                    items.sort_by(|a, b| b.created_at.cmp(&a.created_at));
                    return Ok(self.stabilize_library(items));
                }
            }
        }

        // Parallel fallback across all 3 endpoints
        let q = [
            ("bypass_cache", bc.to_string()),
            ("limit", "1000".to_string()),
        ];
        let (t_res, u_res, w_res) = tokio::join!(
            self.torbox_json(Method::GET, "/v1/api/torrents/mylist", &q, None, true, None),
            self.torbox_json(Method::GET, "/v1/api/usenet/mylist", &q, None, true, None),
            self.torbox_json(Method::GET, "/v1/api/webdl/mylist", &q, None, true, None),
        );

        let mut items = Vec::new();
        for (res, kind) in [
            (t_res, ItemKind::Torrent),
            (u_res, ItemKind::Usenet),
            (w_res, ItemKind::Webdl),
        ] {
            if let Ok(val) = res
                && let Some(arr) = val.get("data").and_then(|v| v.as_array())
            {
                for raw in arr {
                    items.push(parse_library_item(raw, kind));
                }
            }
        }
        items.sort_by(|a, b| b.created_at.cmp(&a.created_at));
        Ok(self.stabilize_library(items))
    }

    /// TorBox v9.3.1 lightweight active-only polling (`active=true&files=false`)
    /// so background and foreground refresh ticks stay tiny and instantaneous.
    pub async fn get_active_library_light(&self) -> Result<Vec<LibraryItem>, BoxviError> {
        let q = [
            ("active", "true".to_string()),
            ("files", "false".to_string()),
            ("bypass_cache", "true".to_string()),
            ("limit", "200".to_string()),
        ];
        if let Ok(val) = self
            .torbox_json(
                Method::GET,
                "/v1/api/downloads/mylist",
                &q,
                None,
                true,
                None,
            )
            .await
        {
            let data = val.get("data").unwrap_or(&Value::Null);
            let mut items = Vec::new();
            if let Some(arr) = data.as_array() {
                for raw in arr {
                    let k = ItemKind::from_str_loose(&s_str(raw, "download_type"));
                    items.push(parse_library_item(raw, k));
                }
                return Ok(self.stabilize_library(items));
            } else if let Some(obj) = data.as_object() {
                for (key, kind) in [
                    ("torrents", ItemKind::Torrent),
                    ("usenet", ItemKind::Usenet),
                    ("webdl", ItemKind::Webdl),
                    ("webdownloads", ItemKind::Webdl),
                ] {
                    if let Some(arr) = obj.get(key).and_then(|v| v.as_array()) {
                        for raw in arr {
                            items.push(parse_library_item(raw, kind));
                        }
                    }
                }
                return Ok(self.stabilize_library(items));
            }
        }

        let (t_res, u_res, w_res) = tokio::join!(
            self.torbox_json(Method::GET, "/v1/api/torrents/mylist", &q, None, true, None),
            self.torbox_json(Method::GET, "/v1/api/usenet/mylist", &q, None, true, None),
            self.torbox_json(Method::GET, "/v1/api/webdl/mylist", &q, None, true, None),
        );
        let mut items = Vec::new();
        for (res, kind) in [
            (t_res, ItemKind::Torrent),
            (u_res, ItemKind::Usenet),
            (w_res, ItemKind::Webdl),
        ] {
            if let Ok(val) = res
                && let Some(arr) = val.get("data").and_then(|v| v.as_array())
            {
                for raw in arr {
                    items.push(parse_library_item(raw, kind));
                }
            }
        }
        Ok(self.stabilize_library(items))
    }

    /// TorBox v9.4 server-side dashboard search across torrents, usenet, and web downloads.
    pub async fn search_downloads(
        &self,
        query: &str,
        kind_filter: Option<ItemKind>,
    ) -> Result<Vec<LibraryItem>, BoxviError> {
        let trimmed = query.trim();
        if trimmed.is_empty() {
            return Ok(Vec::new());
        }
        let mut q = vec![
            ("query", trimmed.to_string()),
            ("files", "true".to_string()),
            ("limit", "100".to_string()),
        ];
        if let Some(k) = kind_filter {
            q.push(("type", k.unified_type().to_string()));
        }
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/downloads/search",
                &q,
                None,
                true,
                None,
            )
            .await?;
        let mut items = Vec::new();
        if let Some(arr) = val.get("data").and_then(|v| v.as_array()) {
            for raw in arr {
                let k = kind_filter
                    .unwrap_or_else(|| ItemKind::from_str_loose(&s_str(raw, "download_type")));
                items.push(parse_library_item(raw, k));
            }
        }
        Ok(self.stabilize_library(items))
    }

    pub async fn get_item_detail(
        &self,
        kind: ItemKind,
        id: i64,
    ) -> Result<LibraryItem, BoxviError> {
        let myitem_path = format!("/v1/api/{}/myitem", kind.api_segment());
        let id_str = id.to_string();
        let live_query = [
            ("type", kind.unified_type().to_string()),
            (kind.unified_id_param(), id_str.clone()),
            ("files", "true".into()),
            ("bypass_cache", "true".into()),
        ];
        let detail_query = [("id", id_str), ("bypass_cache", "true".into())];

        // Fetch live unified state + per-type detail in parallel so Details never gets stuck on a 600s cached DB row
        let (live_res, detail_res) = tokio::join!(
            self.torbox_json(
                Method::GET,
                "/v1/api/downloads/mylist",
                &live_query,
                None,
                true,
                None
            ),
            self.torbox_json(Method::GET, &myitem_path, &detail_query, None, true, None),
        );

        let live_item = live_res.ok().and_then(|val| {
            let data = val.get("data")?;
            if let Some(arr) = data.as_array() {
                arr.iter()
                    .find(|raw| s_i64(raw, "id") == id)
                    .or_else(|| arr.first())
                    .map(|raw| parse_library_item(raw, kind))
            } else if data.is_object() {
                let candidate = data
                    .get("torrents")
                    .or_else(|| data.get("usenet"))
                    .or_else(|| data.get("webdl"))
                    .or_else(|| data.get("webdownloads"))
                    .and_then(|v| v.as_array())
                    .and_then(|arr| {
                        arr.iter()
                            .find(|raw| s_i64(raw, "id") == id)
                            .or_else(|| arr.first())
                    });
                candidate.map(|raw| parse_library_item(raw, kind))
            } else {
                None
            }
        });

        let detail_item = match detail_res {
            Ok(val) => {
                let d = val.get("data").unwrap_or(&Value::Null);
                if d.is_object() {
                    Some(parse_library_item(d, kind))
                } else {
                    None
                }
            }
            Err(e) => {
                if live_item.is_none() {
                    return Err(e);
                }
                None
            }
        };

        let merged = match (live_item, detail_item) {
            (Some(live), Some(detail)) => Self::merge_item_snapshots(live, detail),
            (Some(live), None) => live,
            (None, Some(detail)) => detail,
            (None, None) => {
                return Err(BoxviError::Api {
                    message: "Item not found on TorBox.".into(),
                    code: Some("ITEM_NOT_FOUND".into()),
                    status: 404,
                });
            }
        };

        Ok(self.stabilize_live_item(merged))
    }

    pub async fn get_queued_downloads(&self) -> Result<Vec<QueuedItem>, BoxviError> {
        let qt = [("type", "torrent".to_string())];
        let qu = [("type", "usenet".to_string())];
        let qw = [("type", "webdl".to_string())];
        let (t_res, u_res, w_res) = tokio::join!(
            self.torbox_json(
                Method::GET,
                "/v1/api/queued/getqueued",
                &qt,
                None,
                true,
                None
            ),
            self.torbox_json(
                Method::GET,
                "/v1/api/queued/getqueued",
                &qu,
                None,
                true,
                None
            ),
            self.torbox_json(
                Method::GET,
                "/v1/api/queued/getqueued",
                &qw,
                None,
                true,
                None
            ),
        );
        let mut out = Vec::new();
        for (res, kind) in [
            (t_res, ItemKind::Torrent),
            (u_res, ItemKind::Usenet),
            (w_res, ItemKind::Webdl),
        ] {
            if let Ok(val) = res
                && let Some(arr) = val.get("data").and_then(|v| v.as_array())
            {
                for q in arr {
                    out.push(QueuedItem {
                        id: s_i64(q, "id"),
                        kind,
                        name: s_opt_str(q, "name").unwrap_or_else(|| "Queued Item".into()),
                        hash: s_str(q, "hash"),
                        created_at: s_str(q, "created_at"),
                    });
                }
            }
        }
        Ok(out)
    }

    // =========================================================================
    // CACHE CHECK & ADD ITEMS
    // =========================================================================

    pub async fn check_cached(
        &self,
        kind: ItemKind,
        hashes: Vec<String>,
    ) -> Result<Vec<String>, BoxviError> {
        if hashes.is_empty() {
            return Ok(vec![]);
        }
        let path = format!("/v1/api/{}/checkcached", kind.api_segment());
        let val = self
            .torbox_json(
                Method::POST,
                &path,
                &[("format", "list".into())],
                Some(json!({ "hashes": hashes })),
                true,
                None,
            )
            .await?;
        let mut cached = HashSet::new();
        match val.get("data") {
            Some(Value::Array(arr)) => {
                for entry in arr {
                    for key in ["hash", "requested_hash"] {
                        if let Some(h) = entry.get(key).and_then(|v| v.as_str())
                            && !h.trim().is_empty()
                        {
                            cached.insert(h.trim().to_ascii_lowercase());
                        }
                    }
                    if let Some(alts) = entry.get("alternative_hashes").and_then(|v| v.as_array()) {
                        for alt in alts {
                            if let Some(h) = alt.as_str()
                                && !h.trim().is_empty()
                            {
                                cached.insert(h.trim().to_ascii_lowercase());
                            }
                        }
                    }
                }
            }
            Some(Value::Object(map)) => {
                for (k, v) in map {
                    if !v.is_null() && v.as_bool() != Some(false) {
                        cached.insert(k.trim().to_ascii_lowercase());
                        if let Some(h) = v.get("hash").and_then(|x| x.as_str())
                            && !h.trim().is_empty()
                        {
                            cached.insert(h.trim().to_ascii_lowercase());
                        }
                    }
                }
            }
            _ => {}
        }
        Ok(cached.into_iter().collect())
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
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/torrents/createtorrent")?;
        let mut form = multipart::Form::new()
            .text("magnet", magnet.trim().to_string())
            .text("seed", seed.to_string())
            .text("allow_zip", allow_zip.to_string())
            .text("as_queued", as_queued.to_string())
            .text("add_only_if_cached", add_only_if_cached.to_string());
        if let Some(n) = name.filter(|s| !s.trim().is_empty()) {
            form = form.text("name", n);
        }
        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .multipart(form)
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        parse_simple_response(resp).await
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
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/torrents/createtorrent")?;
        let part = multipart::Part::bytes(bytes)
            .file_name(filename.to_string())
            .mime_str("application/x-bittorrent")
            .map_err(|e| BoxviError::Validation {
                message: e.to_string(),
            })?;
        let form = multipart::Form::new()
            .part("file", part)
            .text("seed", seed.to_string())
            .text("allow_zip", allow_zip.to_string())
            .text("as_queued", as_queued.to_string())
            .text("add_only_if_cached", add_only_if_cached.to_string());
        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .multipart(form)
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        parse_simple_response(resp).await
    }

    pub async fn create_webdl(
        &self,
        link: &str,
        password: Option<String>,
        name: Option<String>,
        as_queued: bool,
        add_only_if_cached: bool,
    ) -> Result<String, BoxviError> {
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/webdl/createwebdownload")?;
        let mut params = vec![
            ("link", link.trim().to_string()),
            ("as_queued", as_queued.to_string()),
            ("add_only_if_cached", add_only_if_cached.to_string()),
        ];
        if let Some(p) = password.filter(|s| !s.is_empty()) {
            params.push(("password", p));
        }
        if let Some(n) = name.filter(|s| !s.trim().is_empty()) {
            params.push(("name", n));
        }
        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .form(&params)
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        parse_simple_response(resp).await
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
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/usenet/createusenetdownload")?;
        let mut form = multipart::Form::new()
            .text("link", link.trim().to_string())
            .text("post_processing", post_processing.to_string())
            .text("as_queued", as_queued.to_string())
            .text("add_only_if_cached", add_only_if_cached.to_string());
        if let Some(p) = password.filter(|s| !s.is_empty()) {
            form = form.text("password", p);
        }
        if let Some(n) = name.filter(|s| !s.trim().is_empty()) {
            form = form.text("name", n);
        }
        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .multipart(form)
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        parse_simple_response(resp).await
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
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/usenet/createusenetdownload")?;
        let part = multipart::Part::bytes(bytes)
            .file_name(filename.to_string())
            .mime_str("application/x-nzb")
            .map_err(|e| BoxviError::Validation {
                message: e.to_string(),
            })?;
        let mut form = multipart::Form::new()
            .part("file", part)
            .text("post_processing", post_processing.to_string())
            .text("as_queued", as_queued.to_string())
            .text("add_only_if_cached", add_only_if_cached.to_string());
        if let Some(p) = password.filter(|s| !s.is_empty()) {
            form = form.text("password", p);
        }
        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .multipart(form)
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        parse_simple_response(resp).await
    }

    // =========================================================================
    // CONTROL, EDIT, REPORT, EXPORT, REQUESTDL, HLS
    // =========================================================================

    pub async fn control_item(
        &self,
        kind: ItemKind,
        id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        let (path, id_key) = match kind {
            ItemKind::Torrent => ("/v1/api/torrents/controltorrent", "torrent_id"),
            ItemKind::Usenet => ("/v1/api/usenet/controlusenetdownload", "usenet_id"),
            ItemKind::Webdl => ("/v1/api/webdl/controlwebdownload", "webdl_id"),
        };
        let mut body = serde_json::Map::new();
        body.insert(id_key.into(), json!(id));
        body.insert("operation".into(), json!(operation));
        let val = self
            .torbox_json(
                Method::POST,
                path,
                &[],
                Some(Value::Object(body)),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Action completed".into()))
    }

    pub async fn control_queued(
        &self,
        queued_id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/queued/controlqueued",
                &[],
                Some(json!({ "queued_id": queued_id, "operation": operation })),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Queue updated".into()))
    }

    pub async fn edit_item(
        &self,
        kind: ItemKind,
        id: i64,
        name: Option<String>,
        tags: Option<Vec<String>>,
        airlocked: Option<bool>,
    ) -> Result<String, BoxviError> {
        let (path, id_key) = match kind {
            ItemKind::Torrent => ("/v1/api/torrents/edittorrent", "torrent_id"),
            ItemKind::Usenet => ("/v1/api/usenet/editusenetdownload", "usenet_id"),
            ItemKind::Webdl => ("/v1/api/webdl/editwebdownload", "webdl_id"),
        };
        let mut body = serde_json::Map::new();
        body.insert(id_key.into(), json!(id));
        if let Some(n) = name {
            body.insert("name".into(), json!(n));
        }
        if let Some(t) = tags {
            body.insert("tags".into(), json!(t));
        }
        if let Some(a) = airlocked {
            body.insert("airlocked".into(), json!(a));
        }
        let val = self
            .torbox_json(
                Method::PUT,
                path,
                &[],
                Some(Value::Object(body)),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Item updated".into()))
    }

    pub async fn report_item(
        &self,
        kind: ItemKind,
        id: i64,
        reason: &str,
        comment: Option<String>,
    ) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/downloads/report",
                &[],
                Some(json!({
                    "id": id,
                    "type": kind.integration_type(),
                    "reason": reason,
                    "comment": comment,
                })),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Report submitted".into()))
    }

    pub async fn export_torrent_magnet(&self, torrent_id: i64) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/torrents/exportdata",
                &[
                    ("torrent_id", torrent_id.to_string()),
                    ("type", "magnet".into()),
                ],
                None,
                true,
                None,
            )
            .await?;
        val.get("data")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string())
            .ok_or_else(|| BoxviError::Api {
                message: "Could not export magnet link".into(),
                code: None,
                status: 500,
            })
    }

    /// Previews file tree and size for a torrent hash or magnet link before adding it to TorBox.
    pub async fn get_torrent_info(
        &self,
        hash_or_magnet: &str,
    ) -> Result<TorrentPreviewInfo, BoxviError> {
        let raw = hash_or_magnet.trim();
        let extracted = extract_btih_from_magnet(raw).unwrap_or_else(|| raw.to_ascii_lowercase());
        if extracted.len() != 40 && extracted.len() != 32 {
            return Err(BoxviError::Validation {
                message: "Provide a valid magnet link or 40-character info-hash.".into(),
            });
        }
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/torrents/torrentinfo",
                &[
                    ("hash", extracted.clone()),
                    ("timeout", "15".into()),
                    ("use_cache_lookup", "true".into()),
                ],
                None,
                false,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let files: Vec<TorrentPreviewFile> = d
            .get("files")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .map(|f| TorrentPreviewFile {
                        name: s_opt_str(f, "name").unwrap_or_else(|| "file".into()),
                        size_bytes: s_i64(f, "size").max(0),
                    })
                    .collect()
            })
            .unwrap_or_default();
        let total_bytes = s_i64(d, "size")
            .max(files.iter().map(|f| f.size_bytes).sum::<i64>())
            .max(0);
        let trackers_count = d
            .get("trackers")
            .and_then(|v| v.as_array())
            .map(|a| a.len() as i32)
            .unwrap_or(0);
        Ok(TorrentPreviewInfo {
            name: s_opt_str(d, "name").unwrap_or_else(|| format!("Torrent {}", &extracted[..8])),
            hash: s_opt_str(d, "hash").unwrap_or(extracted),
            total_bytes,
            file_count: files.len() as i32,
            trackers_count,
            files,
        })
    }

    /// Converts any magnet link into raw `.torrent` file bytes via TorBox `/v1/api/torrents/magnettofile`.
    pub async fn magnet_to_torrent_file(&self, magnet: &str) -> Result<Vec<u8>, BoxviError> {
        let trimmed = magnet.trim();
        if !trimmed.to_ascii_lowercase().starts_with("magnet:?") {
            return Err(BoxviError::Validation {
                message: "Valid magnet link required to export .torrent file.".into(),
            });
        }
        let url = self.build_torbox_url("/v1/api/torrents/magnettofile")?;
        let resp = self
            .torbox
            .post(url)
            .header(USER_AGENT, BOXVI_UA)
            .json(&json!({ "magnet": trimmed }))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: format!("Connection error: {e}"),
            })?;
        let status = resp.status().as_u16();
        let bytes = resp.bytes().await.map_err(|e| BoxviError::Network {
            message: e.to_string(),
        })?;
        if status >= 400 {
            let msg = serde_json::from_slice::<Value>(&bytes)
                .ok()
                .and_then(|v| s_opt_str(&v, "detail"))
                .unwrap_or_else(|| format!("Could not generate .torrent file (HTTP {status})"));
            return Err(BoxviError::Api {
                message: msg,
                code: None,
                status,
            });
        }
        if bytes.is_empty() {
            return Err(BoxviError::Api {
                message: "TorBox returned an empty .torrent file.".into(),
                code: None,
                status: 500,
            });
        }
        Ok(bytes.to_vec())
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
        let key = self.require_key()?;
        let path = format!("/v1/api/{}/requestdl", kind.api_segment());
        let mut q = vec![
            ("token", key),
            (kind.id_param(), item_id.to_string()),
            ("zip_link", zip_link.to_string()),
            ("append_name", append_name.to_string()),
        ];
        if let Some(fid) = file_id {
            q.push(("file_id", fid.to_string()));
        }
        if redirect_permalink {
            q.push(("redirect", "true".into()));
            let mut url = self.build_torbox_url(&path)?;
            {
                let mut pairs = url.query_pairs_mut();
                for (k, v) in &q {
                    pairs.append_pair(k, v);
                }
            }
            return Ok(url.to_string());
        }
        let val = self
            .torbox_json(Method::GET, &path, &q, None, false, None)
            .await?;
        val.get("data")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string())
            .ok_or_else(|| BoxviError::Api {
                message: "Download link unavailable".into(),
                code: None,
                status: 500,
            })
    }

    /// TorBox v9.3 single-request batch download link generation with automatic per-file fallback.
    pub async fn request_batch_download_links(
        &self,
        kind: ItemKind,
        item_id: i64,
        file_ids: Vec<i64>,
    ) -> Result<Vec<BatchDownloadLink>, BoxviError> {
        if file_ids.is_empty() {
            return Ok(Vec::new());
        }
        let key = self.require_key()?;
        let path = format!("/v1/api/{}/requestdl/batch", kind.api_segment());
        let q = [
            ("token", key),
            (kind.id_param(), item_id.to_string()),
            ("append_name", "true".to_string()),
        ];
        if let Ok(val) = self
            .torbox_json(
                Method::POST,
                &path,
                &q,
                Some(json!({ "file_ids": &file_ids })),
                false,
                None,
            )
            .await
            && let Some(arr) = val.get("data").and_then(|v| v.as_array())
        {
            let batch: Vec<BatchDownloadLink> = arr
                .iter()
                .filter_map(|entry| {
                    let ok = entry
                        .get("success")
                        .and_then(|v| v.as_bool())
                        .unwrap_or(true);
                    let url = s_opt_str(entry, "url")?;
                    if !ok {
                        return None;
                    }
                    Some(BatchDownloadLink {
                        file_id: s_i64(entry, "file_id"),
                        url,
                    })
                })
                .collect();
            if !batch.is_empty() {
                return Ok(batch);
            }
        }

        // Fallback if batch endpoint is temporarily unavailable
        let mut out = Vec::with_capacity(file_ids.len());
        for fid in file_ids {
            if let Ok(url) = self
                .request_download_link(kind, item_id, Some(fid), false, false, true)
                .await
            {
                out.push(BatchDownloadLink { file_id: fid, url });
            }
        }
        Ok(out)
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
        let mut q = vec![
            ("id", item_id.to_string()),
            ("file_id", file_id.to_string()),
            ("type", kind.integration_type().into()),
            ("chosen_audio_index", audio_index.to_string()),
            ("scrobbling_enabled", scrobble.to_string()),
        ];
        if let Some(si) = subtitle_index {
            q.push(("chosen_subtitle_index", si.to_string()));
        }
        if let Some(ri) = resolution_index {
            q.push(("chosen_resolution_index", ri.to_string()));
        }
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/stream/createstream",
                &q,
                None,
                true,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let hls_url = s_opt_str(d, "hls_url")
            .or_else(|| s_opt_str(d, "url"))
            .unwrap_or_default();
        let meta = d.get("metadata").unwrap_or(&Value::Null);
        let parse_tracks = |key: &str| -> Vec<HlsTrack> {
            meta.get(key)
                .and_then(|v| v.as_array())
                .map(|arr| {
                    arr.iter()
                        .enumerate()
                        .map(|(idx, t)| HlsTrack {
                            index: s_i64(t, "index").max(idx as i64) as i32,
                            label: s_opt_str(t, "title")
                                .or_else(|| s_opt_str(t, "language_full"))
                                .or_else(|| s_opt_str(t, "resolution"))
                                .or_else(|| s_opt_str(t, "name"))
                                .unwrap_or_else(|| format!("Track {}", idx + 1)),
                            language: s_opt_str(t, "language").unwrap_or_default(),
                        })
                        .collect()
                })
                .unwrap_or_default()
        };
        Ok(HlsStreamResult {
            hls_url,
            presigned_token: s_opt_str(d, "presigned_token"),
            audio_tracks: parse_tracks("audios"),
            subtitle_tracks: parse_tracks("subtitles"),
            resolutions: parse_tracks("resolutions"),
        })
    }

    // =========================================================================
    // CLOUD INTEGRATIONS (5 Active Providers — NO Dropbox!), OAUTH TRACKERS
    // =========================================================================

    pub async fn get_cloud_jobs(&self) -> Result<Vec<CloudJob>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/integration/jobs",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr.iter().map(parse_cloud_job).collect())
    }

    pub async fn cancel_cloud_job(&self, job_id: i64) -> Result<String, BoxviError> {
        let path = format!("/v1/api/integration/job/{job_id}");
        let val = self
            .torbox_json(Method::DELETE, &path, &[], None, true, None)
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Cloud job cancelled".into()))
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
        let (path, tok_key) = match provider.to_lowercase().as_str() {
            "googledrive" | "gdrive" => ("/v1/api/integration/googledrive", "google_token"),
            "onedrive" => ("/v1/api/integration/onedrive", "onedrive_token"),
            "gofile" => ("/v1/api/integration/gofile", "gofile_token"),
            "pixeldrain" => ("/v1/api/integration/pixeldrain", "pixeldrain_token"),
            "1fichier" | "onefichier" => ("/v1/api/integration/1fichier", "onefichier_token"),
            _ => {
                return Err(BoxviError::Validation {
                    message: "Unsupported cloud provider (Dropbox was discontinued by TorBox)."
                        .into(),
                });
            }
        };
        let mut body = serde_json::Map::new();
        body.insert("id".into(), json!(item_id));
        body.insert("type".into(), json!(kind.integration_type()));
        body.insert("zip".into(), json!(zip));
        if let Some(fid) = file_id {
            body.insert("file_id".into(), json!(fid));
        }
        if let Some(tok) = provider_token.filter(|s| !s.trim().is_empty()) {
            body.insert(tok_key.into(), json!(tok));
        }
        let val = self
            .torbox_json(
                Method::POST,
                path,
                &[],
                Some(Value::Object(body)),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Cloud transfer started".into()))
    }

    pub async fn get_oauth_trackers(&self) -> Result<Vec<OAuthTrackerStatus>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/integration/oauth/me",
                &[],
                None,
                true,
                None,
            )
            .await
            .unwrap_or(Value::Null);
        let d = val.get("data").unwrap_or(&Value::Null);
        let providers = ["trakt", "anilist", "mal", "simkl"];
        let mut out = Vec::new();
        for p in providers {
            let mut connected = false;
            let mut username = None;
            if let Some(arr) = d.as_array() {
                for entry in arr {
                    if s_str(entry, "provider").to_lowercase() == p {
                        connected = true;
                        username =
                            s_opt_str(entry, "username").or_else(|| s_opt_str(entry, "name"));
                    }
                }
            } else if let Some(obj) = d.as_object()
                && let Some(v) = obj.get(p)
                && (v.as_bool() == Some(true) || v.is_object())
            {
                connected = true;
                username = v
                    .get("username")
                    .and_then(|s| s.as_str())
                    .map(|s| s.to_string());
            }
            out.push(OAuthTrackerStatus {
                provider: p.to_string(),
                connected,
                username,
            });
        }
        Ok(out)
    }

    pub async fn disconnect_oauth_tracker(&self, provider: &str) -> Result<String, BoxviError> {
        let path = format!(
            "/v1/api/integration/oauth/{}/unregister",
            provider.to_lowercase()
        );
        let val = self
            .torbox_json(Method::DELETE, &path, &[], None, true, None)
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Disconnected".into()))
    }

    // =========================================================================
    // RSS, TAGS, NOTIFICATIONS, AI ASSISTANT, SPEEDTEST, USENET PRO, STATUS
    // =========================================================================

    pub async fn get_rss_feeds(&self) -> Result<Vec<RssFeedItem>, BoxviError> {
        let val = self
            .torbox_json(Method::GET, "/v1/api/rss/getfeeds", &[], None, true, None)
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .map(|r| RssFeedItem {
                id: s_i64(&r, "id"),
                name: s_opt_str(&r, "name").unwrap_or_else(|| "RSS Feed".into()),
                url: s_str(&r, "url"),
                kind: ItemKind::from_str_loose(&s_str(&r, "rss_type")),
                status: s_opt_str(&r, "status").unwrap_or_else(|| "active".into()),
                state: s_opt_str(&r, "state").unwrap_or_else(|| "idle".into()),
                scan_interval: s_i64(&r, "scan_interval").max(15) as i32,
                do_regex: s_opt_str(&r, "do_regex"),
                dont_regex: s_opt_str(&r, "dont_regex"),
                last_checked: s_opt_str(&r, "updated_at"),
            })
            .collect())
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
        let mut body = json!({
            "url": url.trim(),
            "name": name.trim(),
            "scan_interval": scan_interval.max(10),
            "rss_type": if kind == ItemKind::Usenet { "usenet" } else { "torrent" },
        });
        if let Some(m) = body.as_object_mut() {
            if let Some(r) = do_regex.filter(|s| !s.trim().is_empty()) {
                m.insert("do_regex".into(), json!(r));
            }
            if let Some(r) = dont_regex.filter(|s| !s.trim().is_empty()) {
                m.insert("dont_regex".into(), json!(r));
            }
        }
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/rss/addrss",
                &[],
                Some(body),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "RSS feed added".into()))
    }

    pub async fn control_rss_feed(
        &self,
        rss_feed_id: i64,
        operation: &str,
    ) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/rss/controlrss",
                &[],
                Some(json!({ "rss_feed_id": rss_feed_id, "operation": operation })),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "RSS feed updated".into()))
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
        let mut body = serde_json::Map::new();
        body.insert("rss_feed_id".into(), json!(rss_feed_id));
        body.insert("rss_type".into(), json!(kind.unified_type()));
        if let Some(n) = name.filter(|s| !s.trim().is_empty()) {
            body.insert("name".into(), json!(n.trim()));
        }
        if let Some(r) = do_regex {
            body.insert("do_regex".into(), json!(r.trim()));
        }
        if let Some(r) = dont_regex {
            body.insert("dont_regex".into(), json!(r.trim()));
        }
        if let Some(interval) = scan_interval {
            body.insert("scan_interval".into(), json!(interval.max(10)));
        }
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/rss/modifyrss",
                &[],
                Some(Value::Object(body)),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "RSS feed saved".into()))
    }

    pub async fn get_rss_feed_items(
        &self,
        rss_feed_id: i64,
    ) -> Result<Vec<RssEntryItem>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/rss/getfeeditems",
                &[("rss_feed_id", rss_feed_id.to_string())],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .take(150)
            .map(|it| {
                let status = s_opt_str(&it, "status").unwrap_or_else(|| {
                    if s_bool(&it, "downloaded") {
                        "downloaded".into()
                    } else if s_bool(&it, "ignored") {
                        "ignored".into()
                    } else {
                        "new".into()
                    }
                });
                RssEntryItem {
                    id: s_i64(&it, "id"),
                    title: s_opt_str(&it, "name")
                        .or_else(|| s_opt_str(&it, "title"))
                        .unwrap_or_else(|| "Feed Item".into()),
                    link: s_str(&it, "link"),
                    status,
                    created_at: s_str(&it, "created_at"),
                }
            })
            .collect())
    }

    pub async fn get_tags(&self) -> Result<Vec<TagRecord>, BoxviError> {
        let val = self
            .torbox_json(Method::GET, "/v1/api/tags/mytags", &[], None, true, None)
            .await?;
        let parse_entry = |fallback_name: Option<&str>, t: &Value| -> Option<TagRecord> {
            let tc = t
                .get("torrent_ids")
                .and_then(|v| v.as_array())
                .map(|a| a.len())
                .unwrap_or(0);
            let uc = t
                .get("usenet_ids")
                .and_then(|v| v.as_array())
                .map(|a| a.len())
                .unwrap_or(0);
            let wc = t
                .get("web_ids")
                .and_then(|v| v.as_array())
                .map(|a| a.len())
                .unwrap_or(0);
            let name = s_opt_str(t, "display_name")
                .or_else(|| s_opt_str(t, "tag"))
                .or_else(|| s_opt_str(t, "name"))
                .or_else(|| fallback_name.map(|s| s.to_string()))
                .unwrap_or_default();
            if name.trim().is_empty() {
                return None;
            }
            let count = s_i64(t, "num_downloads")
                .max(s_i64(t, "count"))
                .max((tc + uc + wc) as i64) as i32;
            Some(TagRecord {
                id: s_i64(t, "id"),
                name,
                count,
                total_bytes: s_i64(t, "total_size"),
            })
        };

        let mut out = Vec::new();
        match val.get("data") {
            Some(Value::Array(arr)) => {
                for t in arr {
                    if let Some(rec) = parse_entry(None, t) {
                        out.push(rec);
                    }
                }
            }
            Some(Value::Object(map)) => {
                for (k, t) in map {
                    if let Some(rec) = parse_entry(Some(k), t) {
                        out.push(rec);
                    }
                }
            }
            _ => {}
        }
        out.sort_by(|a, b| {
            a.name
                .to_ascii_lowercase()
                .cmp(&b.name.to_ascii_lowercase())
        });
        Ok(out)
    }

    pub async fn edit_tag(&self, tag_id: i64, new_name: &str) -> Result<String, BoxviError> {
        let trimmed = new_name.trim();
        if trimmed.is_empty() {
            return Err(BoxviError::Validation {
                message: "Tag name cannot be empty.".into(),
            });
        }
        let val = self
            .torbox_json(
                Method::PUT,
                "/v1/api/tags/edittag",
                &[],
                Some(json!({ "id": tag_id, "new_name": trimmed })),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Tag renamed".into()))
    }

    pub async fn delete_tag(&self, tag_id: i64) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/tags/controltag",
                &[],
                Some(json!({ "id": tag_id, "operation": "delete" })),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Tag removed".into()))
    }

    pub async fn get_notifications(&self) -> Result<Vec<TorboxNotificationItem>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/notifications/mynotifications",
                &[("bypass_cache", "true".into())],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .map(|n| TorboxNotificationItem {
                id: s_i64(&n, "id"),
                title: s_opt_str(&n, "title").unwrap_or_else(|| "TorBox".into()),
                message: s_str(&n, "message"),
                created_at: s_str(&n, "created_at"),
            })
            .collect())
    }

    pub async fn clear_notifications(
        &self,
        notification_id: Option<i64>,
    ) -> Result<String, BoxviError> {
        let path = match notification_id {
            Some(id) => format!("/v1/api/notifications/clear/{id}"),
            None => "/v1/api/notifications/clear".to_string(),
        };
        let val = self
            .torbox_json(Method::POST, &path, &[], Some(json!({})), true, None)
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Notifications cleared".into()))
    }

    pub async fn send_test_notification(&self) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/notifications/test",
                &[],
                Some(json!({})),
                true,
                None,
            )
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Test notification sent".into()))
    }

    pub async fn get_assistant_usage(&self) -> Result<AssistantUsage, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/assistant/usage",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let d = val.get("data").unwrap_or(&Value::Null);
        let raw_used = d
            .get("used")
            .or_else(|| d.get("percentage"))
            .or_else(|| d.get("usage"))
            .and_then(|v| v.as_f64())
            .unwrap_or(0.0);
        let pct = normalize_assistant_usage_pct(raw_used);
        Ok(AssistantUsage {
            used_percent: pct,
            reset_at: s_opt_str(d, "resets_at").or_else(|| s_opt_str(d, "reset_at")),
            disabled: s_bool(d, "disabled"),
        })
    }

    pub async fn list_assistant_conversations(
        &self,
    ) -> Result<Vec<AssistantConversationSummary>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/assistant/conversations",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .filter_map(|c| {
                let id = s_opt_str(&c, "id")?;
                let sup = c.get("support").and_then(|v| v.as_object());
                Some(AssistantConversationSummary {
                    id,
                    title: s_opt_str(&c, "title")
                        .filter(|s| !s.trim().is_empty())
                        .unwrap_or_else(|| "TorBox Conversation".into()),
                    created_at: s_f64_or_i64(&c, "created_at"),
                    updated_at: s_f64_or_i64(&c, "updated_at"),
                    message_count: s_f64_or_i64(&c, "messages").max(0) as i32,
                    support_id: sup
                        .and_then(|o| o.get("id"))
                        .and_then(|v| v.as_str())
                        .map(|s| s.to_string()),
                    support_state: sup
                        .and_then(|o| o.get("state"))
                        .and_then(|v| v.as_str())
                        .map(|s| s.to_string()),
                })
            })
            .collect())
    }

    pub async fn get_assistant_conversation(
        &self,
        session_id: &str,
        since: Option<i64>,
    ) -> Result<Option<AssistantConversationDetail>, BoxviError> {
        let clean_id = validate_assistant_session_id(session_id)?;
        let path = format!("/v1/api/assistant/conversations/{clean_id}");
        let mut q: Vec<(&str, String)> = Vec::new();
        if let Some(ts) = since {
            q.push(("since", ts.to_string()));
        }
        let val = self
            .torbox_json(Method::GET, &path, &q, None, true, None)
            .await?;
        let Some(d) = val.get("data").filter(|v| v.is_object()) else {
            return Ok(None);
        };
        let sup = d.get("support").and_then(|v| v.as_object());
        let msgs = d
            .get("messages")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .enumerate()
                    .map(|(idx, m)| AssistantStoredMessage {
                        id: s_opt_str(m, "id").unwrap_or_else(|| format!("msg-{idx}")),
                        role: s_opt_str(m, "role").unwrap_or_else(|| "assistant".into()),
                        text: s_str(m, "text"),
                        at: s_f64_or_i64(m, "at"),
                    })
                    .collect()
            })
            .unwrap_or_default();
        Ok(Some(AssistantConversationDetail {
            id: s_opt_str(d, "id").unwrap_or_else(|| clean_id.to_string()),
            title: s_opt_str(d, "title")
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| "TorBox Conversation".into()),
            created_at: s_f64_or_i64(d, "created_at"),
            updated_at: s_f64_or_i64(d, "updated_at"),
            revision: s_f64_or_i64(d, "revision"),
            messages: msgs,
            support_id: sup
                .and_then(|o| o.get("id"))
                .and_then(|v| v.as_str())
                .map(|s| s.to_string()),
            support_state: sup
                .and_then(|o| o.get("state"))
                .and_then(|v| v.as_str())
                .map(|s| s.to_string()),
        }))
    }

    pub async fn delete_assistant_conversation(
        &self,
        session_id: &str,
    ) -> Result<String, BoxviError> {
        let clean_id = validate_assistant_session_id(session_id)?;
        let path = format!("/v1/api/assistant/conversations/{clean_id}");
        let val = self
            .torbox_json(Method::DELETE, &path, &[], None, true, None)
            .await?;
        Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Conversation deleted".into()))
    }

    pub async fn delete_all_assistant_conversations(&self) -> Result<i32, BoxviError> {
        let val = self
            .torbox_json(
                Method::DELETE,
                "/v1/api/assistant/conversations",
                &[],
                None,
                true,
                None,
            )
            .await?;
        let deleted = val
            .get("data")
            .map(|d| s_f64_or_i64(d, "deleted").max(0) as i32)
            .unwrap_or(0);
        Ok(deleted)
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
        let key = self.require_key()?;
        let url = self.build_torbox_url("/v1/api/assistant/chat")?;

        // Omit `blocks` intentionally so TorBox sends clean Markdown (tables, bold, code, lists).
        let mut body = serde_json::Map::new();
        body.insert("message".into(), json!(message.trim()));
        if let Some(sid) = session_id.filter(|s| !s.trim().is_empty()) {
            body.insert("session_id".into(), json!(sid.trim()));
        }
        if !files.is_empty() {
            let encoded: Vec<Value> = files
                .into_iter()
                .take(5)
                .filter(|f| !f.name.trim().is_empty() && !f.data_bytes.is_empty())
                .map(|f| {
                    let b64 = BASE64_STD.encode(&f.data_bytes);
                    json!({
                        "name": f.name.trim(),
                        "data": b64
                    })
                })
                .collect();
            if !encoded.is_empty() {
                body.insert("files".into(), Value::Array(encoded));
            }
        }

        let resp = self
            .torbox
            .post(url)
            .header(AUTHORIZATION, format!("Bearer {key}"))
            .header(ACCEPT, "text/event-stream")
            .timeout(Duration::from_secs(120))
            .json(&Value::Object(body))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;

        let status = resp.status().as_u16();
        let retry_after = resp
            .headers()
            .get("retry-after")
            .and_then(|v| v.to_str().ok())
            .map(|s| s.to_string());
        let mut final_sid = resp
            .headers()
            .get("x-session-id")
            .and_then(|v| v.to_str().ok())
            .map(|s| s.trim().to_string())
            .unwrap_or_default();
        if !final_sid.is_empty() {
            on_session(final_sid.clone());
        }
        let mut usage_pct = resp
            .headers()
            .get("x-assistant-usage")
            .and_then(|v| v.to_str().ok())
            .and_then(|s| s.parse::<f64>().ok())
            .map(normalize_assistant_usage_pct);
        let mut usage_reset = resp
            .headers()
            .get("x-assistant-usage-reset")
            .and_then(|v| v.to_str().ok())
            .map(|s| s.to_string());

        if status >= 400 {
            let raw = resp.text().await.unwrap_or_default();
            let parsed = serde_json::from_str::<Value>(&raw).ok();
            let code = parsed.as_ref().and_then(|v| s_opt_str(v, "error"));
            let detail = parsed
                .as_ref()
                .and_then(|v| s_opt_str(v, "detail"))
                .unwrap_or_else(|| {
                    if status == 429 {
                        match retry_after {
                            Some(sec) => format!("Rate limit reached (5/min). Try again in {sec}s."),
                            None => "Assistant rate limit reached (5 messages/min). Please wait a moment.".into(),
                        }
                    } else {
                        format!("Assistant returned HTTP {status}")
                    }
                });
            return Err(BoxviError::Api {
                message: detail,
                code,
                status,
            });
        }

        let is_sse = resp
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .map(|ct| ct.to_lowercase().contains("text/event-stream"))
            .unwrap_or(true);

        let mut assembled = String::new();
        let mut tools_used: Vec<String> = Vec::new();
        let mut support_id: Option<String> = None;
        let mut stream_error: Option<String> = None;

        let mut byte_buf: Vec<u8> = Vec::new();
        let mut current_event: Option<String> = None;
        let mut data_lines: Vec<String> = Vec::new();
        let mut saw_sse_framing = false;
        let mut raw_fallback = String::new();

        let dispatch_event = |ev_name: Option<String>,
                              payload_str: String,
                              assembled: &mut String,
                              tools_used: &mut Vec<String>,
                              support_id: &mut Option<String>,
                              final_sid: &mut String,
                              usage_pct: &mut Option<f64>,
                              usage_reset: &mut Option<String>,
                              stream_error: &mut Option<String>| {
            let trimmed = payload_str.trim();
            if trimmed.is_empty() || trimmed == "[DONE]" {
                return;
            }
            let ev = ev_name.unwrap_or_default().to_lowercase();
            match serde_json::from_str::<Value>(trimmed) {
                Ok(v) => {
                    if final_sid.is_empty()
                        && let Some(s) = s_opt_str(&v, "session_id")
                    {
                        *final_sid = s.clone();
                        on_session(s);
                    }
                    match ev.as_str() {
                        "tool" => {
                            if let Some(name) =
                                s_opt_str(&v, "name").or_else(|| s_opt_str(&v, "tool"))
                            {
                                if !tools_used.contains(&name) {
                                    tools_used.push(name.clone());
                                }
                                on_tool(name);
                            }
                        }
                        "text" => {
                            if let Some(tok) = v
                                .get("text")
                                .or_else(|| v.get("delta"))
                                .or_else(|| v.get("content"))
                                .and_then(|x| x.as_str())
                            {
                                assembled.push_str(tok);
                                on_delta(tok.to_string());
                            }
                        }
                        "support" => {
                            if let Some(sid) =
                                s_opt_str(&v, "id").or_else(|| s_opt_str(&v, "support_id"))
                            {
                                *support_id = Some(sid.clone());
                                on_support(sid);
                            }
                        }
                        "usage" => {
                            if let Some(used_raw) = v
                                .get("used")
                                .or_else(|| v.get("percentage"))
                                .and_then(|x| x.as_f64())
                            {
                                let pct = normalize_assistant_usage_pct(used_raw);
                                let rst = s_opt_str(&v, "resets_at")
                                    .or_else(|| s_opt_str(&v, "reset_at"));
                                *usage_pct = Some(pct);
                                if rst.is_some() {
                                    *usage_reset = rst.clone();
                                }
                                on_usage(pct, rst);
                            }
                        }
                        "error" => {
                            let msg = s_opt_str(&v, "detail")
                                .or_else(|| s_opt_str(&v, "message"))
                                .or_else(|| s_opt_str(&v, "error"))
                                .unwrap_or_else(|| "Assistant encountered an error.".into());
                            *stream_error = Some(msg);
                        }
                        "done" => {}
                        _ => {
                            if let Some(tok) = v
                                .get("text")
                                .or_else(|| v.get("delta"))
                                .or_else(|| v.get("content"))
                                .and_then(|x| x.as_str())
                            {
                                assembled.push_str(tok);
                                on_delta(tok.to_string());
                            } else if let Some(msg) = v
                                .pointer("/data/response")
                                .or_else(|| v.pointer("/data/message"))
                                .and_then(|x| x.as_str())
                            {
                                assembled.push_str(msg);
                                on_delta(msg.to_string());
                            }
                        }
                    }
                }
                Err(_) => {
                    if ev == "text" || ev.is_empty() {
                        assembled.push_str(&payload_str);
                        on_delta(payload_str);
                    } else if ev == "error" {
                        *stream_error = Some(trimmed.to_string());
                    }
                }
            }
        };

        let mut stream = resp.bytes_stream();
        while let Some(chunk_res) = stream.next().await {
            let chunk = chunk_res.map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
            if !is_sse {
                let txt = String::from_utf8_lossy(&chunk).to_string();
                assembled.push_str(&txt);
                on_delta(txt);
                continue;
            }
            byte_buf.extend_from_slice(&chunk);
            while let Some(nl_pos) = byte_buf.iter().position(|&b| b == b'\n') {
                let line_bytes: Vec<u8> = byte_buf.drain(..=nl_pos).collect();
                let line_str = String::from_utf8_lossy(&line_bytes);
                let line = line_str.trim_end_matches(&['\r', '\n'][..]);
                raw_fallback.push_str(line);
                raw_fallback.push('\n');

                if line.is_empty() {
                    if !data_lines.is_empty() {
                        let payload = data_lines.join("\n");
                        data_lines.clear();
                        dispatch_event(
                            current_event.take(),
                            payload,
                            &mut assembled,
                            &mut tools_used,
                            &mut support_id,
                            &mut final_sid,
                            &mut usage_pct,
                            &mut usage_reset,
                            &mut stream_error,
                        );
                    } else {
                        current_event = None;
                    }
                } else if let Some(rest) = line.strip_prefix("event:") {
                    saw_sse_framing = true;
                    current_event = Some(rest.trim().to_string());
                } else if let Some(rest) = line.strip_prefix("data:") {
                    saw_sse_framing = true;
                    let val = rest.strip_prefix(' ').unwrap_or(rest);
                    data_lines.push(val.to_string());
                } else if line.starts_with(':') {
                    // SSE keepalive comment
                }
            }
        }

        // Flush any remaining trailing bytes / event without trailing newline
        if !byte_buf.is_empty() {
            let tail = String::from_utf8_lossy(&byte_buf);
            let line = tail.trim_end_matches(&['\r', '\n'][..]);
            raw_fallback.push_str(line);
            if let Some(rest) = line.strip_prefix("data:") {
                saw_sse_framing = true;
                data_lines.push(rest.strip_prefix(' ').unwrap_or(rest).to_string());
            }
        }
        if !data_lines.is_empty() {
            let payload = data_lines.join("\n");
            dispatch_event(
                current_event.take(),
                payload,
                &mut assembled,
                &mut tools_used,
                &mut support_id,
                &mut final_sid,
                &mut usage_pct,
                &mut usage_reset,
                &mut stream_error,
            );
        }

        if let Some(err_msg) = stream_error
            && assembled.trim().is_empty()
        {
            return Err(BoxviError::Api {
                message: err_msg,
                code: Some("ASSISTANT_ERROR".into()),
                status: 500,
            });
        }

        if !saw_sse_framing && assembled.trim().is_empty() && !raw_fallback.trim().is_empty() {
            assembled = raw_fallback.trim().to_string();
            on_delta(assembled.clone());
        }

        Ok(AssistantReply {
            session_id: final_sid,
            text: assembled,
            tools_used,
            support_id,
            usage_percent: usage_pct,
            usage_reset,
        })
    }

    pub async fn get_speedtest_servers(&self) -> Result<Vec<SpeedtestServer>, BoxviError> {
        let val = self
            .torbox_json(
                Method::GET,
                "/v1/api/speedtest",
                &[("test_length", "short".into())],
                None,
                false,
                None,
            )
            .await?;
        let mut out = Vec::new();
        match val.get("data") {
            Some(Value::String(u)) => {
                out.push(SpeedtestServer {
                    id: "auto".into(),
                    name: "Nearest TorBox Edge".into(),
                    region: "auto".into(),
                    test_url: u.clone(),
                    closest: true,
                });
            }
            Some(Value::Array(arr)) => {
                for (i, s) in arr.iter().enumerate() {
                    let u = s_opt_str(s, "url")
                        .or_else(|| s_opt_str(s, "test_url"))
                        .unwrap_or_default();
                    if !u.is_empty() {
                        let region = s_opt_str(s, "region").unwrap_or_else(|| "Global".into());
                        let id = s_opt_str(s, "id").unwrap_or_else(|| region.to_ascii_lowercase());
                        out.push(SpeedtestServer {
                            id: if id.is_empty() {
                                format!("srv-{i}")
                            } else {
                                id
                            },
                            name: s_opt_str(s, "name").unwrap_or_else(|| format!("Edge {}", i + 1)),
                            region,
                            test_url: u,
                            closest: s_bool(s, "closest"),
                        });
                    }
                }
            }
            Some(Value::Object(map)) => {
                for (k, v) in map {
                    if let Some(u) = v.as_str() {
                        out.push(SpeedtestServer {
                            id: k.clone(),
                            name: k.clone(),
                            region: k.clone(),
                            test_url: u.to_string(),
                            closest: false,
                        });
                    }
                }
            }
            _ => {}
        }
        Ok(out)
    }

    pub async fn resolve_region_speedtest_url(&self, region_code: &str) -> Option<String> {
        let mut q = vec![("test_length", "short".to_string())];
        let norm = normalize_cdn_code(region_code);
        if norm != "auto" {
            q.push(("region", norm));
        }
        let val = self
            .torbox_json(Method::GET, "/v1/api/speedtest", &q, None, false, None)
            .await
            .ok()?;
        match val.get("data") {
            Some(Value::String(u)) if !u.trim().is_empty() => Some(u.clone()),
            Some(Value::Array(arr)) => arr
                .iter()
                .find(|s| s_bool(s, "closest"))
                .or_else(|| arr.first())
                .and_then(|s| s_opt_str(s, "url").or_else(|| s_opt_str(s, "test_url"))),
            _ => None,
        }
    }

    pub async fn run_cdn_speedtest(&self, test_url: &str) -> Result<f64, BoxviError> {
        let start = Instant::now();
        let mut resp = self
            .public
            .get(test_url)
            .timeout(Duration::from_secs(12))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        let mut total_bytes: u64 = 0;
        let max_bytes: u64 = 12 * 1024 * 1024; // cap at 12 MB for snappy mobile benchmark
        while let Some(chunk) = resp.chunk().await.map_err(|e| BoxviError::Network {
            message: e.to_string(),
        })? {
            total_bytes += chunk.len() as u64;
            if total_bytes >= max_bytes || start.elapsed() > Duration::from_secs(4) {
                break;
            }
        }
        let secs = start.elapsed().as_secs_f64().max(0.05);
        Ok((total_bytes as f64) / (1_000_000.0 * secs)) // MB/s
    }

    /// Measures warm RTT latency (ms) and download throughput (MB/s) for a specific TorBox CDN node.
    pub async fn benchmark_cdn_node(
        &self,
        code: &str,
        name: &str,
        test_url: &str,
    ) -> Result<CdnBenchmarkResult, BoxviError> {
        // Warm up TCP/TLS once, then time the second HEAD/Range request for true RTT.
        let t_cold = Instant::now();
        let _ = self
            .public
            .head(test_url)
            .timeout(Duration::from_secs(6))
            .send()
            .await;
        let cold_ms = t_cold.elapsed().as_millis() as i64;

        let t_warm = Instant::now();
        let warm_ok = self
            .public
            .head(test_url)
            .timeout(Duration::from_secs(6))
            .send()
            .await
            .is_ok();
        let ping_ms = if warm_ok {
            (t_warm.elapsed().as_millis() as i64).max(1)
        } else {
            cold_ms.max(1)
        };

        let speed_mbps = self.run_cdn_speedtest(test_url).await?;
        Ok(CdnBenchmarkResult {
            code: normalize_cdn_code(code),
            name: name.to_string(),
            ping_ms,
            speed_mbps,
        })
    }

    pub async fn get_service_status(&self) -> Result<ServiceStatus, BoxviError> {
        let t0 = Instant::now();
        let api_ok = self
            .torbox
            .get(format!("{TORBOX_API_BASE}/"))
            .send()
            .await
            .map(|r| r.status().as_u16() < 500)
            .unwrap_or(false);
        let rtt = t0.elapsed().as_millis() as i64;

        let mut incidents = Vec::new();
        let mut uptime_label = "Operational".to_string();
        if let Ok(resp) = self
            .public
            .get("https://status.torbox.app/index.json")
            .send()
            .await
            && let Ok(v) = resp.json::<Value>().await
        {
            if let Some(st) = v
                .pointer("/data/attributes/aggregate_state")
                .and_then(|x| x.as_str())
            {
                uptime_label = match st {
                    "operational" => "All Systems Operational".into(),
                    "degraded" => "Degraded Performance".into(),
                    "downtime" => "Service Disruption".into(),
                    "maintenance" => "Scheduled Maintenance".into(),
                    other => other.to_string(),
                };
            }
            if let Some(inc) = v.get("included").and_then(|x| x.as_array()) {
                for item in inc {
                    if item.get("type").and_then(|t| t.as_str()) == Some("status_report") {
                        let rep_state = item
                            .pointer("/attributes/aggregate_state")
                            .and_then(|x| x.as_str())
                            .unwrap_or("")
                            .to_lowercase();
                        if rep_state == "resolved"
                            || rep_state == "completed"
                            || rep_state == "operational"
                        {
                            continue;
                        }
                        if let Some(title) =
                            item.pointer("/attributes/title").and_then(|x| x.as_str())
                        {
                            incidents.push(title.to_string());
                        }
                    }
                }
            }
        }

        let overall_label = if !api_ok {
            "API Unreachable".into()
        } else if !incidents.is_empty() {
            format!("{} Active Notice(s)", incidents.len())
        } else {
            "All Online".into()
        };

        Ok(ServiceStatus {
            api_online: api_ok,
            api_rtt_ms: rtt,
            overall_label,
            active_incidents: incidents,
            uptime_label,
        })
    }

    pub async fn get_hosters(&self) -> Result<Vec<HosterRecord>, BoxviError> {
        let val = self
            .torbox_json(Method::GET, "/v1/api/webdl/hosters", &[], None, false, None)
            .await?;
        let arr = val
            .get("data")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(arr
            .into_iter()
            .map(|h| HosterRecord {
                name: s_opt_str(&h, "name").unwrap_or_else(|| "Hoster".into()),
                domains: h
                    .get("domains")
                    .and_then(|v| v.as_array())
                    .map(|a| {
                        a.iter()
                            .filter_map(|x| x.as_str().map(|s| s.to_string()))
                            .collect()
                    })
                    .unwrap_or_default(),
                status: h.get("status").and_then(|v| v.as_bool()).unwrap_or(true),
                daily_limit: s_opt_str(&h, "daily_link_limit"),
                supports_versioning: s_bool(&h, "versioning"),
            })
            .collect())
    }

    pub async fn get_usenet_provider_info(&self) -> Result<UsenetProviderInfo, BoxviError> {
        let (conn_res, acc_res) = tokio::join!(
            self.torbox_json(
                Method::GET,
                "/v1/api/usenet/provider/connection",
                &[],
                None,
                false,
                None
            ),
            self.torbox_json(
                Method::GET,
                "/v1/api/usenet/provider/account",
                &[],
                None,
                true,
                None
            ),
        );
        let c = conn_res
            .ok()
            .and_then(|v| v.get("data").cloned())
            .unwrap_or(Value::Null);
        let a = acc_res
            .ok()
            .and_then(|v| v.get("data").cloned())
            .unwrap_or(Value::Null);
        Ok(UsenetProviderInfo {
            host: s_opt_str(&c, "host").unwrap_or_else(|| "news.torbox.app".into()),
            port: s_i64(&c, "port").max(563) as i32,
            max_connections: s_i64(&c, "max_connections").max(30) as i32,
            retention_days: s_i64(&c, "retention_days") as i32,
            username: s_opt_str(&a, "username"),
            password: s_opt_str(&a, "password"),
        })
    }

    pub async fn reset_usenet_password(&self) -> Result<String, BoxviError> {
        let val = self
            .torbox_json(
                Method::POST,
                "/v1/api/usenet/provider/account/resetpw",
                &[],
                Some(json!({})),
                true,
                None,
            )
            .await?;
        val.pointer("/data/password")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string())
            .ok_or_else(|| BoxviError::Api {
                message: s_opt_str(&val, "detail")
                    .unwrap_or_else(|| "Could not reset password".into()),
                code: None,
                status: 500,
            })
    }

    // =========================================================================
    // WATCH — FULL STREMIO & NUVIO ADDON PROTOCOL (CATALOG + META + STREAM)
    // Strictly isolated anonymous `self.public` HTTP client (ZERO TorBox API key!)
    // =========================================================================

    async fn get_or_fetch_manifest(
        &self,
        manifest_url: &str,
    ) -> Result<ParsedStremioManifest, BoxviError> {
        let key = manifest_url.trim().to_string();
        if let Ok(guard) = self.manifest_cache.read()
            && let Some(hit) = guard.get(&key)
        {
            return Ok(hit.clone());
        }
        let resp = self
            .public
            .get(&key)
            .timeout(Duration::from_secs(10))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        if !resp.status().is_success() {
            return Err(BoxviError::Network {
                message: format!("Addon manifest HTTP {}", resp.status().as_u16()),
            });
        }
        let val: Value = resp.json().await.map_err(|_| BoxviError::Validation {
            message: "Invalid addon manifest JSON".into(),
        })?;
        let parsed = parse_stremio_manifest(&val, &key);
        if let Ok(mut guard) = self.manifest_cache.write() {
            guard.insert(key, parsed.clone());
        }
        Ok(parsed)
    }

    pub async fn fetch_addon_manifest(
        &self,
        manifest_url: &str,
    ) -> Result<AddonManifestInfo, BoxviError> {
        let m = self.get_or_fetch_manifest(manifest_url).await?;
        Ok(m.info)
    }

    async fn fetch_catalog_endpoint(
        &self,
        endpoint: &str,
        mt: &str,
    ) -> Option<Vec<WatchCatalogItem>> {
        let resp = self
            .public
            .get(endpoint)
            .timeout(Duration::from_secs(9))
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let val: Value = resp.json().await.ok()?;
        let metas = val.get("metas").and_then(|v| v.as_array())?;
        let parsed: Vec<WatchCatalogItem> = metas
            .iter()
            .take(40)
            .map(|m| parse_stremio_meta_item(m, mt))
            .filter(|i| !i.imdb_id.trim().is_empty())
            .collect();
        if parsed.is_empty() {
            None
        } else {
            Some(parsed)
        }
    }

    pub async fn fetch_watch_catalog(
        &self,
        media_type: &str,
        search_query: Option<String>,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<Vec<WatchCatalogItem>, BoxviError> {
        let mt = if media_type == "series" {
            "series"
        } else {
            "movie"
        };
        let clean_q = search_query
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());

        // 1. Prioritize user-added Stremio/Nuvio catalog addons (e.g. TMDB tr-TR, Cyberflix, etc.)
        let mut collected: Vec<WatchCatalogItem> = Vec::new();
        let mut seen_ids: HashSet<String> = HashSet::new();

        for manifest_url in &addon_urls {
            let Ok(manifest) = self.get_or_fetch_manifest(manifest_url).await else {
                continue;
            };
            if !manifest.info.supports_catalog {
                continue;
            }

            let matching_cats: Vec<&StremioCatalogDef> = if clean_q.is_some() {
                let mut cats: Vec<&StremioCatalogDef> = manifest
                    .catalogs
                    .iter()
                    .filter(|c| {
                        c.media_type.eq_ignore_ascii_case(mt)
                            && c.supports_search
                            && !c.has_other_required_extra
                    })
                    .collect();
                // Prefer dedicated search catalogs (search_required = true) first
                cats.sort_by_key(|c| !c.search_required);
                cats
            } else {
                manifest
                    .catalogs
                    .iter()
                    .filter(|c| {
                        c.media_type.eq_ignore_ascii_case(mt)
                            && !c.search_required
                            && !c.has_other_required_extra
                    })
                    .collect()
            };

            for cat in matching_cats.into_iter().take(2) {
                let rel = match &clean_q {
                    Some(q) => format!(
                        "/catalog/{mt}/{}/search={}.json",
                        encode_path_segment(&cat.id),
                        percent_encoding::utf8_percent_encode(
                            q,
                            percent_encoding::NON_ALPHANUMERIC
                        )
                    ),
                    None => format!("/catalog/{mt}/{}.json", encode_path_segment(&cat.id)),
                };
                let endpoint = build_stremio_endpoint(manifest_url, &rel);
                if let Some(items) = self.fetch_catalog_endpoint(&endpoint, mt).await {
                    for it in items {
                        let dedup_key = it
                            .external_imdb_id
                            .clone()
                            .unwrap_or_else(|| it.imdb_id.clone());
                        if seen_ids.insert(dedup_key) {
                            collected.push(it);
                        }
                    }
                    if !collected.is_empty() {
                        break;
                    }
                }
            }
            if collected.len() >= 36 {
                break;
            }
        }

        if !collected.is_empty() {
            collected.truncate(40);
            return Ok(collected);
        }

        // 2. Fallback to built-in Cinemeta catalog when enabled
        if !cinemeta_enabled {
            return Ok(Vec::new());
        }
        let url = match clean_q {
            Some(q) => format!(
                "{CINEMETA_BASE}/catalog/{mt}/top/search={}.json",
                percent_encoding::utf8_percent_encode(&q, percent_encoding::NON_ALPHANUMERIC)
            ),
            None => format!("{CINEMETA_BASE}/catalog/{mt}/top.json"),
        };
        let resp = self
            .public
            .get(&url)
            .timeout(Duration::from_secs(10))
            .send()
            .await
            .map_err(|e| BoxviError::Network {
                message: e.to_string(),
            })?;
        let val: Value = resp.json().await.map_err(|e| BoxviError::Network {
            message: e.to_string(),
        })?;
        let metas = val
            .get("metas")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        Ok(metas
            .into_iter()
            .take(36)
            .map(|m| parse_stremio_meta_item(&m, mt))
            .collect())
    }

    async fn fetch_meta_endpoint(&self, endpoint: &str, mt: &str) -> Option<WatchDetailMeta> {
        let resp = self
            .public
            .get(endpoint)
            .timeout(Duration::from_secs(10))
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let val: Value = resp.json().await.ok()?;
        let m = val.get("meta")?;
        if m.is_null() {
            return None;
        }
        let item = parse_stremio_meta_item(m, mt);
        if item.title.trim().is_empty() || item.title == "Untitled" {
            return None;
        }
        let mut episodes: Vec<WatchEpisode> = m
            .get("videos")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .map(|ep| WatchEpisode {
                        season: s_i64(ep, "season") as i32,
                        episode: s_i64(ep, "episode").max(s_i64(ep, "number")) as i32,
                        title: s_opt_str(ep, "title")
                            .or_else(|| s_opt_str(ep, "name"))
                            .unwrap_or_else(|| "Episode".into()),
                        overview: s_opt_str(ep, "overview")
                            .or_else(|| s_opt_str(ep, "description"))
                            .unwrap_or_default(),
                        thumbnail_url: s_opt_str(ep, "thumbnail").unwrap_or_default(),
                        released: s_opt_str(ep, "released").unwrap_or_default(),
                    })
                    .filter(|e| e.season > 0)
                    .collect()
            })
            .unwrap_or_default();
        episodes.sort_by_key(|e| (e.season, e.episode));
        Some(WatchDetailMeta { item, episodes })
    }

    pub async fn fetch_watch_detail(
        &self,
        media_type: &str,
        content_id: &str,
        addon_urls: Vec<String>,
        cinemeta_enabled: bool,
    ) -> Result<WatchDetailMeta, BoxviError> {
        let mt = if media_type == "series" {
            "series"
        } else {
            "movie"
        };
        let enc_id = encode_stremio_id(content_id);

        // Pass 1: User-added meta addons whose idPrefixes explicitly match `content_id`
        let mut second_pass: Vec<String> = Vec::new();
        for manifest_url in &addon_urls {
            let Ok(manifest) = self.get_or_fetch_manifest(manifest_url).await else {
                continue;
            };
            if !manifest.info.supports_meta {
                continue;
            }
            let type_ok = manifest.meta_types.is_empty()
                || manifest
                    .meta_types
                    .iter()
                    .any(|t| t.eq_ignore_ascii_case(mt));
            if !type_ok {
                continue;
            }
            let prefix_ok = manifest.meta_id_prefixes.is_empty()
                || manifest
                    .meta_id_prefixes
                    .iter()
                    .any(|p| content_id.starts_with(p));
            if prefix_ok {
                let endpoint =
                    build_stremio_endpoint(manifest_url, &format!("/meta/{mt}/{enc_id}.json"));
                if let Some(detail) = self.fetch_meta_endpoint(&endpoint, mt).await {
                    return Ok(detail);
                }
            } else {
                second_pass.push(manifest_url.clone());
            }
        }

        // Pass 2: Try remaining meta addons matching `mt` (handles addons that accept `tt` without listing it in idPrefixes)
        for manifest_url in &second_pass {
            let endpoint =
                build_stremio_endpoint(manifest_url, &format!("/meta/{mt}/{enc_id}.json"));
            if let Some(detail) = self.fetch_meta_endpoint(&endpoint, mt).await {
                return Ok(detail);
            }
        }

        // Pass 3: Fallback to built-in Cinemeta for IMDb `tt...` IDs when enabled
        if cinemeta_enabled && content_id.starts_with("tt") {
            let url = format!("{CINEMETA_BASE}/meta/{mt}/{enc_id}.json");
            if let Some(detail) = self.fetch_meta_endpoint(&url, mt).await {
                return Ok(detail);
            }
        }

        Err(BoxviError::Network {
            message: "Could not load details from active metadata addons.".into(),
        })
    }

    /// Queries user-added Stremio/Nuvio HTTPS stream addons strictly over the isolated anonymous `self.public`
    /// HTTP client (ZERO TorBox API key ever sent to 3rd-party addons!), then checks returned
    /// infoHashes directly against `api.torbox.app` via `POST /v1/api/torrents/checkcached`.
    pub async fn query_user_watch_addons(
        &self,
        addon_urls: Vec<String>,
        media_type: &str,
        content_id: &str,
        external_imdb_id: Option<&str>,
        season: i32,
        episode: i32,
    ) -> Result<Vec<WatchStreamCandidate>, BoxviError> {
        let mt = if media_type == "series" {
            "series"
        } else {
            "movie"
        };
        let canonical_tt = external_imdb_id
            .filter(|s| s.starts_with("tt"))
            .or_else(|| {
                if content_id.starts_with("tt") {
                    Some(content_id)
                } else {
                    None
                }
            });
        let mut raw_candidates = Vec::new();

        for (a_idx, manifest_url) in addon_urls.iter().enumerate() {
            let manifest = self.get_or_fetch_manifest(manifest_url).await.ok();
            // Skip metadata/catalog-only addons (e.g. TMDB) so we never waste requests on /stream/
            if let Some(ref m) = manifest {
                if !m.info.supports_stream {
                    continue;
                }
                if !m.stream_types.is_empty()
                    && !m.stream_types.iter().any(|t| t.eq_ignore_ascii_case(mt))
                {
                    continue;
                }
            }

            let base_id = if let Some(ref m) = manifest {
                let wants_tmdb_only = !m.stream_id_prefixes.is_empty()
                    && m.stream_id_prefixes.iter().any(|p| p == "tmdb:")
                    && !m.stream_id_prefixes.iter().any(|p| p == "tt");
                if wants_tmdb_only && content_id.starts_with("tmdb:") {
                    content_id
                } else {
                    canonical_tt.unwrap_or(content_id)
                }
            } else {
                canonical_tt.unwrap_or(content_id)
            };

            let stream_id = if mt == "series" {
                format!("{base_id}:{season}:{episode}")
            } else {
                base_id.to_string()
            };

            let endpoint = build_stremio_endpoint(
                manifest_url,
                &format!("/stream/{mt}/{}.json", encode_stremio_id(&stream_id)),
            );
            let source_name = manifest
                .as_ref()
                .map(|m| m.info.name.clone())
                .or_else(|| {
                    reqwest::Url::parse(manifest_url)
                        .ok()
                        .and_then(|u| u.host_str().map(|s| s.to_string()))
                })
                .unwrap_or_else(|| format!("Addon {}", a_idx + 1));

            let Ok(resp) = self
                .public
                .get(&endpoint)
                .timeout(Duration::from_secs(10))
                .send()
                .await
            else {
                continue;
            };
            if !resp.status().is_success() {
                continue;
            }
            let Ok(val) = resp.json::<Value>().await else {
                continue;
            };
            let Some(streams) = val.get("streams").and_then(|v| v.as_array()) else {
                continue;
            };

            for (s_idx, st) in streams.iter().take(30).enumerate() {
                let raw_url = s_opt_str(st, "url").or_else(|| s_opt_str(st, "externalUrl"));
                let info_hash = s_opt_str(st, "infoHash")
                    .map(|h| h.to_lowercase())
                    .or_else(|| raw_url.as_deref().and_then(extract_btih_from_magnet));
                let direct_url =
                    raw_url.filter(|u| u.starts_with("http://") || u.starts_with("https://"));

                if info_hash.is_none() && direct_url.is_none() {
                    continue;
                }
                let hint_filename = st
                    .pointer("/behaviorHints/filename")
                    .and_then(|v| v.as_str())
                    .map(|s| s.to_string());
                let title = s_opt_str(st, "title")
                    .or_else(|| s_opt_str(st, "description"))
                    .or_else(|| hint_filename.clone())
                    .or_else(|| s_opt_str(st, "name"))
                    .unwrap_or_else(|| "Stream".into());
                let first_line = title.lines().next().unwrap_or(&title).to_string();
                let parse_src = hint_filename.as_deref().unwrap_or(&title);
                let parsed = parse_release_title(parse_src);
                let quality = parsed
                    .badges
                    .first()
                    .cloned()
                    .unwrap_or_else(|| "HD".into());
                raw_candidates.push(WatchStreamCandidate {
                    id: format!("st-{a_idx}-{s_idx}"),
                    source_name: s_opt_str(st, "name").unwrap_or_else(|| source_name.clone()),
                    title: first_line,
                    quality,
                    size_label: parsed.badges.join(" · "),
                    info_hash,
                    file_idx: st.get("fileIdx").and_then(|v| v.as_i64()).map(|v| v as i32),
                    direct_url,
                    cached_instant: false,
                    in_library_item_id: None,
                    in_library_file_id: None,
                    kind: ItemKind::Torrent,
                });
            }
        }

        // Batch-check returned hashes directly against api.torbox.app!
        let hashes: Vec<String> = raw_candidates
            .iter()
            .filter_map(|c| c.info_hash.clone())
            .collect();
        if !hashes.is_empty()
            && self.get_api_key().is_some()
            && let Ok(cached_list) = self.check_cached(ItemKind::Torrent, hashes).await
        {
            let cached_set: HashSet<String> = cached_list.into_iter().collect();
            for cand in &mut raw_candidates {
                if let Some(ref h) = cand.info_hash
                    && cached_set.contains(h)
                {
                    cand.cached_instant = true;
                }
            }
        }

        // Sort instant-cached first
        raw_candidates.sort_by_key(|a| std::cmp::Reverse(a.cached_instant));
        Ok(raw_candidates)
    }

    pub fn public_client(&self) -> &Client {
        &self.public
    }
}

// =========================================================================
// JSON HELPERS
// =========================================================================

fn s_str(v: &Value, key: &str) -> String {
    v.get(key)
        .and_then(|x| match x {
            Value::String(s) => Some(s.clone()),
            Value::Number(n) => Some(n.to_string()),
            _ => None,
        })
        .unwrap_or_default()
}

fn s_opt_str(v: &Value, key: &str) -> Option<String> {
    let s = s_str(v, key);
    if s.trim().is_empty() { None } else { Some(s) }
}

fn s_i64(v: &Value, key: &str) -> i64 {
    v.get(key)
        .and_then(|x| {
            x.as_i64()
                .or_else(|| x.as_f64().map(|f| f as i64))
                .or_else(|| x.as_str().and_then(|s| s.parse().ok()))
        })
        .unwrap_or(0)
}

fn s_f64(v: &Value, key: &str) -> f64 {
    v.get(key)
        .and_then(|x| {
            x.as_f64()
                .or_else(|| x.as_i64().map(|i| i as f64))
                .or_else(|| x.as_str().and_then(|s| s.parse().ok()))
        })
        .unwrap_or(0.0)
}

fn s_bool(v: &Value, key: &str) -> bool {
    v.get(key)
        .and_then(|x| x.as_bool().or_else(|| x.as_i64().map(|i| i != 0)))
        .unwrap_or(false)
}

fn parse_library_item(raw: &Value, kind: ItemKind) -> LibraryItem {
    let name = s_opt_str(raw, "name").unwrap_or_else(|| "Untitled".into());
    let parsed = parse_release_title(&name);
    let progress_raw = s_f64(raw, "progress");
    let progress = if progress_raw > 1.0 {
        (progress_raw / 100.0).clamp(0.0, 1.0)
    } else {
        progress_raw.clamp(0.0, 1.0)
    };
    let download_finished = s_bool(raw, "download_finished") || progress >= 0.999;
    let download_present = s_bool(raw, "download_present");
    let is_active = s_bool(raw, "active") && !download_finished;
    let tags = raw
        .get("tags")
        .and_then(|v| v.as_array())
        .map(|a| {
            a.iter()
                .filter_map(|x| x.as_str().map(|s| s.to_string()))
                .collect()
        })
        .unwrap_or_default();
    let alt_hashes = raw
        .get("alternative_hashes")
        .and_then(|v| v.as_array())
        .map(|a| {
            a.iter()
                .filter_map(|x| x.as_str().map(|s| s.to_string()))
                .collect()
        })
        .unwrap_or_default();
    let files = raw
        .get("files")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .map(|f| {
                    let fname = s_opt_str(f, "name").unwrap_or_else(|| "file".into());
                    let short_name = s_opt_str(f, "short_name")
                        .unwrap_or_else(|| fname.rsplit('/').next().unwrap_or(&fname).to_string());
                    LibraryFile {
                        id: s_i64(f, "id"),
                        name: fname.clone(),
                        short_name: short_name.clone(),
                        size_bytes: s_i64(f, "size").max(0),
                        md5: s_opt_str(f, "md5"),
                        opensubtitles_hash: s_opt_str(f, "opensubtitles_hash"),
                        mime_type: s_opt_str(f, "mimetype")
                            .unwrap_or_else(|| "application/octet-stream".into()),
                        is_video: is_video_filename(&short_name),
                        is_subtitle: is_subtitle_filename(&short_name),
                        infected: s_bool(f, "infected"),
                    }
                })
                .collect()
        })
        .unwrap_or_default();

    let tracker_clean = s_opt_str(raw, "tracker").map(|t| {
        reqwest::Url::parse(&t)
            .ok()
            .and_then(|u| u.host_str().map(|h| h.to_string()))
            .unwrap_or(t)
    });

    LibraryItem {
        id: s_i64(raw, "id"),
        kind,
        name,
        clean_title: parsed.clean_title,
        badges: parsed.badges,
        hash: s_str(raw, "hash"),
        alternative_hashes: alt_hashes,
        size_bytes: s_i64(raw, "size").max(0),
        progress,
        download_state: s_opt_str(raw, "download_state").unwrap_or_else(|| {
            if download_finished {
                "completed".into()
            } else {
                "downloading".into()
            }
        }),
        is_active,
        download_finished,
        download_present,
        cached: s_bool(raw, "cached"),
        airlocked: s_bool(raw, "airlocked"),
        is_private: s_bool(raw, "private"),
        long_term_seeding: s_bool(raw, "long_term_seeding"),
        download_speed: s_i64(raw, "download_speed").max(0),
        upload_speed: s_i64(raw, "upload_speed").max(0),
        total_uploaded: s_i64(raw, "total_uploaded").max(0),
        ratio: s_f64(raw, "ratio").max(0.0),
        seeds: s_i64(raw, "seeds").max(0) as i32,
        peers: s_i64(raw, "peers").max(0) as i32,
        availability: s_f64(raw, "availability").clamp(0.0, 1.0),
        eta_seconds: s_i64(raw, "eta").max(0),
        server_node: s_opt_str(raw, "server").or_else(|| s_opt_str(raw, "download_server")),
        tracker: tracker_clean,
        tracker_message: s_opt_str(raw, "tracker_message"),
        original_url: s_opt_str(raw, "original_url"),
        rss_feed_name: s_opt_str(raw, "rss_feed_name"),
        created_at: s_str(raw, "created_at"),
        cached_at: s_opt_str(raw, "cached_at"),
        expires_at: s_opt_str(raw, "expires_at"),
        tags,
        files,
    }
}

fn parse_cloud_job(j: &Value) -> CloudJob {
    let p_raw = s_f64(j, "progress");
    let progress = if p_raw > 1.0 {
        (p_raw / 100.0).clamp(0.0, 1.0)
    } else {
        p_raw.clamp(0.0, 1.0)
    };
    CloudJob {
        id: s_i64(j, "id"),
        hash: s_str(j, "hash"),
        provider: s_opt_str(j, "integration")
            .or_else(|| s_opt_str(j, "provider"))
            .unwrap_or_else(|| "Cloud".into()),
        file_name: s_opt_str(j, "file_name")
            .or_else(|| s_opt_str(j, "name"))
            .unwrap_or_else(|| "Cloud Transfer".into()),
        status: s_opt_str(j, "status").unwrap_or_else(|| "pending".into()),
        progress,
        detail: s_opt_str(j, "detail"),
        result_url: s_opt_str(j, "download_url").or_else(|| s_opt_str(j, "url")),
        is_zip: s_bool(j, "zip"),
        created_at: s_str(j, "created_at"),
    }
}

fn parse_str_array(v: Option<&Value>) -> Vec<String> {
    v.and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|i| i.as_str().map(|s| s.trim().to_string()))
                .filter(|s| !s.is_empty())
                .collect()
        })
        .unwrap_or_default()
}

fn parse_stremio_manifest(val: &Value, manifest_url: &str) -> ParsedStremioManifest {
    let fallback_name = reqwest::Url::parse(manifest_url)
        .ok()
        .and_then(|u| u.host_str().map(|s| s.to_string()))
        .unwrap_or_else(|| "Stremio Addon".into());
    let name = s_opt_str(val, "name").unwrap_or(fallback_name);
    let description = s_opt_str(val, "description").unwrap_or_default();
    let version = s_opt_str(val, "version").unwrap_or_default();
    let top_types = parse_str_array(val.get("types"));
    let top_prefixes = parse_str_array(val.get("idPrefixes"));

    let mut supports_catalog = false;
    let mut supports_meta = false;
    let mut supports_stream = false;
    let mut supports_subtitles = false;
    let mut meta_types = top_types.clone();
    let mut meta_id_prefixes = top_prefixes.clone();
    let mut stream_types = top_types.clone();
    let mut stream_id_prefixes = top_prefixes.clone();

    if let Some(resources) = val.get("resources").and_then(|r| r.as_array()) {
        for r in resources {
            if let Some(s) = r.as_str() {
                match s {
                    "catalog" => supports_catalog = true,
                    "meta" => supports_meta = true,
                    "stream" => supports_stream = true,
                    "subtitles" => supports_subtitles = true,
                    _ => {}
                }
            } else if let Some(obj) = r.as_object() {
                let rname = obj.get("name").and_then(|v| v.as_str()).unwrap_or("");
                let rtypes = parse_str_array(obj.get("types"));
                let rprefixes = parse_str_array(obj.get("idPrefixes"));
                match rname {
                    "catalog" => supports_catalog = true,
                    "meta" => {
                        supports_meta = true;
                        if !rtypes.is_empty() {
                            meta_types = rtypes;
                        }
                        if !rprefixes.is_empty() {
                            meta_id_prefixes = rprefixes;
                        }
                    }
                    "stream" => {
                        supports_stream = true;
                        if !rtypes.is_empty() {
                            stream_types = rtypes;
                        }
                        if !rprefixes.is_empty() {
                            stream_id_prefixes = rprefixes;
                        }
                    }
                    "subtitles" => supports_subtitles = true,
                    _ => {}
                }
            }
        }
    }

    let mut catalogs = Vec::new();
    if let Some(cats) = val.get("catalogs").and_then(|c| c.as_array()) {
        for c in cats {
            let media_type = s_str(c, "type");
            let id = s_str(c, "id");
            if media_type.is_empty() || id.is_empty() {
                continue;
            }
            let extra_supported = parse_str_array(c.get("extraSupported"));
            let extra_required = parse_str_array(c.get("extraRequired"));
            let mut supports_search = extra_supported.iter().any(|x| x == "search");
            let mut search_required = extra_required.iter().any(|x| x == "search");
            let mut has_other_required_extra = extra_required.iter().any(|x| x != "search");

            if let Some(extra_arr) = c.get("extra").and_then(|e| e.as_array()) {
                for ex in extra_arr {
                    let ename = s_str(ex, "name");
                    let req = s_bool(ex, "isRequired");
                    if ename == "search" {
                        supports_search = true;
                        if req {
                            search_required = true;
                        }
                    } else if req {
                        has_other_required_extra = true;
                    }
                }
            }
            catalogs.push(StremioCatalogDef {
                media_type,
                id,
                supports_search,
                search_required,
                has_other_required_extra,
            });
        }
    }
    if !catalogs.is_empty() {
        supports_catalog = true;
    }

    let mut all_prefixes = top_prefixes;
    for p in meta_id_prefixes.iter().chain(stream_id_prefixes.iter()) {
        if !all_prefixes.contains(p) {
            all_prefixes.push(p.clone());
        }
    }

    ParsedStremioManifest {
        info: AddonManifestInfo {
            name,
            description,
            version,
            supports_catalog,
            supports_meta,
            supports_stream,
            supports_subtitles,
            types: top_types,
            id_prefixes: all_prefixes,
        },
        catalogs,
        meta_types,
        meta_id_prefixes,
        stream_types,
        stream_id_prefixes,
    }
}

fn build_stremio_endpoint(manifest_url: &str, relative_path: &str) -> String {
    let rel = if relative_path.starts_with('/') {
        relative_path.to_string()
    } else {
        format!("/{relative_path}")
    };
    if let Some((before_q, query)) = manifest_url.split_once('?') {
        let base = before_q
            .trim_end_matches("/manifest.json")
            .trim_end_matches('/');
        format!("{base}{rel}?{query}")
    } else {
        let base = manifest_url
            .trim_end_matches("/manifest.json")
            .trim_end_matches('/');
        format!("{base}{rel}")
    }
}

fn encode_path_segment(seg: &str) -> String {
    const SAFE: &percent_encoding::AsciiSet = &percent_encoding::CONTROLS
        .add(b' ')
        .add(b'"')
        .add(b'#')
        .add(b'%')
        .add(b'/')
        .add(b'<')
        .add(b'>')
        .add(b'?')
        .add(b'`')
        .add(b'{')
        .add(b'}');
    percent_encoding::utf8_percent_encode(seg, SAFE).to_string()
}

fn encode_stremio_id(id: &str) -> String {
    // Keep ':' literal for Stremio IDs like tmdb:12345 and tt1234567:1:1
    encode_path_segment(id)
}

fn extract_tt_from_str(s: &str) -> Option<String> {
    let bytes = s.as_bytes();
    let mut i = 0;
    while i + 4 < bytes.len() {
        if bytes[i] == b't' && bytes[i + 1] == b't' && bytes[i + 2].is_ascii_digit() {
            let start = i;
            i += 2;
            while i < bytes.len() && bytes[i].is_ascii_digit() {
                i += 1;
            }
            if i - start >= 7 {
                return Some(s[start..i].to_string());
            }
        } else {
            i += 1;
        }
    }
    None
}

fn extract_btih_from_magnet(raw: &str) -> Option<String> {
    let lower = raw.to_lowercase();
    let idx = lower.find("urn:btih:")?;
    let rest = &lower[idx + 9..];
    let token: String = rest
        .chars()
        .take_while(|c| c.is_ascii_alphanumeric())
        .collect();
    if token.len() == 40 || token.len() == 32 {
        Some(token)
    } else {
        None
    }
}

fn extract_canonical_imdb_id(m: &Value, primary_id: &str) -> Option<String> {
    if let Some(id) = s_opt_str(m, "imdb_id")
        && id.starts_with("tt")
    {
        return Some(id);
    }
    if primary_id.starts_with("tt") {
        return Some(
            primary_id
                .split(':')
                .next()
                .unwrap_or(primary_id)
                .to_string(),
        );
    }
    if let Some(dv) = m
        .pointer("/behaviorHints/defaultVideoId")
        .and_then(|v| v.as_str())
        && dv.starts_with("tt")
    {
        return Some(dv.split(':').next().unwrap_or(dv).to_string());
    }
    if let Some(vids) = m.get("videos").and_then(|v| v.as_array())
        && let Some(first_id) = vids
            .first()
            .and_then(|ep| ep.get("id"))
            .and_then(|v| v.as_str())
        && first_id.starts_with("tt")
    {
        return Some(first_id.split(':').next().unwrap_or(first_id).to_string());
    }
    if let Some(links) = m.get("links").and_then(|v| v.as_array()) {
        for l in links {
            if let Some(u) = l.get("url").and_then(|v| v.as_str())
                && u.contains("imdb.com")
                && let Some(tt) = extract_tt_from_str(u)
            {
                return Some(tt);
            }
        }
    }
    None
}

fn parse_stremio_meta_item(m: &Value, media_type: &str) -> WatchCatalogItem {
    let primary_id = s_str(m, "id").if_empty_then(|| s_str(m, "imdb_id"));
    let external_imdb_id = extract_canonical_imdb_id(m, &primary_id);
    let year: String = s_opt_str(m, "releaseInfo")
        .or_else(|| s_opt_str(m, "year"))
        .unwrap_or_default()
        .chars()
        .filter(|c| c.is_ascii_digit())
        .take(4)
        .collect();
    let rating_raw = s_opt_str(m, "imdbRating")
        .or_else(|| s_opt_str(m, "rating"))
        .unwrap_or_else(|| "—".into());
    let rating =
        if rating_raw == "0" || rating_raw == "0.0" || rating_raw.eq_ignore_ascii_case("n/a") {
            "—".into()
        } else {
            rating_raw
        };
    let poster_url = s_opt_str(m, "poster").unwrap_or_else(|| {
        if let Some(ref tt) = external_imdb_id {
            format!("https://images.metahub.space/poster/medium/{tt}/img")
        } else {
            String::new()
        }
    });
    let backdrop_url = s_opt_str(m, "background")
        .or_else(|| s_opt_str(m, "backdrop"))
        .unwrap_or_else(|| {
            if let Some(ref tt) = external_imdb_id {
                format!("https://images.metahub.space/background/medium/{tt}/img")
            } else {
                String::new()
            }
        });
    let genres = {
        let g1 = parse_str_array(m.get("genres"));
        if !g1.is_empty() {
            g1.into_iter().take(3).collect()
        } else {
            parse_str_array(m.get("genre"))
                .into_iter()
                .take(3)
                .collect()
        }
    };
    WatchCatalogItem {
        imdb_id: primary_id,
        external_imdb_id,
        media_type: media_type.to_string(),
        title: s_opt_str(m, "name")
            .or_else(|| s_opt_str(m, "title"))
            .unwrap_or_else(|| "Untitled".into()),
        year,
        rating,
        poster_url,
        backdrop_url,
        overview: s_opt_str(m, "description")
            .or_else(|| s_opt_str(m, "overview"))
            .unwrap_or_default(),
        genres,
        runtime: s_opt_str(m, "runtime").unwrap_or_default(),
    }
}

fn normalize_assistant_usage_pct(raw: f64) -> f64 {
    if !raw.is_finite() || raw <= 0.0 {
        return 0.0;
    }
    if raw <= 1.0 {
        (raw * 100.0).clamp(0.0, 100.0)
    } else {
        raw.clamp(0.0, 100.0)
    }
}

fn s_f64_or_i64(v: &Value, key: &str) -> i64 {
    match v.get(key) {
        Some(Value::Number(n)) => n
            .as_i64()
            .or_else(|| n.as_f64().map(|f| f as i64))
            .unwrap_or(0),
        Some(Value::String(s)) => s.trim().parse::<f64>().map(|f| f as i64).unwrap_or(0),
        _ => 0,
    }
}

fn validate_assistant_session_id(raw: &str) -> Result<&str, BoxviError> {
    let clean = raw.trim();
    if clean.is_empty()
        || clean.len() > 64
        || !clean
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
    {
        return Err(BoxviError::Validation {
            message: "Invalid conversation session ID".into(),
        });
    }
    Ok(clean)
}

trait StrExt {
    fn if_empty_then<F: FnOnce() -> String>(self, f: F) -> String;
}
impl StrExt for String {
    fn if_empty_then<F: FnOnce() -> String>(self, f: F) -> String {
        if self.trim().is_empty() { f() } else { self }
    }
}

async fn parse_simple_response(resp: reqwest::Response) -> Result<String, BoxviError> {
    let status = resp.status().as_u16();
    let text = resp.text().await.unwrap_or_default();
    let val: Value = serde_json::from_str(&text)
        .unwrap_or_else(|_| json!({ "success": status < 300, "detail": text }));
    let ok = val
        .get("success")
        .and_then(|v| v.as_bool())
        .unwrap_or(status < 300);
    if !ok || status >= 400 {
        return Err(BoxviError::Api {
            message: s_opt_str(&val, "detail")
                .unwrap_or_else(|| format!("Request failed (HTTP {status})")),
            code: s_opt_str(&val, "error"),
            status,
        });
    }
    Ok(s_opt_str(&val, "detail").unwrap_or_else(|| "Added to TorBox".into()))
}
