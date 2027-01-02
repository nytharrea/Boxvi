package dev.boxvi.android.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.boxvi.android.BoxviApp
import dev.boxvi.android.MainActivity
import dev.boxvi.android.core.formatBytes
import dev.boxvi.android.core.formatSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val notif = buildNotification("Preparing download...", 0, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        startMonitor()
        return START_STICKY
    }

    private fun startMonitor() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val seenActive = mutableSetOf<String>()
            val alertedDone = mutableSetOf<String>()
            while (isActive) {
                val tasks = runCatching { BoxviApp.engine.listDeviceDownloads() }.getOrDefault(emptyList())
                val active = tasks.filter { it.status == "downloading" }
                active.forEach { seenActive.add(it.id) }

                val phoneAlertsOn = runCatching { BoxviApp.engine.loadPrefs().phoneDeviceAlerts }.getOrDefault(true)
                if (phoneAlertsOn) {
                    tasks.filter { it.status == "completed" && seenActive.contains(it.id) && alertedDone.add(it.id) }
                        .forEach { done ->
                            BoxviNotifications.postDeviceDownloadDone(
                                context = applicationContext,
                                taskId = done.id,
                                fileName = done.fileName,
                                sizeLabel = formatBytes(done.totalBytes)
                            )
                        }
                }

                if (active.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
                val totalSpeed = active.sumOf { it.speedBytesSec }
                val totalBytes = active.sumOf { it.totalBytes }.coerceAtLeast(1L)
                val doneBytes = active.sumOf { it.downloadedBytes }
                val pct = ((doneBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                val title = if (active.size == 1) {
                    active.first().fileName
                } else {
                    "${active.size} active downloads"
                }
                nm.notify(NOTIF_ID, buildNotification("$title · ${formatSpeed(totalSpeed)}", pct, false))
                delay(1000)
            }
        }
    }

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Boxvi Downloads")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Active Downloads",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "boxvi_downloads_channel"
        private const val NOTIF_ID = 4201

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
