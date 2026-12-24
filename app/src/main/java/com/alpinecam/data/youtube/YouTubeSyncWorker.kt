package com.alpinecam.data.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alpinecam.AlpineCamApp
import com.alpinecam.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Status för YouTube-synken av ett pass, för passvyn. */
sealed interface YouTubeSyncStatus {
    data object Idle : YouTubeSyncStatus
    /**
     * Köad och väntar på nät, eller på wifi om [wifiOnly]. [error] är felet från det senaste försöket,
     * om det misslyckades och ska göras om.
     */
    data class Waiting(val wifiOnly: Boolean, val error: String?) : YouTubeSyncStatus
    data class Running(val progress: YouTubeProgress?) : YouTubeSyncStatus
    data class Done(val uploaded: Int, val errors: List<String>) : YouTubeSyncStatus
    data class Failed(val message: String, val needsLogin: Boolean) : YouTubeSyncStatus
}

/**
 * Laddar upp ett pass klipp till YouTube i bakgrunden, som förgrundstjänst med en notis så att
 * långa uppladdningar inte stoppas. Avbryts den (tappat nät, telefonen startas om) fortsätter den
 * senare där den slutade.
 */
class YouTubeSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION, -1)
        val repo = (applicationContext as AlpineCamApp).container.youtube
        repo.setRetryError(sessionId, null)
        runCatching { setForeground(foregroundInfo(null)) }
        return try {
            val r = repo.syncSession(sessionId) { p ->
                setProgress(workDataOf(KEY_INDEX to p.clipIndex, KEY_COUNT to p.clipCount, KEY_PERCENT to p.percent))
                runCatching { setForeground(foregroundInfo(p)) }
            }
            Result.success(workDataOf(KEY_UPLOADED to r.uploaded, KEY_ERRORS to r.errors.toTypedArray()))
        } catch (e: YouTubeConsentNeeded) {
            Result.failure(workDataOf(KEY_MESSAGE to e.message, KEY_NEEDS_LOGIN to true))
        } catch (e: YouTubeException) {
            if (e.forbidden || runAttemptCount >= MAX_ATTEMPTS) Result.failure(workDataOf(KEY_MESSAGE to e.message))
            else retry(repo, sessionId, e)
        } catch (e: IOException) {
            if (runAttemptCount >= MAX_ATTEMPTS) Result.failure(workDataOf(KEY_MESSAGE to (e.message ?: "Nätverksfel")))
            else retry(repo, sessionId, e)
        }
    }

    private fun retry(repo: YouTubeRepository, sessionId: Long, e: IOException): Result {
        repo.setRetryError(sessionId, e.message ?: e.javaClass.simpleName)
        return Result.retry()
    }

    private fun foregroundInfo(p: YouTubeProgress?): ForegroundInfo {
        val ctx = applicationContext
        val manager = ctx.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, ctx.getString(R.string.youtube_channel_name), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val text = p?.let { ctx.getString(R.string.youtube_sync_progress, it.clipIndex, it.clipCount, it.percent) }
            ?: ctx.getString(R.string.youtube_sync_starting)
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(ctx.getString(R.string.youtube_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, p?.percent ?: 0, p == null)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val KEY_SESSION = "session"
        private const val KEY_INDEX = "index"
        private const val KEY_COUNT = "count"
        private const val KEY_PERCENT = "percent"
        private const val KEY_UPLOADED = "uploaded"
        private const val KEY_ERRORS = "errors"
        private const val KEY_MESSAGE = "message"
        private const val KEY_NEEDS_LOGIN = "needs_login"
        private const val MAX_ATTEMPTS = 8
        private const val CHANNEL = "youtube_upload"
        private const val NOTIFICATION_ID = 4711

        private fun workName(sessionId: Long) = "youtube-sync-$sessionId"

        private fun network(wifiOnly: Boolean) = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

        fun enqueue(context: Context, sessionId: Long, wifiOnly: Boolean) =
            enqueue(context, sessionId, wifiOnly, ExistingWorkPolicy.KEEP)

        /**
         * En köad synk behåller nätkravet den fick när den köades. När inställningen har ändrats köas den
         * om med det nya. En påbörjad uppladdning fortsätter där den slutade.
         */
        suspend fun applyNetwork(context: Context, sessionIds: List<Long>, wifiOnly: Boolean) {
            for (id in sessionIds) {
                val info = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(id)).first().lastOrNull()
                if (info == null || info.state.isFinished) continue
                if (info.constraints.requiredNetworkType != network(wifiOnly)) {
                    enqueue(context, id, wifiOnly, ExistingWorkPolicy.REPLACE)
                }
            }
        }

        private fun enqueue(context: Context, sessionId: Long, wifiOnly: Boolean, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<YouTubeSyncWorker>()
                .setInputData(workDataOf(KEY_SESSION to sessionId))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network(wifiOnly)).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(sessionId), policy, request)
        }

        fun cancel(context: Context, sessionId: Long) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(sessionId))
        }

        fun status(context: Context, sessionId: Long, retryErrors: Flow<Map<Long, String>>): Flow<YouTubeSyncStatus> =
            combine(
                WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(sessionId)),
                retryErrors,
            ) { infos, errors ->
                val info = infos.lastOrNull() ?: return@combine YouTubeSyncStatus.Idle
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> YouTubeSyncStatus.Waiting(
                        wifiOnly = info.constraints.requiredNetworkType == NetworkType.UNMETERED,
                        error = errors[sessionId].takeIf { info.runAttemptCount > 0 },
                    )
                    WorkInfo.State.RUNNING -> {
                        val count = info.progress.getInt(KEY_COUNT, 0)
                        YouTubeSyncStatus.Running(
                            if (count == 0) null
                            else YouTubeProgress(info.progress.getInt(KEY_INDEX, 0), count, info.progress.getInt(KEY_PERCENT, 0))
                        )
                    }
                    WorkInfo.State.SUCCEEDED -> YouTubeSyncStatus.Done(
                        info.outputData.getInt(KEY_UPLOADED, 0),
                        info.outputData.getStringArray(KEY_ERRORS)?.toList().orEmpty(),
                    )
                    WorkInfo.State.FAILED -> YouTubeSyncStatus.Failed(
                        info.outputData.getString(KEY_MESSAGE).orEmpty(),
                        info.outputData.getBoolean(KEY_NEEDS_LOGIN, false),
                    )
                    WorkInfo.State.CANCELLED -> YouTubeSyncStatus.Idle
                }
            }
    }
}
