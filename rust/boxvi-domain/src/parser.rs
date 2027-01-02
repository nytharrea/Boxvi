use std::sync::LazyLock;

use base64::{Engine as _, engine::general_purpose};
use md5::{Digest as Md5Digest, Md5};
use percent_encoding::percent_decode_str;
use regex::Regex;
use sha1::Sha1;
use sha2::Sha256;

use crate::models::{AddonValidation, ItemKind, ParsedInputItem, ParsedRelease};

static RE_YEAR: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\b(19[5-9]\d|20[0-3]\d)\b").unwrap());
static RE_SE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)\bS(\d{1,2})E(\d{1,3})\b").unwrap());
static RE_BTIH_HEX: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)xt=urn:btih:([0-9a-f]{40})\b").unwrap());
static RE_BTIH_B32: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)xt=urn:btih:([a-z2-7]{32})\b").unwrap());
static RE_BTMH: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)xt=urn:btmh:1220([0-9a-f]{64})\b").unwrap());
static RE_DN: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?i)[?&]dn=([^&]+)").unwrap());
static RE_HEX40: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^[0-9a-fA-F]{40}$").unwrap());
static RE_NZB_SEG: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?is)<segment[^>]*>\s*([^<\s]+)\s*</segment>").unwrap());
static RE_TECH_CUT: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)\b(2160p|1080p|720p|480p|4k|uhd|remux|bluray|blu-ray|web-dl|webdl|webrip|hdtv|brrip|x265|x264|h\.?265|h\.?264|hevc|av1|ddp|dd\+|truehd|atmos|dts|hdr|dv|dolby|aac|flac|proper|repack|amzn|nf|dsnp|atvp|ma)\b").unwrap()
});

pub fn parse_release_title(raw: &str) -> ParsedRelease {
    let trimmed = raw.trim();
    let lower = trimmed.to_lowercase();
    let mut badges: Vec<String> = Vec::new();

    if lower.contains("2160p") || lower.contains("4k") || lower.contains("uhd") {
        badges.push("4K 2160p".into());
    } else if lower.contains("1080p") {
        badges.push("1080p".into());
    } else if lower.contains("720p") {
        badges.push("720p".into());
    }

    if lower.contains("remux") {
        badges.push("REMUX".into());
    } else if lower.contains("web-dl") || lower.contains("webdl") {
        badges.push("WEB-DL".into());
    } else if lower.contains("bluray") || lower.contains("blu-ray") {
        badges.push("BluRay".into());
    }

    if lower.contains("dovi")
        || lower.contains(".dv.")
        || lower.contains(" dv ")
        || lower.contains("dolby.vision")
        || lower.contains("dolby vision")
    {
        badges.push("Dolby Vision".into());
    }
    if lower.contains("hdr10+") {
        badges.push("HDR10+".into());
    } else if lower.contains("hdr") {
        badges.push("HDR".into());
    }

    if lower.contains("atmos") {
        badges.push("Atmos".into());
    } else if lower.contains("truehd") {
        badges.push("TrueHD".into());
    } else if lower.contains("dts-hd") || lower.contains("dts.hd") {
        badges.push("DTS-HD".into());
    } else if lower.contains("ddp5.1") || lower.contains("dd+5.1") || lower.contains("ddp.5.1") {
        badges.push("DD+ 5.1".into());
    }

    if lower.contains("av1") {
        badges.push("AV1".into());
    } else if lower.contains("h.265")
        || lower.contains("h265")
        || lower.contains("x265")
        || lower.contains("hevc")
    {
        badges.push("H.265".into());
    } else if lower.contains("h.264") || lower.contains("h264") || lower.contains("x264") {
        badges.push("H.264".into());
    }

    // Strip file extension
    let no_ext = if let Some(pos) = trimmed.rfind('.') {
        let ext = &trimmed[pos + 1..].to_lowercase();
        if matches!(
            ext.as_str(),
            "mkv"
                | "mp4"
                | "avi"
                | "mov"
                | "ts"
                | "m2ts"
                | "iso"
                | "zip"
                | "rar"
                | "srt"
                | "ass"
                | "nfo"
                | "nzb"
                | "torrent"
        ) {
            &trimmed[..pos]
        } else {
            trimmed
        }
    } else {
        trimmed
    };

    let spaced = no_ext.replace(['.', '_'], " ");
    let year = RE_YEAR.captures(&spaced).map(|c| c[1].to_string());
    let se = RE_SE.captures(&spaced).map(|c| {
        format!(
            "S{:02}E{:02}",
            c[1].parse::<u32>().unwrap_or(0),
            c[2].parse::<u32>().unwrap_or(0)
        )
    });

    let mut cut_idx = spaced.len();
    if let Some(m) = RE_YEAR.find(&spaced)
        && m.start() > 1
    {
        cut_idx = cut_idx.min(m.start());
    }
    if let Some(m) = RE_SE.find(&spaced)
        && m.start() > 1
    {
        cut_idx = cut_idx.min(m.start());
    }
    if let Some(m) = RE_TECH_CUT.find(&spaced)
        && m.start() > 1
    {
        cut_idx = cut_idx.min(m.start());
    }

    let base_title = spaced[..cut_idx]
        .trim_matches(|c: char| c.is_whitespace() || c == '-' || c == '(' || c == '[')
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");

    let clean_title = if base_title.is_empty() {
        trimmed.to_string()
    } else {
        match (&se, &year) {
            (Some(ep), _) => format!("{base_title} · {ep}"),
            (None, Some(y)) => format!("{base_title} ({y})"),
            _ => base_title,
        }
    };

    ParsedRelease {
        raw_name: trimmed.to_string(),
        clean_title,
        year,
        badges,
    }
}

pub fn is_video_filename(name: &str) -> bool {
    let lower = name.to_lowercase();
    matches!(
        lower.rsplit('.').next(),
        Some(
            "mkv"
                | "mp4"
                | "m4v"
                | "avi"
                | "mov"
                | "webm"
                | "ts"
                | "m2ts"
                | "flv"
                | "wmv"
                | "mpg"
                | "mpeg"
        )
    )
}

pub fn is_subtitle_filename(name: &str) -> bool {
    let lower = name.to_lowercase();
    matches!(
        lower.rsplit('.').next(),
        Some("srt" | "ass" | "ssa" | "vtt" | "sub" | "sup" | "idx")
    )
}

pub fn sanitize_filename(name: &str) -> String {
    let cleaned: String = name
        .chars()
        .map(|c| match c {
            ':' | '?' | '*' | '"' | '<' | '>' | '|' | '\\' | '/' => '_',
            c if c.is_control() => '_',
            _ => c,
        })
        .collect();
    let trimmed = cleaned.trim_matches(|c: char| c == '.' || c.is_whitespace());
    let fallback = if trimmed.is_empty() {
        "boxvi_download"
    } else {
        trimmed
    };
    if fallback.len() <= 200 {
        fallback.to_string()
    } else if let Some(dot) = fallback.rfind('.') {
        let ext = &fallback[dot..];
        let keep = 200usize.saturating_sub(ext.len());
        let prefix: String = fallback.chars().take(keep).collect();
        format!("{prefix}{ext}")
    } else {
        fallback.chars().take(200).collect()
    }
}

fn decode_base32_hex(input: &str) -> Option<String> {
    let mut bits: u64 = 0;
    let mut bit_count: u32 = 0;
    let mut out = Vec::with_capacity(20);
    for ch in input.bytes() {
        let val = match ch.to_ascii_uppercase() {
            b'A'..=b'Z' => (ch.to_ascii_uppercase() - b'A') as u64,
            b'2'..=b'7' => (ch - b'2' + 26) as u64,
            _ => return None,
        };
        bits = (bits << 5) | val;
        bit_count += 5;
        while bit_count >= 8 {
            bit_count -= 8;
            out.push(((bits >> bit_count) & 0xff) as u8);
        }
    }
    if out.len() == 20 {
        Some(hex::encode(out))
    } else {
        None
    }
}

pub fn md5_hex(s: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(s.as_bytes());
    hex::encode(hasher.finalize())
}

pub fn parse_user_links(raw_text: &str) -> Vec<ParsedInputItem> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::new();
    for line in raw_text.lines() {
        let t = line.trim();
        if t.is_empty() || !seen.insert(t.to_string()) {
            continue;
        }
        let lower = t.to_lowercase();
        if lower.starts_with("magnet:?") {
            let hash = RE_BTIH_HEX
                .captures(t)
                .map(|c| c[1].to_lowercase())
                .or_else(|| {
                    RE_BTIH_B32
                        .captures(t)
                        .and_then(|c| decode_base32_hex(&c[1]))
                });
            let sha256 = RE_BTMH.captures(t).map(|c| c[1].to_lowercase());
            let dn = RE_DN
                .captures(t)
                .map(|c| {
                    percent_decode_str(&c[1].replace('+', " "))
                        .decode_utf8_lossy()
                        .to_string()
                })
                .unwrap_or_else(|| hash.clone().unwrap_or_else(|| "Magnet Link".into()));
            out.push(ParsedInputItem {
                raw_input: t.to_string(),
                kind: ItemKind::Torrent,
                display_name: dn,
                cache_hash: hash.or_else(|| sha256.clone()),
                sha256_hash: sha256,
                file_count: 1,
                total_bytes: 0,
                is_private: false,
            });
        } else if RE_HEX40.is_match(t) {
            let h = t.to_lowercase();
            out.push(ParsedInputItem {
                raw_input: format!("magnet:?xt=urn:btih:{h}"),
                kind: ItemKind::Torrent,
                display_name: format!("InfoHash {h}"),
                cache_hash: Some(h),
                sha256_hash: None,
                file_count: 1,
                total_bytes: 0,
                is_private: false,
            });
        } else if lower.starts_with("https://") || lower.starts_with("http://") {
            if lower.contains(".nzb") || lower.contains("getnzb") {
                out.push(ParsedInputItem {
                    raw_input: t.to_string(),
                    kind: ItemKind::Usenet,
                    display_name: url::Url::parse(t)
                        .ok()
                        .and_then(|u| {
                            u.path_segments()
                                .and_then(|mut s| s.next_back().map(|v| v.to_string()))
                        })
                        .filter(|s| !s.is_empty())
                        .unwrap_or_else(|| "Usenet NZB Link".into()),
                    cache_hash: Some(md5_hex(t)),
                    sha256_hash: None,
                    file_count: 1,
                    total_bytes: 0,
                    is_private: false,
                });
            } else {
                let clean_url = t.split('?').next().unwrap_or(t).to_lowercase();
                let name = url::Url::parse(t)
                    .ok()
                    .map(|u| {
                        let host = u.host_str().unwrap_or("Web Link");
                        let last = u
                            .path_segments()
                            .and_then(|mut s| s.next_back())
                            .unwrap_or("");
                        if last.is_empty() {
                            host.to_string()
                        } else {
                            format!("{host} / {last}")
                        }
                    })
                    .unwrap_or_else(|| t.to_string());
                out.push(ParsedInputItem {
                    raw_input: t.to_string(),
                    kind: ItemKind::Webdl,
                    display_name: name,
                    cache_hash: Some(md5_hex(&clean_url)),
                    sha256_hash: None,
                    file_count: 1,
                    total_bytes: 0,
                    is_private: false,
                });
            }
        }
    }
    out
}

/// Minimal zero-dependency Bencode parser to compute exact SHA-1 / SHA-256 of the raw `info` dictionary.
pub fn parse_torrent_bytes(data: &[u8], fallback_name: &str) -> ParsedInputItem {
    let mut name = fallback_name.to_string();
    let mut total_bytes: i64 = 0;
    let mut file_count: i32 = 1;
    let mut is_private = false;
    let mut sha1_hex = None;
    let mut sha256_hex = None;

    if let Some((start, end)) = find_bencode_dict_value_span(data, b"info") {
        let info_slice = &data[start..end];
        let mut s1 = Sha1::new();
        s1.update(info_slice);
        sha1_hex = Some(hex::encode(s1.finalize()));

        let mut s2 = Sha256::new();
        s2.update(info_slice);
        sha256_hex = Some(hex::encode(s2.finalize()));

        if let Some(n) = extract_bencode_string(info_slice, b"name") {
            name = n;
        }
        if let Some(p) = extract_bencode_int(info_slice, b"private") {
            is_private = p == 1;
        }
        if let Some(len) = extract_bencode_int(info_slice, b"length") {
            total_bytes = len;
            file_count = 1;
        } else if let Some((fs, fe)) = find_bencode_dict_value_span(info_slice, b"files") {
            let (cnt, tot) = sum_bencode_files(&info_slice[fs..fe]);
            if cnt > 0 {
                file_count = cnt;
                total_bytes = tot;
            }
        }
    }

    ParsedInputItem {
        raw_input: fallback_name.to_string(),
        kind: ItemKind::Torrent,
        display_name: name,
        cache_hash: sha1_hex,
        sha256_hash: sha256_hex,
        file_count,
        total_bytes,
        is_private,
    }
}

pub fn parse_nzb_bytes(data: &[u8], fallback_name: &str) -> ParsedInputItem {
    let text = String::from_utf8_lossy(data);
    let cache_hash = RE_NZB_SEG.captures(&text).map(|c| md5_hex(c[1].trim()));
    ParsedInputItem {
        raw_input: fallback_name.to_string(),
        kind: ItemKind::Usenet,
        display_name: fallback_name.to_string(),
        cache_hash,
        sha256_hash: None,
        file_count: 1,
        total_bytes: 0,
        is_private: false,
    }
}

fn skip_bencode(data: &[u8], mut i: usize) -> Option<usize> {
    if i >= data.len() {
        return None;
    }
    match data[i] {
        b'i' => {
            let end = data[i..].iter().position(|&b| b == b'e')?;
            Some(i + end + 1)
        }
        b'l' => {
            i += 1;
            while i < data.len() && data[i] != b'e' {
                i = skip_bencode(data, i)?;
            }
            if i < data.len() { Some(i + 1) } else { None }
        }
        b'd' => {
            i += 1;
            while i < data.len() && data[i] != b'e' {
                i = skip_bencode(data, i)?; // key
                i = skip_bencode(data, i)?; // val
            }
            if i < data.len() { Some(i + 1) } else { None }
        }
        b'0'..=b'9' => {
            let colon = data[i..].iter().position(|&b| b == b':')?;
            let len: usize = std::str::from_utf8(&data[i..i + colon])
                .ok()?
                .parse()
                .ok()?;
            let next = i + colon + 1 + len;
            if next <= data.len() { Some(next) } else { None }
        }
        _ => None,
    }
}

fn read_bencode_bytes(data: &[u8], i: usize) -> Option<(&[u8], usize)> {
    let colon = data[i..].iter().position(|&b| b == b':')?;
    let len: usize = std::str::from_utf8(&data[i..i + colon])
        .ok()?
        .parse()
        .ok()?;
    let start = i + colon + 1;
    let end = start + len;
    if end <= data.len() {
        Some((&data[start..end], end))
    } else {
        None
    }
}

fn find_bencode_dict_value_span(data: &[u8], target_key: &[u8]) -> Option<(usize, usize)> {
    if data.first() != Some(&b'd') {
        return None;
    }
    let mut i = 1;
    while i < data.len() && data[i] != b'e' {
        let (key, val_start) = read_bencode_bytes(data, i)?;
        let val_end = skip_bencode(data, val_start)?;
        if key == target_key {
            return Some((val_start, val_end));
        }
        i = val_end;
    }
    None
}

fn extract_bencode_string(dict: &[u8], key: &[u8]) -> Option<String> {
    let (s, e) = find_bencode_dict_value_span(dict, key)?;
    let (bytes, _) = read_bencode_bytes(&dict[s..e], 0)?;
    Some(String::from_utf8_lossy(bytes).to_string())
}

fn extract_bencode_int(dict: &[u8], key: &[u8]) -> Option<i64> {
    let (s, e) = find_bencode_dict_value_span(dict, key)?;
    let slice = &dict[s..e];
    if slice.len() >= 3 && slice[0] == b'i' && slice[slice.len() - 1] == b'e' {
        std::str::from_utf8(&slice[1..slice.len() - 1])
            .ok()?
            .parse()
            .ok()
    } else {
        None
    }
}

fn sum_bencode_files(list: &[u8]) -> (i32, i64) {
    if list.first() != Some(&b'l') {
        return (0, 0);
    }
    let mut i = 1;
    let mut count = 0;
    let mut total = 0i64;
    while i < list.len() && list[i] != b'e' {
        let Some(end) = skip_bencode(list, i) else {
            break;
        };
        if let Some(len) = extract_bencode_int(&list[i..end], b"length") {
            count += 1;
            total += len;
        }
        i = end;
    }
    (count, total)
}

/// Strictly inspects a user-provided Watch Addon URL (raw, percent-decoded, and base64 segments)
/// to block accidental leakage of the user's TorBox API key or third-party debrid token params.
pub fn validate_addon_url(raw_url: &str, active_api_key: Option<&str>) -> AddonValidation {
    let trimmed = raw_url.trim();
    if trimmed.is_empty() {
        return AddonValidation {
            ok: false,
            blocked_for_key_leak: false,
            reason: "Please enter an addon URL.".into(),
            normalized_url: String::new(),
            addon_name: None,
        };
    }

    let normalized = if trimmed.starts_with("stremio://") {
        trimmed.replacen("stremio://", "https://", 1)
    } else {
        trimmed.to_string()
    };

    let parsed = match url::Url::parse(&normalized) {
        Ok(u) => u,
        Err(_) => {
            return AddonValidation {
                ok: false,
                blocked_for_key_leak: false,
                reason: "Invalid URL format. Use a valid HTTPS manifest.json link.".into(),
                normalized_url: normalized,
                addon_name: None,
            };
        }
    };

    let host = parsed.host_str().unwrap_or("");
    let is_lan = host.starts_with("192.168.")
        || host.starts_with("10.")
        || host == "localhost"
        || host == "127.0.0.1";
    if parsed.scheme() != "https" && !is_lan {
        return AddonValidation {
            ok: false,
            blocked_for_key_leak: false,
            reason: "Only HTTPS addon URLs are allowed (LAN IP allowed for self-hosted indexers)."
                .into(),
            normalized_url: normalized,
            addon_name: None,
        };
    }

    // Collect decoded forms for anti-leak inspection
    let decoded = percent_decode_str(&normalized)
        .decode_utf8_lossy()
        .to_string();
    let mut inspection_haystack = format!("{normalized}\n{decoded}");
    if let Some(segs) = parsed.path_segments() {
        for seg in segs {
            if seg.len() >= 12 {
                if let Ok(raw) = general_purpose::STANDARD.decode(seg) {
                    inspection_haystack.push('\n');
                    inspection_haystack.push_str(&String::from_utf8_lossy(&raw));
                }
                if let Ok(raw) = general_purpose::URL_SAFE_NO_PAD.decode(seg) {
                    inspection_haystack.push('\n');
                    inspection_haystack.push_str(&String::from_utf8_lossy(&raw));
                }
            }
        }
    }

    let lower_hay = inspection_haystack.to_lowercase();
    if let Some(key) = active_api_key.map(|s| s.trim()).filter(|s| s.len() >= 8)
        && lower_hay.contains(&key.to_lowercase())
    {
        return AddonValidation {
                ok: false,
                blocked_for_key_leak: true,
                reason: "Blocked: This URL contains your TorBox API key! Remove your key from the addon URL so Boxvi can query it safely without exposing your account.".into(),
                normalized_url: normalized,
                addon_name: None,
            };
    }

    if lower_hay.contains("torbox=")
        || lower_hay.contains("tbapikey=")
        || lower_hay.contains("torbox_api_key=")
    {
        return AddonValidation {
            ok: false,
            blocked_for_key_leak: true,
            reason: "Blocked: This addon URL contains an embedded TorBox token parameter. Configure the addon without your TorBox key — Boxvi checks cache directly with TorBox.".into(),
            normalized_url: normalized,
            addon_name: None,
        };
    }

    let final_url = if parsed.path().ends_with("/manifest.json") {
        normalized
    } else if parsed.query().is_some() {
        let mut u = parsed.clone();
        let new_path = format!("{}/manifest.json", u.path().trim_end_matches('/'));
        u.set_path(&new_path);
        u.to_string()
    } else {
        format!("{}/manifest.json", normalized.trim_end_matches('/'))
    };

    AddonValidation {
        ok: true,
        blocked_for_key_leak: false,
        reason: "URL passed safety check.".into(),
        normalized_url: final_url,
        addon_name: Some(host.to_string()),
    }
}

pub fn strip_addon_url_secrets(raw_url: &str) -> String {
    let trimmed = raw_url.trim();
    let no_query = trimmed
        .split('?')
        .next()
        .unwrap_or(trimmed)
        .split('#')
        .next()
        .unwrap_or(trimmed);
    let Some(scheme_end) = no_query.find("://") else {
        return trimmed.to_string();
    };
    let host_start = scheme_end + 3;
    let origin = match no_query[host_start..].find('/') {
        Some(rel) => &no_query[..host_start + rel],
        None => no_query,
    };
    format!("{origin}/manifest.json")
}
