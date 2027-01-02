#![forbid(unsafe_code)]

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::RwLock;

use boxvi_domain::{AlertTrackerState, AppPreferences, BoxviError, HomeSnapshot};
use serde::Serialize;
use serde::de::DeserializeOwned;

const PREFS_FILE: &str = "boxvi_prefs_v1.json";
const SNAPSHOT_FILE: &str = "boxvi_home_snapshot_v2.json";
const ALERTS_FILE: &str = "boxvi_alert_tracker_v1.json";

/// Atomic local JSON disk store shared across foreground UI and background `JobScheduler`.
/// Uses temp-file write + atomic rename so abrupt kills never corrupt state.
pub struct LocalStore {
    root_dir: RwLock<Option<PathBuf>>,
}

impl Default for LocalStore {
    fn default() -> Self {
        Self::new()
    }
}

impl LocalStore {
    pub fn new() -> Self {
        Self {
            root_dir: RwLock::new(None),
        }
    }

    pub fn set_root_dir(&self, dir: impl AsRef<Path>) -> Result<(), BoxviError> {
        let path = dir.as_ref().to_path_buf();
        fs::create_dir_all(&path).map_err(|e| BoxviError::Io {
            message: format!("Cannot initialize local storage directory: {e}"),
        })?;
        if let Ok(mut guard) = self.root_dir.write() {
            *guard = Some(path);
        }
        Ok(())
    }

    fn resolve(&self, file_name: &str) -> Option<PathBuf> {
        self.root_dir
            .read()
            .ok()
            .and_then(|g| g.as_ref().map(|d| d.join(file_name)))
    }

    pub fn load_prefs(&self) -> AppPreferences {
        self.resolve(PREFS_FILE)
            .and_then(|p| read_json_file::<AppPreferences>(&p).ok().flatten())
            .unwrap_or_default()
    }

    pub fn save_prefs(&self, prefs: &AppPreferences) -> Result<(), BoxviError> {
        let Some(path) = self.resolve(PREFS_FILE) else {
            return Ok(());
        };
        write_json_atomic(&path, prefs)
    }

    pub fn load_home_snapshot(&self) -> Option<HomeSnapshot> {
        self.resolve(SNAPSHOT_FILE)
            .and_then(|p| read_json_file::<HomeSnapshot>(&p).ok().flatten())
    }

    pub fn save_home_snapshot(&self, snapshot: &HomeSnapshot) -> Result<(), BoxviError> {
        let Some(path) = self.resolve(SNAPSHOT_FILE) else {
            return Ok(());
        };
        write_json_atomic(&path, snapshot)
    }

    pub fn clear_home_snapshot(&self) {
        if let Some(path) = self.resolve(SNAPSHOT_FILE) {
            remove_file_quiet(&path);
        }
    }

    pub fn load_alert_tracker(&self) -> AlertTrackerState {
        self.resolve(ALERTS_FILE)
            .and_then(|p| read_json_file::<AlertTrackerState>(&p).ok().flatten())
            .unwrap_or_default()
    }

    pub fn save_alert_tracker(&self, state: &AlertTrackerState) -> Result<(), BoxviError> {
        let Some(path) = self.resolve(ALERTS_FILE) else {
            return Ok(());
        };
        write_json_atomic(&path, state)
    }

    /// Wipes session-scoped cached data (home snapshot + alert tracker) on sign-out
    /// while preserving visual preferences (theme, haptics, download rules).
    pub fn wipe_session_data(&self) {
        self.clear_home_snapshot();
        if let Some(path) = self.resolve(ALERTS_FILE) {
            remove_file_quiet(&path);
        }
    }
}

pub fn read_json_file<T: DeserializeOwned>(path: &Path) -> Result<Option<T>, BoxviError> {
    if !path.exists() {
        return Ok(None);
    }
    let bytes = fs::read(path).map_err(|e| BoxviError::Io {
        message: format!("Read error: {e}"),
    })?;
    if bytes.is_empty() {
        return Ok(None);
    }
    match serde_json::from_slice::<T>(&bytes) {
        Ok(val) => Ok(Some(val)),
        Err(_) => {
            remove_file_quiet(path);
            Ok(None)
        }
    }
}

pub fn write_json_atomic<T: Serialize>(path: &Path, value: &T) -> Result<(), BoxviError> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| BoxviError::Io {
            message: format!("Mkdir error: {e}"),
        })?;
    }
    let bytes = serde_json::to_vec(value).map_err(|e| BoxviError::Io {
        message: format!("Serialize error: {e}"),
    })?;
    let tmp = PathBuf::from(format!("{}.tmp", path.to_string_lossy()));
    fs::write(&tmp, &bytes).map_err(|e| BoxviError::Io {
        message: format!("Write error: {e}"),
    })?;
    fs::rename(&tmp, path).map_err(|e| BoxviError::Io {
        message: format!("Rename error: {e}"),
    })?;
    Ok(())
}

pub fn remove_file_quiet(path: &Path) {
    let _ = fs::remove_file(path);
    let tmp = PathBuf::from(format!("{}.tmp", path.to_string_lossy()));
    let _ = fs::remove_file(tmp);
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn roundtrip_prefs_and_session_wipe() {
        let uniq = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("boxvi_storage_test_{uniq}"));
        let store = LocalStore::new();
        store.set_root_dir(&dir).unwrap();

        let mut prefs = store.load_prefs();
        assert_eq!(prefs.palette, "default");
        assert!(prefs.phone_cloud_alerts);
        prefs.palette = "oled".into();
        prefs.phone_cloud_alerts = false;
        store.save_prefs(&prefs).unwrap();

        let loaded = store.load_prefs();
        assert_eq!(loaded.palette, "oled");
        assert!(!loaded.phone_cloud_alerts);

        let snap = HomeSnapshot {
            profile: None,
            library: vec![],
            notifications: vec![],
            service_status: None,
        };
        store.save_home_snapshot(&snap).unwrap();
        assert!(store.load_home_snapshot().is_some());

        store.wipe_session_data();
        assert!(store.load_home_snapshot().is_none());
        assert_eq!(store.load_prefs().palette, "oled");

        let _ = fs::remove_dir_all(&dir);
    }
}
