package com.alpinecam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.alpinecam.data.VideoResolution
import com.alpinecam.data.VideoSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ZoomInfo(val ratio: Float = 1f, val min: Float = 1f, val max: Float = 1f)

/** Vad som faktiskt gick att koppla in, efter eventuella reservlägen. */
data class BoundCamera(val frameRate: Int, val photoSupported: Boolean)

data class CameraCapabilities(val resolutions: List<VideoResolution>, val frameRates: List<Int>)

sealed interface RecordingEvent {
    data class Progress(val durationMs: Long) : RecordingEvent

    /** [uri] är null om ingen användbar fil skapades. */
    data class Finished(val uri: Uri?, val durationMs: Long, val error: Int) : RecordingEvent
}

/**
 * Äger CameraX-användningsfallen (Preview, VideoCapture, ImageCapture). Kopplas till en
 * livscykel med [bind] och släpps med [unbind]. Video spelas in utan ljud.
 */
class CameraController(context: Context) {
    private val appContext = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageCapture: ImageCapture? = null
    private var recording: Recording? = null
    private var lifecycleOwner: LifecycleOwner? = null

    /** Nästa klipp som ska starta så fort det pågående är sparat (byte av åkare under inspelning). */
    private class PendingStart(
        val fileName: String,
        val relativePath: String,
        val onEvent: (RecordingEvent) -> Unit,
        val onStarted: (Boolean) -> Unit,
    )
    private var pendingStart: PendingStart? = null

    private val _zoom = MutableStateFlow(ZoomInfo())
    val zoom: StateFlow<ZoomInfo> = _zoom.asStateFlow()

    /** Sant även i det korta glappet mellan två klipp vid byte av åkare. */
    val isRecording: Boolean get() = recording != null || pendingStart != null

    private val orientationListener = object : OrientationEventListener(appContext) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            val rotation = when (orientation) {
                in 45 until 135 -> Surface.ROTATION_270
                in 135 until 225 -> Surface.ROTATION_180
                in 225 until 315 -> Surface.ROTATION_90
                else -> Surface.ROTATION_0
            }
            // Rotationen läses när en inspelning startar, så den ändras inte mitt i ett klipp.
            if (recording == null) videoCapture?.targetRotation = rotation
            imageCapture?.targetRotation = rotation
        }
    }

    suspend fun bind(owner: LifecycleOwner, previewView: PreviewView, settings: VideoSettings): BoundCamera {
        val provider = awaitProvider(appContext)
        this.provider = provider
        this.lifecycleOwner = owner
        val selector = CameraSelector.DEFAULT_BACK_CAMERA
        val info = selector.filter(provider.availableCameraInfos).firstOrNull()
            ?: throw IllegalStateException("Ingen bakre kamera")

        val wantedFps = if (supportsFrameRate(info, settings.frameRate)) settings.frameRate else 30
        // Försök i ordning: önskad bildfrekvens med stillbild, utan stillbild, sedan 30 bilder/s.
        val attempts = listOf(wantedFps to true, wantedFps to false, 30 to true, 30 to false).distinct()
        var lastError: RuntimeException? = null
        for ((fps, withPhoto) in attempts) {
            try {
                val bound = bindUseCases(provider, owner, previewView, selector, settings.resolution, fps, withPhoto)
                orientationListener.enable()
                return bound
            } catch (e: RuntimeException) {
                // IllegalArgumentException/IllegalStateException när kombinationen inte stöds.
                Log.w(TAG, "Kunde inte koppla kameran med $fps bilder/s, stillbild=$withPhoto", e)
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Kameran kunde inte startas")
    }

    private fun bindUseCases(
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        previewView: PreviewView,
        selector: CameraSelector,
        resolution: VideoResolution,
        fps: Int,
        withPhoto: Boolean,
    ): BoundCamera {
        provider.unbindAll()
        val quality = resolution.toQuality()
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(quality)))
            .build()
        val video = VideoCapture.Builder(recorder)
            .setTargetFrameRate(Range(fps, fps))
            .build()
        val prev = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val image = if (withPhoto) {
            ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
        } else {
            null
        }
        val useCases = listOfNotNull<UseCase>(prev, video, image)
        val cam = provider.bindToLifecycle(owner, selector, *useCases.toTypedArray())

        camera = cam
        preview = prev
        videoCapture = video
        imageCapture = image
        cam.cameraInfo.zoomState.removeObservers(owner)
        cam.cameraInfo.zoomState.observe(owner) { state ->
            _zoom.value = ZoomInfo(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
        }
        return BoundCamera(frameRate = fps, photoSupported = image != null)
    }

    fun unbind() {
        orientationListener.disable()
        stopRecording()
        lifecycleOwner?.let { owner -> camera?.cameraInfo?.zoomState?.removeObservers(owner) }
        preview?.setSurfaceProvider(null)
        provider?.unbindAll()
        camera = null
        preview = null
        videoCapture = null
        imageCapture = null
        lifecycleOwner = null
    }

    /** Startar en videoinspelning till MediaStore. Ljud spelas inte in. */
    fun startRecording(fileName: String, relativePath: String, onEvent: (RecordingEvent) -> Unit): Boolean {
        val capture = videoCapture ?: return false
        if (recording != null) return false
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        }
        val options = MediaStoreOutputOptions.Builder(
            appContext.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ).setContentValues(values).build()

        recording = capture.output
            .prepareRecording(appContext, options)
            .start(mainExecutor) { event ->
                val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000
                when (event) {
                    is VideoRecordEvent.Status -> onEvent(RecordingEvent.Progress(durationMs))
                    is VideoRecordEvent.Finalize -> {
                        recording = null
                        // Starta nästa klipp innan det förra rapporteras, så att glappet blir så kort som möjligt.
                        pendingStart?.let { next ->
                            pendingStart = null
                            next.onStarted(startRecording(next.fileName, next.relativePath, next.onEvent))
                        }
                        val uri = event.outputResults.outputUri.takeIf { it != Uri.EMPTY }
                        val usable = !event.hasError() || event.error in USABLE_ERRORS
                        onEvent(RecordingEvent.Finished(if (usable) uri else null, durationMs, event.error))
                    }
                    else -> Unit
                }
            }
        return true
    }

    /**
     * Avslutar det pågående klippet och startar ett nytt så fort det är sparat. CameraX tillåter
     * bara en inspelning åt gången, så det blir ett kort glapp (en bråkdel av en sekund) mellan klippen.
     * [onStarted] anropas med om det nya klippet kom igång. Returnerar false om ingen inspelning pågår.
     */
    fun switchRecording(
        fileName: String,
        relativePath: String,
        onEvent: (RecordingEvent) -> Unit,
        onStarted: (Boolean) -> Unit,
    ): Boolean {
        val current = recording ?: return false
        if (pendingStart != null) return false
        pendingStart = PendingStart(fileName, relativePath, onEvent, onStarted)
        current.stop()
        return true
    }

    /** Stoppar inspelningen. Ett väntande klipp från [switchRecording] startas då inte. */
    fun stopRecording() {
        pendingStart?.let { next ->
            pendingStart = null
            next.onStarted(false)
        }
        recording?.stop()
    }

    val canTakePhoto: Boolean get() = imageCapture != null

    fun takePhoto(fileName: String, relativePath: String, onResult: (Uri?) -> Unit) {
        val capture = imageCapture ?: return onResult(null)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            appContext.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values,
        ).build()
        capture.takePicture(options, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) = onResult(output.savedUri)
            override fun onError(exception: ImageCaptureException) {
                Log.w(TAG, "Stillbild misslyckades", exception)
                onResult(null)
            }
        })
    }

    fun setZoom(ratio: Float) {
        val z = _zoom.value
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(z.min, z.max))
    }

    companion object {
        private const val TAG = "CameraController"

        /** Fel där filen ändå är sparad och går att spela upp. */
        private val USABLE_ERRORS = setOf(
            VideoRecordEvent.Finalize.ERROR_NONE,
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE,
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
            VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED,
        )

        suspend fun awaitProvider(context: Context): ProcessCameraProvider =
            suspendCancellableCoroutine { cont ->
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    try {
                        cont.resume(future.get())
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                    }
                }, ContextCompat.getMainExecutor(context))
            }

        private fun supportsFrameRate(info: CameraInfo, fps: Int): Boolean =
            info.supportedFrameRateRanges.any { it.upper >= fps && it.lower <= fps }

        /** Upplösningar och bildfrekvenser som den bakre kameran stöder, för inställningarna. */
        @SuppressLint("RestrictedApi")
        suspend fun capabilities(context: Context): CameraCapabilities {
            val provider = awaitProvider(context)
            val info = CameraSelector.DEFAULT_BACK_CAMERA.filter(provider.availableCameraInfos).firstOrNull()
                ?: return CameraCapabilities(listOf(VideoResolution.FHD), listOf(30))
            val qualities = Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
            val resolutions = VideoResolution.entries.filter { it.toQuality() in qualities }
                .ifEmpty { listOf(VideoResolution.FHD) }
            val frameRates = listOf(30, 60).filter { supportsFrameRate(info, it) }.ifEmpty { listOf(30) }
            return CameraCapabilities(resolutions, frameRates)
        }

        private fun VideoResolution.toQuality(): Quality = when (this) {
            VideoResolution.HD -> Quality.HD
            VideoResolution.FHD -> Quality.FHD
            VideoResolution.UHD -> Quality.UHD
        }
    }
}
