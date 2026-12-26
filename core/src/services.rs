use serde_json::{json, Value};
use std::{io::Read, sync::Mutex, time::Duration};

fn encode(s: &str) -> String {
    s.bytes()
        .map(|b| {
            if b.is_ascii_alphanumeric() || b"-._~".contains(&b) {
                (b as char).to_string()
            } else {
                format!("%{b:02X}")
            }
        })
        .collect()
}
// Use the same TLS provider on every Android ABI, including the updater.
pub(crate) fn http_config() -> ureq::config::ConfigBuilder<ureq::typestate::AgentScope> {
    ureq::Agent::config_builder()
        .https_only(true)
        .max_redirects(0)
}
fn agent() -> ureq::Agent {
    http_config()
        .timeout_global(Some(Duration::from_secs(35)))
        .build()
        .new_agent()
}
fn read(r: ureq::http::Response<ureq::Body>, n: u64) -> Option<Vec<u8>> {
    if !r.status().is_success() {
        return None;
    }
    let mut buf = vec![];
    r.into_body()
        .into_reader()
        .take(n + 1)
        .read_to_end(&mut buf)
        .ok()?;
    (buf.len() <= n as usize).then_some(buf)
}
fn decode(r: ureq::http::Response<ureq::Body>) -> Option<Value> {
    serde_json::from_slice(&read(r, 12_000_000)?).ok()
}
fn https(s: &str) -> bool {
    s.starts_with("https://") && s.len() > 8 && !s.chars().any(char::is_whitespace)
}
fn method(kind: &str) -> Option<(&'static str, &'static str, Option<&'static str>)> {
    match kind {
        "Torrent" => Some(("torrents", "torrent_id", Some("controltorrent"))),
        "Usenet" => Some(("usenet", "usenet_id", Some("controlusenetdownload"))),
        "Web" => Some(("webdl", "web_id", None)),
        _ => None,
    }
}
pub(crate) fn call(key: &str, action: &str, args: &Value) -> Result<Value, &'static str> {
    const INVALID: &str = "Check the details and try again.";
    const FAILED: &str = "TorBox couldn’t complete this request.";
    if key.is_empty() || !key.bytes().all(|c| c.is_ascii_graphic()) {
        return Err(INVALID);
    }
    let (path, id_key, control) =
        method(args["source"].as_str().unwrap_or("Torrent")).ok_or(INVALID)?;
    let id = args["id"].as_u64();
    let client = agent();
    let endpoint = |path: &str| format!("https://api.torbox.app/v1/api/{path}");
    let get = |url: &str| {
        client
            .get(endpoint(url))
            .header("Authorization", format!("Bearer {key}"))
            .call()
    };
    let post = |url: &str| {
        client
            .post(endpoint(url))
            .header("Authorization", format!("Bearer {key}"))
    };
    let send = |verb: &str, url: &str, data: Value| {
        let request = match verb {
            "PUT" => client
                .put(endpoint(url))
                .header("Authorization", format!("Bearer {key}")),
            "POST" => post(url),
            _ => unreachable!("Only POST and PUT carry a JSON body"),
        };
        request
            .header("Content-Type", "application/json")
            .send(data.to_string())
    };
    let response = match action {
        "account" => get("user/me?settings=true"),
        "settings" if args.is_object() && args.as_object().unwrap().len() <= 2 => {
            send("PUT", "user/settings/editsettings", args.clone())
        }
        "news" => get("notifications/mynotifications"),
        "cloud" => get("integration/jobs"),
        "feeds" => get("rss/getfeeds"),
        "files" => get(&format!(
            "{path}/myitem?id={}&files=true",
            id.ok_or(INVALID)?
        )),
        "link" => get(&format!(
            "{path}/requestdl?token={}&{id_key}={}&file_id={}&redirect=false",
            encode(key),
            id.ok_or(INVALID)?,
            args["file"].as_u64().ok_or(INVALID)?
        )),
        "resume" | "pause" | "reannounce"
            if (path == "usenet" && action != "reannounce")
                || (path == "torrents" && action != "pause") =>
        {
            send(
                "POST",
                &format!("{path}/{}", control.ok_or(INVALID)?),
                json!({"operation":action,(id_key):id.ok_or(INVALID)?}),
            )
        }
        "add" => {
            let link = args["link"].as_str().unwrap_or("").trim();
            if link.contains(['\r', '\n']) || link.len() > 16384 {
                return Err(INVALID);
            }
            if path == "torrents" {
                if !link.starts_with("magnet:?") {
                    return Err("Enter a magnet link.");
                }
            } else if !https(link) && !link.starts_with("http://") {
                return Err("Enter a web address.");
            }
            if path == "webdl" {
                post("webdl/createwebdownload").send_form([("link", link)])
            } else {
                let (route, field) = if path == "torrents" {
                    ("torrents/createtorrent", "magnet")
                } else {
                    ("usenet/createusenetdownload", "link")
                };
                let boundary = "BoxviFormBoundary56314";
                post(route).header("Content-Type",format!("multipart/form-data; boundary={boundary}")).send(format!("--{boundary}\r\nContent-Disposition: form-data; name=\"{field}\"\r\n\r\n{link}\r\n--{boundary}--\r\n"))
            }
        }
        _ => return Err(INVALID),
    };
    let res = match response {
        Ok(v) if v.status().is_success() => v,
        Ok(_) => return Err(FAILED),
        Err(ureq::Error::StatusCode(401 | 403)) => return Err("Check your account and plan."),
        Err(ureq::Error::StatusCode(429)) => return Err("Please wait a minute and try again."),
        Err(ureq::Error::StatusCode(_)) => return Err(FAILED),
        Err(_) => return Err("Check your connection and try again."),
    };
    let mut v = decode(res).ok_or(FAILED)?;
    if v["success"] != true {
        return Err(FAILED);
    }
    let mut d = v["data"].take();
    match action {
        "account" => Ok(
            json!({"email":d["email"],"expires":d["premium_expires_at"],"settings":d["settings"]}),
        ),
        "link" if !d.as_str().is_some_and(https) => Err("This file isn’t ready yet."),
        "files" => Ok(d["files"].take()),
        _ => Ok(d),
    }
}
pub(crate) fn poster(api_key: String, title: String, series: bool) -> Vec<u8> {
    let api_key = zeroize::Zeroizing::new(api_key);
    fn load(key: &str, title: &str, series: bool) -> Option<Vec<u8>> {
        if key.is_empty() || !key.bytes().all(|b| b.is_ascii_graphic()) {
            return None;
        }
        let client = agent();
        let search = if series { "tv" } else { "movie" };
        let url = format!(
            "https://api.themoviedb.org/3/search/{search}?query={}",
            encode(title)
        );
        let req = if key.contains('.') {
            client
                .get(&url)
                .header("Authorization", format!("Bearer {key}"))
        } else {
            client.get(&format!("{url}&api_key={}", encode(key)))
        };
        let result = decode(req.call().ok()?)?;
        let path = result["results"][0]["poster_path"].as_str()?;
        if !path.starts_with('/') || path.contains("..") {
            return None;
        }
        read(
            client
                .get(&format!("https://image.tmdb.org/t/p/w342{path}"))
                .call()
                .ok()?,
            1_500_000,
        )
    }
    load(&api_key, &title, series).unwrap_or_default()
}

pub(crate) struct FileStream {
    reader: Mutex<Option<Box<dyn Read + Send>>>,
}

impl FileStream {
    #[cfg(test)]
    pub(crate) fn fixture(bytes: Vec<u8>) -> Self {
        Self {
            reader: Mutex::new(Some(Box::new(std::io::Cursor::new(bytes)))),
        }
    }
    pub fn new(url: String) -> Self {
        let response = if https(&url) {
            http_config()
                .timeout_connect(Some(Duration::from_secs(20)))
                .timeout_per_read(Some(Duration::from_secs(35)))
                .build()
                .new_agent()
                .get(&url)
                .header("Accept-Encoding", "identity")
                .call()
                .ok()
                .filter(|r| r.status() == 200)
        } else {
            None
        };
        Self {
            reader: Mutex::new(
                response.map(|r| Box::new(r.into_body().into_reader()) as Box<dyn Read + Send>),
            ),
        }
    }
    pub fn chunk(&self) -> Option<Vec<u8>> {
        let mut buf = vec![0; 262144];
        let mut guard = self.reader.lock().ok()?;
        let n = guard.as_mut()?.read(&mut buf).ok()?;
        buf.truncate(n);
        Some(buf)
    }
}

#[test]
fn valid_routes() {
    assert_eq!(encode("a&+ ?"), "a%26%2B%20%3F");
    assert_eq!(method("Web").unwrap(), ("webdl", "web_id", None));
    assert!(call("x", "pause", &json!({"source":"Web","id":1})).is_err());
    assert!(call("x", "add", &json!({"link":"url"})).is_err());
    assert!(call("x", "link", &json!({"id":-1})).is_err());
    assert!(call("x", "delete", &json!({})).is_err());
    assert!(FileStream::new("http://example.com".into())
        .chunk()
        .is_none());
}

fn version_code(tag: &str) -> Option<u64> {
    let parts: Vec<_> = tag.strip_prefix('v')?.split('.').collect();
    if parts.len() != 3 {
        return None;
    }
    let mut n = 0;
    for (i, s) in parts.iter().enumerate() {
        let v = s.parse::<u64>().ok()?;
        if v.to_string() != *s || v > if i == 0 { 2100 } else { 999 } {
            return None;
        }
        n = n * 1000 + v;
    }
    (n > 0 && n <= 2100000000).then_some(n)
}

pub(crate) fn latest_update(tv: bool) -> String {
    fn lookup(tv: bool) -> Option<Value> {
        let label = if tv { "TV" } else { "Mobile" };
        let response = agent()
            .get("https://api.github.com/repos/nytharrea/Boxvi/releases/latest")
            .header("User-Agent", "Boxvi-Android")
            .call()
            .ok()?;
        let data: Value = serde_json::from_slice(&read(response, 1048576)?).ok()?;
        if data["draft"] != false || data["prerelease"] != false {
            return None;
        }
        let tag = data["tag_name"].as_str()?;
        let code = version_code(tag)?;
        let name = format!("Boxvi-{tag}-{label}.apk");
        let asset = data["assets"]
            .as_array()?
            .iter()
            .find(|x| x["name"] == name)?;
        let hash = asset["digest"].as_str()?.strip_prefix("sha256:")?;
        if hash.len() != 64 || !hash.bytes().all(|x| x.is_ascii_hexdigit()) {
            return None;
        }
        Some(
            json!({"tag":tag,"code":code,"hash":hash,"size":asset["size"],
            "url":format!("https://github.com/nytharrea/Boxvi/releases/download/{tag}/{name}")}),
        )
    }
    lookup(tv).map(|x| x.to_string()).unwrap_or_default()
}

#[test]
fn update_versions() {
    assert_eq!(version_code("v1.12.3"), Some(1012003));
    for bad in [
        "v1.01.2",
        "v1.2.3-alpha",
        "v0.0.0",
        "v2100.0.1",
        "v1.1000.0",
        "v1.2",
    ] {
        assert_eq!(version_code(bad), None);
    }
}
