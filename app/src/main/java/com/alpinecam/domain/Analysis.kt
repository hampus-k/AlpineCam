package com.alpinecam.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

enum class DrawTool { PEN, LINE, ARROW, CIRCLE }

/** En punkt i bilden, 0..1 från övre vänstra hörnet, så att ritningen inte beror på skärmens storlek. */
data class ImagePoint(val x: Float, val y: Float)

/** En ritad figur. Pennan har många punkter, övriga verktyg har start och slut. */
data class Drawing(val tool: DrawTool, val color: Int, val points: List<ImagePoint>) {
    fun extendTo(p: ImagePoint): Drawing =
        copy(points = if (tool == DrawTool.PEN) points + p else listOf(points.first(), p))

    /** En oavsiktlig nuddning ger ingen figur. */
    val isVisible: Boolean
        get() = points.size > 1 && points.any {
            hypot(it.x - points.first().x, it.y - points.first().y) > MIN_EXTENT
        }

    private companion object {
        const val MIN_EXTENT = 0.01f
    }
}

object DrawGeometry {
    /** Linjebredd i pixlar för en bild med de här måtten. */
    fun strokeWidth(width: Float, height: Float): Float = max(width, height) * 0.005f

    /** Ändpunkterna på pilspetsens två streck, i samma enhet som start och slut (pixlar). */
    fun arrowHead(start: ImagePoint, end: ImagePoint, length: Float): Pair<ImagePoint, ImagePoint> {
        val direction = atan2(end.y - start.y, end.x - start.x)
        fun barb(angle: Float) =
            ImagePoint(end.x - length * cos(direction + angle), end.y - length * sin(direction + angle))
        return barb(ARROW_ANGLE) to barb(-ARROW_ANGLE)
    }

    private const val ARROW_ANGLE = 0.5f
}

data class PixelRect(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Den del av bilden som syns när man har zoomat in. [left] och [top] är 0..1 av hela bilden,
 * och den synliga delen är 1/[scale] bred och hög.
 */
data class Viewport(val scale: Float = 1f, val left: Float = 0f, val top: Float = 0f) {
    /**
     * En nypgest. Fokus och panorering anges som andel av vyns storlek. Punkten under fingrarna
     * ligger kvar där den är.
     */
    fun transform(focusX: Float, focusY: Float, panX: Float, panY: Float, zoom: Float): Viewport {
        val newScale = (scale * zoom).coerceIn(1f, MAX_SCALE)
        val limit = 1f - 1f / newScale
        return Viewport(
            newScale,
            (left + (focusX - panX) / scale - focusX / newScale).coerceIn(0f, limit),
            (top + (focusY - panY) / scale - focusY / newScale).coerceIn(0f, limit),
        )
    }

    /** Den synliga delen i pixlar, för en bild med de här måtten. */
    fun crop(width: Int, height: Int): PixelRect {
        val w = (width / scale).roundToInt().coerceIn(1, width)
        val h = (height / scale).roundToInt().coerceIn(1, height)
        return PixelRect(
            (left * width).roundToInt().coerceIn(0, width - w),
            (top * height).roundToInt().coerceIn(0, height - h),
            w,
            h,
        )
    }

    companion object {
        const val MAX_SCALE = 8f
    }
}

object FrameStep {
    private const val DEFAULT_FPS = 30f

    /**
     * Positionen (ms) för bilden [frames] steg bort. Avrundas nedåt, eftersom spelaren visar
     * den första bilden vid eller efter positionen.
     */
    fun target(positionMs: Long, fps: Float, frames: Int, durationMs: Long): Long {
        val rate = if (fps > 0f) fps.toDouble() else DEFAULT_FPS.toDouble()
        val frame = (positionMs * rate / 1000).roundToLong() + frames
        return clamp(floor(frame * 1000 / rate).toLong(), rate.toFloat(), durationMs)
    }

    /** Håller positionen på en bild som finns: vid filmens slut finns ingen bild att visa. */
    fun clamp(positionMs: Long, fps: Float, durationMs: Long): Long {
        val frameMs = (1000 / (if (fps > 0f) fps else DEFAULT_FPS)).toLong() + 1
        return min(positionMs, durationMs - frameMs).coerceAtLeast(0)
    }
}
