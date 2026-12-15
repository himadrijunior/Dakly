package cfd.invokeil.mail.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.data.repository.OutboxRepository
import cfd.invokeil.mail.data.repository.SyncRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Periodic + expedited delta sync (plan §8.4). */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncRepository: SyncRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val accountId = inputData.getString(KEY_ACCOUNT_ID) ?: return Result.failure()
        val deep = inputData.getBoolean(KEY_DEEP, false)
        val outcome = syncRepository.syncNow(accountId, deep)
        return when (val err = outcome.exceptionOrNull()?.let { normalize(it) }) {
            null -> Result.success()
            is AppError.Unauthorized -> {
                // 401 on the device key → re-auth state; never retry-loop (plan §8.4)
                syncRepository.onUnauthorized(accountId)
                Result.success()
            }
            is AppError.Offline, is AppError.RateLimited -> Result.retry()
            else -> {
                Result.retry()
            }
        }
    }

    companion object {
        const val KEY_ACCOUNT_ID = "accountId"
        const val KEY_DEEP = "deep"
    }
}

/** Body prefetch + offline-depth upkeep, chained after sync / daily. */
@HiltWorker
class UpkeepWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncRepository: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val accountId = inputData.getString(SyncWorker.KEY_ACCOUNT_ID) ?: return Result.failure()
        return syncRepository.upkeep(accountId).fold(
            onSuccess = { Result.success() },
            onFailure = { Result.retry() },
        )
    }
}

/** Outbox pipeline driver: pumps until quiescent (resumable, undo-aware). */
@HiltWorker
class OutboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val outboxRepository: OutboxRepository,
    private val syncRepository: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val accountId = inputData.getString(SyncWorker.KEY_ACCOUNT_ID) ?: return Result.failure()
        var guard = 0
        var progressed = true
        while (progressed && guard++ < 10) {
            progressed = outboxRepository.pump(accountId)
        }
        return Result.success()
    }
}

/** Daily cache hygiene (attachment staging prune). */
@HiltWorker
class CleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val attachmentRepository: cfd.invokeil.mail.data.repository.AttachmentRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        attachmentRepository.freeAttachmentCache()
        return Result.success()
    }
}

/** Schedules per-account background work; call on account add + settings change. */
@Singleton
class SyncScheduler @Inject constructor(
    private val workManager: WorkManager,
) {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodicSync(accountId: String, intervalMinutes: Int) {
        val clamped = intervalMinutes.coerceAtLeast(15) // WorkManager 15-min floor
        val request = PeriodicWorkRequestBuilder<SyncWorker>(clamped.toLong(), TimeUnit.MINUTES)
            .setConstraints(network)
            .setInputData(Data.Builder().putString(SyncWorker.KEY_ACCOUNT_ID, accountId).build())
            .build()
        workManager.enqueueUniquePeriodicWork("sync-$accountId", ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun scheduleDailyUpkeep(accountId: String) {
        val request = PeriodicWorkRequestBuilder<UpkeepWorker>(24, TimeUnit.HOURS)
            .setConstraints(network)
            .setInputData(Data.Builder().putString(SyncWorker.KEY_ACCOUNT_ID, accountId).build())
            .build()
        workManager.enqueueUniquePeriodicWork("upkeep-$accountId", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun scheduleOutboxSafety(accountId: String) {
        val request = PeriodicWorkRequestBuilder<OutboxWorker>(30, TimeUnit.MINUTES)
            .setConstraints(network)
            .setInputData(Data.Builder().putString(SyncWorker.KEY_ACCOUNT_ID, accountId).build())
            .build()
        workManager.enqueueUniquePeriodicWork("outbox-net-$accountId", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Expedited sync (pull-to-refresh, event-source trigger, app open). */
    fun syncNow(accountId: String, deep: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setInputData(
                Data.Builder()
                    .putString(SyncWorker.KEY_ACCOUNT_ID, accountId)
                    .putBoolean(SyncWorker.KEY_DEEP, deep)
                    .build()
            )
            .build()
        workManager.enqueueUniqueWork("sync-now-$accountId", ExistingWorkPolicy.KEEP, request)
    }

    /** Kick the outbox immediately (send pressed / retry tapped / undo expired). */
    fun kickOutbox(accountId: String) {
        val request = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(network)
            .setInputData(Data.Builder().putString(SyncWorker.KEY_ACCOUNT_ID, accountId).build())
            .build()
        workManager.enqueueUniqueWork("outbox-now-$accountId", ExistingWorkPolicy.REPLACE, request)
    }

    fun scheduleDailyCleanup() {
        val request = PeriodicWorkRequestBuilder<CleanupWorker>(24, TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork("cleanup", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancelAllFor(accountId: String) {
        workManager.cancelUniqueWork("sync-$accountId")
        workManager.cancelUniqueWork("sync-now-$accountId")
        workManager.cancelUniqueWork("upkeep-$accountId")
        workManager.cancelUniqueWork("outbox-now-$accountId")
        workManager.cancelUniqueWork("outbox-net-$accountId")
    }
}
