package com.alpinecam

import android.content.Context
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Manuell beroendeinjicering: en instans per app. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = AlpineCamDatabase.build(appContext)
    val storage = MediaStorage(appContext)
    val settings = SettingsStore(appContext)
    val racers = RacerRepository(database)
    val sessions = SessionRepository(database, storage)
    val clips = ClipRepository(database, storage)
    val sslk = SslkRepository(database, SslkStore(appContext), sessions)
    val youtube = YouTubeRepository(appContext, database, storage, YouTubeStore(appContext))
    val volumeKeys = VolumeKeys()
}

/**
 * Volymknapparna fångas i aktiviteten och skickas hit, men bara när kameravyn är öppen
 * ([active]). Annars fungerar de som vanligt.
 */
class VolumeKeys {
    @Volatile
    var active: Boolean = false

    private val _presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val presses: SharedFlow<Unit> = _presses

    fun press() {
        _presses.tryEmit(Unit)
    }
}
