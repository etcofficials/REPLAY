// EtcCloudSyncWorker.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mochyy.mochymusic.etc.account.EtcEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit

/** one REPLAY Cloud run; WorkManager starts it only with a network, so changes made offline go up when the phone is back online */
class EtcCloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!EtcCloudSync.enabledOnThisPhone(applicationContext)) return Result.success()
        val entry = EntryPointAccessors.fromApplication(applicationContext, EtcEntryPoint::class.java)
        val sync = entry.etcCloudSync()
        val status = sync.sync()
        // the same run keeps this listener's Blends current; each rebuilds only if someone's taste changed
        runCatching { entry.blendRepository().refreshAll() }
        return when (status) {
            is SyncStatus.Failed -> if (runAttemptCount < MaxRetries) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    companion object {
        private const val PeriodicName = "etc_cloud_sync"
        private const val SoonName = "etc_cloud_sync_soon"
        private const val MaxRetries = 5

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        // how often REPLAY Cloud catches up in the background (Settings, Performance & Battery); 0 means only when REPLAY opens or closes
        private const val IntervalKey = "interval_hours"
        val IntervalChoices = listOf(6, 24, 0)
        const val DefaultIntervalHours = 6

        fun intervalHours(context: Context): Int =
            context.getSharedPreferences("etc_cloud", Context.MODE_PRIVATE).getInt(IntervalKey, DefaultIntervalHours)
                .takeIf { it in IntervalChoices } ?: DefaultIntervalHours

        fun setIntervalHours(context: Context, hours: Int) {
            context.getSharedPreferences("etc_cloud", Context.MODE_PRIVATE).edit().putInt(IntervalKey, hours).apply()
            if (EtcCloudSync.enabledOnThisPhone(context)) schedule(context, replace = true)
        }

        /** on the chosen schedule while sync is on, plus a run as soon as there's a network */
        fun schedule(context: Context, replace: Boolean = false) {
            val wm = WorkManager.getInstance(context)
            val hours = intervalHours(context)
            if (hours <= 0) {
                wm.cancelUniqueWork(PeriodicName)
            } else {
                wm.enqueueUniquePeriodicWork(
                    PeriodicName,
                    if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<EtcCloudSyncWorker>(hours.toLong(), TimeUnit.HOURS)
                        .setConstraints(online)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                        .build(),
                )
            }
            soon(context)
        }

        /** a run once the phone is online (app opened, app left, a manual "sync now") */
        fun soon(context: Context) {
            if (!EtcCloudSync.enabledOnThisPhone(context)) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                SoonName,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<EtcCloudSyncWorker>()
                    .setConstraints(online)
                    .setInitialDelay(5, TimeUnit.SECONDS)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).apply {
                cancelUniqueWork(PeriodicName)
                cancelUniqueWork(SoonName)
            }
        }
    }
}
