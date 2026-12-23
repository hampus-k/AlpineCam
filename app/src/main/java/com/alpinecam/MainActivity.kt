package com.alpinecam

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.alpinecam.ui.AlpineCamNavHost
import com.alpinecam.ui.theme.AlpineCamTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as AlpineCamApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AlpineCamTheme {
                AlpineCamNavHost(container)
            }
        }
    }

    override fun onPause() {
        container.volumeKeys.cancel()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> VolumeKey.UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> VolumeKey.DOWN
            else -> null
        }
        val volumeKeys = container.volumeKeys
        if (key != null && volumeKeys.active) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) volumeKeys.down(key, event.eventTime)
                KeyEvent.ACTION_UP -> volumeKeys.up(key, event.eventTime, event.isCanceled)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
