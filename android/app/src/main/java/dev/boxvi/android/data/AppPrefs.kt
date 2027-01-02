package dev.boxvi.android.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "boxvi_settings")

@Serializable
data class UserWatchAddon(
    val id: String,
    val name: String,
    val manifestUrl: String,
    val enabled: Boolean = true,
    val description: String = "",
    val supportsCatalog: Boolean = false,
    val supportsMeta: Boolean = false,
    val supportsStream: Boolean = true
)

@Serializable
data class ContinueWatchingEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val posterUrl: String = "",
    val progress: Float = 0.35f,
    val mediaType: String = "movie",
    val imdbId: String = "",
    val itemId: Long = 0L,
    val fileId: Long = 0L
)

data class BoxviPrefsState(
    val palette: String = "default",
    val watchEnabled: Boolean = true,
    val cleanTitles: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val biometricLock: Boolean = false,
    val hideInRecents: Boolean = false,
    val speedLimitMbps: Int = 0, // 0 = Unlimited
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val nightSchedule: Boolean = false,
    val autoVerifyMd5: Boolean = true,
    val maxConcurrent: Int = 2,
    val preferredCdn: String = "Auto",
    val batteryBannerDismissed: Boolean = false,
    val cinemetaEnabled: Boolean = true,
    val userWatchAddons: List<UserWatchAddon> = emptyList(),
    val continueWatching: List<ContinueWatchingEntry> = emptyList(),
    val gofileToken: String = "",
    val pixeldrainToken: String = "",
    val oneFichierToken: String = ""
)

class AppPrefs(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val stateFlow: Flow<BoxviPrefsState> = context.dataStore.data.map { p ->
        val addons = runCatching {
            json.decodeFromString<List<UserWatchAddon>>(p[K_WATCH_ADDONS] ?: "[]")
        }.getOrDefault(emptyList())
        val cw = runCatching {
            json.decodeFromString<List<ContinueWatchingEntry>>(p[K_CONTINUE_WATCHING] ?: "[]")
        }.getOrDefault(emptyList())

        BoxviPrefsState(
            palette = p[K_PALETTE] ?: "default",
            watchEnabled = p[K_WATCH_ENABLED] ?: true,
            cleanTitles = p[K_CLEAN_TITLES] ?: false,
            hapticsEnabled = p[K_HAPTICS] ?: true,
            biometricLock = p[K_BIOMETRIC] ?: false,
            hideInRecents = p[K_HIDE_RECENTS] ?: false,
            speedLimitMbps = p[K_SPEED_LIMIT] ?: 0,
            wifiOnly = p[K_WIFI_ONLY] ?: true,
            chargingOnly = p[K_CHARGING_ONLY] ?: false,
            nightSchedule = p[K_NIGHT_SCHED] ?: false,
            autoVerifyMd5 = p[K_AUTO_MD5] ?: true,
            maxConcurrent = p[K_MAX_CONCURRENT] ?: 2,
            preferredCdn = p[K_CDN] ?: "Auto",
            batteryBannerDismissed = p[K_BAT_DISMISSED] ?: false,
            cinemetaEnabled = p[K_CINEMETA] ?: true,
            userWatchAddons = addons,
            continueWatching = cw,
            gofileToken = p[K_GOFILE_TOK] ?: "",
            pixeldrainToken = p[K_PIXELDRAIN_TOK] ?: "",
            oneFichierToken = p[K_ONEFICHIER_TOK] ?: ""
        )
    }

    suspend fun setPalette(v: String) = context.dataStore.edit { it[K_PALETTE] = v }
    suspend fun setWatchEnabled(v: Boolean) = context.dataStore.edit { it[K_WATCH_ENABLED] = v }
    suspend fun setCleanTitles(v: Boolean) = context.dataStore.edit { it[K_CLEAN_TITLES] = v }
    suspend fun setHaptics(v: Boolean) = context.dataStore.edit { it[K_HAPTICS] = v }
    suspend fun setBiometricLock(v: Boolean) = context.dataStore.edit { it[K_BIOMETRIC] = v }
    suspend fun setHideInRecents(v: Boolean) = context.dataStore.edit { it[K_HIDE_RECENTS] = v }
    suspend fun setSpeedLimit(mbps: Int) = context.dataStore.edit { it[K_SPEED_LIMIT] = mbps }
    suspend fun setWifiOnly(v: Boolean) = context.dataStore.edit { it[K_WIFI_ONLY] = v }
    suspend fun setChargingOnly(v: Boolean) = context.dataStore.edit { it[K_CHARGING_ONLY] = v }
    suspend fun setNightSchedule(v: Boolean) = context.dataStore.edit { it[K_NIGHT_SCHED] = v }
    suspend fun setAutoVerifyMd5(v: Boolean) = context.dataStore.edit { it[K_AUTO_MD5] = v }
    suspend fun setMaxConcurrent(v: Int) = context.dataStore.edit { it[K_MAX_CONCURRENT] = v.coerceIn(1, 3) }
    suspend fun setPreferredCdn(v: String) = context.dataStore.edit { it[K_CDN] = v }
    suspend fun setBatteryBannerDismissed(v: Boolean) = context.dataStore.edit { it[K_BAT_DISMISSED] = v }
    suspend fun setCinemetaEnabled(v: Boolean) = context.dataStore.edit { it[K_CINEMETA] = v }

    suspend fun saveWatchAddons(list: List<UserWatchAddon>) = context.dataStore.edit {
        it[K_WATCH_ADDONS] = json.encodeToString(list)
    }

    suspend fun saveContinueWatching(list: List<ContinueWatchingEntry>) = context.dataStore.edit {
        it[K_CONTINUE_WATCHING] = json.encodeToString(list.take(12))
    }

    suspend fun setCloudToken(provider: String, token: String) = context.dataStore.edit {
        when (provider.lowercase()) {
            "gofile" -> it[K_GOFILE_TOK] = token.trim()
            "pixeldrain" -> it[K_PIXELDRAIN_TOK] = token.trim()
            "1fichier", "onefichier" -> it[K_ONEFICHIER_TOK] = token.trim()
        }
    }

    companion object {
        private val K_PALETTE = stringPreferencesKey("palette")
        private val K_WATCH_ENABLED = booleanPreferencesKey("watch_enabled")
        private val K_CLEAN_TITLES = booleanPreferencesKey("clean_titles")
        private val K_HAPTICS = booleanPreferencesKey("haptics")
        private val K_BIOMETRIC = booleanPreferencesKey("biometric")
        private val K_HIDE_RECENTS = booleanPreferencesKey("hide_recents")
        private val K_SPEED_LIMIT = intPreferencesKey("speed_limit")
        private val K_WIFI_ONLY = booleanPreferencesKey("wifi_only")
        private val K_CHARGING_ONLY = booleanPreferencesKey("charging_only")
        private val K_NIGHT_SCHED = booleanPreferencesKey("night_sched")
        private val K_AUTO_MD5 = booleanPreferencesKey("auto_md5")
        private val K_MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        private val K_CDN = stringPreferencesKey("cdn")
        private val K_BAT_DISMISSED = booleanPreferencesKey("bat_dismissed")
        private val K_CINEMETA = booleanPreferencesKey("cinemeta")
        private val K_WATCH_ADDONS = stringPreferencesKey("watch_addons")
        private val K_CONTINUE_WATCHING = stringPreferencesKey("continue_watching")
        private val K_GOFILE_TOK = stringPreferencesKey("tok_gofile")
        private val K_PIXELDRAIN_TOK = stringPreferencesKey("tok_pixeldrain")
        private val K_ONEFICHIER_TOK = stringPreferencesKey("tok_1fichier")
    }
}
