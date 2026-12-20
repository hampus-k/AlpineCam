package com.alpinecam

import android.app.Application
import kotlinx.coroutines.launch

class AlpineCamApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Rädda eller städa bort klipp som avbröts av en krasch.
        container.appScope.launch { container.clips.recoverInterrupted() }
        // Uppdatera åkarna från SSLK Pass om användaren är inloggad (SP-02). Utan nät gör det inget.
        container.appScope.launch {
            if (container.sslk.account.value.loggedIn) runCatching { container.sslk.syncRiders() }
        }
    }
}
