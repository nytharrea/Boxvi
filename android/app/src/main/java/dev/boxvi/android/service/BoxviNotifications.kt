package dev.boxvi.android.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.boxvi.android.MainActivity
import dev.boxvi.android.core.TransferAlert
import dev.boxvi.android.core.TransferAlertKind

/**
 * Thin Android NotificationManager bridge for Rust-generated cloud and device completion alerts.
 * 100% local Android notifications — zero Google FCM or proprietary push SDKs.
 */
object BoxviNotifications {
    private const val CHANNEL_ALERTS = "boxvi_transfer_alerts"

    fun hasPostPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    "Transfer Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when TorBox cloud transfers or device downloads complete"
                }
            )
        }
    }

    fun postTransferAlert(context: Context, alert: TransferAlert) {
        if (!hasPostPermission(context)) return
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val icon = when (alert.kind) {
            TransferAlertKind.COMPLETED -> android.R.drawable.stat_sys_download_done
            TransferAlertKind.FAILED -> android.R.drawable.stat_notify_error
        }
        val pi = PendingIntent.getActivity(
            context,
            alert.key.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(icon)
            .setContentTitle(alert.title)
            .setContentText(alert.detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.detail))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(5100 + (alert.key.hashCode() and 0x0FFF), notif)
    }

    fun postDeviceDownloadDone(context: Context, taskId: String, fileName: String, sizeLabel: String) {
        if (!hasPostPermission(context)) return
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pi = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = if (sizeLabel.isNotBlank()) "$fileName · $sizeLabel" else fileName
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Saved to device")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(6100 + (taskId.hashCode() and 0x0FFF), notif)
    }
}
