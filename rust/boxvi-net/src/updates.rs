use boxvi_domain::{BoxviError, ReleaseStatus};

#[cfg(feature = "update-check")]
const UPDATE_MANIFEST_URL: &str =
    "https://github.com/nytharrea/Boxvi/releases/latest/download/update.json";
#[cfg(feature = "update-check")]
const GITHUB_LATEST_RELEASE_API: &str =
    "https://api.github.com/repos/nytharrea/Boxvi/releases/latest";
#[cfg(feature = "update-check")]
const RELEASES_BASE_URL: &str = "https://github.com/nytharrea/Boxvi/releases";
#[cfg(feature = "update-check")]
const MAX_MANIFEST_BYTES: usize = 256 * 1024;

/// Parses `v?MAJOR.MINOR.PATCH[-(alpha|beta|rc).N]` into a comparable tuple
/// where stable releases always sort higher than pre-releases of the same base version.
#[cfg(any(feature = "update-check", test))]
pub fn parse_semver(raw: &str) -> Option<(u64, u64, u64, u8, u64)> {
    let trimmed = raw.trim().trim_start_matches(['v', 'V']);
    let (core, pre) = match trimmed.split_once('-') {
        Some((c, p)) => (c, Some(p)),
        None => (trimmed, None),
    };
    let mut parts = core.split('.');
    let major = parts.next()?.parse::<u64>().ok()?;
    let minor = parts.next()?.parse::<u64>().ok()?;
    let patch = parts.next()?.parse::<u64>().ok()?;
    if parts.next().is_some() {
        return None;
    }
    let (stage_rank, stage_num) = match pre {
        None => (3u8, 0u64),
        Some(p) => {
            let (label, num_str) = p.split_once('.').unwrap_or((p, "0"));
            let num = num_str.parse::<u64>().unwrap_or(0);
            let rank = match label.to_ascii_lowercase().as_str() {
                "alpha" => 0u8,
                "beta" => 1u8,
                "rc" => 2u8,
                _ => 0u8,
            };
            (rank, num)
        }
    };
    Some((major, minor, patch, stage_rank, stage_num))
}

#[cfg(any(feature = "update-check", test))]
pub fn is_newer_semver(current: &str, latest: &str) -> bool {
    match (parse_semver(current), parse_semver(latest)) {
        (Some(cur), Some(lat)) => lat > cur,
        _ => false,
    }
}

#[cfg(feature = "update-check")]
#[derive(serde::Deserialize)]
struct UpdateManifestJson {
    #[serde(default)]
    latest_version: String,
    #[serde(default)]
    tag: String,
    #[serde(default)]
    release_url: String,
    #[serde(default)]
    published_at: String,
    #[serde(default)]
    changelog: String,
}

#[cfg(feature = "update-check")]
#[derive(serde::Deserialize)]
struct GitHubReleaseApiJson {
    #[serde(default)]
    tag_name: String,
    #[serde(default)]
    html_url: String,
    #[serde(default)]
    published_at: String,
    #[serde(default)]
    body: String,
}

#[cfg(feature = "update-check")]
fn sanitize_release_url(candidate: &str, tag: &str) -> String {
    let trimmed = candidate.trim();
    if trimmed.starts_with(RELEASES_BASE_URL) {
        trimmed.to_string()
    } else if !tag.is_empty() {
        format!("{RELEASES_BASE_URL}/tag/{tag}")
    } else {
        RELEASES_BASE_URL.to_string()
    }
}

#[cfg(feature = "update-check")]
fn build_status(
    current_version: &str,
    latest_version: String,
    tag: String,
    release_url: String,
    published_at: String,
    changelog: String,
) -> ReleaseStatus {
    let clean_current = current_version
        .trim()
        .trim_start_matches(['v', 'V'])
        .to_string();
    let clean_latest = latest_version
        .trim()
        .trim_start_matches(['v', 'V'])
        .to_string();
    let clean_tag = if tag.trim().is_empty() && !clean_latest.is_empty() {
        format!("v{clean_latest}")
    } else {
        tag.trim().to_string()
    };
    let clean_date = published_at
        .trim()
        .split('T')
        .next()
        .unwrap_or("")
        .to_string();
    let available = is_newer_semver(&clean_current, &clean_latest);
    let safe_url = sanitize_release_url(&release_url, &clean_tag);
    ReleaseStatus {
        is_update_available: available,
        current_version: clean_current,
        latest_version: clean_latest,
        tag: clean_tag,
        release_url: safe_url,
        published_at: clean_date,
        changelog: changelog.trim().chars().take(2000).collect(),
    }
}

#[cfg(feature = "update-check")]
pub async fn check_latest_release(current_version: &str) -> Result<ReleaseStatus, BoxviError> {
    use std::time::Duration;

    use reqwest::header::{ACCEPT, USER_AGENT};

    let client = reqwest::Client::builder()
        .https_only(true)
        .timeout(Duration::from_secs(15))
        .redirect(reqwest::redirect::Policy::limited(5))
        .build()
        .map_err(|e| BoxviError::Network {
            message: format!("Could not initialize HTTPS client: {e}"),
        })?;

    // Primary lightweight manifest check (anonymous, zero TorBox credentials)
    let manifest_resp = client
        .get(UPDATE_MANIFEST_URL)
        .header(USER_AGENT, "Boxvi-Android")
        .header(ACCEPT, "application/json")
        .send()
        .await;

    if let Ok(resp) = manifest_resp
        && resp.status().is_success()
    {
        let bytes = resp.bytes().await.map_err(|e| BoxviError::Network {
            message: format!("Failed to read release metadata: {e}"),
        })?;
        if bytes.len() <= MAX_MANIFEST_BYTES
            && let Ok(parsed) = serde_json::from_slice::<UpdateManifestJson>(&bytes)
            && !parsed.latest_version.trim().is_empty()
        {
            return Ok(build_status(
                current_version,
                parsed.latest_version,
                parsed.tag,
                parsed.release_url,
                parsed.published_at,
                parsed.changelog,
            ));
        }
    }

    // Fallback to public GitHub Releases API (e.g. if a manual release omitted update.json)
    let api_resp = client
        .get(GITHUB_LATEST_RELEASE_API)
        .header(USER_AGENT, "Boxvi-Android")
        .header(ACCEPT, "application/vnd.github+json")
        .send()
        .await
        .map_err(|e| BoxviError::Network {
            message: format!("Unable to reach GitHub Releases: {e}"),
        })?;

    let status = api_resp.status();
    if status.as_u16() == 404 {
        return Ok(build_status(
            current_version,
            current_version.to_string(),
            format!("v{}", current_version.trim().trim_start_matches(['v', 'V'])),
            RELEASES_BASE_URL.to_string(),
            String::new(),
            String::new(),
        ));
    }
    if !status.is_success() {
        return Err(BoxviError::Api {
            message: format!("GitHub returned HTTP {}", status.as_u16()),
            code: None,
            status: status.as_u16(),
        });
    }

    let bytes = api_resp.bytes().await.map_err(|e| BoxviError::Network {
        message: format!("Failed to read GitHub response: {e}"),
    })?;
    if bytes.len() > MAX_MANIFEST_BYTES {
        return Err(BoxviError::Validation {
            message: "Release metadata response exceeded safety limit".to_string(),
        });
    }
    let parsed: GitHubReleaseApiJson =
        serde_json::from_slice(&bytes).map_err(|e| BoxviError::Validation {
            message: format!("Invalid release metadata JSON: {e}"),
        })?;

    Ok(build_status(
        current_version,
        parsed.tag_name.clone(),
        parsed.tag_name,
        parsed.html_url,
        parsed.published_at,
        parsed.body,
    ))
}

#[cfg(not(feature = "update-check"))]
pub async fn check_latest_release(current_version: &str) -> Result<ReleaseStatus, BoxviError> {
    let clean = current_version
        .trim()
        .trim_start_matches(['v', 'V'])
        .to_string();
    Ok(ReleaseStatus {
        is_update_available: false,
        current_version: clean,
        latest_version: String::new(),
        tag: String::new(),
        release_url: String::new(),
        published_at: String::new(),
        changelog: String::new(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semver_ordering_handles_stable_and_prereleases() {
        assert!(is_newer_semver("1.0.0", "1.0.1"));
        assert!(is_newer_semver("v1.0.0", "v1.1.0"));
        assert!(is_newer_semver("1.2.0", "1.10.0"));
        assert!(is_newer_semver("1.0.0-alpha.1", "1.0.0-beta.1"));
        assert!(is_newer_semver("1.0.0-rc.2", "1.0.0"));
        assert!(!is_newer_semver("1.0.0", "1.0.0"));
        assert!(!is_newer_semver("1.0.2", "1.0.1"));
        assert!(!is_newer_semver("1.0.0", "1.0.0-rc.9"));
        assert!(!is_newer_semver("1.0.0", "not-a-semver"));
    }
}
