use serde_json::{Map, Value};

use crate::cdn::normalize_cdn_code;
use crate::models::TorboxSettingsView;

fn read_bool(map: &Map<String, Value>, key: &str, default: bool) -> bool {
    match map.get(key) {
        Some(Value::Bool(b)) => *b,
        Some(Value::Number(n)) => n.as_i64().map(|v| v != 0).unwrap_or(default),
        Some(Value::String(s)) => match s.trim().to_ascii_lowercase().as_str() {
            "true" | "1" | "yes" => true,
            "false" | "0" | "no" => false,
            _ => default,
        },
        _ => default,
    }
}

fn read_i32(map: &Map<String, Value>, key: &str, default: i32) -> i32 {
    match map.get(key) {
        Some(Value::Number(n)) => n.as_i64().map(|v| v as i32).unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<i32>().unwrap_or(default),
        _ => default,
    }
}

fn read_string(map: &Map<String, Value>, key: &str) -> String {
    match map.get(key) {
        Some(Value::String(s)) => {
            let t = s.trim();
            if t.eq_ignore_ascii_case("null") {
                String::new()
            } else {
                t.to_string()
            }
        }
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

pub fn parse_torbox_settings(settings_json: &str) -> TorboxSettingsView {
    let parsed: Value = serde_json::from_str(settings_json).unwrap_or(Value::Null);
    let empty = Map::new();
    let map = parsed.as_object().unwrap_or(&empty);

    TorboxSettingsView {
        cdn_selection: normalize_cdn_code(&read_string(map, "cdn_selection")),
        seed_torrents: read_i32(map, "seed_torrents", 1),
        allow_zipped: read_bool(map, "allow_zipped", true),
        append_filename_to_links: read_bool(map, "append_filename_to_links", true),
        show_tracker_info: read_bool(map, "show_tracker_info", true),
        disable_ai: read_bool(map, "disable_ai", false),
        email_notifications: read_bool(map, "email_notifications", false),
        rss_notifications: read_bool(map, "rss_notifications", false),
        telegram_id: read_string(map, "telegram_id"),
        discord_id: read_string(map, "discord_id"),
        webhook_url: read_string(map, "webhook_url"),
        google_drive_folder_id: read_string(map, "google_drive_folder_id"),
        onedrive_save_path: read_string(map, "onedrive_save_path"),
        gofile_api_key: read_string(map, "gofile_api_key"),
        pixeldrain_api_key: read_string(map, "pixeldrain_api_key"),
        onefichier_api_key: read_string(map, "onefichier_api_key"),
        webdav_flatten: read_bool(map, "webdav_flatten", false),
        webdav_use_folder_view: read_bool(map, "webdav_use_folder_view", true),
        webdav_use_local_files: read_bool(map, "webdav_use_local_files", false),
    }
}

pub fn count_active_notification_channels(
    settings_json: &str,
    phone_cloud_alerts: bool,
    phone_device_alerts: bool,
) -> i32 {
    let s = parse_torbox_settings(settings_json);
    let mut count = 0;
    if phone_cloud_alerts || phone_device_alerts {
        count += 1;
    }
    if s.email_notifications {
        count += 1;
    }
    if s.rss_notifications {
        count += 1;
    }
    if !s.telegram_id.is_empty() {
        count += 1;
    }
    if !s.discord_id.is_empty() {
        count += 1;
    }
    if !s.webhook_url.is_empty() {
        count += 1;
    }
    count
}

pub fn count_linked_cloud_providers(settings_json: &str) -> i32 {
    let s = parse_torbox_settings(settings_json);
    let mut count = 0;
    if !s.google_drive_folder_id.is_empty() {
        count += 1;
    }
    if !s.onedrive_save_path.is_empty() {
        count += 1;
    }
    if !s.gofile_api_key.is_empty() {
        count += 1;
    }
    if !s.pixeldrain_api_key.is_empty() {
        count += 1;
    }
    if !s.onefichier_api_key.is_empty() {
        count += 1;
    }
    count
}

pub fn seed_mode_label(seed_torrents: i32) -> &'static str {
    match seed_torrents {
        2 => "Always",
        3 => "Never",
        _ => "Auto",
    }
}

pub fn build_bool_setting_patch(key: &str, value: bool) -> String {
    serde_json::json!({ key: value }).to_string()
}

pub fn build_int_setting_patch(key: &str, value: i32) -> String {
    serde_json::json!({ key: value }).to_string()
}

pub fn build_string_setting_patch(key: &str, value: &str) -> String {
    let trimmed = value.trim();
    if trimmed.is_empty() {
        serde_json::json!({ key: "" }).to_string()
    } else {
        serde_json::json!({ key: trimmed }).to_string()
    }
}

pub fn build_notification_channel_patch(channel: &str, value: &str) -> String {
    let v = value.trim();
    let enabled = !v.is_empty();
    match channel.trim().to_ascii_lowercase().as_str() {
        "telegram" => serde_json::json!({
            "telegram_id": v,
            "telegram_notifications": enabled,
        })
        .to_string(),
        "discord" => serde_json::json!({
            "discord_id": v,
            "discord_notifications": enabled,
        })
        .to_string(),
        _ => serde_json::json!({
            "webhook_url": v,
            "webhook_notifications": enabled,
        })
        .to_string(),
    }
}

pub fn build_mega_credentials_patch(email: &str, password: &str) -> String {
    serde_json::json!({
        "mega_email": email.trim(),
        "mega_password": password,
    })
    .to_string()
}

pub fn build_cdn_setting_patch(region_code: &str) -> String {
    let norm = normalize_cdn_code(region_code);
    serde_json::json!({ "cdn_selection": norm }).to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_torbox_settings_and_counts_channels() {
        let json = r#"{
            "cdn_selection": "CEUR",
            "seed_torrents": 2,
            "email_notifications": true,
            "telegram_id": "123456",
            "pixeldrain_api_key": "pd-key-1",
            "webdav_flatten": true,
            "webdav_use_folder_view": false
        }"#;
        let view = parse_torbox_settings(json);
        assert_eq!(view.cdn_selection, "CEUR");
        assert_eq!(view.seed_torrents, 2);
        assert!(view.webdav_flatten);
        assert!(!view.webdav_use_folder_view);
        assert_eq!(count_active_notification_channels(json, true, false), 3);
        assert_eq!(count_active_notification_channels(json, false, false), 2);
        assert_eq!(count_linked_cloud_providers(json), 1);
    }
}
