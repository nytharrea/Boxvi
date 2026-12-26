use crate::services::latest_update;
use aws_lc_rs::digest::{digest, Context, SHA256};
use serde_json::Value;
use std::{
    fs::OpenOptions,
    io::{Read, Write},
    time::Duration,
};
const SIGNER: &str = "5438d8279614b72cb452570e8132b8a690e50a2f172be9c99ffe72b3a7907024";
fn hex(data: &[u8]) -> String {
    data.iter().map(|b| format!("{b:02x}")).collect()
}
#[derive(uniffi::Object)]
pub struct Update {
    url: String,
    hash: String,
    size: u64,
    tag: String,
    code: i32,
    package: String,
}
#[uniffi::export]
pub fn check_update(package: String) -> Option<std::sync::Arc<Update>> {
    let tv = match package.as_str() {
        "app.boxvi.android.tv" => true,
        "app.boxvi.android" => false,
        _ => return None,
    };
    let data: Value = serde_json::from_str(&latest_update(tv)).ok()?;
    let size = data["size"].as_u64()?;
    if !(1..=268435456).contains(&size) {
        return None;
    }
    Some(std::sync::Arc::new(Update {
        package,
        size,
        code: data["code"].as_u64()?.try_into().ok()?,
        tag: data["tag"].as_str()?.into(),
        hash: data["hash"].as_str()?.into(),
        url: data["url"].as_str()?.into(),
    }))
}
#[uniffi::export]
impl Update {
    pub fn available(&self, installed: i32) -> bool {
        self.code > installed
    }
    pub fn version(&self) -> String {
        self.tag.clone()
    }
    pub fn download(&self, path: String) -> bool {
        let run = || -> Option<()> {
            let r = crate::services::http_config()
                .max_redirects(5)
                .timeout_global(Some(Duration::from_secs(180)))
                .build()
                .new_agent()
                .get(&self.url)
                .header("User-Agent", "Boxvi-Android")
                .call()
                .ok()?;
            if r.status() != 200 {
                return None;
            }
            let mut input = r.into_body().into_reader();
            let mut file = OpenOptions::new()
                .write(true)
                .truncate(true)
                .open(path)
                .ok()?;
            let mut bytes = vec![0; 65536];
            let mut sha = Context::new(&SHA256);
            let mut total = 0;
            loop {
                let n = input.read(&mut bytes).ok()?;
                if n == 0 {
                    break;
                }
                total += n as u64;
                if total > self.size {
                    return None;
                }
                sha.update(&bytes[..n]);
                file.write_all(&bytes[..n]).ok()?;
            }
            file.sync_all().ok()?;
            (total == self.size && self.hash.eq_ignore_ascii_case(&hex(sha.finish().as_ref())))
                .then_some(())
        };
        run().is_some()
    }
    pub fn verify(
        &self,
        package: String,
        installed: i32,
        code: i32,
        name: String,
        current: Vec<u8>,
        candidate: Vec<u8>,
    ) -> bool {
        self.package == package
            && self.available(installed)
            && self.code == code
            && format!("v{name}") == self.tag
            && current == candidate
            && hex(digest(&SHA256, &candidate).as_ref()) == SIGNER
    }
}
#[test]
fn invalid_update() {
    let u = Update {
        package: "x".into(),
        code: 3,
        tag: "v0.0.3".into(),
        size: 1,
        url: String::new(),
        hash: String::new(),
    };
    assert!(!u.available(3));
    assert!(u.available(2));
    assert!(!u.verify("x".into(), 2, 3, "0.0.3".into(), vec![0], vec![0]));
}
