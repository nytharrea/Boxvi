package dev.boxvi.android.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PersistableBundle
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.File
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
    val value = bytes / 1024.0.pow(exp.toDouble())
    return if (exp == 0) "$bytes B"
    else if (value >= 100.0) String.format(Locale.US, "%.1f %s", value, units[exp])
    else String.format(Locale.US, "%.2f %s", value, units[exp])
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0.0 MB/s"
    val mb = bytesPerSec / 1_000_000.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB/s", mb)
    } else {
        String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1000.0)
    }
}

fun formatDecimal(v: Double, decimals: Int = 1): String =
    String.format(Locale.US, "%.${decimals}f", v)

fun formatEta(seconds: Long): String {
    if (seconds <= 0L) return "—"
    // qBittorrent / TorBox uses 8,640,000s (100 days = 2400h 0m) as its MAX_ETA infinity sentinel
    if (seconds >= 8_640_000L) return "∞"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

enum class DownloadStateTone { ACTIVE, WARN, PAUSED, READY, DANGER }

data class DownloadStateBadge(
    val label: String,
    val tone: DownloadStateTone,
    val isStuckCandidate: Boolean = false
)

fun resolveDownloadStateBadge(
    downloadState: String,
    isActive: Boolean,
    isSeeding: Boolean,
    cached: Boolean
): DownloadStateBadge {
    val raw = downloadState.trim().lowercase(Locale.US)
    if (!isActive) {
        return when {
            isSeeding -> DownloadStateBadge("Seeding", DownloadStateTone.READY)
            cached -> DownloadStateBadge("Ready · Cached", DownloadStateTone.READY)
            else -> DownloadStateBadge("Ready", DownloadStateTone.READY)
        }
    }
    return when {
        raw.contains("pause") -> DownloadStateBadge("Paused", DownloadStateTone.PAUSED)
        raw.contains("fail") || raw.contains("error") || raw.contains("missing") ->
            DownloadStateBadge("Error", DownloadStateTone.DANGER, isStuckCandidate = true)
        raw.contains("check") ->
            DownloadStateBadge("Checking", DownloadStateTone.WARN, isStuckCandidate = true)
        raw.contains("stall") ->
            DownloadStateBadge("Stalled", DownloadStateTone.WARN, isStuckCandidate = true)
        raw.contains("meta") ->
            DownloadStateBadge("Metadata", DownloadStateTone.ACTIVE)
        raw.contains("queue") ->
            DownloadStateBadge("Queued", DownloadStateTone.PAUSED)
        raw.contains("upload") || raw.contains("cach") ->
            DownloadStateBadge("Uploading to CDN", DownloadStateTone.ACTIVE)
        else -> DownloadStateBadge("Downloading", DownloadStateTone.ACTIVE)
    }
}

fun formatAddedAgo(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching {
        val instant = java.time.Instant.parse(iso)
        val mins = java.time.Duration.between(instant, java.time.Instant.now()).toMinutes().coerceAtLeast(0)
        when {
            mins < 60 -> "${mins}m ago"
            mins < 1440 -> "${mins / 60}h ago"
            else -> "${mins / 1440}d ago"
        }
    }.getOrDefault("")
}

fun smartWrapName(raw: String): String =
    raw.replace(".", ".\u200B")
        .replace("_", "_\u200B")
        .replace("-", "-\u200B")

fun daysUntilIso(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val instant = java.time.Instant.parse(iso)
        val diffDays = java.time.Duration.between(java.time.Instant.now(), instant).toDays()
        when {
            diffDays > 1 -> "${diffDays}d left"
            diffDays == 1L -> "1d left"
            diffDays == 0L -> "< 24h"
            else -> "Expired"
        }
    }.getOrNull()
}

fun copyToClipboard(context: Context, label: String, text: String, sensitive: Boolean = false) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
}

fun readClipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val item = cm.primaryClip?.getItemAt(0) ?: return null
    return item.coerceToText(context)?.toString()?.trim()?.ifEmpty { null }
}

fun openCustomTab(context: Context, url: String) {
    runCatching {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url))
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/**
 * Launches Android's native system chooser for external video players (mpvRx, VLC, MX, Nova, etc.)
 * with clean title metadata — no redundant Playback selector needed inside Settings.
 */
fun launchExternalVideoPlayer(context: Context, urlOrPath: String, title: String) {
    val isHttp = urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")
    val uri = if (isHttp) {
        Uri.parse(urlOrPath)
    } else {
        val file = File(urlOrPath)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "video/*")
        putExtra("title", title)
        putExtra(Intent.EXTRA_TITLE, title)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!isHttp) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Play with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun launchM3uPlaylist(context: Context, entries: List<Pair<String, String>>) {
    if (entries.isEmpty()) return
    val m3u = buildString {
        appendLine("#EXTM3U")
        for ((title, url) in entries) {
            appendLine("#EXTINF:-1,$title")
            appendLine(url)
        }
    }
    val file = File(context.cacheDir, "boxvi_playlist_${System.currentTimeMillis()}.m3u")
    file.writeText(m3u, Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "audio/x-mpegurl")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open Playlist").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun shareLocalFile(context: Context, path: String) {
    val file = File(path)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "*/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun shareText(context: Context, text: String, title: String = "Share") {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun getBoxviDownloadDir(context: Context): File {
    val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: File(context.filesDir, "Downloads")
    val dir = File(base, "Boxvi")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

fun getAvailableStorageBytes(context: Context): Long = runCatching {
    val dir = getBoxviDownloadDir(context)
    StatFs(dir.absolutePath).availableBytes
}.getOrDefault(0L)

fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    pm.isIgnoringBatteryOptimizations(context.packageName)
}.getOrDefault(true)

fun openBatteryOptimizationDialog(context: Context) {
    runCatching {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) 0xFF0A0C10.toInt() else 0xFFFFFFFF.toInt())
        }
    }
    bmp
}.getOrNull()
