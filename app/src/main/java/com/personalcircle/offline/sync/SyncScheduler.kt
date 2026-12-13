package com.personalcircle.offline.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val ONE_TIME_WORK = "personal-circle-wifi-sync-now"
    private const val PERIODIC_WORK = "personal-circle-wifi-sync-periodic"

    fun ensureScheduled(context: Context) = runCatching {
        val config = SyncSettingsStore(context).get()
        if (!config.isConfigured() || !config.wifiAutoSync) return@runCatching
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, periodic)
    }

    /** Coalesces bursts of edits and lets WorkManager wait for unmetered Wi-Fi. */
    fun requestNow(context: Context) = runCatching {
        val config = SyncSettingsStore(context).get()
        if (!config.isConfigured() || !config.wifiAutoSync) return@runCatching
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(2, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(ONE_TIME_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) = runCatching {
        with(WorkManager.getInstance(context.applicationContext)) {
            cancelUniqueWork(ONE_TIME_WORK)
            cancelUniqueWork(PERIODIC_WORK)
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val settings = SyncSettingsStore(applicationContext)
        val config = settings.get()
        if (!config.isConfigured() || !config.wifiAutoSync || !NetworkStatus.isWifi(applicationContext)) {
            return Result.success()
        }
        return runBlocking {
            runCatching { SyncEngine(applicationContext).smartSync() }
                .onSuccess { settings.markSuccess(it.localHash, it.remoteSignature, it.message) }
                .onFailure { settings.markFailure(it.message ?: "自动同步失败") }
            Result.success()
        }
    }
}
