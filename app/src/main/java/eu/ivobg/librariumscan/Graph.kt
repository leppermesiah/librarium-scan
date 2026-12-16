package eu.ivobg.librariumscan

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.ivobg.librariumscan.core.JsonFileQueueStore
import eu.ivobg.librariumscan.core.LibrariumApi
import eu.ivobg.librariumscan.core.QueueProcessor
import java.io.File
import java.util.concurrent.TimeUnit

object Graph {
    fun processor(ctx: Context, s: Settings) = QueueProcessor(
        LibrariumApi(s.baseUrl, s.token),
        s.libraryId,
        JsonFileQueueStore(File(ctx.filesDir, "queue.json")),
    )

    /** Run the queue as soon as there is a network, retrying with backoff. */
    fun scheduleQueue(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<QueueWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("queue", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

class QueueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val s = SettingsStore(applicationContext).load()
        if (!s.ready) return Result.success()
        return if (Graph.processor(applicationContext, s).processAll()) Result.retry() else Result.success()
    }
}
