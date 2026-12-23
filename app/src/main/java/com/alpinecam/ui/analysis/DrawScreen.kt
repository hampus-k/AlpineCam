package com.alpinecam.ui.analysis

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.ClipOp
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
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
import com.alpinecam.domain.CropRect
import com.alpinecam.domain.DrawGeometry
import com.alpinecam.domain.DrawTool
import com.alpinecam.domain.Drawing
import com.alpinecam.domain.ImagePoint
import com.alpinecam.domain.Viewport
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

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

/** Ritverktyg ovanpå en stillbild. Ett finger ritar, två zoomar och flyttar. Verktygen ligger under bilden, eller till höger i liggande läge. */
@Composable
fun DrawScreen(
    image: Bitmap,
    drawings: List<Drawing>,
    crop: CropRect?,
    onChange: ((List<Drawing>) -> List<Drawing>) -> Unit,
    onCrop: (CropRect?) -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit,
) {
    var tool by rememberSaveable { mutableStateOf(DrawTool.LINE) }
    var color by rememberSaveable { mutableIntStateOf(colors.first().color.toArgb()) }

    val shown = crop ?: CropRect.FULL
    var viewport by remember(image, crop) { mutableStateOf(Viewport()) }
    // Rektangeln som justeras i beskärningsläget, annars null.
    var cropping by remember(image) { mutableStateOf<CropRect?>(null) }
    BackHandler(enabled = cropping != null) { cropping = null }

    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        ConfirmDialog(stringResource(R.string.clear_drawings_title), stringResource(R.string.clear), { confirmClear = false }) {
            onChange { emptyList() }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val landscape = maxWidth > maxHeight
        val canvas: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                val rect = cropping
                if (rect != null) {
                    CropCanvas(image, drawings, shown, { cropping ?: rect }) { cropping = it }
                } else {
                    key(image, crop) {
                        DrawingCanvas(image, drawings, shown, { viewport }, { viewport = it }, { tool }, { color }) { drawn ->
                            onChange { it + drawn }
                        }
                    }
                }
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
        val clear: @Composable () -> Unit = {
            IconButton(onClick = { confirmClear = true }, enabled = drawings.isNotEmpty()) {
                Icon(
                    Icons.Default.Delete,
                    stringResource(R.string.clear_drawings),
                    tint = if (drawings.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.4f),
                )
            }
        }
        val startCrop: @Composable () -> Unit = {
            // Börjar med det som syns, så att man kan zooma in och sedan beskära direkt.
            IconButton(onClick = { cropping = shown.visible(viewport) }) {
                Icon(Icons.Default.Crop, stringResource(R.string.crop), tint = Color.White)
            }
        }
        val cropButtons: @Composable () -> Unit = {
            TextButton(onClick = { cropping = null }) { Text(stringResource(R.string.cancel), color = Color.White) }
            TextButton(onClick = { cropping = CropRect.FULL }) { Text(stringResource(R.string.crop_full), color = Color.White) }
            Button(onClick = {
                onCrop(cropping?.takeIf { it != CropRect.FULL })
                cropping = null
            }) { Text(stringResource(R.string.crop)) }
        }
        if (cropping != null) {
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    canvas(Modifier.weight(1f).fillMaxHeight())
                    Column(
                        Modifier.width(152.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { cropButtons() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    canvas(Modifier.weight(1f).fillMaxWidth())
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) { cropButtons() }
                }
            }
        } else if (landscape) {
            Row(Modifier.fillMaxSize()) {
                canvas(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.width(152.dp).fillMaxHeight().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row { close(); undo(); clear() }
                    Row {
                        Column { toolButtons() }
                        Column { colorButtons() }
                        startCrop()
                    }
                    Button(onClick = onDone) { Text(stringResource(R.string.next)) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    close()
                    undo()
                    clear()
                    startCrop()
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

private fun aspectRatio(image: Bitmap, crop: CropRect) = image.width * crop.width / (image.height * crop.height)

@Composable
private fun DrawingCanvas(
    image: Bitmap,
    drawings: List<Drawing>,
    crop: CropRect,
    viewport: () -> Viewport,
    onViewport: (Viewport) -> Unit,
    tool: () -> DrawTool,
    color: () -> Int,
    onDrawn: (Drawing) -> Unit,
) {
    val imageBitmap = remember(image) { image.asImageBitmap() }
    var current by remember { mutableStateOf<Drawing?>(null) }
    val currentOnDrawn by rememberUpdatedState(onDrawn)
    Canvas(
        Modifier
            .aspectRatio(aspectRatio(image, crop))
            // Ett streck som börjar vid skärmkanten ska inte bli ett tillbakasvep.
            .systemGestureExclusion()
            // Verktyg och färg läses när fingret sätts ned. Startades gesten om vid varje byte skulle ett
            // streck som börjar direkt efteråt tappas.
            .pointerInput(Unit) {
                fun point(p: Offset): ImagePoint {
                    val visible = crop.visible(viewport())
                    return ImagePoint(
                        visible.left + (p.x / size.width).coerceIn(0f, 1f) * visible.width,
                        visible.top + (p.y / size.height).coerceIn(0f, 1f) * visible.height,
                    )
                }
                awaitEachGesture {
                    // Inget tröskelavstånd: figuren ska börja exakt där fingret sattes ned.
                    val down = awaitFirstDown()
                    down.consume()
                    var drawing = Drawing(tool(), color(), listOf(point(down.position)))
                    var zooming = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                            if (event.changes.count { it.pressed } > 1) {
                                // Ett andra finger: zooma i stället, och släng det påbörjade strecket.
                                zooming = true
                                current = null
                                val focus = event.calculateCentroid()
                                val pan = event.calculatePan()
                                if (focus != Offset.Unspecified) {
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    onViewport(
                                        viewport().transform(focus.x / w, focus.y / h, pan.x / w, pan.y / h, event.calculateZoom())
                                    )
                                }
                                continue
                            }
                            if (zooming) {
                                if (event.changes.none { it.pressed }) break
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (drawing.isVisible(crop.visible(viewport()))) currentOnDrawn(drawing)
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
        drawImageWithDrawings(imageBitmap, drawings + listOfNotNull(current), crop, crop.visible(viewport()))
    }
}

/** Hela stillbilden med en rektangel att beskära till. Dra i hörnen, eller inuti för att flytta den. */
@Composable
private fun CropCanvas(
    image: Bitmap,
    drawings: List<Drawing>,
    currentCrop: CropRect,
    rect: () -> CropRect,
    onRect: (CropRect) -> Unit,
) {
    val imageBitmap = remember(image) { image.asImageBitmap() }
    Canvas(
        Modifier
            // Plats för fingret när ett hörn ligger vid bildens kant, och skydd mot Androids tillbakasvep.
            .padding(32.dp)
            .aspectRatio(aspectRatio(image, CropRect.FULL))
            .systemGestureExclusion()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val start = rect()
                    val x = down.position.x
                    val y = down.position.y
                    val left = start.left * size.width
                    val right = start.right * size.width
                    val top = start.top * size.height
                    val bottom = start.bottom * size.height
                    val nearLeft = abs(x - left) < abs(x - right)
                    val nearTop = abs(y - top) < abs(y - bottom)
                    val distance = hypot(x - if (nearLeft) left else right, y - if (nearTop) top else bottom)
                    val corner = distance < 40.dp.toPx()
                    if (!corner && (x !in left..right || y !in top..bottom)) return@awaitEachGesture
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        val dx = (change.position.x - x) / size.width
                        val dy = (change.position.y - y) / size.height
                        onRect(if (corner) start.moveCorner(nearLeft, nearTop, dx, dy) else start.moveBy(dx, dy))
                    }
                }
            },
    ) {
        drawImageWithDrawings(imageBitmap, drawings, currentCrop, CropRect.FULL)
        val r = rect()
        val topLeft = Offset(r.left * size.width, r.top * size.height)
        val area = Size(r.width * size.width, r.height * size.height)
        clipRect(topLeft.x, topLeft.y, topLeft.x + area.width, topLeft.y + area.height, ClipOp.Difference) {
            drawRect(Color.Black.copy(alpha = 0.6f))
        }
        drawRect(Color.White, topLeft, area, style = Stroke(2.dp.toPx()))
        for (x in listOf(topLeft.x, topLeft.x + area.width)) {
            for (y in listOf(topLeft.y, topLeft.y + area.height)) drawCircle(Color.White, 9.dp.toPx(), Offset(x, y))
        }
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

/** Beskär bilden och bränner in ritningarna. Samma ritkod som på skärmen, så resultatet är detsamma. */
fun renderDrawings(image: Bitmap, drawings: List<Drawing>, crop: CropRect?): Bitmap {
    val area = crop ?: CropRect.FULL
    val width = (image.width * area.width).roundToInt().coerceAtLeast(1)
    val height = (image.height * area.height).roundToInt().coerceAtLeast(1)
    val target = ImageBitmap(width, height)
    CanvasDrawScope().draw(
        Density(1f),
        LayoutDirection.Ltr,
        Canvas(target),
        Size(width.toFloat(), height.toFloat()),
    ) { drawImageWithDrawings(image.asImageBitmap(), drawings, area, area) }
    return target.asAndroidBitmap()
}

/** Fyller ytan med delen [visible] av bilden. Linjebredden följer beskärningen [crop], inte zoomen. */
private fun DrawScope.drawImageWithDrawings(image: ImageBitmap, drawings: List<Drawing>, crop: CropRect, visible: CropRect) {
    val full = Size(size.width / visible.width, size.height / visible.height)
    val strokeWidth = DrawGeometry.strokeWidth(full.width * crop.width, full.height * crop.height)
    withTransform({
        clipRect()
        translate(-visible.left * full.width, -visible.top * full.height)
    }) {
        drawImage(image, dstSize = IntSize(full.width.roundToInt(), full.height.roundToInt()))
        drawings.forEach { drawDrawing(it, full, strokeWidth) }
    }
}

/** [full] är hela bildens storlek på ytan. */
private fun DrawScope.drawDrawing(drawing: Drawing, full: Size, width: Float) {
    if (drawing.points.size < 2) return
    val points = drawing.points.map { ImagePoint(it.x * full.width, it.y * full.height) }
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
