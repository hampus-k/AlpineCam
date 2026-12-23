package com.alpinecam.ui.analysis

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alpinecam.R
import com.alpinecam.domain.DrawGeometry
import com.alpinecam.domain.DrawTool
import com.alpinecam.domain.Drawing
import com.alpinecam.domain.ImagePoint

private class ToolChoice(val tool: DrawTool, val icon: ImageVector, @StringRes val label: Int)

private val tools = listOf(
    ToolChoice(DrawTool.LINE, Icons.Default.HorizontalRule, R.string.tool_line),
    ToolChoice(DrawTool.ARROW, Icons.Default.ArrowOutward, R.string.tool_arrow),
    ToolChoice(DrawTool.CIRCLE, Icons.Default.RadioButtonUnchecked, R.string.tool_circle),
    ToolChoice(DrawTool.PEN, Icons.Default.Gesture, R.string.tool_pen),
)

private class ColorChoice(val color: Color, @StringRes val label: Int)

// Starka färger som syns mot snö. Figurerna får dessutom en mörk kant.
private val colors = listOf(
    ColorChoice(Color(0xFFFF1744), R.string.color_red),
    ColorChoice(Color(0xFFFFEA00), R.string.color_yellow),
    ColorChoice(Color(0xFF00E676), R.string.color_green),
    ColorChoice(Color(0xFF2979FF), R.string.color_blue),
)

/** Ritverktyg ovanpå en stillbild. Verktygen ligger under bilden, eller till höger i liggande läge. */
@Composable
fun DrawScreen(
    image: Bitmap,
    drawings: List<Drawing>,
    onChange: ((List<Drawing>) -> List<Drawing>) -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit,
) {
    var tool by rememberSaveable { mutableStateOf(DrawTool.LINE) }
    var color by rememberSaveable { mutableIntStateOf(colors.first().color.toArgb()) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val landscape = maxWidth > maxHeight
        val canvas: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                DrawingCanvas(image, drawings, { tool }, { color }) { drawn -> onChange { it + drawn } }
            }
        }
        val toolButtons: @Composable () -> Unit = {
            tools.forEach { t ->
                ToolButton(t, selected = tool == t.tool) { tool = t.tool }
            }
        }
        val colorButtons: @Composable () -> Unit = {
            colors.forEach { c ->
                ColorButton(c, selected = color == c.color.toArgb()) { color = c.color.toArgb() }
            }
        }
        val close: @Composable () -> Unit = {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.cancel), tint = Color.White) }
        }
        val undo: @Composable () -> Unit = {
            IconButton(onClick = { onChange { it.dropLast(1) } }, enabled = drawings.isNotEmpty()) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    stringResource(R.string.undo_drawing),
                    tint = if (drawings.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.4f),
                )
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                canvas(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.width(112.dp).fillMaxHeight().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row { close(); undo() }
                    Row {
                        Column { toolButtons() }
                        Column { colorButtons() }
                    }
                    Button(onClick = onDone) { Text(stringResource(R.string.next)) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    close()
                    undo()
                    Box(Modifier.weight(1f))
                    Button(onClick = onDone) { Text(stringResource(R.string.next)) }
                }
                canvas(Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) { toolButtons() }
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) { colorButtons() }
            }
        }
    }
}

@Composable
private fun DrawingCanvas(
    image: Bitmap,
    drawings: List<Drawing>,
    tool: () -> DrawTool,
    color: () -> Int,
    onDrawn: (Drawing) -> Unit,
) {
    val imageBitmap = remember(image) { image.asImageBitmap() }
    var current by remember { mutableStateOf<Drawing?>(null) }
    val currentOnDrawn by rememberUpdatedState(onDrawn)
    Canvas(
        Modifier
            .aspectRatio(image.width.toFloat() / image.height)
            // Verktyg och färg läses när fingret sätts ned. Startades gesten om vid varje byte skulle ett
            // streck som börjar direkt efteråt tappas.
            .pointerInput(Unit) {
                fun point(p: Offset) =
                    ImagePoint((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                awaitEachGesture {
                    // Inget tröskelavstånd: figuren ska börja exakt där fingret sattes ned.
                    val down = awaitFirstDown()
                    down.consume()
                    var drawing = Drawing(tool(), color(), listOf(point(down.position)))
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) {
                                if (drawing.isVisible) currentOnDrawn(drawing)
                                break
                            }
                            drawing = drawing.extendTo(point(change.position))
                            current = drawing
                        }
                    } finally {
                        current = null
                    }
                }
            },
    ) {
        drawImageWithDrawings(imageBitmap, drawings + listOfNotNull(current))
    }
}

@Composable
private fun ToolButton(choice: ToolChoice, selected: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .semantics { this.selected = selected }
            .background(if (selected) Color.White else Color.Transparent, CircleShape),
    ) {
        Icon(choice.icon, stringResource(choice.label), tint = if (selected) Color.Black else Color.White)
    }
}

@Composable
private fun ColorButton(choice: ColorChoice, selected: Boolean, onClick: () -> Unit) {
    val label = stringResource(choice.label)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected; contentDescription = label }
            .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)
            .padding(8.dp)
            .background(choice.color, CircleShape),
    )
}

/** Bränner in ritningarna i en kopia av bilden. Samma ritkod som på skärmen, så resultatet är detsamma. */
fun renderDrawings(image: Bitmap, drawings: List<Drawing>): Bitmap {
    val target = ImageBitmap(image.width, image.height)
    CanvasDrawScope().draw(
        Density(1f),
        LayoutDirection.Ltr,
        Canvas(target),
        Size(image.width.toFloat(), image.height.toFloat()),
    ) { drawImageWithDrawings(image.asImageBitmap(), drawings) }
    return target.asAndroidBitmap()
}

private fun DrawScope.drawImageWithDrawings(image: ImageBitmap, drawings: List<Drawing>) {
    drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
    drawings.forEach { drawDrawing(it) }
}

private fun DrawScope.drawDrawing(drawing: Drawing) {
    if (drawing.points.size < 2) return
    val width = DrawGeometry.strokeWidth(size.width, size.height)
    val points = drawing.points.map { ImagePoint(it.x * size.width, it.y * size.height) }
    val start = points.first()
    val end = points.last()
    val path = Path().apply {
        if (drawing.tool == DrawTool.CIRCLE) {
            addOval(Rect(minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y)))
        } else {
            moveTo(start.x, start.y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        if (drawing.tool == DrawTool.ARROW) {
            val (a, b) = DrawGeometry.arrowHead(start, end, width * 5)
            moveTo(a.x, a.y)
            lineTo(end.x, end.y)
            lineTo(b.x, b.y)
        }
    }
    drawPath(path, Color.Black.copy(alpha = 0.5f), style = Stroke(width * 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, Color(drawing.color), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
