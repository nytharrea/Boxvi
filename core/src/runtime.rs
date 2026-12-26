use crate::{
    services::{call, poster, FileStream},
    settings::{self, text, Account},
    Entry,
};
use serde_json::{json, Value};
use std::{
    collections::VecDeque,
    sync::{
        atomic::{AtomicBool, AtomicI64, Ordering},
        Mutex, MutexGuard,
    },
};
use zeroize::Zeroizing;

#[derive(Clone, uniffi::Record)]
pub struct Media {
    pub entry: Entry,
    pub file: i64,
    pub name: String,
    pub bytes: i64,
    pub uid: String,
    pub playable: bool,
}
#[derive(Clone, uniffi::Record)]
pub struct Watching {
    pub media: Media,
    pub at: i32,
    pub duration: i32,
}
#[derive(Clone, uniffi::Record)]
pub struct Playback {
    pub media: Media,
    pub url: String,
    pub resume_at: i32,
}
#[derive(Clone, uniffi::Record)]
pub struct Line {
    pub title: String,
    pub subtitle: String,
}
#[derive(Default, Clone, uniffi::Record)]
pub struct Screen {
    pub connected: bool,
    pub more: bool,
    pub total: i32,
    pub remembered: bool,
    pub account: Option<Account>,
    pub files: Vec<Media>,
    pub news: Vec<Line>,
    pub feeds: Vec<Line>,
    pub cloud: Vec<Line>,
    pub watched: Vec<Watching>,
    pub basket: Vec<Media>,
    pub playing: Option<Playback>,
    pub posters: bool,
    pub saving: Option<Media>,
    pub device_message: String,
    pub downloading: i32,
    pub ready: i32,
    pub speed: i64,
}
#[derive(Default)]
struct Session {
    token: Zeroizing<String>,
    art: Zeroizing<String>,
    raw: Value,
    entries: Vec<Entry>,
    screen: Screen,
    cache: VecDeque<(String, Vec<u8>)>,
}
impl Session {
    fn apply(&mut self, page: crate::Page, append: bool) {
        let s = &mut self.screen;
        if !append {
            self.entries.clear()
        }
        self.entries.extend(page.items);
        s.total = self.entries.len() as i32;
        s.more = page.more;
        s.connected = true;
        s.downloading = self
            .entries
            .iter()
            .filter(|e| e.status == "Downloading")
            .count() as i32;
        s.ready = self.entries.iter().filter(|e| e.status == "Ready").count() as i32;
        s.speed = self
            .entries
            .iter()
            .map(|e| e.speed)
            .fold(0i64, i64::saturating_add);
    }
}
#[derive(uniffi::Record)]
pub struct Feedback {
    pub ok: bool,
    pub message: String,
}
type ResultMsg = Result<(), &'static str>;
fn args(e: &Entry) -> Value {
    json!({"id":e.id,"source":e.source})
}
fn lines(data: &Value, kind: &str) -> Vec<Line> {
    let rows = match data {
        Value::Array(rows) => rows.as_slice(),
        Value::Object(_) if kind == "feeds" => std::slice::from_ref(data),
        _ => &[],
    };
    rows.iter()
        .map(|v| {
            let title = text(
                &v[match kind {
                    "news" => "title",
                    "cloud" => "file_name",
                    _ => "name",
                }],
            );
            let subtitle = if kind == "news" {
                text(&v["message"])
            } else {
                [
                    text(&v["integration"]),
                    text(&v["status"]),
                    text(&v["last_checked"]).chars().take(10).collect(),
                ]
                .into_iter()
                .filter(|s| !s.is_empty())
                .collect::<Vec<_>>()
                .join(" · ")
            };
            Line { title, subtitle }
        })
        .collect()
}
#[uniffi::export(callback_interface)]
pub trait FileDestination: Send + Sync {
    fn write(&self, bytes: Vec<u8>) -> bool;
    fn finish(&self) -> bool;
    fn progress(&self, bytes: i64);
}
#[uniffi::export(callback_interface)]
pub trait SecureStorage: Send + Sync {
    fn saved(&self) -> bool;
    fn load(&self, slot: String) -> Option<String>;
    fn store(&self, slot: String, value: String) -> bool;
    fn erase(&self) -> bool;
}

#[derive(uniffi::Object)]
pub struct BoxviApp {
    storage: Box<dyn SecureStorage>,
    inner: Mutex<Session>,
    pub(crate) flow: Mutex<crate::flow::Flow>,
    stop: AtomicBool,
    written: AtomicI64,
}
impl BoxviApp {
    fn state(&self) -> MutexGuard<'_, Session> {
        self.inner.lock().unwrap_or_else(|e| e.into_inner())
    }
    // Keep navigation checks independent of the size of the file list.
    pub(crate) fn flow_context(&self) -> crate::flow::Context {
        let state = self.state();
        let screen = &state.screen;
        crate::flow::Context {
            connected: screen.connected,
            more: screen.more,
            saving: screen.saving.is_some(),
            settings_loaded: screen
                .account
                .as_ref()
                .is_some_and(|a| a.settings.is_some()),
        }
    }
    pub(crate) fn current_playback(&self) -> Option<Playback> {
        self.state().screen.playing.clone()
    }
    fn request(&self, op: &str, args: Value) -> Result<Value, &'static str> {
        let key = self.state().token.clone();
        call(&key, op, &args)
    }
    fn link(&self, f: &Media) -> Result<String, &'static str> {
        let mut a = args(&f.entry);
        a["file"] = json!(f.file);
        Ok(text(&self.request("link", a)?))
    }
    fn transfer(&self, f: &Media, dest: &dyn FileDestination) -> ResultMsg {
        if self.stop.load(Ordering::Acquire) {
            return Err("Stopped.");
        }
        let stream = FileStream::new(self.link(f)?);
        self.copy_file(f, dest, stream)
    }
    fn copy_file(&self, f: &Media, dest: &dyn FileDestination, stream: FileStream) -> ResultMsg {
        const FAILED: &str =
            "Couldn’t finish saving. Check free space and remove any incomplete file.";
        let mut count = 0;
        let mut last = std::time::Instant::now();
        loop {
            if self.stop.load(Ordering::Acquire) {
                return Err("Stopped. Remove the incomplete file before retrying.");
            }
            let bytes = stream.chunk().ok_or(FAILED)?;
            if self.stop.load(Ordering::Acquire) {
                return Err("Stopped. Remove the incomplete file before retrying.");
            }
            if bytes.is_empty() {
                break;
            }
            count += bytes.len() as i64;
            if (f.bytes > 0 && count > f.bytes) || !dest.write(bytes) {
                return Err(FAILED);
            }
            self.written.store(count, Ordering::Release);
            if last.elapsed() >= std::time::Duration::from_millis(250) {
                dest.progress(count);
                last = std::time::Instant::now();
            }
        }
        if count == 0 || (f.bytes > 0 && count != f.bytes) || !dest.finish() {
            return Err(FAILED);
        }
        dest.progress(count);
        Ok(())
    }
}
#[uniffi::export]
impl BoxviApp {
    #[uniffi::constructor]
    pub fn new(storage: Box<dyn SecureStorage>) -> Self {
        let mut session = Session::default();
        session.screen.remembered = storage.saved();
        Self {
            inner: Mutex::new(session),
            flow: Mutex::default(),
            storage,
            stop: AtomicBool::new(false),
            written: AtomicI64::new(0),
        }
    }
    pub fn snapshot(&self) -> Screen {
        self.state().screen.clone()
    }
}
impl BoxviApp {
    pub fn connect(&self, key: Option<String>, remember: bool) -> String {
        if self.state().screen.connected {
            return "Sign out before switching accounts.".into();
        }
        let restore = key.is_none();
        let Some(input) = key.or_else(|| self.storage.load("account".into())) else {
            return "Couldn’t unlock your account. Forget it and reconnect.".into();
        };
        let input = Zeroizing::new(input);
        let key = Zeroizing::new(input.trim().to_owned());
        let page = crate::library(key.to_string(), 0);
        if !page.message.is_empty() {
            return page.message;
        }
        let mut note = String::new();
        let art = if restore {
            self.storage.load("art".into()).unwrap_or_else(|| {
                note = "Couldn’t load the poster key.".into();
                String::new()
            })
        } else {
            if !self.storage.erase() {
                return "Couldn’t clear saved keys. Check device storage.".into();
            }
            if remember && !self.storage.store("account".into(), key.to_string()) {
                note = "Connected for this session. Couldn’t save your key.".into();
            }
            String::new()
        };
        let saved = self.storage.saved();
        let mut state = self.state();
        *state = Session::default();
        state.token = key;
        state.screen.remembered = saved;
        state.screen.posters = !art.is_empty();
        state.art = Zeroizing::new(art);
        state.apply(page, false);
        note
    }
    pub fn disconnect(&self) -> String {
        if self.state().screen.saving.is_some() {
            return "Finish or stop the current download first.".into();
        }
        let erased = self.storage.erase();
        let mut session = Session::default();
        session.screen.remembered = self.storage.saved();
        *self.state() = session;
        self.written.store(0, Ordering::Release);
        if erased {
            String::new()
        } else {
            "Couldn’t remove saved keys. Clear Boxvi storage in Android settings.".into()
        }
    }
    pub fn refresh(&self, append: bool) -> String {
        let (key, offset) = {
            let state = self.state();
            (
                state.token.clone(),
                if append {
                    state.entries.len() as i32
                } else {
                    0
                },
            )
        };
        let page = crate::library(key.to_string(), offset);
        if !page.message.is_empty() {
            return page.message;
        }
        self.state().apply(page, append);
        String::new()
    }
    pub fn refresh_view(&self, tab: i32, feed: String) -> String {
        match (tab, feed.as_str()) {
            (0, _) | (1, "Transfers") => self.refresh(false),
            (1, "RSS") => self.fetch("feeds".into()),
            (1, "Cloud") => self.fetch("cloud".into()),
            (2, _) => self.fetch("account".into()),
            _ => String::new(),
        }
    }
    pub fn should_refresh(&self, foreground: bool, tab: i32, feed: String, modal: bool) -> bool {
        let transfers_visible = !modal && tab == 1 && feed == "Transfers";
        let s = &self.state().screen;
        foreground && transfers_visible && s.connected && s.playing.is_none() && s.total <= 50
    }
    pub fn refresh_interval(&self) -> i64 {
        60000
    }
}
#[uniffi::export]
impl BoxviApp {
    pub fn rows(&self, query: String, category: String, sort: String) -> Vec<Entry> {
        let q = query.trim().to_lowercase();
        let mut rows: Vec<_> = self
            .state()
            .entries
            .iter()
            .filter(|e| {
                (category == "All" || e.category == category)
                    && (sort != "Ready" || e.status == "Ready")
                    && e.title.to_lowercase().contains(&q)
            })
            .cloned()
            .collect();
        match sort.as_str() {
            "Name" => rows.sort_by_cached_key(|e| e.title.to_lowercase()),
            "Size" => rows.sort_by_key(|e| std::cmp::Reverse(e.bytes)),
            _ => {}
        }
        rows
    }
    pub fn transfers(&self, filter: String) -> Vec<Entry> {
        self.state()
            .entries
            .iter()
            .filter(|e| match filter.as_str() {
                "Active" => e.status == "Downloading",
                "Ready" => e.status == "Ready",
                "Other" => !matches!(e.status.as_str(), "Ready" | "Downloading"),
                _ => true,
            })
            .cloned()
            .collect()
    }
}
impl BoxviApp {
    pub fn fetch(&self, kind: String) -> String {
        if !matches!(kind.as_str(), "news" | "cloud" | "feeds" | "account") {
            return "Unknown view".into();
        }
        let data = match self.request(&kind, Value::Null) {
            Ok(v) => v,
            Err(m) => return m.into(),
        };
        let mut state = self.state();
        match kind.as_str() {
            "account" => {
                state.screen.account = Some(settings::account(&data));
                // Preserve only object fields whose unknown keys must survive partial edits.
                state.raw = json!({"dashboard_filter": data["settings"]["dashboard_filter"]})
            }
            "news" => state.screen.news = lines(&data, &kind),
            "cloud" => state.screen.cloud = lines(&data, &kind),
            _ => state.screen.feeds = lines(&data, &kind),
        }
        String::new()
    }
    pub fn edit(&self, key: String, input: String, checked: bool, chosen: Vec<String>) -> String {
        let input = Zeroizing::new(input);
        let Some(patch) = settings::patch(&self.state().raw, &key, &input, checked, &chosen) else {
            return "Check this value.".into();
        };
        if let Err(m) = self.request("settings", patch) {
            return m.into();
        }
        self.fetch("account".into())
    }
    pub fn open(&self, entry: Entry) -> String {
        self.state().screen.files.clear();
        let data = match self.request("files", args(&entry)) {
            Ok(v) => v,
            Err(m) => return m.into(),
        };
        self.state().screen.files = data
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|r| {
                let id = r["id"]
                    .as_i64()
                    .or_else(|| r["id"].as_str()?.parse().ok())?;
                if id < 0 {
                    return None;
                }
                let mut name = text(&r["short_name"]);
                if name.is_empty() {
                    name = text(&r["name"]).rsplit('/').next()?.into()
                }
                if name.is_empty() {
                    name = "File".into()
                }
                Some(Media {
                    entry: entry.clone(),
                    file: id,
                    uid: format!("{}:{id}", entry.uid),
                    playable: boxvi_domain::playable(&name),
                    name,
                    bytes: r["size"].as_i64().unwrap_or(0),
                })
            })
            .collect();
        String::new()
    }
    pub fn add(&self, source: String, link: String) -> Feedback {
        if let Err(m) = self.request("add", json!({"source":source,"link":link})) {
            return Feedback {
                ok: false,
                message: m.into(),
            };
        }
        Feedback {
            ok: true,
            message: if self.refresh(false).is_empty() {
                "Added to TorBox. Refresh to check progress."
            } else {
                "Added to TorBox. Refresh to reload your library."
            }
            .into(),
        }
    }
    pub fn control(&self, entry: Entry) -> String {
        let op = boxvi_domain::control(&entry.source, &entry.status);
        if op.is_empty() {
            return "Unavailable for this transfer.".into();
        }
        if let Err(m) = self.request(op, args(&entry)) {
            return m.into();
        }
        self.refresh(false)
    }
    pub fn toggle(&self, media: Media) {
        let list = &mut self.state().screen.basket;
        if let Some(i) = list.iter().position(|x| x.uid == media.uid) {
            list.remove(i);
        } else {
            list.push(media)
        }
    }
    pub fn play(&self, media: Media) -> String {
        if !media.playable {
            return "Unsupported media.".into();
        }
        let url = match self.link(&media) {
            Ok(url) => url,
            Err(m) => return m.into(),
        };
        let s = &mut self.state().screen;
        let resume_at = s
            .watched
            .iter()
            .find(|w| w.media.uid == media.uid)
            .map(|w| w.at)
            .unwrap_or(0);
        s.playing = Some(Playback {
            media,
            url,
            resume_at,
        });
        String::new()
    }
    pub fn close_player(&self) {
        self.state().screen.playing = None
    }
    pub fn progress(&self, media: Media, at: i32, total: i32) {
        let s = &mut self.state().screen;
        if let Some(play) = s.playing.as_mut().filter(|p| p.media.uid == media.uid) {
            play.resume_at = at.max(0);
        }
        let list = &mut s.watched;
        list.retain(|w| w.media.uid != media.uid);

        if total > 0 && crate::playback_start(at, total).is_some() {
            list.insert(
                0,
                Watching {
                    media,
                    at,
                    duration: total,
                },
            );
            list.truncate(12);
        }
    }
    pub fn clear_history(&self) {
        self.state().screen.watched.clear()
    }
    pub fn set_art(&self, key: String) -> String {
        let input = Zeroizing::new(key);
        let key = Zeroizing::new(input.trim().to_owned());
        if self.state().screen.remembered && !self.storage.store("art".into(), key.to_string()) {
            return "Couldn’t update the saved poster key.".into();
        }
        let mut s = self.state();
        s.screen.posters = !key.is_empty();
        s.art = key;
        s.cache.clear();
        String::new()
    }
}
#[uniffi::export]
impl BoxviApp {
    pub fn artwork(&self, entry: Entry) -> Vec<u8> {
        let id = format!("{}:{}", entry.category, entry.display);
        let key = {
            let s = self.state();
            if s.art.is_empty() || entry.category == "Other" {
                return vec![];
            }
            if let Some((_, data)) = s.cache.iter().find(|(k, _)| k == &id) {
                return data.clone();
            }
            s.art.clone()
        };
        let data = poster(key.to_string(), entry.display, entry.category != "Movies");
        let mut s = self.state();
        if s.art != key {
            return vec![];
        }
        if !data.is_empty() {
            s.cache.push_front((id, data.clone()));
            s.cache.truncate(32)
        }
        data
    }
}
impl BoxviApp {
    pub fn begin_save(&self, media: Media) -> bool {
        let s = &mut self.state().screen;
        if !s.connected || s.saving.is_some() {
            return false;
        }
        self.written.store(0, Ordering::Release);
        self.stop.store(false, Ordering::Release);
        s.saving = Some(media);
        s.device_message = "Saving to your device".into();
        true
    }
}
#[uniffi::export]
impl BoxviApp {
    pub fn cancel_save(&self) {
        self.stop.store(true, Ordering::Release)
    }
    pub fn written(&self) -> i64 {
        self.written.load(Ordering::Acquire)
    }
    pub fn save(&self, dest: Box<dyn FileDestination>) {
        let Some(f) = self.state().screen.saving.clone() else {
            return;
        };
        let result = self.transfer(&f, dest.as_ref());
        let s = &mut self.state().screen;
        s.saving = None;
        s.device_message = match result {
            Ok(()) => {
                s.basket.retain(|x| x.uid != f.uid);
                format!("Saved • {}", f.name)
            }
            Err(m) => m.into(),
        };
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{PlayerEvent, UiEvent::*};
    #[test]
    fn appearance_requires_a_session_but_restores_the_saved_theme() {
        let a = app();
        a.dispatch(Brand);
        assert!(a.view().sheet.is_empty());
        a.dispatch(Panel {
            name: "Appearance".into(),
        });
        assert!(a.view().sheet.is_empty());
        a.dispatch(Theme {
            name: "AMOLED".into(),
        });
        assert_eq!(a.view().display.theme, "Midnight");

        a.state().screen.connected = true;
        a.dispatch(Panel {
            name: "Appearance".into(),
        });
        assert_eq!(a.view().sheet, "Appearance");
        a.dispatch(Theme {
            name: "AMOLED".into(),
        });
        assert_eq!(a.view().display.theme, "AMOLED");
        assert!(a.dispatch(Disconnect));
        a.execute();
        assert!(a.view().sheet.is_empty());
        assert_eq!(a.view().display.theme, "AMOLED");

        let restored = app();
        restored.restore_display([("theme".into(), a.view().display.theme)].into(), false);
        assert_eq!(restored.view().display.theme, "AMOLED");
    }
    #[test]
    fn menu_and_source_policy() {
        let a = app();
        assert!(a.view().protect_credentials);
        a.state().screen.connected = true;
        assert!(!a.view().protect_credentials);
        a.dispatch(Category {
            name: "unknown".into(),
        });
        a.dispatch(Feed {
            name: "invalid".into(),
        });
        assert_eq!(a.view().category, "All");
        assert_eq!(a.view().activity_tab, "Transfers");
        a.dispatch(Panel {
            name: "Add to TorBox".into(),
        });
        assert!(a.view().protect_credentials);
        a.dispatch(SelectSource { name: "Web".into() });
        assert_eq!(a.view().input_label, "Web address");
        assert!(!a.dispatch(Add { link: " ".into() }));
        a.dispatch(Panel {
            name: String::new(),
        });
        a.dispatch(Panel {
            name: "Add to TorBox".into(),
        });
        assert_eq!(a.view().source, "Torrent");
        let saved = crate::display_values(a.view().display);
        assert_eq!(saved.len(), 4);
        assert!(!saved.contains_key("cloud"));
    }
    #[test]
    fn navigation_and_preferences() {
        let a = app();
        a.restore_display(
            [
                ("auto".into(), "true".into()),
                ("grid".into(), "bad".into()),
                ("theme".into(), "bad".into()),
            ]
            .into(),
            true,
        );
        assert_eq!(a.view().display.theme, "Midnight");
        assert!(a.view().display.grid && a.view().display.cloud);
        a.state().screen.connected = true;
        a.dispatch(Navigate { index: 1 });
        assert_eq!(a.view().refresh_delay_ms, Some(60000));
        a.dispatch(Panel {
            name: "Basket".into(),
        });
        assert!(!a.dispatch(Timer));
        assert!(!a.dispatch(Refresh));
        assert!(a.view().can_refresh); // keep the background scroll container mounted
        a.dispatch(Panel {
            name: String::new(),
        });
        assert!(a.dispatch(Timer));
        assert!(!a.dispatch(Refresh));
        assert!(!a.view().refreshing);
        a.execution_failed();
        assert!(a.dispatch(Refresh));
        assert!(a.view().refreshing);
        a.execution_failed();
        a.dispatch(Search { open: true });
        a.dispatch(Query {
            text: "film".into(),
        });
        a.dispatch(Back);
        assert!(!a.view().searching && a.view().query.is_empty());
        a.dispatch(Back);
        assert!(!a.view().can_go_back);
        a.dispatch(Theme {
            name: "Light".into(),
        });
        a.dispatch(Category {
            name: "Anime".into(),
        });
        assert!(a.dispatch(Disconnect));
        a.execute();
        a.execute();
        assert!(!a.snapshot().connected && !a.view().busy);
        assert_eq!(a.view().category, "All");
        assert_eq!(a.view().display.theme, "Light");
    }
    #[test]
    fn picker_is_one_shot() {
        let a = app();
        a.state().screen.connected = true;
        assert!(a.prepare_save(file(1)).is_some());
        assert!(!a.destination_chosen(false));
        assert!(!a.destination_chosen(true));
        a.prepare_save(file(2));
        a.dispatch(PickerFailed);
        assert!(!a.destination_chosen(true));
        a.prepare_save(file(3));
        assert!(a.destination_chosen(true));
        assert!(a.prepare_save(file(4)).is_none());
        assert_eq!(a.snapshot().saving.unwrap().uid, "3");
        assert_eq!(a.view().activity_tab, "Device");
        assert!(!a.view().can_refresh);
    }
    #[test]
    fn player_ignores_dispose_after_completion() {
        let a = app();
        a.state().screen.playing = Some(Playback {
            media: file(1),
            url: String::new(),
            resume_at: 0,
        });
        a.player_event("1".into(), PlayerEvent::Paused, 9000, 20000);
        assert_eq!(a.snapshot().watched.len(), 1);
        a.player_event("2".into(), PlayerEvent::Closed, 0, 0);
        assert!(a.snapshot().playing.is_some());
        a.player_event("1".into(), PlayerEvent::Completed, 0, 0);
        a.player_event("1".into(), PlayerEvent::Paused, 9000, 20000);
        assert!(a.snapshot().watched.is_empty() && a.snapshot().playing.is_none());
    }
    struct Memory(AtomicBool);
    impl SecureStorage for Memory {
        fn saved(&self) -> bool {
            self.0.load(Ordering::Relaxed)
        }
        fn load(&self, _: String) -> Option<String> {
            None
        }
        fn store(&self, _: String, _: String) -> bool {
            self.0.store(true, Ordering::Relaxed);
            true
        }
        fn erase(&self) -> bool {
            self.0.store(false, Ordering::Relaxed);
            true
        }
    }
    fn app() -> BoxviApp {
        BoxviApp::new(Box::new(Memory(AtomicBool::new(true))))
    }
    fn file(id: i64) -> Media {
        Media {
            entry: Entry::default(),
            file: id,
            uid: id.to_string(),
            bytes: 3,
            playable: true,
            name: "Example".into(),
        }
    }
    #[test]
    fn session_reset() {
        let app = app();
        assert!(!app.connect(None, false).is_empty());
        assert!(app.snapshot().remembered);
        app.toggle(file(1));
        app.progress(file(1), 5000, 10000);
        app.set_art("sample".into());
        assert!(app.snapshot().posters);
        assert!(app.disconnect().is_empty());
        let s = app.snapshot();
        assert!(s.basket.is_empty() && s.watched.is_empty() && !s.remembered && !s.posters);
        assert!(app.state().art.is_empty());
    }
    #[test]
    fn file_selection_matches_identity_and_hides_stale_rows() {
        let rows =
            crate::file_choices(vec![file(1), file(2)], vec![file(2)], "Files".into(), false);
        assert!(!rows[0].selected && rows[1].selected);
        assert!(crate::file_choices(vec![file(1)], vec![], "Files".into(), true).is_empty());
        assert!(crate::file_choices(vec![], vec![file(2)], "Basket".into(), true)[0].selected);
    }
    #[test]
    fn history_and_basket() {
        let app = app();
        for n in 0..15 {
            app.progress(file(n), 1000, 9000);
        }
        app.progress(file(8), 2000, 8000);
        assert_eq!(app.snapshot().watched.len(), 12);
        assert_eq!(app.snapshot().watched[0].media.file, 8);
        app.progress(file(8), 7000, 8000);
        assert_eq!(app.snapshot().watched.len(), 11);
        app.toggle(file(1));
        app.toggle(file(1));
        assert!(app.snapshot().basket.is_empty());
    }
    #[test]
    fn filters_and_refresh() {
        let app = app();
        let e = Entry {
            title: "Quiet Harbor".into(),
            category: "Movies".into(),
            status: "Ready".into(),
            bytes: 90,
            ..Default::default()
        };
        let f = Entry {
            title: "Night".into(),
            status: "Downloading".into(),
            bytes: 100,
            speed: 20,
            ..Default::default()
        };
        app.state().apply(
            crate::Page {
                items: vec![e, f.clone()],
                ..Default::default()
            },
            false,
        );
        assert!(
            app.should_refresh(true, 1, "Transfers".into(), false)
                && !app.should_refresh(false, 1, "Transfers".into(), false)
        );
        assert_eq!(
            app.rows("harBor".into(), "Movies".into(), "Ready".into())
                .len(),
            1
        );
        assert_eq!(
            app.rows("".into(), "All".into(), "Size".into())[0].title,
            "Night"
        );
        assert_eq!(app.transfers("Active".into()).len(), 1);
        assert_eq!(app.snapshot().speed, 20);
        app.state().apply(
            crate::Page {
                items: vec![f; 50],
                ..Default::default()
            },
            true,
        );
        assert_eq!(app.snapshot().total, 52);
        assert!(!app.should_refresh(true, 1, "Transfers".into(), false));
    }
    struct Sink(bool);
    impl FileDestination for Sink {
        fn progress(&self, bytes: i64) {
            assert_eq!(bytes, 3)
        }
        fn write(&self, _: Vec<u8>) -> bool {
            self.0
        }
        fn finish(&self) -> bool {
            true
        }
    }
    #[test]
    fn transfer_guards() {
        let app = app();
        assert!(!app.begin_save(file(1)));
        app.state().screen.connected = true;
        assert!(app.begin_save(file(1)));
        assert!(!app.begin_save(file(2)));
        assert!(!app.disconnect().is_empty());
        let copy = |n, ok| app.copy_file(&file(1), &Sink(ok), FileStream::fixture(vec![1; n]));
        assert!(copy(2, true).is_err() && copy(4, true).is_err() && copy(3, false).is_err());
        assert!(copy(3, true).is_ok());
        assert_eq!(app.written(), 3);
        app.cancel_save();
        assert!(copy(3, true).is_err());
        app.save(Box::new(Sink(true)));
        assert!(app.snapshot().saving.is_none());
    }
}

#[uniffi::export]
pub fn suggested_name(name: String) -> String {
    let base: String = name
        .rsplit(['/', '\\'])
        .next()
        .unwrap_or_default()
        .chars()
        .filter(|c| !c.is_control())
        .take(180)
        .collect();
    match base.trim() {
        "" | "." | ".." => "File".into(),
        other => other.into(),
    }
}
#[uniffi::export]
pub fn amount(bytes: i64) -> String {
    let n = bytes.max(0) as f64;
    if n >= 1e9 {
        format!("{:.1} GB", n / 1e9)
    } else {
        format!("{:.1} MB", n / 1e6)
    }
}
#[uniffi::export]
pub fn minutes_left(at: i32, duration: i32) -> i32 {
    ((i64::from(duration.max(0)) - i64::from(at.max(0))).max(0) + 59999).div_euclid(60000) as i32
}
#[uniffi::export]
pub fn progress_percent(at: i64, duration: i64) -> i32 {
    if duration <= 0 {
        return 0;
    }
    (100 * i128::from(at.clamp(0, duration)) / i128::from(duration)) as i32
}
#[test]
fn device_and_feed_contracts() {
    assert_eq!(lines(&json!({"name":"One"}), "feeds")[0].title, "One");
    assert_eq!(lines(&json!([{"name":"Two"}]), "feeds")[0].title, "Two");
    assert!(lines(&Value::Null, "feeds").is_empty());
    assert_eq!(suggested_name(r"dir/subdir\clip.mkv".into()), "clip.mkv");
    assert_eq!(suggested_name("..".into()), "File");
    assert_eq!(progress_percent(1, 0), 0);
    assert_eq!(progress_percent(120, 100), 100);
    assert_eq!(progress_percent(i64::MAX, i64::MAX), 100);
    assert_eq!(progress_percent(3_100_000_000, 8_400_000_000), 36);
    assert_eq!(minutes_left(12000, 72001), 2);
    assert_eq!(amount(1500000000), "1.5 GB");
}
