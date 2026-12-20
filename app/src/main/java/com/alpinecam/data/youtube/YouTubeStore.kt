package com.alpinecam.data.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class YouTubeSettings(
    /** Användaren har gett appen rätt att ladda upp till YouTube. */
    val connected: Boolean = false,
    /** Ladda bara upp på wifi (eller annat nät utan datapriser). */
    val wifiOnly: Boolean = true,
)

class YouTubeStore(context: Context) {
    private val prefs = context.getSharedPreferences("youtube", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<YouTubeSettings> = _settings.asStateFlow()

    private fun load() = YouTubeSettings(
        connected = prefs.getBoolean(KEY_CONNECTED, false),
        wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, true),
    )

    fun setConnected(connected: Boolean) {
        prefs.edit().putBoolean(KEY_CONNECTED, connected).apply()
        _settings.value = load()
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
        _settings.value = load()
    }

    private companion object {
        const val KEY_CONNECTED = "connected"
        const val KEY_WIFI_ONLY = "wifi_only"
    }
}
