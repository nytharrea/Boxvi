//! Shared screen data for mobile and TV. Android only renders these choices.
use crate::{amount, Display, Entry};
use std::collections::HashMap;

pub(crate) const TABS: &[&str] = &["Library", "Activity", "Settings"];
pub(crate) const SETTINGS: &[&str] = &["TorBox", "Device"];
pub(crate) const FEEDS: &[&str] = &["Transfers", "Cloud", "RSS", "Device"];
pub(crate) const CATEGORIES: &[&str] = &["All", "Movies", "Series", "Anime", "Other"];
pub(crate) const SORTS: &[&str] = &["Recent", "Name", "Size", "Ready"];
pub(crate) const FILTERS: &[&str] = &["All", "Active", "Ready", "Other"];
pub(crate) const THEMES: &[&str] = &["Midnight", "AMOLED", "Light"];
pub(crate) const SOURCES: &[&str] = &["Torrent", "Web", "Usenet"];

#[derive(uniffi::Record)]
pub struct AppMenu {
    pub tabs: Vec<String>,
    pub settings: Vec<String>,
    pub feeds: Vec<String>,
    pub categories: Vec<String>,
    pub sorts: Vec<String>,
    pub filters: Vec<String>,
    pub themes: Vec<String>,
    pub sources: Vec<String>,
}
#[uniffi::export]
pub fn app_menu() -> AppMenu {
    fn list(values: &[&str]) -> Vec<String> {
        values.iter().map(|v| v.to_string()).collect()
    }
    AppMenu {
        tabs: list(TABS),
        settings: list(SETTINGS),
        feeds: list(FEEDS),
        categories: list(CATEGORIES),
        sorts: list(SORTS),
        filters: list(FILTERS),
        themes: list(THEMES),
        sources: list(SOURCES),
    }
}

#[uniffi::export]
pub fn display_values(p: Display) -> HashMap<String, String> {
    // Launcher icon is read from PackageManager, not from the preference store.
    [
        ("theme".into(), p.theme),
        ("grid".into(), p.grid.to_string()),
        ("auto".into(), p.auto.to_string()),
        ("cinema".into(), p.cinema.to_string()),
    ]
    .into()
}

#[uniffi::export]
pub fn plan_label(expires: String) -> String {
    match expires.get(..10) {
        Some(date) if date.as_bytes()[4] == b'-' && date.as_bytes()[7] == b'-' => {
            format!("Plan ends {date}")
        }
        _ => "Connected".into(),
    }
}

#[derive(uniffi::Record, Default, Debug, Clone)]
pub struct EntryLabels {
    pub subtitle: String,
    pub info: String,
    pub status: String,
    pub details: String,
    pub action: String,
    pub show_progress: bool,
}
impl EntryLabels {
    pub(crate) fn from_entry(e: &Entry) -> Self {
        let mut parts = Vec::new();
        if !e.episode.is_empty() {
            parts.push(e.episode.clone())
        } else if let Some(year) = e
            .added
            .get(..4)
            .filter(|y| y.bytes().all(|b| b.is_ascii_digit()))
        {
            parts.push(year.into())
        }
        parts.push(e.size.clone());
        let show_progress = e.status != "Ready";
        let status = if show_progress {
            parts.push(format!("{}%", e.percent));
            format!("{}  {}%", e.status, e.percent)
        } else {
            e.status.clone()
        };
        let mut info = format!("{} · {}", e.source, e.size);
        let mut details = format!("{info} · {}", e.status);
        if e.protected {
            details.push_str(" · Protected")
        }
        if e.speed > 0 {
            info.push_str(&format!(" · {}/s", amount(e.speed)))
        }
        let action = match e.operation.as_str() {
            "pause" => "Pause transfer",
            "resume" => "Resume transfer",
            "reannounce" => "Find more peers",
            _ => "",
        };
        Self {
            subtitle: parts.join("  ·  "),
            info,
            status,
            details,
            show_progress,
            action: action.into(),
        }
    }
}

#[derive(uniffi::Record)]
pub struct PosterLayout {
    pub palette: i32,
    pub sun_x: f32,
    pub radius: f32,
    // Normalized triples (x,y,alpha), four height profiles, then (x,y,height).
    pub stars: Vec<f32>,
    pub ridges: Vec<f32>,
    pub trees: Vec<f32>,
}
#[uniffi::export]
pub fn poster_layout(title: String) -> PosterLayout {
    // Preserve Android's UTF-16 title hash and existing palette selection.
    let seed = title
        .encode_utf16()
        .fold(0u32, |s, c| s.wrapping_mul(31).wrapping_add(c as u32))
        & 0x7fffffff;
    let mut state = seed;
    let mut sample = || {
        state = state.wrapping_mul(1664525).wrapping_add(1013904223);
        (state >> 8) as f32 / 16777216.0
    };
    let sun_x = 0.32 + sample() * 0.36;
    let radius = 0.12 + sample() * 0.09;
    let stars = (0..68)
        .flat_map(|_| [sample(), sample() * 0.5, sample() * 0.65])
        .collect();
    let mut ridges = Vec::with_capacity(244);
    for layer in 0..4 {
        for i in 0..=60 {
            let peak = (i as f32 / 12.0 + layer as f32 * 2.0 + (seed % 9) as f32)
                .sin()
                .abs();
            ridges.push(0.53 + layer as f32 * 0.085 - peak * 0.14 + sample() * 0.04);
        }
    }
    let trees = (0..90)
        .flat_map(|_| {
            let x = sample();
            [x, 0.77 - 0.14 * (x - 0.5).abs(), sample() * 0.16]
        })
        .collect();
    PosterLayout {
        palette: (seed % 5) as i32,
        sun_x,
        radius,
        stars,
        ridges,
        trees,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn labels_and_posters() {
        let mut e = Entry {
            size: "1 GB".into(),
            added: "2025-09-02".into(),
            status: "Ready".into(),
            ..Default::default()
        };
        assert_eq!(EntryLabels::from_entry(&e).subtitle, "2025  ·  1 GB");
        e.episode = "S01E03".into();
        e.operation = "unknown".into();
        assert_eq!(EntryLabels::from_entry(&e).subtitle, "S01E03  ·  1 GB");
        assert!(EntryLabels::from_entry(&e).action.is_empty());
        let p = poster_layout("Gökyüzü".into());
        assert_eq!(p.ridges, poster_layout("Gökyüzü".into()).ridges);
        assert_eq!(
            (p.stars.len(), p.ridges.len(), p.trees.len()),
            (204, 244, 270)
        );
        assert!(p.ridges.iter().all(|v| (0.0..=1.0).contains(v)));
    }
}

#[derive(uniffi::Record)]
pub struct SettingsPage {
    pub root: bool,
    pub overview: bool,
    pub show_device: bool,
    pub groups: Vec<crate::MenuItem>,
    pub devices: Vec<crate::MenuItem>,
    pub results: Vec<crate::Field>,
}
#[uniffi::export]
pub fn settings_page(section: String, term: String, tab: String) -> SettingsPage {
    let root = section.is_empty();
    let overview = root && term.trim().is_empty();
    let show_device = root && (!overview || tab == "Device");
    let groups = if overview && tab == "TorBox" {
        crate::setting_groups()
    } else {
        vec![]
    };
    let devices = if show_device {
        crate::device_menu(term.clone())
    } else {
        vec![]
    };
    let results = if overview {
        vec![]
    } else {
        crate::find_fields(section, term)
    };
    SettingsPage {
        root,
        overview,
        show_device,
        groups,
        devices,
        results,
    }
}

#[derive(uniffi::Record)]
pub struct FileChoice {
    pub media: crate::Media,
    pub selected: bool,
}
#[uniffi::export]
pub fn file_choices(
    files: Vec<crate::Media>,
    basket: Vec<crate::Media>,
    sheet: String,
    busy: bool,
) -> Vec<FileChoice> {
    if sheet == "Basket" {
        return basket
            .into_iter()
            .map(|media| FileChoice {
                media,
                selected: true,
            })
            .collect();
    }
    if sheet != "Files" || busy {
        return vec![];
    }
    let ids = basket
        .iter()
        .map(|m| m.uid.as_str())
        .collect::<std::collections::HashSet<_>>();
    files
        .into_iter()
        .map(|media| FileChoice {
            selected: ids.contains(media.uid.as_str()),
            media,
        })
        .collect()
}

#[uniffi::export]
pub fn playback_start(position: i32, duration: i32) -> Option<i32> {
    (position > 0 && (duration <= 0 || duration.saturating_sub(position) > 3000))
        .then_some(position)
}
#[test]
fn screen_policy() {
    assert!(settings_page("".into(), "".into(), "Device".into())
        .groups
        .is_empty());
    assert!(settings_page("".into(), "appearance".into(), "TorBox".into()).show_device);
    assert_eq!(playback_start(9000, 10000), None);
    assert_eq!(playback_start(5000, 10000), Some(5000));
}
