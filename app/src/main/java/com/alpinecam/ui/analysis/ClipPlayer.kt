package com.alpinecam.ui.analysis

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.alpinecam.domain.FrameStep

/**
 * Uppspelning av ett klipp, med sökning som visar varje bild den hinner med. Används bara från
 * huvudtråden.
 */
@OptIn(UnstableApi::class)
class ClipPlayer(context: Context, uri: Uri, startMs: Long = 0) : Player.Listener {
    private val player = ExoPlayer.Builder(context).build()
    private var textureView: TextureView? = null
    private var videoSize: VideoSize = VideoSize.UNKNOWN

    /** Sökningen som pågår, och den senast önskade. Nya sökningar väntar tills bilden har visats. */
    private var activeSeek: Long? = null
    private var wantedSeek: Long = 0

    var isPlaying by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0)
        private set
    /** Positionen för bilden på skärmen. Släpar efter [positionMs] medan en sökning pågår. */
    var shownPositionMs = 0L
        private set
    var durationMs by mutableLongStateOf(0)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    /** Filmens bredd delat med höjd. */
    var aspectRatio by mutableFloatStateOf(16f / 9f)
        private set

    private val fps: Float get() = player.videoFormat?.frameRate ?: 0f

    init {
        player.addListener(this)
        player.setMediaItem(MediaItem.fromUri(uri))
        if (startMs > 0) {
            wantedSeek = startMs
            positionMs = startMs
            startSeek()
        }
        player.prepare()
    }

    fun attach(view: TextureView) {
        textureView = view
        player.setVideoTextureView(view)
    }

    fun detach(view: TextureView) {
        player.clearVideoTextureView(view)
        if (textureView === view) textureView = null
    }

    fun release() = player.release()

    fun togglePlay() {
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && !hasError) {
            player.pause()
            return
        }
        if (hasError) {
            hasError = false
            player.prepare()
        }
        activeSeek = null
        if (player.playbackState == Player.STATE_ENDED || positionMs >= FrameStep.clamp(durationMs, fps, durationMs)) {
            player.seekTo(0)
        }
        player.play()
    }

    fun pause() = player.pause()

    fun changeSpeed(value: Float) {
        speed = value
        player.setPlaybackSpeed(value)
    }

    fun step(frames: Int) {
        player.pause()
        // Utgå från den önskade positionen, så att snabba tryck räknas även om bilden inte hunnit visas.
        val from = if (activeSeek != null) wantedSeek else player.currentPosition
        seekTo(FrameStep.target(from, fps, frames, durationMs))
    }

    fun seekTo(ms: Long) {
        player.pause()
        wantedSeek = FrameStep.clamp(ms, fps, durationMs)
        positionMs = wantedSeek
        if (activeSeek == null) startSeek()
    }

    /** Visar bilden igen när appen kommer tillbaka från bakgrunden. */
    fun redraw() {
        if (!player.playWhenReady && durationMs > 0) seekTo(player.currentPosition)
    }

    fun updatePosition() {
        if (activeSeek != null) return
        positionMs = if (durationMs > 0) player.currentPosition.coerceAtMost(durationMs) else player.currentPosition
        shownPositionMs = positionMs
    }

    /** Bilden som visas just nu, i filmens egen upplösning. */
    fun captureFrame(): Bitmap? {
        if (videoSize.width == 0 || videoSize.height == 0) return null
        return textureView?.takeIf { it.isAvailable }?.getBitmap(videoSize.width, videoSize.height)
    }

    private fun startSeek() {
        activeSeek = wantedSeek
        player.seekTo(wantedSeek)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) return
        durationMs = player.duration.coerceAtLeast(0)
        val done = activeSeek ?: return
        shownPositionMs = done
        // En sökning som gjordes innan filmens längd var känd kan ligga efter den sista bilden.
        wantedSeek = FrameStep.clamp(wantedSeek, fps, durationMs)
        if (done == wantedSeek) activeSeek = null else startSeek()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        this.isPlaying = isPlaying
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width == 0 || videoSize.height == 0) return
        this.videoSize = videoSize
        aspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
    }

    override fun onPlayerError(error: PlaybackException) {
        activeSeek = null
        hasError = true
        player.pause()
    }
}
