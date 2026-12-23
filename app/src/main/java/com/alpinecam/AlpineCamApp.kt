package com.alpinecam

import android.app.Application
import com.alpinecam.data.sslk.SslkSyncWorker
import kotlinx.coroutines.launch

class AlpineCamApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Rädda eller städa bort klipp som avbröts av en krasch.
        container.appScope.launch { container.clips.recoverInterrupted() }
        container.appScope.launch { container.youtube.followNetworkSetting() }
        // Åkare och kommande pass från SSLK Pass (SP-02, SP-12). Startsidan synkar dessutom när den visas.
        SslkSyncWorker.schedule(this)
    }
}
