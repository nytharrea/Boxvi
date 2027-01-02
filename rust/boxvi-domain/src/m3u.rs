use crate::models::M3uEntry;

pub fn build_m3u_playlist(entries: &[M3uEntry]) -> String {
    let mut out = String::from("#EXTM3U\n");
    for entry in entries {
        let url = entry.url.trim();
        if url.is_empty() {
            continue;
        }
        let clean_title: String = entry
            .title
            .chars()
            .map(|c| {
                if matches!(c, '\r' | '\n' | ',') {
                    ' '
                } else {
                    c
                }
            })
            .collect();
        let title = clean_title.trim();
        let label = if title.is_empty() { "Stream" } else { title };
        out.push_str(&format!("#EXTINF:-1,{label}\n{url}\n"));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_clean_m3u() {
        let m3u = build_m3u_playlist(&[M3uEntry {
            title: "Big Buck, Bunny\n4K".into(),
            url: "https://cdn.example/bbb.mkv".into(),
        }]);
        assert!(
            m3u.starts_with(
                "#EXTM3U\n#EXTINF:-1,Big Buck  Bunny 4K\nhttps://cdn.example/bbb.mkv\n"
            )
        );
    }
}
