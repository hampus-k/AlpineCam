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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolume && container.volumeKeys.active) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) container.volumeKeys.press()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
