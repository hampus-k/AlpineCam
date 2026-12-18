package com.alpinecam.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.VolumeKeys
import com.alpinecam.data.db.fullName
import com.alpinecam.ui.common.formatDuration
import com.alpinecam.ui.theme.Amber
import com.alpinecam.ui.theme.RecordRed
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

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(state, onBack)
            if (state.lowStorage) {
                Banner(stringResource(R.string.low_storage_warning), Amber, Color.Black)
            }
            if (state.cameraError) {
                Banner(stringResource(R.string.camera_error), RecordRed, Color.White)
            }
            if (state.saveFailed) {
                Banner(stringResource(R.string.save_failed), RecordRed, Color.White, onClick = vm::clearSaveFailed)
            }
            Box(Modifier.weight(1f).fillMaxWidth())
            state.undo?.let { undo ->
                UndoBar(undo, onUndo = vm::undoLast, onDismiss = vm::dismissUndo)
            }
            RacerSelector(state, onSelect = vm::selectRacer)
            Controls(state, zoom.max, zoom.ratio, vm)
        }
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
private fun UndoBar(undo: UndoInfo, onUndo: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier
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
                enabled = !state.isRecording,
                onClick = { onSelect(null) },
            )
        }
        itemsIndexed(state.participants, key = { _, p -> p.racer.id }) { _, p ->
            RacerChip(
                label = "${p.racer.firstName} ${p.racer.lastName.take(1)}".trim(),
                color = state.groupsByRacer[p.racer.id]?.firstOrNull()?.color?.let { Color(it) },
                selected = state.selectedRacerId == p.racer.id,
                enabled = !state.isRecording,
                onClick = { onSelect(p.racer.id) },
            )
        }
    }
}

@Composable
private fun RacerChip(label: String, color: Color?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .heightIn(min = TouchTarget)
            .widthIn(min = 72.dp)
            .clip(shape)
            .background(if (selected) Color.White else Color.Black.copy(alpha = 0.6f))
            .border(2.dp, if (selected) Amber else Color.White.copy(alpha = 0.6f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (color != null) Box(Modifier.size(14.dp).clip(CircleShape).background(color))
        Text(
            label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 20.sp,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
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
        // Fasta zoomsteg (IN-10). 5x visas bara om kameran klarar det.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1f, 2f, 5f).filter { it <= maxZoom + 0.01f }.forEach { step ->
                val active = kotlin.math.abs(zoomRatio - step) < 0.05f
                Text(
                    if (step == 1f) "1x" else "${step.toInt()}x",
                    color = if (active) Amber else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { vm.setZoom(step) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        RecordButton(state.isRecording, enabled = state.cameraReady && !state.busy, onClick = vm::toggleRecording)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (state.photoSupported) {
                IconButton(
                    onClick = vm::takePhoto,
                    enabled = state.cameraReady,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                ) {
                    Icon(
                        Icons.Default.CameraAlt,
                        stringResource(R.string.take_photo),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordButton(recording: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (recording) R.string.stop_recording else R.string.start_recording)
    Box(
        Modifier
            .size(88.dp)
            .clip(CircleShape)
            .border(5.dp, Color.White, CircleShape)
            .clickable(enabled = enabled || recording, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(if (recording) 36.dp else 68.dp)
                .clip(if (recording) RoundedCornerShape(6.dp) else CircleShape)
                .background(if (enabled || recording) RecordRed else Color.Gray),
        )
    }
}

