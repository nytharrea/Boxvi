#![forbid(unsafe_code)]
pub fn playable(name: &str) -> bool {
    name.rsplit_once('.').is_some_and(|(_, ext)| {
        matches!(
            ext.to_ascii_lowercase().as_str(),
            "mp4"
                | "webm"
                | "avi"
                | "mkv"
                | "mov"
                | "m4v"
                | "mp3"
                | "aac"
                | "ogg"
                | "m4a"
                | "flac"
                | "wav"
                | "ts"
        )
    })
}
fn episode(token: &str) -> bool {
    let Some(t) = token.strip_prefix('s') else {
        return false;
    };
    let digits =
        |s: &str, n| !s.is_empty() && s.len() <= n && s.bytes().all(|b| b.is_ascii_digit());
    match t.split_once('e') {
        Some((s, e)) => digits(s, 2) && digits(e, 3),
        None => digits(t, 2),
    }
}
pub struct Metadata {
    pub display: String,
    pub category: String,
    pub episode: String,
    pub quality: String,
}
pub fn classify(title: &str, source: &str) -> Metadata {
    let bare = if playable(title) {
        title.rsplit_once('.').unwrap().0
    } else {
        title
    };
    let clean = bare.replace(['.', '_'], " ");
    let lower = clean.to_ascii_lowercase();
    let parts = lower
        .split(|c: char| !c.is_alphanumeric())
        .filter(|s| !s.is_empty())
        .collect::<Vec<_>>();
    let ep = parts.iter().find(|t| episode(t)).copied().unwrap_or("");
    let quality = |s: &str| matches!(s, "2160p" | "1080p" | "720p" | "480p" | "4k");
    let year = |t: &str| t.parse::<u32>().is_ok_and(|n| (1950..=2099).contains(&n));
    let q = parts.iter().copied().find(|t| quality(t));
    let category = if ["anime", "subsplease", "erai-raws", "horriblesubs"]
        .iter()
        .any(|s| lower.contains(s))
    {
        "Anime"
    } else if !ep.is_empty() || parts.contains(&"season") {
        "Series"
    } else if q.is_some()
        || parts.iter().any(|s| year(s) || *s == "bluray")
        || [".mkv", ".mp4", ".mov", ".avi"]
            .iter()
            .any(|s| title.to_ascii_lowercase().ends_with(s))
    {
        "Movies"
    } else {
        "Other"
    };
    let mut display = Vec::new();
    for word in clean.split_whitespace() {
        let w = word
            .trim_matches(|c: char| !c.is_alphanumeric())
            .to_ascii_lowercase();
        if !display.is_empty()
            && (episode(&w) || quality(&w) || year(&w) || matches!(w.as_str(), "web-dl" | "bluray"))
        {
            break;
        }
        display.push(word)
    }
    Metadata {
        category: category.into(),
        display: if display.is_empty() {
            title.into()
        } else {
            display.join(" ")
        },
        episode: ep.to_ascii_uppercase(),
        quality: match q {
            Some("2160p" | "4k") => "4K",
            Some(v) => v,
            None => source,
        }
        .into(),
    }
}
pub fn control(source: &str, status: &str) -> &'static str {
    match (source, status) {
        ("Torrent", "Downloading") => "reannounce",
        ("Usenet", "Downloading") => "pause",
        ("Usenet" | "Torrent", "Paused") => "resume",
        _ => "",
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn metadata() {
        let m = classify("A.Show_S02E03.2160p.mkv", "Web");
        assert_eq!(
            (
                m.display.as_str(),
                m.episode.as_str(),
                m.category.as_str(),
                m.quality.as_str()
            ),
            ("A Show", "S02E03", "Series", "4K")
        );
        assert_eq!(classify("Örnek (2024).mp4", "Web").display, "Örnek");
        assert_eq!(
            classify("[SubsPlease] Title S01.mkv", "Web").category,
            "Anime"
        );
        assert!(playable("a.MKV"));
        assert!(!playable("a.mkv.exe"));
    }
    #[test]
    fn operations() {
        assert_eq!(control("Web", "Paused"), "");
        assert_eq!(control("Usenet", "Paused"), "resume");
    }
}
