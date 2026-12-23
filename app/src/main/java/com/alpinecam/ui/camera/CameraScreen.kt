package com.alpinecam.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.VolumeKey
import com.alpinecam.VolumeKeys
import com.alpinecam.camera.ZoomInfo
import com.alpinecam.data.db.fullName
import com.alpinecam.ui.common.formatDuration
import com.alpinecam.ui.theme.Amber
import com.alpinecam.ui.theme.RecordRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale

/** Minsta tryckyta i kameravyn (NF-06). */
private val TouchTarget = 56.dp

@Composable
fun CameraScreen(vm: CameraViewModel, volumeKeys: VolumeKeys, onBack: () -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    LaunchedEffect(Unit) { if (!hasPermission) launcher.launch(Manifest.permission.CAMERA) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission) {
            CameraContent(vm, volumeKeys, onBack)
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.camera_permission_needed), color = Color.White)
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                    Text(stringResource(R.string.grant_permission))
                }
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            }
        }
    }
}

@Composable
private fun CameraContent(vm: CameraViewModel, volumeKeys: VolumeKeys, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val zoom by vm.zoom.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }

    // Kameran kopplas till skärmens livscykel och släpps när vyn stängs.
    DisposableEffect(lifecycleOwner) {
        onDispose { vm.unbindCamera() }
    }
    LaunchedEffect(lifecycleOwner) { vm.bindCamera(lifecycleOwner, previewView) }

    // Volymknapparna styr inspelningen bara när kameravyn är öppen.
    DisposableEffect(Unit) {
        volumeKeys.active = true
        view.keepScreenOn = true
        onDispose {
            volumeKeys.active = false
            view.keepScreenOn = false
        }
    }
    LaunchedEffect(Unit) { volumeKeys.presses.collect { vm.toggleRecording() } }
    // Hålls en volymknapp nere zoomar den i stället: upp = in, ned = ut.
    LaunchedEffect(Unit) {
        volumeKeys.held.collectLatest { held ->
            if (held != null) {
                delay(VolumeKeys.HOLD_MS)
                vm.zoomWhileHeld(zoomIn = held.key == VolumeKey.UP)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ -> if (zoomChange != 1f) vm.zoomBy(zoomChange) }
                },
        )
        if (state.photoFlash) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.5f)))

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (maxWidth > maxHeight) {
                LandscapeOverlay(state, zoom, vm, onBack)
            } else {
                PortraitOverlay(state, zoom, vm, onBack)
            }
        }
    }
}

@Composable
private fun PortraitOverlay(state: CameraUiState, zoom: ZoomInfo, vm: CameraViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state, onBack)
        Banners(state, vm)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ZoomWheel(
                zoom.ratio, zoom.min, zoom.max,
                orientation = Orientation.Horizontal,
                description = stringResource(R.string.zoom_wheel),
                onZoomBy = vm::zoomBy,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
        }
        state.undo?.let { undo ->
            UndoBar(undo, onUndo = vm::undoLast, onDismiss = vm::dismissUndo)
        }
        RacerSelector(state, onSelect = vm::selectRacer)
        Controls(state, zoom.max, zoom.ratio, vm)
    }
}

/**
 * Liggande läge (det vanliga vid filmning i backen): åkarlistan i en smal kolumn till vänster,
 * kontrollerna i en smal kolumn till höger och en kompakt statusrad uppe till vänster, så att
 * bilden får så mycket plats som möjligt. Kolumnerna hamnar till stor del i de svarta kanterna
 * som 16:9-bilden lämnar på en avlång telefon.
 */
@Composable
private fun LandscapeOverlay(state: CameraUiState, zoom: ZoomInfo, vm: CameraViewModel, onBack: () -> Unit) {
    Row(Modifier.fillMaxSize()) {
        RacerColumn(state, onSelect = vm::selectRacer, modifier = Modifier.width(128.dp).fillMaxHeight())
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxWidth().align(Alignment.TopStart)) {
                CompactTopBar(state, onBack)
                Banners(state, vm)
            }
            ZoomWheel(
                zoom.ratio, zoom.min, zoom.max,
                orientation = Orientation.Vertical,
                description = stringResource(R.string.zoom_wheel),
                onZoomBy = vm::zoomBy,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            state.undo?.let { undo ->
                UndoBar(
                    undo,
                    onUndo = vm::undoLast,
                    onDismiss = vm::dismissUndo,
                    modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 460.dp),
                )
            }
        }
        SideControls(state, zoom.max, zoom.ratio, vm, modifier = Modifier.width(104.dp).fillMaxHeight())
    }
}

@Composable
private fun Banners(state: CameraUiState, vm: CameraViewModel) {
    if (state.lowStorage) {
        Banner(stringResource(R.string.low_storage_warning), Amber, Color.Black)
    }
    if (state.cameraError) {
        Banner(stringResource(R.string.camera_error), RecordRed, Color.White)
    }
    if (state.saveFailed) {
        Banner(stringResource(R.string.save_failed), RecordRed, Color.White, onClick = vm::clearSaveFailed)
    }
}

/** En rad med vald åkare, inspelningstid och status, bara så bred som innehållet. */
@Composable
private fun CompactTopBar(state: CameraUiState, onBack: () -> Unit) {
    val racer = state.selectedRacer
    val group = racer?.let { state.groupsByRacer[it.id]?.firstOrNull() }
    Row(
        Modifier
            .padding(start = 4.dp, top = 4.dp, end = 4.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = !state.isRecording, modifier = Modifier.size(TouchTarget)) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                stringResource(R.string.back),
                tint = if (state.isRecording) Color.White.copy(alpha = 0.4f) else Color.White,
            )
        }
        if (group != null) Box(Modifier.size(12.dp).clip(CircleShape).background(Color(group.color)))
        Text(
            racer?.fullName ?: stringResource(R.string.unknown_racer),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp).widthIn(max = 220.dp),
        )
        if (state.isRecording) {
            Box(Modifier.padding(start = 12.dp).size(12.dp).clip(CircleShape).background(RecordRed))
            Text(
                formatDuration(state.recordingMs),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Text(
            buildString {
                append(if (state.freeBytes >= 0) formatGb(state.freeBytes) else "–")
                append(" · ")
                append(state.batteryPercent?.let { "$it %" } ?: "–")
                if (state.frameRate > 0) append(" · ${state.frameRate} fps")
            },
            color = if (state.lowStorage || (state.batteryPercent ?: 100) <= 15) Amber else Color.White.copy(alpha = 0.85f),
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun TopBar(state: CameraUiState, onBack: () -> Unit) {
    val racer = state.selectedRacer
    val group = racer?.let { state.groupsByRacer[it.id]?.firstOrNull() }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = !state.isRecording, modifier = Modifier.size(TouchTarget)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(
                racer?.fullName ?: stringResource(R.string.unknown_racer),
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (group != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(Color(group.color)))
                    Text(group.name, color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (state.isRecording) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(RecordRed))
                    Text(
                        formatDuration(state.recordingMs),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SdStorage, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(
                    if (state.freeBytes >= 0) formatGb(state.freeBytes) else "–",
                    color = if (state.lowStorage) Amber else Color.White,
                    fontSize = 16.sp,
                )
                Icon(Icons.Default.BatteryStd, null, tint = Color.White, modifier = Modifier.padding(start = 8.dp).size(18.dp))
                Text(
                    state.batteryPercent?.let { "$it %" } ?: "–",
                    color = if ((state.batteryPercent ?: 100) <= 15) Amber else Color.White,
                    fontSize = 16.sp,
                )
            }
            if (state.frameRate > 0) {
                Text(stringResource(R.string.fps_label, state.frameRate), color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

private fun formatGb(bytes: Long) = String.format(Locale.forLanguageTag("sv"), "%.1f GB", bytes / 1_000_000_000.0)

@Composable
private fun Banner(text: String, background: Color, textColor: Color, onClick: (() -> Unit)? = null) {
    Text(
        text,
        color = textColor,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(12.dp),
    )
}

@Composable
private fun UndoBar(undo: UndoInfo, onUndo: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xEE202020))
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val who = undo.label.ifBlank { stringResource(R.string.unknown_racer) }
        val text = undo.runNumber?.let { stringResource(R.string.clip_saved_run, who, it) }
            ?: stringResource(R.string.clip_saved, who)
        Text(text, color = Color.White, fontSize = 18.sp, modifier = Modifier.weight(1f).clickable(onClick = onDismiss))
        TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = TouchTarget)) {
            Text(stringResource(R.string.undo), color = Amber, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RacerSelector(state: CameraUiState, onSelect: (Long?) -> Unit) {
    val listState = rememberLazyListState()
    // Index 0 är "Okänd", deltagarna följer i startordning.
    val selectedIndex = if (state.selectedRacerId == null) 0 else
        state.participants.indexOfFirst { it.racer.id == state.selectedRacerId } + 1
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(maxOf(selectedIndex - 1, 0))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)),
    ) {
        item(key = "unknown") {
            RacerChip(
                label = stringResource(R.string.unknown_short),
                color = null,
                selected = state.selectedRacerId == null,
                enabled = !state.busy,
                onClick = { onSelect(null) },
                recording = state.isRecording,
            )
        }
        itemsIndexed(state.participants, key = { _, p -> p.racer.id }) { _, p ->
            RacerChip(
                label = "${p.racer.firstName} ${p.racer.lastName.take(1)}".trim(),
                color = state.groupsByRacer[p.racer.id]?.firstOrNull()?.color?.let { Color(it) },
                selected = state.selectedRacerId == p.racer.id,
                enabled = !state.busy,
                onClick = { onSelect(p.racer.id) },
                recording = state.isRecording,
            )
        }
    }
}

/** Åkarväljaren som en lodrät lista, för liggande läge. */
@Composable
private fun RacerColumn(state: CameraUiState, onSelect: (Long?) -> Unit, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val selectedIndex = if (state.selectedRacerId == null) 0 else
        state.participants.indexOfFirst { it.racer.id == state.selectedRacerId } + 1
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(maxOf(selectedIndex - 1, 0))
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.background(Color.Black.copy(alpha = 0.4f)),
    ) {
        item(key = "unknown") {
            RacerChip(
                label = stringResource(R.string.unknown_short),
                color = null,
                selected = state.selectedRacerId == null,
                enabled = !state.busy,
                onClick = { onSelect(null) },
                modifier = Modifier.fillMaxWidth(),
                recording = state.isRecording,
                fontSize = 17.sp,
            )
        }
        items(state.participants, key = { p -> p.racer.id }) { p ->
            RacerChip(
                label = "${p.racer.firstName} ${p.racer.lastName.take(1)}".trim(),
                color = state.groupsByRacer[p.racer.id]?.firstOrNull()?.color?.let { Color(it) },
                selected = state.selectedRacerId == p.racer.id,
                enabled = !state.busy,
                onClick = { onSelect(p.racer.id) },
                modifier = Modifier.fillMaxWidth(),
                recording = state.isRecording,
                fontSize = 17.sp,
            )
        }
    }
}

/** Kontrollerna som en lodrät kolumn, för liggande läge. */
@Composable
private fun SideControls(state: CameraUiState, maxZoom: Float, zoomRatio: Float, vm: CameraViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.4f))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        if (state.photoSupported) {
            PhotoButton(enabled = state.cameraReady, onClick = vm::takePhoto, size = TouchTarget)
        }
        RecordButton(state.isRecording, enabled = state.cameraReady && !state.busy, onClick = vm::toggleRecording, size = 80.dp)
        ZoomSteps(maxZoom, zoomRatio, vm::setZoom)
    }
}

@Composable
private fun ZoomSteps(maxZoom: Float, zoomRatio: Float, onZoom: (Float) -> Unit) {
    // Fasta zoomsteg (IN-10). 5x visas bara om kameran klarar det.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(1f, 2f, 5f).filter { it <= maxZoom + 0.01f }.forEach { step ->
            val active = kotlin.math.abs(zoomRatio - step) < 0.05f
            Text(
                if (step == 1f) "1x" else "${step.toInt()}x",
                color = if (active) Amber else Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onZoom(step) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PhotoButton(enabled: Boolean, onClick: () -> Unit, size: Dp = 64.dp) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.2f)),
    ) {
        Icon(
            Icons.Default.CameraAlt,
            stringResource(R.string.take_photo),
            tint = Color.White,
            modifier = Modifier.size(size / 2),
        )
    }
}

@Composable
private fun RacerChip(
    label: String,
    color: Color?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    recording: Boolean = false,
    fontSize: TextUnit = 20.sp,
) {
    val shape = RoundedCornerShape(28.dp)
    val borderColor = when {
        selected && recording -> RecordRed
        selected -> Amber
        else -> Color.White.copy(alpha = 0.6f)
    }
    Row(
        modifier
            .heightIn(min = TouchTarget)
            .widthIn(min = 72.dp)
            .clip(shape)
            .background(if (selected) Color.White else Color.Black.copy(alpha = 0.6f))
            .border(if (selected && recording) 3.dp else 2.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (color != null) Box(Modifier.size(14.dp).clip(CircleShape).background(color))
        Text(
            label,
            color = if (selected) Color.Black else Color.White,
            fontSize = fontSize,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (color != null) 8.dp else 0.dp),
        )
    }
}

@Composable
private fun Controls(state: CameraUiState, maxZoom: Float, zoomRatio: Float, vm: CameraViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            ZoomSteps(maxZoom, zoomRatio, vm::setZoom)
        }
        RecordButton(state.isRecording, enabled = state.cameraReady && !state.busy, onClick = vm::toggleRecording)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (state.photoSupported) PhotoButton(enabled = state.cameraReady, onClick = vm::takePhoto)
        }
    }
}

@Composable
private fun RecordButton(recording: Boolean, enabled: Boolean, onClick: () -> Unit, size: Dp = 88.dp) {
    val label = stringResource(if (recording) R.string.stop_recording else R.string.start_recording)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .border(5.dp, Color.White, CircleShape)
            .clickable(enabled = enabled || recording, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(if (recording) size * 0.41f else size * 0.77f)
                .clip(if (recording) RoundedCornerShape(6.dp) else CircleShape)
                .background(if (enabled || recording) RecordRed else Color.Gray),
        )
    }
}

