//! App navigation, work admission and completion. Android schedules blocking work
//! on an I/O dispatcher. Never hold the flow lock across I/O or platform callbacks.
use crate::presentation::*;
use crate::{BoxviApp, Entry, Media};
use std::{collections::HashMap, sync::MutexGuard};

pub(crate) struct Context {
    pub connected: bool,
    pub more: bool,
    pub saving: bool,
    pub settings_loaded: bool,
}

#[derive(Clone, uniffi::Record)]
pub struct Display {
    pub theme: String,
    pub grid: bool,
    pub cinema: bool,
    pub auto: bool,
    pub cloud: bool,
}

impl Default for Display {
    fn default() -> Self {
        Self {
            theme: THEMES[0].into(),
            grid: true,
            cinema: true,
            auto: false,
            cloud: false,
        }
    }
}
impl Display {
    fn theme(&mut self, name: String) {
        if THEMES.contains(&name.as_str()) {
            self.theme = name;
        }
    }
}

#[derive(Clone, uniffi::Record, Default)]
pub struct ViewState {
    pub display: Display,
    pub source: String,
    pub input_label: String,
    pub can_save: bool,
    pub can_disconnect: bool,
    pub show_history: bool,
    pub search_label: String,
    pub can_add: bool,
    pub protect_credentials: bool,
    pub tab: i32,
    pub settings_tab: String,
    pub activity_tab: String,
    pub section: String,
    pub sheet: String,
    pub details: Option<Entry>,
    pub category: String,
    pub sort: String,
    pub active: String,
    pub searching: bool,
    pub query: String,
    pub message: String,
    pub busy: bool,
    pub refreshing: bool,
    pub revision: i64,
    pub can_refresh: bool,
    pub can_go_back: bool,
    pub refresh_delay_ms: Option<i64>,
}
impl ViewState {
    fn initial() -> Self {
        Self {
            source: SOURCES[0].into(),
            settings_tab: SETTINGS[0].into(),
            activity_tab: FEEDS[0].into(),
            category: CATEGORIES[0].into(),
            sort: SORTS[0].into(),
            active: FILTERS[0].into(),
            ..Self::default()
        }
    }
    fn close_search(&mut self) {
        self.query.clear();
        self.searching = false;
    }
    fn navigate(&mut self, index: i32) {
        self.close_search();
        self.section.clear();
        self.sheet.clear();
        self.details = None;
        self.tab = index;
    }
    fn transfers(&mut self, feed: &str) {
        self.navigate(1);
        self.activity_tab = feed.into();
    }
    fn refresh_target(&self) -> bool {
        !(self.tab == 1 && self.activity_tab == "Device")
    }
}

#[derive(uniffi::Enum)]
pub enum UiEvent {
    Navigate {
        index: i32,
    },
    Back,
    Search {
        open: bool,
    },
    Query {
        text: String,
    },
    Section {
        name: String,
    },
    SettingsTab {
        name: String,
    },
    Panel {
        name: String,
    },
    Brand,
    Feed {
        name: String,
    },
    Category {
        name: String,
    },
    Sort {
        name: String,
    },
    Filter {
        name: String,
    },
    ClearFilters,
    Notice {
        text: String,
    },
    Theme {
        name: String,
    },
    Grid {
        enabled: bool,
    },
    Cinema {
        enabled: bool,
    },
    Auto {
        enabled: bool,
    },
    IconResult {
        cloud: bool,
        ok: bool,
    },
    Connect {
        key: Option<String>,
        remember: bool,
    },
    Disconnect,
    Refresh,
    RefreshLibrary,
    Timer,
    More,
    Account,
    Edit {
        key: String,
        input: String,
        checked: bool,
        chosen: Vec<String>,
    },
    Open {
        entry: Entry,
    },
    SelectSource {
        name: String,
    },
    Add {
        link: String,
    },
    Control {
        entry: Entry,
    },
    Posters {
        key: String,
    },
    Play {
        media: Media,
    },
    Toggle {
        media: Media,
    },
    ClearHistory,
    Downloads,
    PickerFailed,
}

enum Job {
    Connect(Option<String>, bool),
    Disconnect,
    Fetch(&'static str),
    Refresh(i32, String),
    More,
    Open(Entry),
    Posters(String),
    Edit(String, String, bool, Vec<String>),
    Add(String, String),
    Control(Entry),
    Play(Media),
}
pub(crate) struct Flow {
    view: ViewState,
    pending: Option<Media>,
    queued: Option<Job>,
}
impl Default for Flow {
    fn default() -> Self {
        Self {
            view: ViewState::initial(),
            pending: None,
            queued: None,
        }
    }
}

impl BoxviApp {
    fn flow(&self) -> MutexGuard<'_, Flow> {
        self.flow.lock().unwrap_or_else(|e| e.into_inner())
    }
    fn automatic(&self, v: &ViewState) -> bool {
        v.display.auto
            && !v.busy
            && self.should_refresh(true, v.tab, v.activity_tab.clone(), !v.sheet.is_empty())
    }
    fn reduce(&self, v: &mut ViewState, event: UiEvent, screen: &Context) -> Option<Job> {
        use UiEvent::*;
        let connected = screen.connected;
        match event {
            Notice { text } => v.message = text,
            Connect { key, remember } if !connected => return Some(Job::Connect(key, remember)),
            Disconnect if !screen.saving => return Some(Job::Disconnect),
            _ if !connected => {}
            Theme { name } => v.display.theme(name),
            Grid { enabled } => v.display.grid = enabled,
            Cinema { enabled } => v.display.cinema = enabled,
            Auto { enabled } => v.display.auto = enabled,
            IconResult { cloud, ok } => {
                if ok {
                    v.display.cloud = cloud
                } else {
                    v.message = "Couldn’t change the icon.".into()
                }
            }
            Brand => {
                return self.reduce(
                    v,
                    Panel {
                        name: "Account".into(),
                    },
                    screen,
                )
            }
            Panel { name } if name.is_empty() || !v.busy => {
                v.details = None;
                v.sheet = match name.as_str() {
                    "License and source code" => "License".into(),
                    _ => name,
                };
                match v.sheet.as_str() {
                    "Add to TorBox" => v.source = SOURCES[0].into(),
                    "Notifications" => return Some(Job::Fetch("news")),
                    "Account" | "TorBox" => return Some(Job::Fetch("account")),
                    _ => {}
                }
            }
            Navigate { index } if (0..TABS.len() as i32).contains(&index) && !v.busy => {
                v.navigate(index);
                if index == 2 && !screen.settings_loaded {
                    return Some(Job::Fetch("account"));
                }
            }
            Back => {
                if v.searching {
                    v.close_search()
                } else if !v.section.is_empty() {
                    v.section.clear()
                } else {
                    v.navigate(0)
                }
            }
            Search { open } => {
                if open {
                    v.searching = true
                } else {
                    v.close_search()
                }
            }
            Query { text } => v.query = text,
            Section { name } => {
                v.close_search();
                v.section = name;
                if !v.section.is_empty() && !screen.settings_loaded {
                    return Some(Job::Fetch("account"));
                }
            }
            SettingsTab { name } if SETTINGS.contains(&name.as_str()) => v.settings_tab = name,
            Category { name } if CATEGORIES.contains(&name.as_str()) => v.category = name,
            Sort { name } if SORTS.contains(&name.as_str()) => {
                v.sort = name;
                v.sheet.clear()
            }
            Filter { name } if FILTERS.contains(&name.as_str()) => v.active = name,
            ClearFilters => {
                v.query.clear();
                v.category = CATEGORIES[0].into();
                v.sort = SORTS[0].into();
                v.sheet.clear()
            }
            Feed { name } if !v.busy && FEEDS.contains(&name.as_str()) => {
                v.activity_tab = name;
                if matches!(v.activity_tab.as_str(), "Cloud" | "RSS") {
                    return Some(Job::Refresh(1, v.activity_tab.clone()));
                }
            }
            Downloads => v.transfers("Device"),
            Toggle { media } => self.toggle(media),
            ClearHistory => {
                self.clear_history();
                v.message = "Viewing history cleared.".into()
            }
            _ if v.busy => {}
            Timer if self.automatic(v) => return Some(Job::Refresh(1, "Transfers".into())),
            Refresh | RefreshLibrary if v.refresh_target() && v.sheet.is_empty() => {
                if matches!(event, RefreshLibrary) {
                    v.navigate(0)
                }
                v.refreshing = true;
                return Some(Job::Refresh(v.tab, v.activity_tab.clone()));
            }
            More if screen.more => return Some(Job::More),
            Account => return Some(Job::Fetch("account")),
            Posters { key } => return Some(Job::Posters(key)),
            Edit {
                key,
                input,
                checked,
                chosen,
            } => return Some(Job::Edit(key, input, checked, chosen)),
            Open { entry } => {
                v.details = Some(entry.clone());
                v.sheet = "Files".into();
                return Some(Job::Open(entry));
            }
            SelectSource { name }
                if v.sheet == "Add to TorBox" && SOURCES.contains(&name.as_str()) =>
            {
                v.source = name
            }
            Add { link } if v.sheet == "Add to TorBox" && !link.trim().is_empty() => {
                return Some(Job::Add(v.source.clone(), link.trim().into()))
            }
            Control { entry } => return Some(Job::Control(entry)),
            Play { media } => return Some(Job::Play(media)),
            _ => {}
        }
        None
    }
}

#[uniffi::export]
impl BoxviApp {
    pub fn restore_display(&self, saved: HashMap<String, String>, cloud: bool) {
        let value = |k: &str, fallback| {
            saved
                .get(k)
                .and_then(|s| s.parse::<bool>().ok())
                .unwrap_or(fallback)
        };
        let mut d = Display {
            grid: value("grid", true),
            cinema: value("cinema", true),
            auto: value("auto", false),
            cloud,
            ..Display::default()
        };
        if let Some(theme) = saved.get("theme") {
            d.theme(theme.clone())
        }
        self.flow().view.display = d;
    }
    pub fn view(&self) -> ViewState {
        let mut v = self.flow().view.clone();
        let ctx = self.flow_context();
        let connected = ctx.connected;
        v.input_label = match v.source.as_str() {
            "Web" => "Web address",
            "Usenet" => "NZB link",
            _ => "Magnet link",
        }
        .into();
        v.can_disconnect = !ctx.saving && !v.busy;
        v.can_save = connected && v.can_disconnect;
        v.show_history = connected && v.display.cinema && v.query.trim().is_empty();
        v.can_add = connected && v.tab == 0;
        v.search_label = match (connected, v.tab) {
            (true, 0) => "Search loaded files",
            (true, 2) => "Search settings",
            _ => "",
        }
        .into();
        v.protect_credentials = !connected
            || matches!(v.sheet.as_str(), "Player & media" | "Add to TorBox")
            || v.sheet.strip_prefix("field/").is_some_and(|key| {
                crate::setting_fields()
                    .iter()
                    .any(|f| f.secret && f.key == key)
            });
        // Opening a sheet must not replace the pull-to-refresh composable and
        // lose its scroll position. The reducer blocks refresh while a sheet is open.
        v.can_refresh = connected && v.refresh_target();
        v.can_go_back = connected && (v.tab != 0 || v.searching || !v.section.is_empty());
        v.refresh_delay_ms = self.automatic(&v).then(|| self.refresh_interval());
        v
    }
    /// A true result grants exactly one background execution. Only local
    /// interactions can proceed during a request. Keys never enter ViewState.
    pub fn dispatch(&self, event: UiEvent) -> bool {
        let mut flow = self.flow();
        if matches!(event, UiEvent::PickerFailed) {
            flow.pending = None;
            flow.view.message = "No file picker is available on this device.".into();
            return false;
        }
        let screen = self.flow_context();
        let v = &mut flow.view;
        let Some(job) = self.reduce(v, event, &screen) else {
            return false;
        };
        if v.busy {
            return false;
        }
        v.busy = true;
        v.message.clear();
        flow.queued = Some(job);
        true
    }
    pub fn execute(&self) {
        let queued = self.flow().queued.take();
        let Some(job) = queued else { return };
        enum Completion {
            Stay,
            SignedOut,
            Added,
            Close,
            Edited,
        }
        use Completion::*;
        let (mut message, then) = match job {
            Job::Connect(key, remember) => (self.connect(key, remember), Stay),
            Job::Disconnect => {
                let result = self.disconnect();
                (
                    result,
                    if self.flow_context().connected {
                        Stay
                    } else {
                        SignedOut
                    },
                )
            }
            Job::Fetch(name) => (self.fetch(name.into()), Stay),
            Job::Refresh(tab, feed) => (self.refresh_view(tab, feed), Stay),
            Job::More => (self.refresh(true), Stay),
            Job::Open(entry) => (self.open(entry), Stay),
            Job::Posters(key) => (self.set_art(key), Close),
            Job::Edit(key, input, checked, chosen) => {
                (self.edit(key, input, checked, chosen), Edited)
            }
            Job::Control(entry) => (self.control(entry), Close),
            Job::Play(media) => (self.play(media), Close),
            Job::Add(source, link) => {
                let result = self.add(source, link);
                (result.message, if result.ok { Added } else { Stay })
            }
        };
        let mut flow = self.flow();
        match then {
            SignedOut => {
                let prev = std::mem::take(&mut *flow);
                flow.view.display = prev.view.display;
                flow.view.revision = prev.view.revision;
            }
            Added => {
                flow.view.transfers("Transfers");
                flow.view.active = "All".into();
            }
            Close | Edited if message.is_empty() => {
                flow.view.sheet.clear();
                flow.view.details = None;
                if matches!(then, Edited) {
                    message = "Settings saved.".into()
                }
            }
            _ => {}
        }
        let v = &mut flow.view;
        v.message = message;
        v.busy = false;
        v.refreshing = false;
        v.revision += 1;
    }
    pub fn execution_failed(&self) {
        let mut flow = self.flow();
        flow.queued = None;
        flow.view.busy = false;
        flow.view.refreshing = false;
        flow.view.message = "Something went wrong. Please try again.".into();
    }
    pub fn prepare_save(&self, media: Media) -> Option<String> {
        let mut flow = self.flow();
        let s = self.flow_context();
        if flow.view.busy || s.saving || !s.connected || flow.pending.is_some() {
            flow.view.message = "Wait for the current transfer to finish.".into();
            return None;
        }
        let name = crate::suggested_name(media.name.clone());
        flow.pending = Some(media);
        Some(name)
    }
    pub fn destination_chosen(&self, available: bool) -> bool {
        let mut flow = self.flow();
        let Some(media) = flow.pending.take() else {
            return false;
        };
        if !available || flow.view.busy || !self.begin_save(media) {
            return false;
        }
        flow.view.transfers("Device");
        true
    }
    pub fn player_event(&self, uid: String, event: PlayerEvent, at: i32, total: i32) {
        let Some(play) = self.current_playback().filter(|p| p.media.uid == uid) else {
            return;
        };
        match event {
            PlayerEvent::Completed => self.progress(play.media, 0, 0),
            PlayerEvent::Error => {
                self.flow().view.message =
                    "Can’t play this file. Save it and try another player.".into()
            }
            _ if total > 0 && at >= 0 => self.progress(play.media, at, total),
            _ => {}
        }
        if event != PlayerEvent::Paused {
            self.close_player()
        }
    }
}

#[derive(PartialEq, uniffi::Enum)]
pub enum PlayerEvent {
    Paused,
    Closed,
    Completed,
    Error,
}
