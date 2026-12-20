package com.alpinecam.data.sslk

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alpinecam.AlpineCamApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Status för publiceringen av ett pass, för passvyn. */
sealed interface PublishStatus {
    data object Idle : PublishStatus
    /** Köad och väntar på nät (SP-07). */
    data object Waiting : PublishStatus
    data object Running : PublishStatus
    data class Done(val result: PublishResult) : PublishStatus
    data class Failed(val message: String, val loggedOut: Boolean) : PublishStatus
}

/** Publicerar ett pass i SSLK Pass när telefonen har nät. Avbrutna försök görs om med WorkManagers backoff. */
class SslkPublishWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION, -1)
        val repo = (applicationContext as AlpineCamApp).container.sslk
        return try {
            val r = repo.publishSession(sessionId)
            Result.success(
                workDataOf(
                    KEY_CREATED to r.created,
                    KEY_UPDATED to r.updated,
                    KEY_DELETED to r.deleted,
                    KEY_MISSING to r.missingYoutube,
                    KEY_ERRORS to r.errors.toTypedArray(),
                )
            )
        } catch (e: SslkException) {
            if (e.status >= 500 && runAttemptCount < MAX_ATTEMPTS) Result.retry()
            else Result.failure(workDataOf(KEY_MESSAGE to e.message, KEY_LOGGED_OUT to e.unauthorized))
        } catch (e: IOException) {
            // Inget svar (t.ex. tappad täckning): försök igen senare.
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry()
            else Result.failure(workDataOf(KEY_MESSAGE to (e.message ?: "Nätverksfel")))
        }
    }

    companion object {
        private const val KEY_SESSION = "session"
        private const val KEY_CREATED = "created"
        private const val KEY_UPDATED = "updated"
        private const val KEY_DELETED = "deleted"
        private const val KEY_MISSING = "missing"
        private const val KEY_ERRORS = "errors"
        private const val KEY_MESSAGE = "message"
        private const val KEY_LOGGED_OUT = "logged_out"
        private const val MAX_ATTEMPTS = 5

        private fun workName(sessionId: Long) = "sslk-publish-$sessionId"

        fun enqueue(context: Context, sessionId: Long) {
            val request = OneTimeWorkRequestBuilder<SslkPublishWorker>()
                .setInputData(workDataOf(KEY_SESSION to sessionId))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(sessionId), ExistingWorkPolicy.REPLACE, request)
        }

        fun status(context: Context, sessionId: Long): Flow<PublishStatus> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(sessionId)).map { infos ->
                val info = infos.lastOrNull() ?: return@map PublishStatus.Idle
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> PublishStatus.Waiting
                    WorkInfo.State.RUNNING -> PublishStatus.Running
                    WorkInfo.State.SUCCEEDED -> PublishStatus.Done(info.outputData.toResult())
                    WorkInfo.State.FAILED -> PublishStatus.Failed(
                        info.outputData.getString(KEY_MESSAGE).orEmpty(),
                        info.outputData.getBoolean(KEY_LOGGED_OUT, false),
                    )
                    WorkInfo.State.CANCELLED -> PublishStatus.Idle
                }
            }

        private fun Data.toResult() = PublishResult(
            created = getInt(KEY_CREATED, 0),
            updated = getInt(KEY_UPDATED, 0),
            deleted = getInt(KEY_DELETED, 0),
            missingYoutube = getInt(KEY_MISSING, 0),
            errors = getStringArray(KEY_ERRORS)?.toList().orEmpty(),
        )
    }
}
