package com.alpinecam.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.R
import com.alpinecam.camera.CameraCapabilities
import com.alpinecam.camera.CameraController
import com.alpinecam.data.VideoResolution
import com.alpinecam.data.VideoSettings
import com.alpinecam.data.sslk.RiderSyncResult
import com.alpinecam.data.sslk.SslkAccount
import com.alpinecam.ui.common.sslkErrorMessage
import com.alpinecam.ui.racers.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val video: StateFlow<VideoSettings> = container.settings.video
    val sslkAccount: StateFlow<SslkAccount> = container.sslk.account

    private val _capabilities = MutableStateFlow<CameraCapabilities?>(null)
    val capabilities: StateFlow<CameraCapabilities?> = _capabilities.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            _capabilities.value = try {
                CameraController.capabilities(container.appContext)
            } catch (e: Exception) {
                CameraCapabilities(VideoResolution.entries, listOf(30, 60))
            }
        }
    }

    fun setResolution(r: VideoResolution) = container.settings.setVideo(video.value.copy(resolution = r))
    fun setFrameRate(fps: Int) = container.settings.setVideo(video.value.copy(frameRate = fps))

    fun sslkLogin(url: String, username: String, password: String) = sslkCall { container.sslk.login(url, username, password) }

    fun sslkSync() = sslkCall { container.sslk.syncRiders() }

    fun sslkLogout() = container.sslk.logout()

    private fun sslkCall(block: suspend () -> RiderSyncResult) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _message.value = try {
                val r = block()
                UiMessage(R.string.sslk_sync_done, listOf(r.created, r.updated, r.archived))
            } catch (e: Exception) {
                sslkErrorMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun messageShown() {
        _message.value = null
    }
}
