package com.alpinecam

import android.content.Context
import com.alpinecam.data.AnalysisImages
import com.alpinecam.data.AnalysisRepository
import com.alpinecam.data.ClipRepository
import com.alpinecam.data.MediaStorage
import com.alpinecam.data.RacerRepository
import com.alpinecam.data.SessionRepository
import com.alpinecam.data.SettingsStore
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.sslk.SslkRepository
import com.alpinecam.data.sslk.SslkStore
import com.alpinecam.data.youtube.YouTubeRepository
import com.alpinecam.data.youtube.YouTubeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manuell beroendeinjicering: en instans per app. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = AlpineCamDatabase.build(appContext)
    val storage = MediaStorage(appContext)
    private val analysisImages = AnalysisImages(appContext)
    val settings = SettingsStore(appContext)
    val racers = RacerRepository(database)
    val sessions = SessionRepository(database, storage, analysisImages)
    val clips = ClipRepository(database, storage, analysisImages)
    val analyses = AnalysisRepository(database, analysisImages)
    val sslk = SslkRepository(database, SslkStore(appContext), sessions, analysisImages)
    val youtube = YouTubeRepository(appContext, database, storage, YouTubeStore(appContext))
    val volumeKeys = VolumeKeys()
}
