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
struct Update {
    url: String,
    hash: String,
    size: u64,
    tag: String,
    code: i32,
    package: String,
}
fn check_update(package: String) -> Option<std::sync::Arc<Update>> {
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
impl Update {
    pub fn available(&self, installed: i32) -> bool {
        self.code > installed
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

use std::sync::{Arc, Mutex};

#[derive(Clone, Copy, PartialEq, Debug, uniffi::Enum)]
pub enum UpdateAction {
    Idle,
    Check,
    Permission,
    Download,
}

#[derive(uniffi::Record)]
pub struct UpdateView {
    pub button: String,
    pub message: String,
    pub busy: bool,
}
#[derive(Default, PartialEq)]
enum Phase {
    #[default]
    Ready,
    Checking,
    Downloading,
    Inspecting,
    Verified,
}
#[derive(Default)]
struct UpdateState {
    staged: Option<std::path::PathBuf>,
    pending: Option<Arc<Update>>,
    phase: Phase,
    status: &'static str,
}
impl Drop for UpdateState {
    fn drop(&mut self) {
        if let Some(path) = self.staged.take() {
            let _ = std::fs::remove_file(path);
        }
    }
}
impl UpdateState {
    fn finish(&mut self, status: &'static str) {
        self.phase = Phase::Ready;
        self.status = status;
    }
    fn fail(&mut self) {
        if let Some(path) = self.staged.take() {
            let _ = std::fs::remove_file(path);
        }
        self.pending = None;
        self.finish("Couldn’t check or install this update. Try GitHub Releases.");
    }
    fn checked(&mut self, candidate: Option<Arc<Update>>, installed: i32) {
        match candidate {
            Some(update) if update.available(installed) => {
                self.pending = Some(update);
                self.finish("A new version is available.");
            }
            Some(_) => self.finish("Boxvi is up to date."),
            None => self.fail(),
        }
    }
}

/// Only the Android adapter may inspect package signatures and open the OS installer.
/// A download must pass the digest check before package inspection is accepted.
#[derive(Default, uniffi::Object)]
pub struct UpdateFlow(Mutex<UpdateState>);
impl UpdateFlow {
    fn state(&self) -> std::sync::MutexGuard<'_, UpdateState> {
        self.0.lock().unwrap_or_else(|e| e.into_inner())
    }
}
#[uniffi::export]
impl UpdateFlow {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self::default()
    }
    pub fn view(&self) -> UpdateView {
        let s = self.state();
        UpdateView {
            button: s
                .pending
                .as_ref()
                .map(|u| format!("Update to {}", u.tag))
                .unwrap_or_else(|| "Check for updates".into()),
            message: s.status.into(),
            busy: s.phase != Phase::Ready,
        }
    }
    pub fn begin(&self, allowed: bool) -> UpdateAction {
        let mut s = self.state();
        if s.phase != Phase::Ready {
            return UpdateAction::Idle;
        }
        if s.pending.is_none() {
            s.phase = Phase::Checking;
            s.status = "Checking for updates…";
            UpdateAction::Check
        } else if !allowed {
            s.status = "Allow installation, then return and tap Update again.";
            UpdateAction::Permission
        } else {
            s.phase = Phase::Downloading;
            s.status = "Downloading and verifying…";
            UpdateAction::Download
        }
    }
    pub fn check(&self, package: String, installed: i32) {
        if self.state().phase != Phase::Checking {
            return;
        }
        let candidate = check_update(package);
        let mut s = self.state();
        if s.phase == Phase::Checking {
            s.checked(candidate, installed)
        }
    }
    pub fn stage(&self, cache: String) -> Option<String> {
        if self.state().phase != Phase::Downloading {
            return None;
        }
        let dir = std::path::Path::new(&cache).join("updates");
        let make = || -> Option<String> {
            std::fs::create_dir_all(&dir).ok()?;
            let now = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .ok()?
                .as_nanos();
            let path = dir.join(format!("release-{now}.apk"));
            let file = path.to_str()?.to_owned();
            std::fs::File::create_new(&path).ok()?;
            self.state().staged = Some(path);
            Some(file)
        };
        let Some(path) = make() else {
            self.failed();
            return None;
        };
        self.download(path.clone()).then_some(path)
    }
    fn download(&self, path: String) -> bool {
        let update = {
            let s = self.state();
            if s.phase != Phase::Downloading {
                return false;
            }
            s.pending.clone()
        };
        let ok = update.is_some_and(|u| u.download(path));
        let mut s = self.state();
        if s.phase != Phase::Downloading {
            return false;
        }
        if ok {
            s.phase = Phase::Inspecting
        } else {
            s.fail()
        }
        ok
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
        let mut s = self.state();
        if s.phase != Phase::Inspecting {
            return false;
        }
        let ok = s
            .pending
            .as_ref()
            .is_some_and(|u| u.verify(package, installed, code, name, current, candidate));
        if ok {
            s.phase = Phase::Verified
        } else {
            s.fail()
        }
        ok
    }
    pub fn installer_opened(&self) {
        let mut s = self.state();
        if s.phase == Phase::Verified {
            s.staged = None; // Android needs the URI after this flow closes.
            s.finish("Verified update. Follow the Android instructions.")
        }
    }
    pub fn failed(&self) {
        self.state().fail()
    }
}

#[test]
fn installation_requires_a_verified_download() {
    let flow = UpdateFlow::new();
    assert_eq!(flow.begin(false), UpdateAction::Check);
    assert_eq!(flow.begin(true), UpdateAction::Idle);
    let candidate = Arc::new(Update {
        code: 3,
        tag: "v0.0.3".into(),
        package: "app.boxvi.android".into(),
        size: 1,
        url: String::new(),
        hash: String::new(),
    });
    flow.state().checked(Some(candidate.clone()), 3);
    assert!(!flow.view().busy);
    assert_eq!(flow.begin(true), UpdateAction::Check);
    flow.state().checked(Some(candidate), 2);
    assert_eq!(flow.begin(false), UpdateAction::Permission);
    assert_eq!(flow.begin(true), UpdateAction::Download);
    assert!(!flow.verify(
        "app.boxvi.android".into(),
        2,
        3,
        "0.0.3".into(),
        vec![0],
        vec![0]
    ));
    flow.installer_opened();
    assert!(flow.view().busy);
    flow.state().phase = Phase::Inspecting;
    assert!(!flow.verify(
        "app.boxvi.android".into(),
        2,
        3,
        "0.0.3".into(),
        vec![0],
        vec![0]
    ));
    assert!(!flow.view().busy);
    assert_eq!(flow.begin(true), UpdateAction::Check);
    flow.check("unrecognized".into(), 0);
    assert!(!flow.view().busy);
}

#[test]
fn unsuccessful_updates_release_their_staging_files() {
    // Exercise cleanup without any network request or real signing material.
    let dir = std::env::temp_dir().join(format!("boxvi-stage-test-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let file = dir.join("fixture.apk");
    for fail in [true, false] {
        std::fs::File::create_new(&file).unwrap();
        let flow = UpdateFlow::new();
        flow.state().staged = Some(file.clone());
        if fail {
            flow.failed();
            assert!(!file.exists());
        }
        drop(flow);
        assert!(!file.exists());
    }
    std::fs::remove_dir(dir).unwrap();
}
