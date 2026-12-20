package com.alpinecam.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Upplösning för video. Namnen motsvarar CameraX Quality. */
enum class VideoResolution { HD, FHD, UHD }

data class VideoSettings(
    val resolution: VideoResolution = VideoResolution.FHD,
    val frameRate: Int = 60,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _video = MutableStateFlow(load())
    val video: StateFlow<VideoSettings> = _video.asStateFlow()

    private fun load(): VideoSettings {
        val resolution = prefs.getString(KEY_RESOLUTION, null)
            ?.let { name -> VideoResolution.entries.firstOrNull { it.name == name } }
            ?: VideoResolution.FHD
        return VideoSettings(resolution, prefs.getInt(KEY_FPS, 60))
    }

    fun setVideo(settings: VideoSettings) {
        prefs.edit()
            .putString(KEY_RESOLUTION, settings.resolution.name)
            .putInt(KEY_FPS, settings.frameRate)
            .apply()
        _video.value = settings
    }

    private companion object {
        const val KEY_RESOLUTION = "video_resolution"
        const val KEY_FPS = "video_fps"
    }
}
