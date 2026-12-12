// EtcCloudSyncWorker.kt
// ETC Labs addition. ETC Music is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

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

/** one ETC Cloud run; WorkManager starts it only with a network, so changes made offline go up when the phone is back online */
class EtcCloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!EtcCloudSync.enabledOnThisPhone(applicationContext)) return Result.success()
        val sync = EntryPointAccessors.fromApplication(applicationContext, EtcEntryPoint::class.java).etcCloudSync()
        return when (sync.sync()) {
            is SyncStatus.Failed -> if (runAttemptCount < MaxRetries) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    companion object {
        private const val PeriodicName = "etc_cloud_sync"
        private const val SoonName = "etc_cloud_sync_soon"
        private const val MaxRetries = 5

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** every few hours while sync is on, plus a run as soon as there's a network */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniquePeriodicWork(
                PeriodicName,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<EtcCloudSyncWorker>(6, TimeUnit.HOURS)
                    .setConstraints(online)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build(),
            )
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
