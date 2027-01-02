package dev.boxvi.android

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import dev.boxvi.android.core.BoxviEngine
import dev.boxvi.android.data.AppPrefs
import dev.boxvi.android.data.HomeCacheStore
import dev.boxvi.android.data.SecureVault

class BoxviApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        vault = SecureVault(this)
        prefs = AppPrefs(this)
        cache = HomeCacheStore(this)
        engine = BoxviEngine()
        vault.loadApiKey()?.let { engine.setApiKey(it) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("watch_posters"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    companion object {
        lateinit var instance: BoxviApp
            private set
        lateinit var vault: SecureVault
            private set
        lateinit var prefs: AppPrefs
            private set
        lateinit var cache: HomeCacheStore
            private set
        lateinit var engine: BoxviEngine
            private set
    }
}
