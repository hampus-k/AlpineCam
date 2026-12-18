package com.alpinecam.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.camera.CameraCapabilities
import com.alpinecam.camera.CameraController
import com.alpinecam.data.VideoResolution
import com.alpinecam.data.VideoSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val video: StateFlow<VideoSettings> = container.settings.video

    private val _capabilities = MutableStateFlow<CameraCapabilities?>(null)
    val capabilities: StateFlow<CameraCapabilities?> = _capabilities.asStateFlow()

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
}
