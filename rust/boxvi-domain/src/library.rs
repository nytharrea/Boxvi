use crate::models::{
    DeviceDownloadTask, DownloadsSummary, ItemKind, LibraryItem, LibrarySummary, StatisticsSummary,
    UserProfile, UserStats,
};

pub fn filter_and_sort_library(
    items: &[LibraryItem],
    filter_key: &str,
    sort_key: &str,
    search_query: &str,
    clean_titles: bool,
) -> Vec<LibraryItem> {
    let q = search_query.trim().to_ascii_lowercase();
    let base: Vec<LibraryItem> = items
        .iter()
        .filter(|item| {
            let kind_ok = match filter_key {
                "torrent" | "torrents" => item.kind == ItemKind::Torrent,
                "usenet" => item.kind == ItemKind::Usenet,
                "web" => item.kind == ItemKind::Webdl,
                "rss" => item
                    .rss_feed_name
                    .as_deref()
                    .map(|s| !s.trim().is_empty())
                    .unwrap_or(false),
                "airlock" => item.airlocked,
                "active" => item.is_active,
                "queued" => false,
                _ => true,
            };
            if !kind_ok {
                return false;
            }
            if q.is_empty() {
                return true;
            }
            item.name.to_ascii_lowercase().contains(&q)
                || item.clean_title.to_ascii_lowercase().contains(&q)
                || item.hash.to_ascii_lowercase().contains(&q)
                || item
                    .tags
                    .iter()
                    .any(|t| t.to_ascii_lowercase().contains(&q))
                || item.files.iter().any(|f| {
                    f.short_name.to_ascii_lowercase().contains(&q)
                        || f.name.to_ascii_lowercase().contains(&q)
                })
        })
        .cloned()
        .collect();

    let mut active_part: Vec<LibraryItem> = base.iter().filter(|i| i.is_active).cloned().collect();
    let mut ready_part: Vec<LibraryItem> = base.into_iter().filter(|i| !i.is_active).collect();

    // Active transfers: sort by progress desc then created_at desc
    active_part.sort_by(|a, b| {
        b.progress
            .partial_cmp(&a.progress)
            .unwrap_or(std::cmp::Ordering::Equal)
            .then_with(|| b.created_at.cmp(&a.created_at))
    });

    match sort_key {
        "oldest" => ready_part.sort_by(|a, b| a.created_at.cmp(&b.created_at)),
        "size" | "largest" => ready_part.sort_by_key(|a| std::cmp::Reverse(a.size_bytes)),
        "ratio" => ready_part.sort_by(|a, b| {
            b.ratio
                .partial_cmp(&a.ratio)
                .unwrap_or(std::cmp::Ordering::Equal)
        }),
        "expiring" => ready_part.sort_by(|a, b| {
            let ea = a.expires_at.as_deref().unwrap_or("9999");
            let eb = b.expires_at.as_deref().unwrap_or("9999");
            ea.cmp(eb)
        }),
        "name" => ready_part.sort_by(|a, b| {
            let na = if clean_titles && !a.clean_title.is_empty() {
                &a.clean_title
            } else {
                &a.name
            };
            let nb = if clean_titles && !b.clean_title.is_empty() {
                &b.clean_title
            } else {
                &b.name
            };
            na.to_ascii_lowercase().cmp(&nb.to_ascii_lowercase())
        }),
        "progress" => ready_part.sort_by(|a, b| {
            b.progress
                .partial_cmp(&a.progress)
                .unwrap_or(std::cmp::Ordering::Equal)
        }),
        _ => ready_part.sort_by(|a, b| b.created_at.cmp(&a.created_at)),
    }

    active_part.extend(ready_part);
    active_part
}

pub fn summarize_library(items: &[LibraryItem]) -> LibrarySummary {
    let mut active_count = 0i32;
    let mut ready_count = 0i32;
    let mut rss_count = 0i32;
    let mut airlock_count = 0i32;
    let mut total_down_bps = 0i64;
    let mut total_up_bps = 0i64;

    for item in items {
        if item.is_active {
            active_count += 1;
            total_down_bps = total_down_bps.saturating_add(item.download_speed.max(0));
        } else {
            ready_count += 1;
        }
        total_up_bps = total_up_bps.saturating_add(item.upload_speed.max(0));
        if item
            .rss_feed_name
            .as_deref()
            .map(|s| !s.trim().is_empty())
            .unwrap_or(false)
        {
            rss_count += 1;
        }
        if item.airlocked {
            airlock_count += 1;
        }
    }

    LibrarySummary {
        active_count,
        ready_count,
        rss_count,
        airlock_count,
        total_down_bps,
        total_up_bps,
        is_flowing: total_down_bps > 0 || total_up_bps > 0,
    }
}

pub fn summarize_statistics(
    profile: Option<&UserProfile>,
    stats: Option<&UserStats>,
    library: &[LibraryItem],
    range_30d: bool,
) -> StatisticsSummary {
    let active_count = library.iter().filter(|i| i.is_active).count() as i32;
    let down_bps: i64 = library
        .iter()
        .filter(|i| i.is_active)
        .map(|i| i.download_speed.max(0))
        .sum();
    let up_bps: i64 = library.iter().map(|i| i.upload_speed.max(0)).sum();

    let month_dl = stats.map(|s| s.month_downloaded_bytes).unwrap_or(0).max(0);
    let all_time_dl = profile
        .map(|p| p.total_bytes_downloaded)
        .unwrap_or(0)
        .max(stats.map(|s| s.total_downloaded_bytes).unwrap_or(0))
        .max(month_dl);
    let all_time_ul = profile
        .map(|p| p.total_bytes_uploaded)
        .unwrap_or(0)
        .max(stats.map(|s| s.total_uploaded_bytes).unwrap_or(0))
        .max(0);

    let month_ul = if all_time_dl > 0 && month_dl > 0 && all_time_dl > month_dl {
        ((all_time_ul as f64 / all_time_dl as f64) * month_dl as f64) as i64
    } else {
        all_time_ul
    };

    let shown_downloaded_bytes = if range_30d { month_dl } else { all_time_dl };
    let shown_uploaded_bytes = if range_30d { month_ul } else { all_time_ul };
    let shown_ratio = if shown_downloaded_bytes > 0 {
        shown_uploaded_bytes as f64 / shown_downloaded_bytes as f64
    } else {
        0.0
    };

    let torrents_count = library
        .iter()
        .filter(|i| i.kind == ItemKind::Torrent)
        .count() as i32;
    let usenet_count = library
        .iter()
        .filter(|i| i.kind == ItemKind::Usenet)
        .count() as i32;
    let webdl_count = library.iter().filter(|i| i.kind == ItemKind::Webdl).count() as i32;

    let avg_bandwidth_bytes = stats
        .map(|s| {
            let pts: Vec<i64> = s
                .bandwidth_points
                .iter()
                .rev()
                .take(7)
                .map(|p| p.bytes.max(0))
                .collect();
            if pts.is_empty() {
                0
            } else {
                pts.iter().sum::<i64>() / pts.len() as i64
            }
        })
        .unwrap_or(0);

    StatisticsSummary {
        active_count,
        down_bps,
        up_bps,
        shown_downloaded_bytes,
        shown_uploaded_bytes,
        shown_ratio,
        torrents_count,
        usenet_count,
        webdl_count,
        avg_bandwidth_bytes,
    }
}

pub fn summarize_downloads(
    tasks: &[DeviceDownloadTask],
    dev_down_hist: &[f32],
    free_storage_bytes: i64,
) -> DownloadsSummary {
    let mut active_count = 0i32;
    let mut completed_count = 0i32;
    let mut total_speed_bps = 0i64;
    let mut total_remaining_bytes = 0i64;
    let mut total_downloaded_bytes = 0i64;

    for t in tasks {
        total_downloaded_bytes = total_downloaded_bytes.saturating_add(t.downloaded_bytes.max(0));
        if t.status == "completed" {
            completed_count += 1;
        } else {
            let rem = (t.total_bytes - t.downloaded_bytes).max(0);
            total_remaining_bytes = total_remaining_bytes.saturating_add(rem);
            if t.status == "downloading" {
                active_count += 1;
                total_speed_bps = total_speed_bps.saturating_add(t.speed_bytes_sec.max(0));
            }
        }
    }

    let hist_max = dev_down_hist.iter().copied().fold(0.0f32, f32::max) as f64;
    let peak_speed_mbps = hist_max.max(total_speed_bps as f64 / 1_000_000.0);
    let eta_seconds = if total_speed_bps > 0 {
        total_remaining_bytes / total_speed_bps
    } else {
        0
    };
    let low_space_warning = total_remaining_bytes > 0
        && free_storage_bytes > 0
        && total_remaining_bytes > free_storage_bytes;

    DownloadsSummary {
        active_count,
        completed_count,
        any_active: active_count > 0,
        total_speed_bps,
        total_remaining_bytes,
        total_downloaded_bytes,
        eta_seconds,
        peak_speed_mbps,
        low_space_warning,
    }
}
