use crate::models::{CdnNode, SpeedtestServer};

struct StaticCdnSpec {
    code: &'static str,
    name: &'static str,
    group: &'static str,
    flag: &'static str,
}

/// Official TorBox Hyperdrive CDN catalog matching `torbox.app/settings` 1:1.
const OFFICIAL_CDNS: &[StaticCdnSpec] = &[
    StaticCdnSpec {
        code: "auto",
        name: "Auto",
        group: "Global",
        flag: "⚡",
    },
    StaticCdnSpec {
        code: "ERTH",
        name: "Cloudflare",
        group: "Global",
        flag: "☁️",
    },
    StaticCdnSpec {
        code: "HARE",
        name: "BunnyCDN",
        group: "Global",
        flag: "🐇",
    },
    StaticCdnSpec {
        code: "WNAM",
        name: "US West",
        group: "Americas",
        flag: "🇺🇸",
    },
    StaticCdnSpec {
        code: "ENAM",
        name: "US East",
        group: "Americas",
        flag: "🇺🇸",
    },
    StaticCdnSpec {
        code: "CNAM",
        name: "US Central",
        group: "Americas",
        flag: "🇺🇸",
    },
    StaticCdnSpec {
        code: "SNAM",
        name: "US South",
        group: "Americas",
        flag: "🇺🇸",
    },
    StaticCdnSpec {
        code: "ECAN",
        name: "Canada East",
        group: "Americas",
        flag: "🇨🇦",
    },
    StaticCdnSpec {
        code: "LATM",
        name: "Latin America",
        group: "Americas",
        flag: "🇧🇷",
    },
    StaticCdnSpec {
        code: "WEUR",
        name: "West Europe",
        group: "Europe",
        flag: "🇳🇱",
    },
    StaticCdnSpec {
        code: "CEUR",
        name: "Central Europe",
        group: "Europe",
        flag: "🇫🇷",
    },
    StaticCdnSpec {
        code: "NEUR",
        name: "North Europe",
        group: "Europe",
        flag: "🇬🇧",
    },
    StaticCdnSpec {
        code: "SEUR",
        name: "South Europe",
        group: "Europe",
        flag: "🇵🇹",
    },
    StaticCdnSpec {
        code: "NORD",
        name: "Norway",
        group: "Europe",
        flag: "🇳🇴",
    },
    StaticCdnSpec {
        code: "SLAV",
        name: "Ukraine",
        group: "Europe",
        flag: "🇺🇦",
    },
    StaticCdnSpec {
        code: "APAC",
        name: "Asia Pacific",
        group: "Asia-Pacific & Africa",
        flag: "🇸🇬",
    },
    StaticCdnSpec {
        code: "SOCE",
        name: "South Oceania",
        group: "Asia-Pacific & Africa",
        flag: "🇦🇺",
    },
    StaticCdnSpec {
        code: "INDI",
        name: "India",
        group: "Asia-Pacific & Africa",
        flag: "🇮🇳",
    },
    StaticCdnSpec {
        code: "JAPN",
        name: "Japan",
        group: "Asia-Pacific & Africa",
        flag: "🇯🇵",
    },
    StaticCdnSpec {
        code: "ZAFR",
        name: "South Africa",
        group: "Asia-Pacific & Africa",
        flag: "🇿🇦",
    },
];

pub fn normalize_cdn_code(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.eq_ignore_ascii_case("auto")
        || trimmed.eq_ignore_ascii_case("null")
    {
        return "auto".into();
    }
    for spec in OFFICIAL_CDNS {
        if spec.code.eq_ignore_ascii_case(trimmed) || spec.name.eq_ignore_ascii_case(trimmed) {
            return spec.code.into();
        }
    }
    trimmed.to_ascii_uppercase()
}

pub fn cdn_display_label(code: &str) -> String {
    let norm = normalize_cdn_code(code);
    if norm == "auto" {
        return "Auto".into();
    }
    for spec in OFFICIAL_CDNS {
        if spec.code.eq_ignore_ascii_case(&norm) {
            return format!("{} ({})", spec.name, spec.code);
        }
    }
    norm
}

pub fn cdn_short_label(code: &str) -> String {
    let norm = normalize_cdn_code(code);
    if norm == "auto" {
        return "Auto".into();
    }
    for spec in OFFICIAL_CDNS {
        if spec.code.eq_ignore_ascii_case(&norm) {
            return spec.name.into();
        }
    }
    norm
}

/// Merges the 20-node official TorBox Hyperdrive CDN catalog with live `/v1/api/speedtest`
/// endpoints (preserving `closest: true` and appending any new future TorBox regions).
pub fn merge_cdn_nodes(live_servers: &[SpeedtestServer]) -> Vec<CdnNode> {
    let closest_url = live_servers
        .iter()
        .find(|s| s.closest)
        .or_else(|| live_servers.first())
        .map(|s| s.test_url.clone());

    let mut nodes: Vec<CdnNode> = OFFICIAL_CDNS
        .iter()
        .map(|spec| {
            let matched = if spec.code == "auto" {
                None
            } else {
                live_servers.iter().find(|s| {
                    s.region.eq_ignore_ascii_case(spec.code)
                        || s.id.eq_ignore_ascii_case(spec.code)
                        || s.name
                            .to_ascii_lowercase()
                            .contains(&spec.name.to_ascii_lowercase())
                        || s.name.to_ascii_uppercase().contains(spec.code)
                })
            };
            CdnNode {
                code: spec.code.into(),
                name: spec.name.into(),
                group: spec.group.into(),
                flag: spec.flag.into(),
                closest: matched.map(|s| s.closest).unwrap_or(false),
                test_url: if spec.code == "auto" {
                    closest_url.clone()
                } else {
                    matched.map(|s| s.test_url.clone())
                },
                ping_ms: None,
                speed_mbps: None,
            }
        })
        .collect();

    // Dynamically include any brand-new future TorBox region not in our static table
    for srv in live_servers {
        let code = normalize_cdn_code(&srv.region);
        if code == "auto" {
            continue;
        }
        let exists = nodes.iter().any(|n| n.code.eq_ignore_ascii_case(&code));
        if !exists {
            nodes.push(CdnNode {
                code,
                name: srv.name.clone(),
                group: "Other Regions".into(),
                flag: "🌐".into(),
                closest: srv.closest,
                test_url: Some(srv.test_url.clone()),
                ping_ms: None,
                speed_mbps: None,
            });
        }
    }

    nodes
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn catalog_contains_all_20_official_torbox_nodes() {
        let nodes = merge_cdn_nodes(&[]);
        assert_eq!(nodes.len(), 20);
        assert_eq!(nodes[0].code, "auto");
        assert!(nodes.iter().any(|n| n.code == "ECAN"));
        assert!(nodes.iter().any(|n| n.code == "CEUR"));
        assert!(nodes.iter().any(|n| n.code == "ZAFR"));
    }

    #[test]
    fn live_speedtest_marks_closest_and_future_regions() {
        let live = vec![
            SpeedtestServer {
                id: "ceur".into(),
                name: "Central Europe".into(),
                region: "CEUR".into(),
                test_url: "https://ceur.torbox.app/speedtest".into(),
                closest: true,
            },
            SpeedtestServer {
                id: "mide".into(),
                name: "Middle East".into(),
                region: "MIDE".into(),
                test_url: "https://mide.torbox.app/speedtest".into(),
                closest: false,
            },
        ];
        let nodes = merge_cdn_nodes(&live);
        assert_eq!(nodes.len(), 21);
        let ceur = nodes.iter().find(|n| n.code == "CEUR").unwrap();
        assert!(ceur.closest);
        assert_eq!(
            ceur.test_url.as_deref(),
            Some("https://ceur.torbox.app/speedtest")
        );
        let auto = &nodes[0];
        assert_eq!(
            auto.test_url.as_deref(),
            Some("https://ceur.torbox.app/speedtest")
        );
    }
}
