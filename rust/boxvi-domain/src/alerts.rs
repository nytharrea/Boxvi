use std::collections::HashSet;

use serde::{Deserialize, Serialize};

use crate::format::{format_bytes, resolve_download_state_badge};
use crate::models::{DownloadStateTone, LibraryItem, TransferAlert, TransferAlertKind};

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct AlertTrackerState {
    #[serde(default)]
    pub initialized: bool,
    #[serde(default)]
    pub active_keys: Vec<String>,
    #[serde(default)]
    pub notified_keys: Vec<String>,
}

pub fn item_alert_key(item: &LibraryItem) -> String {
    format!("{}:{}", item.kind.unified_type(), item.id)
}

/// Compares the latest cloud library against previously tracked active transfer keys.
/// Emits a deduplicated `TransferAlert` ONLY when an active transfer transitions to
/// completed or error — never spams notifications for already-ready items on first launch.
pub fn diff_transfer_alerts(
    state: &mut AlertTrackerState,
    items: &[LibraryItem],
    clean_titles: bool,
) -> Vec<TransferAlert> {
    let mut alerts = Vec::new();
    let prev_active: HashSet<String> = state.active_keys.iter().cloned().collect();
    let mut notified: HashSet<String> = state.notified_keys.iter().cloned().collect();

    let mut next_active: Vec<String> = Vec::new();

    for item in items {
        let key = item_alert_key(item);
        let badge =
            resolve_download_state_badge(&item.download_state, item.is_active, false, item.cached);

        if item.is_active && badge.tone != DownloadStateTone::Danger {
            next_active.push(key);
            continue;
        }

        if state.initialized && prev_active.contains(&key) && !notified.contains(&key) {
            let display = if clean_titles && !item.clean_title.is_empty() {
                item.clean_title.clone()
            } else {
                item.name.clone()
            };

            if badge.tone == DownloadStateTone::Danger {
                alerts.push(TransferAlert {
                    key: key.clone(),
                    item_id: item.id,
                    item_kind: item.kind,
                    title: format!("{} failed", item.kind.display_label()),
                    detail: display,
                    kind: TransferAlertKind::Failed,
                });
                notified.insert(key);
            } else if item.download_finished || item.cached || item.progress >= 0.999 {
                let size = format_bytes(item.size_bytes);
                alerts.push(TransferAlert {
                    key: key.clone(),
                    item_id: item.id,
                    item_kind: item.kind,
                    title: format!("{} ready in TorBox", item.kind.display_label()),
                    detail: format!("{display} · {size}"),
                    kind: TransferAlertKind::Completed,
                });
                notified.insert(key);
            }
        }
    }

    state.initialized = true;
    state.active_keys = next_active;
    // Keep notified set bounded to 300 entries
    let mut notified_vec: Vec<String> = notified.into_iter().collect();
    if notified_vec.len() > 300 {
        notified_vec.truncate(300);
    }
    state.notified_keys = notified_vec;

    alerts
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::ItemKind;

    fn sample_item(id: i64, active: bool, finished: bool, state: &str) -> LibraryItem {
        LibraryItem {
            id,
            kind: ItemKind::Torrent,
            name: "ubuntu-26.04.iso".into(),
            clean_title: "Ubuntu 26.04".into(),
            badges: vec![],
            hash: "abc".into(),
            alternative_hashes: vec![],
            size_bytes: 5_000_000_000,
            progress: if finished { 1.0 } else { 0.5 },
            download_state: state.into(),
            is_active: active,
            download_finished: finished,
            download_present: finished,
            cached: finished,
            airlocked: false,
            is_private: false,
            long_term_seeding: false,
            download_speed: 0,
            upload_speed: 0,
            total_uploaded: 0,
            ratio: 0.0,
            seeds: 0,
            peers: 0,
            availability: 1.0,
            eta_seconds: 0,
            server_node: None,
            tracker: None,
            tracker_message: None,
            original_url: None,
            rss_feed_name: None,
            created_at: String::new(),
            cached_at: None,
            expires_at: None,
            tags: vec![],
            files: vec![],
        }
    }

    #[test]
    fn emits_single_completion_alert_without_initial_spam() {
        let mut tracker = AlertTrackerState::default();
        // First observation: 1 already-ready, 1 active -> ZERO alerts
        let alerts0 = diff_transfer_alerts(
            &mut tracker,
            &[
                sample_item(1, false, true, "cached"),
                sample_item(2, true, false, "downloading"),
            ],
            true,
        );
        assert!(alerts0.is_empty());

        // Item 2 completes -> 1 alert!
        let alerts1 = diff_transfer_alerts(
            &mut tracker,
            &[
                sample_item(1, false, true, "cached"),
                sample_item(2, false, true, "cached"),
            ],
            true,
        );
        assert_eq!(alerts1.len(), 1);
        assert_eq!(alerts1[0].item_id, 2);
        assert_eq!(alerts1[0].kind, TransferAlertKind::Completed);

        // Next poll: no duplicate alert
        let alerts2 = diff_transfer_alerts(
            &mut tracker,
            &[
                sample_item(1, false, true, "cached"),
                sample_item(2, false, true, "cached"),
            ],
            true,
        );
        assert!(alerts2.is_empty());
    }
}
