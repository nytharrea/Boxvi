package dev.boxvi.android.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.boxvi.android.BoxviApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight, F-Droid-clean Android JobScheduler service that checks active TorBox cloud
 * transfers via Rust (`BoxviEngine.checkBackgroundAlerts`) when the app is closed.
 * Automatically cancels itself as soon as no active transfers remain.
 */
class CloudTransferCheckJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        activeJob = scope.launch {
            runCatching {
                val res = BoxviApp.engine.checkBackgroundAlerts()
                res.alerts.forEach { alert ->
                    BoxviNotifications.postTransferAlert(applicationContext, alert)
                }
                if (!res.hasActiveTransfers) {
                    cancel(applicationContext)
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 7412
        private const val PERIOD_MS = 15L * 60L * 1000L

        fun syncSchedule(context: Context, shouldMonitor: Boolean) {
            if (shouldMonitor) schedule(context) else cancel(context)
        }

        fun schedule(context: Context) {
            val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, CloudTransferCheckJobService::class.java)
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(false)
                .build()
            runCatching { js.schedule(info) }
        }

        fun cancel(context: Context) {
            val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            runCatching { js.cancel(JOB_ID) }
        }
    }
}
