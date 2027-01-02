use std::time::{SystemTime, UNIX_EPOCH};

use crate::models::{DownloadStateBadge, DownloadStateTone, InvoiceFormatted, TransactionRecord};

pub fn format_bytes(bytes: i64) -> String {
    if bytes <= 0 {
        return "0 B".into();
    }
    let b = bytes as f64;
    if b < 1024.0 {
        return format!("{bytes} B");
    }
    let kb = b / 1024.0;
    if kb < 1024.0 {
        return format!("{kb:.1} KB");
    }
    let mb = kb / 1024.0;
    if mb < 1024.0 {
        return format!("{mb:.1} MB");
    }
    let gb = mb / 1024.0;
    if gb < 1024.0 {
        return format!("{gb:.2} GB");
    }
    let tb = gb / 1024.0;
    format!("{tb:.2} TB")
}

pub fn format_speed(bytes_per_sec: i64) -> String {
    if bytes_per_sec <= 0 {
        return "0 MB/s".into();
    }
    let bps = bytes_per_sec as f64;
    if bps < 1000.0 {
        return format!("{bytes_per_sec} B/s");
    }
    let kbs = bps / 1000.0;
    if kbs < 1000.0 {
        return format!("{kbs:.0} KB/s");
    }
    let mbs = kbs / 1000.0;
    if mbs < 1000.0 {
        return format!("{mbs:.1} MB/s");
    }
    format!("{:.2} GB/s", mbs / 1000.0)
}

pub fn format_decimal(v: f64, decimals: i32) -> String {
    let d = decimals.clamp(0, 4) as usize;
    format!("{v:.d$}")
}

pub fn format_eta(seconds: i64) -> String {
    if seconds <= 0 {
        return "—".into();
    }
    if seconds >= 8_640_000 {
        return "∞".into();
    }
    if seconds < 60 {
        return format!("{seconds}s");
    }
    let mins = seconds / 60;
    let rem_s = seconds % 60;
    if mins < 60 {
        return if rem_s > 0 {
            format!("{mins}m {rem_s}s")
        } else {
            format!("{mins}m")
        };
    }
    let hrs = mins / 60;
    let rem_m = mins % 60;
    if hrs < 24 {
        return if rem_m > 0 {
            format!("{hrs}h {rem_m}m")
        } else {
            format!("{hrs}h")
        };
    }
    let days = hrs / 24;
    format!("{days}d")
}

pub fn smart_wrap_name(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len() + 16);
    for ch in raw.chars() {
        out.push(ch);
        if matches!(ch, '.' | '_' | '-' | '/') {
            out.push('\u{200B}');
        }
    }
    out
}

pub fn mask_api_key(raw: &str) -> String {
    let trimmed = raw.trim();
    let chars: Vec<char> = trimmed.chars().collect();
    if chars.len() <= 10 {
        return "••••••••".into();
    }
    let head: String = chars[..6].iter().collect();
    let tail: String = chars[chars.len() - 4..].iter().collect();
    format!("{head}••••••••••••••••••••••••{tail}")
}

pub fn resolve_download_state_badge(
    raw_state: &str,
    is_active: bool,
    is_seeding: bool,
    cached: bool,
) -> DownloadStateBadge {
    let s = raw_state.trim().to_ascii_lowercase();
    if !is_active {
        return if s.contains("error")
            || s.contains("fail")
            || s.contains("dead")
            || s.contains("missing")
        {
            DownloadStateBadge {
                label: "Error".into(),
                tone: DownloadStateTone::Danger,
                is_stuck_candidate: true,
            }
        } else if is_seeding || s.contains("seeding") || s.contains("uploading") {
            DownloadStateBadge {
                label: "Seeding".into(),
                tone: DownloadStateTone::Ready,
                is_stuck_candidate: false,
            }
        } else if cached || s.contains("cached") {
            DownloadStateBadge {
                label: "Ready · Cached".into(),
                tone: DownloadStateTone::Ready,
                is_stuck_candidate: false,
            }
        } else {
            DownloadStateBadge {
                label: "Ready".into(),
                tone: DownloadStateTone::Ready,
                is_stuck_candidate: false,
            }
        };
    }

    if s.contains("pause") {
        return DownloadStateBadge {
            label: "Paused".into(),
            tone: DownloadStateTone::Paused,
            is_stuck_candidate: false,
        };
    }
    if s.contains("error") || s.contains("fail") || s.contains("dead") || s.contains("missing") {
        return DownloadStateBadge {
            label: "Error".into(),
            tone: DownloadStateTone::Danger,
            is_stuck_candidate: true,
        };
    }
    if s.contains("check") {
        return DownloadStateBadge {
            label: "Checking".into(),
            tone: DownloadStateTone::Warn,
            is_stuck_candidate: true,
        };
    }
    if s.contains("stall") && !s.contains("upload") {
        return DownloadStateBadge {
            label: "Stalled".into(),
            tone: DownloadStateTone::Warn,
            is_stuck_candidate: true,
        };
    }
    if s.contains("meta") {
        return DownloadStateBadge {
            label: "Metadata".into(),
            tone: DownloadStateTone::Active,
            is_stuck_candidate: false,
        };
    }
    if s.contains("queue") || s.contains("allocat") {
        return DownloadStateBadge {
            label: "Queued".into(),
            tone: DownloadStateTone::Paused,
            is_stuck_candidate: false,
        };
    }
    if s.contains("upload") || s.contains("cach") {
        return DownloadStateBadge {
            label: "Uploading to CDN".into(),
            tone: DownloadStateTone::Active,
            is_stuck_candidate: false,
        };
    }
    if s.contains("processing")
        || s.contains("extract")
        || s.contains("repair")
        || s.contains("verif")
    {
        return DownloadStateBadge {
            label: "Processing".into(),
            tone: DownloadStateTone::Active,
            is_stuck_candidate: false,
        };
    }
    DownloadStateBadge {
        label: "Downloading".into(),
        tone: DownloadStateTone::Active,
        is_stuck_candidate: false,
    }
}

/// Pure-Rust ISO-8601 UTC timestamp parser (`YYYY-MM-DD[THH:MM:SS[.fff][Z|+00:00]]`).
/// Uses Howard Hinnant's civil-from-days formula with zero external date crates.
pub fn parse_iso_epoch_secs(iso: &str) -> Option<i64> {
    let s = iso.trim();
    if s.len() < 10 {
        return None;
    }
    let year: i64 = s.get(0..4)?.parse().ok()?;
    if s.as_bytes().get(4) != Some(&b'-') || s.as_bytes().get(7) != Some(&b'-') {
        return None;
    }
    let month: u32 = s.get(5..7)?.parse().ok()?;
    let day: u32 = s.get(8..10)?.parse().ok()?;
    if !(1..=12).contains(&month) || !(1..=31).contains(&day) {
        return None;
    }

    let (hour, min, sec) = if s.len() >= 19
        && matches!(s.as_bytes().get(10), Some(b'T' | b' '))
        && s.as_bytes().get(13) == Some(&b':')
        && s.as_bytes().get(16) == Some(&b':')
    {
        (
            s.get(11..13)?.parse::<i64>().ok()?,
            s.get(14..16)?.parse::<i64>().ok()?,
            s.get(17..19)?.parse::<i64>().ok()?,
        )
    } else {
        (0, 0, 0)
    };

    let y = if month <= 2 { year - 1 } else { year };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = (y - era * 400) as u64;
    let m = month as u64;
    let d = day as u64;
    let doy = (153 * (if m > 2 { m - 3 } else { m + 9 }) + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    let days = era * 146_097 + doe as i64 - 719_468;
    Some(days * 86_400 + hour * 3_600 + min * 60 + sec)
}

pub fn now_epoch_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

pub fn format_added_ago_at(iso: Option<&str>, now_secs: i64) -> String {
    let Some(raw) = iso.map(str::trim).filter(|s| !s.is_empty()) else {
        return String::new();
    };
    let Some(ts) = parse_iso_epoch_secs(raw) else {
        return raw.chars().take(10).collect();
    };
    let diff = (now_secs - ts).max(0);
    if diff < 60 {
        "just now".into()
    } else if diff < 3_600 {
        format!("{}m ago", diff / 60)
    } else if diff < 86_400 {
        format!("{}h ago", diff / 3_600)
    } else if diff < 86_400 * 30 {
        format!("{}d ago", diff / 86_400)
    } else {
        format!("{}mo ago", diff / (86_400 * 30))
    }
}

pub fn format_added_ago(iso: Option<&str>) -> String {
    format_added_ago_at(iso, now_epoch_secs())
}

pub fn days_until_iso_at(iso: Option<&str>, now_secs: i64) -> Option<String> {
    let raw = iso.map(str::trim).filter(|s| !s.is_empty())?;
    let target = parse_iso_epoch_secs(raw)?;
    let diff_secs = target - now_secs;
    if diff_secs <= 0 {
        return Some("Expired".into());
    }
    let days = diff_secs / 86_400;
    if days <= 0 {
        Some("<1d left".into())
    } else {
        Some(format!("{days}d left"))
    }
}

pub fn days_until_iso(iso: Option<&str>) -> Option<String> {
    days_until_iso_at(iso, now_epoch_secs())
}

pub fn format_invoice_date(iso: &str) -> String {
    let date: String = iso.trim().chars().take(10).collect();
    let parts: Vec<&str> = date.split('-').collect();
    if parts.len() != 3 {
        return date;
    }
    const MONTHS: [&str; 12] = [
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    ];
    let Some(m_idx) = parts[1]
        .parse::<usize>()
        .ok()
        .and_then(|m| m.checked_sub(1))
    else {
        return date;
    };
    let Some(m_name) = MONTHS.get(m_idx) else {
        return date;
    };
    format!("{m_name} {}, {}", parts[2], parts[0])
}

pub fn format_invoice_provider(raw: &str) -> String {
    let clean = raw.trim();
    if clean.is_empty() {
        return "TorBox".into();
    }
    match clean.to_ascii_lowercase().as_str() {
        "stripe" => "TorBox · Stripe".into(),
        "paddle" => "TorBox · Paddle".into(),
        "paypal" => "TorBox · PayPal".into(),
        "coinbase" | "crypto" => "TorBox · Crypto".into(),
        "chargebee" => "TorBox · Chargebee".into(),
        "sellix" | "sellpass" => format!("TorBox · {}", capitalize_first(clean)),
        _ => capitalize_first(clean),
    }
}

pub fn format_invoice_status(raw: &str) -> (String, i32) {
    let low = raw.trim().to_ascii_lowercase();
    if low.is_empty()
        || matches!(
            low.as_str(),
            "paid" | "completed" | "complete" | "succeeded" | "success" | "active" | "confirmed"
        )
    {
        ("Paid".into(), 1)
    } else if matches!(low.as_str(), "pending" | "processing" | "open") {
        ("Pending".into(), 0)
    } else {
        (capitalize_first(raw.trim()), -1)
    }
}

pub fn format_transaction(tx: &TransactionRecord) -> InvoiceFormatted {
    let (status_label, status_tone) = format_invoice_status(&tx.status);
    let trimmed_id = tx.id.trim();
    let short_id = if trimmed_id.is_empty() {
        None
    } else if trimmed_id.len() > 10 {
        let tail: String = trimmed_id
            .chars()
            .rev()
            .take(6)
            .collect::<String>()
            .chars()
            .rev()
            .collect();
        Some(format!("INV-{}", tail.to_ascii_uppercase()))
    } else {
        Some(trimmed_id.to_ascii_uppercase())
    };
    let date_pretty = format_invoice_date(&tx.created_at);
    let mut parts = Vec::new();
    if let Some(id) = short_id {
        parts.push(id);
    }
    if !date_pretty.is_empty() {
        parts.push(date_pretty);
    }
    InvoiceFormatted {
        provider_label: format_invoice_provider(&tx.provider),
        subtitle: if parts.is_empty() {
            "TorBox Billing".into()
        } else {
            parts.join(" · ")
        },
        status_label,
        status_tone,
    }
}

pub fn format_ai_usage_label(used_percent: f64) -> String {
    let pct = used_percent.clamp(0.0, 100.0);
    if pct <= 0.0 {
        "0% used".into()
    } else if pct < 10.0 {
        format!("{pct:.1}% used")
    } else {
        format!("{pct:.0}% used")
    }
}

pub fn format_ai_reset_subtitle_at(reset_iso: Option<&str>, now_secs: i64) -> Option<String> {
    let raw = reset_iso.map(str::trim).filter(|s| !s.is_empty())?;
    let target = parse_iso_epoch_secs(raw)?;
    let diff = target - now_secs;
    if diff <= 0 {
        return Some("Resets soon".into());
    }
    let hrs = diff / 3_600;
    let mins = (diff % 3_600) / 60;
    if hrs > 0 {
        Some(format!("Resets in {hrs}h {mins}m"))
    } else {
        Some(format!("Resets in {}m", mins.max(1)))
    }
}

pub fn format_ai_reset_subtitle(reset_iso: Option<&str>) -> Option<String> {
    format_ai_reset_subtitle_at(reset_iso, now_epoch_secs())
}

fn capitalize_first(s: &str) -> String {
    let mut chars = s.chars();
    match chars.next() {
        None => String::new(),
        Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bytes_and_speed_formatting() {
        assert_eq!(format_bytes(0), "0 B");
        assert_eq!(format_bytes(512), "512 B");
        assert_eq!(format_bytes(1536), "1.5 KB");
        assert_eq!(format_bytes(1_073_741_824), "1.00 GB");
        assert_eq!(format_speed(0), "0 MB/s");
        assert_eq!(format_speed(142_600_000), "142.6 MB/s");
    }

    #[test]
    fn eta_and_iso_parsing() {
        assert_eq!(format_eta(45), "45s");
        assert_eq!(format_eta(125), "2m 5s");
        assert_eq!(format_eta(3660), "1h 1m");
        assert_eq!(parse_iso_epoch_secs("1970-01-01T00:00:00Z"), Some(0));
        assert_eq!(
            parse_iso_epoch_secs("2027-01-02T00:00:00Z"),
            Some(1_798_848_000)
        );
        assert_eq!(
            days_until_iso_at(Some("2027-01-31T00:00:00Z"), 1_798_848_000),
            Some("29d left".into())
        );
    }

    #[test]
    fn invoice_and_state_badge() {
        let b = resolve_download_state_badge("stalledDL", true, false, false);
        assert_eq!(b.label, "Stalled");
        assert_eq!(b.tone, DownloadStateTone::Warn);
        assert_eq!(format_invoice_date("2026-12-31T09:12:00Z"), "Dec 31, 2026");
        assert_eq!(format_invoice_provider("stripe"), "TorBox · Stripe");
    }
}
