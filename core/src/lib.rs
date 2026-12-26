#![deny(unsafe_code)]
use serde_json::Value;
use std::{io::Read, time::Duration};
mod flow;
mod presentation;
pub use flow::*;
pub use presentation::*;
mod runtime;
mod services;
mod settings;
mod updater;
pub use runtime::*;

pub use settings::*;
pub use updater::*;
uniffi::setup_scaffolding!();

#[derive(uniffi::Record, Debug, Clone, Default)]
pub struct Entry {
    pub id: i64,
    pub bytes: i64,
    pub speed: i64,
    pub added: String,
    pub protected: bool,
    pub title: String,
    pub source: String,
    pub status: String,
    pub percent: i32,
    pub size: String,
    pub uid: String,
    pub display: String,
    pub episode: String,
    pub category: String,
    pub quality: String,
    pub operation: String,
    pub labels: EntryLabels,
}

#[derive(uniffi::Record, Debug, Clone, Default)]
pub struct Page {
    pub items: Vec<Entry>,
    pub message: String,
    pub more: bool,
}

fn failure(message: &str) -> Page {
    Page {
        items: vec![],
        message: message.into(),
        more: false,
    }
}
fn parse(body: &str) -> Page {
    let invalid = || failure("Couldn’t load your library. Please try again.");
    let Ok(v) = serde_json::from_str::<Value>(body) else {
        return invalid();
    };
    let Some(rows) = v["data"].as_array() else {
        return invalid();
    };
    if v["success"] != true {
        return invalid();
    }
    let items = rows
        .iter()
        .filter_map(|r| {
            let id = r["id"].as_i64().filter(|n| *n >= 0)?;
            let status = r["download_state"]
                .as_str()
                .unwrap_or_default()
                .to_ascii_lowercase();
            let percent =
                (r["progress"].as_f64().unwrap_or_default().clamp(0., 1.) * 100.).round() as i32;
            let size = r["size"].as_i64().unwrap_or_default().max(0);
            let mut entry = Entry {
                id,
                bytes: size,
                speed: r["download_speed"]
                    .as_f64()
                    .unwrap_or_default()
                    .max(0.)
                    .round() as i64,
                added: r["created_at"]
                    .as_str()
                    .unwrap_or("")
                    .chars()
                    .take(10)
                    .collect(),
                protected: r["airlocked"] == true,
                title: r["name"].as_str().unwrap_or("Untitled").into(),
                source: match r["download_type"].as_str() {
                    Some("torrent") => "Torrent",
                    Some("usenet") => "Usenet",
                    Some("webdl") => "Web",
                    _ => return None,
                }
                .into(),
                status: match status.as_str() {
                    "completed" | "cached" | "seeding" => "Ready",
                    s if s == "error" || s == "failed" || s.starts_with("failed (") => "Failed",
                    "paused" => "Paused",
                    _ if r["active"] == true => "Downloading",
                    _ => "Waiting",
                }
                .into(),
                percent,
                size: if size >= 1_000_000_000 {
                    format!("{:.2} GB", size as f64 / 1e9)
                } else {
                    format!("{:.1} MB", size as f64 / 1e6)
                },
                ..Default::default()
            };
            entry.uid = format!("{}:{}", entry.source, entry.id);
            let meta = boxvi_domain::classify(&entry.title, &entry.source);
            entry.display = meta.display;
            entry.episode = meta.episode;
            entry.category = meta.category;
            entry.quality = meta.quality;
            entry.operation = boxvi_domain::control(&entry.source, &entry.status).into();
            entry.labels = EntryLabels::from_entry(&entry);
            Some(entry)
        })
        .collect::<Vec<_>>();
    // A partial page would corrupt offset paging and might route a file to the wrong provider.
    if items.len() != rows.len() {
        return invalid();
    }
    Page {
        items,
        message: String::new(),
        more: rows.len() == 50,
    }
}

fn library(key: String, offset: i32) -> Page {
    let key = zeroize::Zeroizing::new(key);
    let token = key.trim();
    if token.is_empty() || !token.bytes().all(|b| b.is_ascii_graphic()) {
        return failure("Check your TorBox key.");
    }
    let agent = crate::services::http_config()
        .timeout_global(Some(Duration::from_secs(25)))
        .build()
        .new_agent();
    let url = format!(
        "https://api.torbox.app/v1/api/downloads/mylist?limit=50&offset={}&files=false",
        offset.max(0)
    );
    match agent
        .get(&url)
        .header("Authorization", format!("Bearer {token}"))
        .call()
    {
        Ok(r) if r.status() == 200 => {
            let mut body = String::new();
            if r.into_body()
                .into_reader()
                .take(8_000_000)
                .read_to_string(&mut body)
                .is_ok()
            {
                return parse(&body);
            }
        }
        Err(ureq::Error::StatusCode(401 | 403)) => {
            return failure("Check your TorBox key and try again.")
        }
        Err(ureq::Error::StatusCode(429)) => {
            return failure("Please wait a minute before trying again.")
        }
        _ => {}
    }
    failure("Can’t reach TorBox. Check your connection and try again.")
}
#[test]
fn library_response() {
    let p = parse(
        r#"{"success":true,"data":[{"id":1,"name":"A","download_type":"torrent","progress":0.24,"active":true}]}"#,
    );
    assert_eq!(p.items[0].percent, 24);
    assert_eq!(p.items[0].status, "Downloading");
}
#[test]
fn safe_errors() {
    for body in [
        "<html>",
        r#"{"success":false,"error":{"message":"secret"}}"#,
    ] {
        let p = parse(body);
        assert!(!p.message.is_empty() && !p.message.contains("secret"));
    }
    assert!(!library("".into(), 0).message.is_empty());
}

#[test]
fn download_contract() {
    let p = parse(
        r#"{"success":true,"data":[{"id":7,"download_type":"webdl","download_speed":123.6,"download_state":"failed (uploading)"},{"id":7,"download_type":"usenet","download_state":"paused"}]}"#,
    );
    assert_eq!(p.items[0].uid, "Web:7");
    assert_eq!(p.items[0].speed, 124);
    assert_eq!(p.items[0].status, "Failed");
    assert_eq!(p.items[1].operation, "resume");
    for row in [
        r#"{"id":3,"download_type":"unexpected"}"#,
        r#"{"download_type":"torrent"}"#,
    ] {
        let v = format!(r#"{{"success":true,"data":[{row}]}}"#);
        assert!(!parse(&v).message.is_empty());
    }
}
