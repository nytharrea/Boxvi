package dev.boxvi.android.data

import android.content.Context
import dev.boxvi.android.core.HomeSnapshot
import dev.boxvi.android.core.LibraryItem
import dev.boxvi.android.core.ServiceStatus
import dev.boxvi.android.core.TorboxNotificationItem
import dev.boxvi.android.core.UserProfile
import dev.boxvi.android.core.clearHomeSnapshot
import dev.boxvi.android.core.loadHomeSnapshot
import dev.boxvi.android.core.saveHomeSnapshot
import java.io.File

/**
 * Rust-backed atomic local disk snapshot (`serde_json`) for instant 0ms Home startup.
 * Zero duplicate Kotlin DTOs; cleared immediately on sign-out.
 */
class HomeCacheStore(context: Context) {
    private val path = File(context.filesDir, "boxvi_home_snapshot_v2.json").absolutePath
    private val legacyFile = File(context.filesDir, "boxvi_home_snapshot_v1.json")

    fun load(): HomeSnapshot? = runCatching {
        loadHomeSnapshot(path)
    }.getOrNull()

    fun save(
        profile: UserProfile?,
        library: List<LibraryItem>,
        notifications: List<TorboxNotificationItem>,
        serviceStatus: ServiceStatus?
    ) {
        runCatching {
            if (legacyFile.exists()) legacyFile.delete()
            saveHomeSnapshot(
                path,
                HomeSnapshot(
                    profile = profile,
                    library = library.take(250),
                    notifications = notifications.take(50),
                    serviceStatus = serviceStatus
                )
            )
        }
    }

    fun clear() {
        runCatching {
            clearHomeSnapshot(path)
            if (legacyFile.exists()) legacyFile.delete()
        }
    }
}
