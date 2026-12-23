package com.alpinecam.data.sslk

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.alpinecam.AlpineCamApp
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Hämtar åkare och kommande pass i bakgrunden ett par gånger per dygn (SP-12), så att passen finns i
 * telefonen även om appen öppnas först i backen utan täckning. Utan inloggning gör den inget.
 */
class SslkSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sslk = (applicationContext as AlpineCamApp).container.sslk
        if (!sslk.account.value.loggedIn) return Result.success()
        return try {
            sslk.sync()
            Result.success()
        } catch (e: SslkException) {
            if (e.status >= 500) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "sslk-sync"
        private const val INTERVAL_HOURS = 8L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SslkSyncWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
