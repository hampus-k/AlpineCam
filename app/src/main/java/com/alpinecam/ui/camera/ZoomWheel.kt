package com.alpinecam.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpinecam.domain.ZoomScale
import com.alpinecam.ui.theme.Amber
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val WheelRadius = 170.dp
private val WheelLength = 232.dp
private val WheelDepth = 80.dp

/** Så långt hjulet vrids för varje fördubbling av zoomen. */
private const val RADIANS_PER_DOUBLING = 0.49f

/**
 * Genomskinligt zoomhjul ovanpå bilden (IN-16). Skalan följer fingret och det gula strecket
 * visar var man är. Lodrätt hjul: dra uppåt för att zooma in. Vågrätt: dra åt vänster.
 *
 * [onZoomBy] får faktorn som zoomen ska ändras med.
 */
@Composable
fun ZoomWheel(
    ratio: Float,
    min: Float,
    max: Float,
    orientation: Orientation,
    description: String,
    onZoomBy: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (max <= min * 1.01f) return // Ingen zoom, eller kameran är inte klar än.

    var dragging by remember { mutableStateOf(false) }
    val vertical = orientation == Orientation.Vertical
    val radiusPx = with(LocalDensity.current) { WheelRadius.toPx() }
    val dragState = rememberDraggableState { delta ->
        onZoomBy(ZoomScale.factor(-delta / radiusPx / RADIANS_PER_DOUBLING))
    }
    val ticks = remember(min, max) { ZoomScale.ticks(min, max) }
    val measurer = rememberTextMeasurer()
    val strength = if (dragging) 1f else 0.9f

    val value: @Composable () -> Unit = {
        Text(
            ZoomScale.label(ratio),
            color = Amber,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = if (dragging) 0.6f else 0.45f))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
    val wheel: @Composable () -> Unit = {
        Canvas(
            Modifier
                .size(if (vertical) WheelDepth else WheelLength, if (vertical) WheelLength else WheelDepth)
                .clipToBounds()
                .semantics {
                    contentDescription = description
                    stateDescription = ZoomScale.label(ratio)
                }
                .draggable(
                    state = dragState,
                    orientation = orientation,
                    onDragStarted = { dragging = true },
                    onDragStopped = { dragging = false },
                ),
        ) {
            val edge = 3.dp.toPx()
            val center = if (vertical) Offset(edge + radiusPx, size.height / 2) else Offset(size.width / 2, edge + radiusPx)
            // Punkt på hjulet, [angle] radianer från visaren. Större zoom ligger nedåt eller åt höger.
            fun at(angle: Float, radius: Float): Offset =
                if (vertical) center + Offset(-cos(angle) * radius, sin(angle) * radius)
                else center + Offset(sin(angle) * radius, -cos(angle) * radius)

            drawCircle(Color.Black.copy(alpha = if (dragging) 0.5f else 0.35f), radiusPx, center)
            drawCircle(Color.White.copy(alpha = 0.5f * strength), radiusPx, center, style = Stroke(1.5.dp.toPx()))

            val visible = (PI / 4).toFloat()
            ticks.forEach { tick ->
                val angle = ZoomScale.doublings(ratio, tick.ratio) * RADIANS_PER_DOUBLING
                if (abs(angle) > visible) return@forEach
                // Tonas ut mot kanterna.
                val color = Color.White.copy(alpha = strength * (1f - 0.6f * abs(angle) / visible))
                val length = if (tick.major) 18.dp.toPx() else 10.dp.toPx()
                drawLine(
                    color,
                    at(angle, radiusPx - 3.dp.toPx()),
                    at(angle, radiusPx - 3.dp.toPx() - length),
                    strokeWidth = if (tick.major) 2.5.dp.toPx() else 1.5.dp.toPx(),
                )
                if (tick.major && abs(angle) < 0.8f * visible) { // Hela siffran ska få plats.
                    val text = measurer.measure(
                        ZoomScale.label(tick.ratio).removeSuffix("x"),
                        TextStyle(color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    )
                    drawText(
                        text,
                        topLeft = at(angle, radiusPx - 38.dp.toPx()) - Offset(text.size.width / 2f, text.size.height / 2f),
                    )
                }
            }
            drawLine(Amber, at(0f, radiusPx), at(0f, radiusPx - 26.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
        }
    }

    if (vertical) {
        Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { value(); wheel() }
    } else {
        Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { value(); wheel() }
    }
}
