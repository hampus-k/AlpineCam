package com.alpinecam.ui.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.data.db.AnalysisEntity
import com.alpinecam.data.db.fullName
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.Viewport
import com.alpinecam.ui.common.formatPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val HeaderHeight = 56.dp
private val SPEEDS = listOf(1f to "1x", 0.5f to "1/2x", 0.25f to "1/4x")

/** Titta på ett klipp och analysera åkaren med text och stillbilder (AN-01–AN-10). */
@Composable
fun AnalysisScreen(vm: AnalysisViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val clip = state.clip
    val uri = clip?.uri?.takeIf { clip.status == ClipStatus.DONE }
    val context = LocalContext.current
    LaunchedEffect(vm.finished) { if (vm.finished) onBack() }

    // Filmen visas medan man väljer en ny stillbild till en analys som ändras.
    val picking = vm.draft?.stage == DraftStage.PICK_STILL
    // Ett klipp med analyser öppnas på bilderna och texterna. Filmen visas först när man ber om den.
    var mediaRequested by rememberSaveable { mutableStateOf(false) }
    var startMs by rememberSaveable { mutableLongStateOf(0) }
    val mediaVisible = picking || mediaRequested || state.analyses.isEmpty()

    val player = remember(uri, clip?.type, mediaVisible) {
        if (mediaVisible && uri != null && clip.type == ClipType.VIDEO) {
            ClipPlayer(context, Uri.parse(uri), if (picking) vm.draft?.positionMs ?: 0 else startMs)
        } else {
            null
        }
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player?.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { player?.redraw() }

    var viewport by remember(uri, mediaVisible) { mutableStateOf(Viewport()) }
    val photo by produceState<PhotoState>(PhotoState.Loading, uri, clip?.type) {
        value = if (uri != null && clip.type == ClipType.PHOTO) {
            loadPhoto(context, Uri.parse(uri))?.let { PhotoState.Loaded(it) } ?: PhotoState.Failed
        } else {
            PhotoState.Loading
        }
    }

    val showPosition: (Long) -> Unit = {
        startMs = it
        mediaRequested = true
    }
    val showMedia = { showPosition(0) }
    // Tillbaka från filmen leder till analyserna, om det finns några.
    val backToAnalyses = mediaRequested && state.analyses.isNotEmpty()
    val back: () -> Unit = when {
        picking -> vm::revertDraft
        backToAnalyses -> ({ mediaRequested = false })
        else -> onBack
    }
    BackHandler(enabled = picking || backToAnalyses, onBack = back)

    val takeStill: () -> Unit = {
        if (player != null) {
            player.pause()
            val frame = player.captureFrame()
            vm.drawOn(frame, frame?.let { viewport.crop(it.width, it.height) }, player.shownPositionMs)
        } else {
            val frame = (photo as? PhotoState.Loaded)?.bitmap
            vm.drawOn(frame, frame?.let { viewport.crop(it.width, it.height) }, null)
        }
    }

    // Surface ger text och ikoner rätt färg även i mörkt läge.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        ) {
            val landscape = maxWidth > maxHeight
            if (!mediaVisible) {
                val maxImageHeight = if (landscape) maxHeight - HeaderHeight - 16.dp else maxHeight * 0.6f
                Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Header(state, back, Modifier.weight(1f))
                        if (landscape && uri != null) ShowMediaButton(clip.type, showMedia, Modifier.padding(end = 8.dp))
                    }
                    AnalysisList(
                        vm = vm,
                        analyses = state.analyses,
                        landscape = landscape,
                        maxImageHeight = maxImageHeight,
                        onShowPosition = if (uri != null && clip.type == ClipType.VIDEO) showPosition else null,
                        modifier = Modifier.weight(1f),
                    )
                    if (!landscape && uri != null) {
                        ShowMediaButton(clip.type, showMedia, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    }
                }
            } else {
                // Videovyn har samma plats i trädet i båda lägena, så att bilden finns kvar när telefonen vrids.
                val ratio = player?.aspectRatio
                    ?: (photo as? PhotoState.Loaded)?.run { bitmap.width.toFloat() / bitmap.height }
                    ?: (16f / 9f)
                val panelWidth = if (landscape) min(300.dp, maxWidth * 0.4f) else maxWidth
                val controlsHeight = if (player == null) 0.dp else 104.dp
                val mediaHeight = if (landscape) maxHeight else min(maxWidth / ratio, maxHeight * 0.5f) + controlsHeight
                val panelHeight = if (landscape) maxHeight else maxHeight - HeaderHeight - mediaHeight

                Column(
                    Modifier
                        .padding(top = if (landscape) 0.dp else HeaderHeight)
                        .size(if (landscape) maxWidth - panelWidth else maxWidth, mediaHeight),
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                        when {
                            clip == null -> Unit
                            clip.status == ClipStatus.MISSING -> Text(stringResource(R.string.clip_missing), color = Color.White)
                            player != null -> {
                                ZoomableBox(ratio, viewport, { viewport = it }) {
                                    AndroidView(
                                        factory = { TextureView(it).also(player::attach) },
                                        onRelease = player::detach,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (player.hasError) {
                                    Text(stringResource(R.string.playback_error), Modifier.padding(16.dp), color = Color.White)
                                }
                            }
                            else -> when (val p = photo) {
                                PhotoState.Loading -> Unit
                                PhotoState.Failed -> Text(stringResource(R.string.photo_error), color = Color.White)
                                is PhotoState.Loaded -> ZoomableBox(ratio, viewport, { viewport = it }) {
                                    Image(p.bitmap.asImageBitmap(), stringResource(R.string.photo), Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                    if (player != null) PlayerControls(player, Modifier.height(controlsHeight))
                }

                Column(Modifier.align(Alignment.BottomEnd).size(panelWidth, panelHeight)) {
                    if (landscape) Header(state, back)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val padding = PaddingValues(horizontal = 8.dp)
                        Button(
                            onClick = takeStill,
                            enabled = if (player != null) !player.hasError else photo is PhotoState.Loaded,
                            contentPadding = padding,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        ) {
                            Icon(Icons.Default.Draw, null)
                            Text(stringResource(R.string.take_still), Modifier.padding(start = 8.dp), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                if (picking) {
                                    vm.revertDraft()
                                } else {
                                    player?.pause()
                                    vm.writeText()
                                }
                            },
                            enabled = clip != null,
                            contentPadding = padding,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        ) {
                            Icon(if (picking) Icons.Default.Close else Icons.Default.Edit, null)
                            Text(
                                stringResource(if (picking) R.string.cancel else R.string.write_analysis),
                                Modifier.padding(start = 8.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    if (picking) {
                        Text(
                            stringResource(if (player != null) R.string.pick_still_hint else R.string.pick_still_hint_photo),
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    } else if (clip != null && state.analyses.isEmpty()) {
                        Text(
                            stringResource(if (clip.type == ClipType.VIDEO) R.string.no_analyses else R.string.no_analyses_photo),
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                if (!landscape) Header(state, back)
            }
        }

        vm.draft?.takeIf { !picking }?.let { DraftEditor(vm, it, canPickStill = uri != null) }
    }

    vm.error?.let { error ->
        AlertDialog(
            onDismissRequest = vm::errorShown,
            text = { Text(stringResource(error)) },
            confirmButton = { TextButton(onClick = vm::errorShown) { Text(stringResource(R.string.ok)) } },
        )
    }
}

private sealed interface PhotoState {
    data object Loading : PhotoState
    data object Failed : PhotoState
    data class Loaded(val bitmap: Bitmap) : PhotoState
}

/** Läser fotot nedskalat, så att även stora kamerabilder ryms i minnet. */
private suspend fun loadPhoto(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 3000).coerceAtLeast(1))
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun ShowMediaButton(type: ClipType, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Icon(if (type == ClipType.VIDEO) Icons.Default.PlayArrow else Icons.Default.PhotoCamera, null)
        Text(
            stringResource(if (type == ClipType.VIDEO) R.string.show_video else R.string.show_photo),
            Modifier.padding(start = 8.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun Header(state: AnalysisState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val run = state.clip?.runNumber?.let { stringResource(R.string.run_number, it) }
    val name = state.racer?.fullName ?: stringResource(R.string.unknown_racer)
    Row(modifier.fillMaxWidth().height(HeaderHeight), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        Text(
            if (state.clip == null) "" else listOfNotNull(name, run).joinToString(" · "),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 8.dp),
        )
    }
}

/** Nyp för att zooma in på åkaren. Stillbilden tar med just det som syns. */
@Composable
private fun ZoomableBox(ratio: Float, viewport: Viewport, onViewport: (Viewport) -> Unit, content: @Composable () -> Unit) {
    val current by rememberUpdatedState(viewport)
    Box(
        Modifier
            .aspectRatio(ratio)
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { focus, pan, zoom, _ ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    onViewport(current.transform(focus.x / w, focus.y / h, pan.x / w, pan.y / h, zoom))
                }
            },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = viewport.scale
                scaleY = viewport.scale
                translationX = -viewport.left * viewport.scale * size.width
                translationY = -viewport.top * viewport.scale * size.height
            },
        ) { content() }
    }
}

@Composable
private fun PlayerControls(player: ClipPlayer, modifier: Modifier) {
    val view = LocalView.current
    LaunchedEffect(player, player.isPlaying) {
        while (player.isPlaying) withFrameMillis { player.updatePosition() }
        player.updatePosition()
    }
    DisposableEffect(player.isPlaying) {
        view.keepScreenOn = player.isPlaying
        onDispose { view.keepScreenOn = false }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = player.positionMs.toFloat(),
                onValueChange = { player.seekTo(it.toLong()) },
                valueRange = 0f..player.durationMs.coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f),
            )
            Text(formatPosition(player.positionMs), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
        }
        Row(
            Modifier.fillMaxWidth().height(56.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(Icons.Default.SkipPrevious, stringResource(R.string.previous_frame)) { player.step(-1) }
            if (player.isPlaying) {
                ControlButton(Icons.Default.Pause, stringResource(R.string.pause), player::togglePlay)
            } else {
                ControlButton(Icons.Default.PlayArrow, stringResource(R.string.play), player::togglePlay)
            }
            ControlButton(Icons.Default.SkipNext, stringResource(R.string.next_frame)) { player.step(1) }
            val index = SPEEDS.indexOfFirst { it.first == player.speed }
            val label = SPEEDS[index].second
            val description = stringResource(R.string.playback_speed, label)
            TextButton(
                onClick = { player.changeSpeed(SPEEDS[(index + 1) % SPEEDS.size].first) },
                modifier = Modifier.size(72.dp, 56.dp).semantics { contentDescription = description },
            ) { Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(56.dp)) { Icon(icon, label, Modifier.size(36.dp)) }
}

@Composable
private fun AnalysisList(
    vm: AnalysisViewModel,
    analyses: List<AnalysisEntity>,
    landscape: Boolean,
    maxImageHeight: Dp,
    onShowPosition: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf<AnalysisEntity?>(null) }
    var fullScreen by remember { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 4.dp, bottom = 24.dp)) {
        items(analyses, key = { it.id }) { a ->
            val image: @Composable (Modifier) -> Unit = { m ->
                a.imageFile?.let { file ->
                    AnalysisImage(
                        vm,
                        file,
                        preview = true,
                        m.heightIn(max = maxImageHeight).fillMaxWidth().padding(end = 12.dp).clickable { fullScreen = file },
                    )
                }
            }
            val details: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = { vm.edit(a) }) { Icon(Icons.Default.Edit, stringResource(R.string.edit_analysis)) }
                    IconButton(onClick = { confirmDelete = a }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                }
                if (a.positionMs != null && onShowPosition != null) {
                    TextButton(onClick = { onShowPosition(a.positionMs) }, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.show_in_video, formatPosition(a.positionMs)))
                    }
                }
            }
            if (landscape) {
                Row(Modifier.padding(vertical = 8.dp)) {
                    image(Modifier.weight(1f))
                    Column(Modifier.weight(1f)) { details() }
                }
            } else {
                Column(Modifier.padding(vertical = 8.dp)) {
                    image(Modifier)
                    details()
                }
            }
            HorizontalDivider()
        }
    }

    confirmDelete?.let { a ->
        ConfirmDialog(stringResource(R.string.delete_analysis_title), stringResource(R.string.delete), { confirmDelete = null }) {
            vm.delete(a)
        }
    }
    fullScreen?.let { file ->
        Dialog(onDismissRequest = { fullScreen = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                Modifier.fillMaxSize().background(Color.Black).clickable { fullScreen = null },
                contentAlignment = Alignment.Center,
            ) { AnalysisImage(vm, file, preview = false, Modifier.fillMaxSize()) }
        }
    }
}

@Composable
private fun AnalysisImage(vm: AnalysisViewModel, file: String, preview: Boolean, modifier: Modifier) {
    val bitmap by produceState<Bitmap?>(null, file) { value = vm.loadImage(file, preview) }
    val bmp = bitmap
    if (bmp == null) {
        Box(modifier.heightIn(min = 120.dp))
    } else {
        DrawnImage(bmp, modifier)
    }
}

/** Bilden fyller bredden (eller höjden) även när den är liten, t.ex. efter en kraftig zoom. */
@Composable
private fun DrawnImage(bitmap: Bitmap, modifier: Modifier) {
    Image(
        bitmap.asImageBitmap(),
        stringResource(R.string.analysis_image),
        modifier.wrapContentSize().aspectRatio(bitmap.width.toFloat() / bitmap.height),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun ConfirmDialog(title: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) { Text(action, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Ny eller ändrad analys: ritvyn eller texten. En ny stillbild börjar i ritvyn. */
@Composable
private fun DraftEditor(vm: AnalysisViewModel, draft: AnalysisDraft, canPickStill: Boolean) {
    // Vad som händer om användaren bekräftar att ändringarna ska kastas.
    var onDiscard by remember { mutableStateOf<(() -> Unit)?>(null) }

    Surface(Modifier.fillMaxSize()) {
        if (draft.stage == DraftStage.DRAW && draft.image != null) {
            val previous = draft.previous
            val close = {
                if (previous == null) {
                    if (draft.hasChanges) onDiscard = vm::discardDraft else vm.discardDraft()
                } else {
                    val touched = if (draft.image === previous.image) {
                        draft.drawings != previous.drawings || draft.crop != previous.crop
                    } else {
                        draft.drawings.isNotEmpty() || draft.crop != null
                    }
                    if (touched) onDiscard = vm::revertDraft else vm.revertDraft()
                }
            }
            BackHandler(onBack = close)
            DrawScreen(
                image = draft.image,
                drawings = draft.drawings,
                crop = draft.crop,
                onChange = { change -> vm.updateDraft { it.copy(drawings = change(it.drawings)) } },
                onCrop = { crop -> vm.updateDraft { it.copy(crop = crop) } },
                onClose = close,
                onDone = { vm.updateDraft { it.copy(stage = DraftStage.TEXT, previous = null) } },
            )
        } else {
            val back = {
                when {
                    draft.existing == null && draft.image != null -> vm.updateDraft { it.copy(stage = DraftStage.DRAW) }
                    draft.hasChanges -> onDiscard = vm::discardDraft
                    else -> vm.discardDraft()
                }
            }
            BackHandler(onBack = back)
            TextEditor(vm, draft, canPickStill, back)
        }
    }

    onDiscard?.let { discard ->
        ConfirmDialog(stringResource(R.string.discard_title), stringResource(R.string.discard), { onDiscard = null }, discard)
    }
}

@Composable
private fun TextEditor(vm: AnalysisViewModel, draft: AnalysisDraft, canPickStill: Boolean, onBack: () -> Unit) {
    val preview by produceState<Bitmap?>(null, draft.image, draft.drawings, draft.crop) {
        value = draft.image?.let { withContext(Dispatchers.Default) { renderDrawings(it, draft.drawings, draft.crop) } }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = !vm.saving) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
            }
            Text(stringResource(R.string.analysis_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Button(onClick = vm::save, enabled = draft.canSave && !vm.saving, modifier = Modifier.padding(end = 8.dp)) {
                Text(stringResource(R.string.save))
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Texten först, så att fältet syns ovanför tangentbordet även i liggande läge.
            OutlinedTextField(
                value = draft.text,
                // En äldre text som redan är längre får vara kvar, men inte växa.
                onValueChange = { text -> vm.updateDraft { it.copy(text = text.take(maxOf(MAX_TEXT, it.text.length))) } },
                label = { Text(stringResource(R.string.analysis_text)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val buttonModifier = Modifier.weight(1f).heightIn(min = 56.dp)
                val padding = PaddingValues(horizontal = 8.dp)
                if (draft.image != null) {
                    OutlinedButton(vm::draw, buttonModifier, enabled = !vm.saving, contentPadding = padding) {
                        Icon(Icons.Default.Draw, null)
                        Text(stringResource(R.string.draw), Modifier.padding(start = 8.dp), maxLines = 1)
                    }
                }
                OutlinedButton(vm::pickStill, buttonModifier, enabled = canPickStill && !vm.saving, contentPadding = padding) {
                    Icon(Icons.Default.PhotoCamera, null)
                    Text(
                        stringResource(if (draft.image != null) R.string.change_still else R.string.add_still),
                        Modifier.padding(start = 8.dp),
                        maxLines = 1,
                    )
                }
            }
            preview?.let { DrawnImage(it, Modifier.fillMaxWidth()) }
        }
    }
}

/** Längsta kommentaren SSLK Pass tar emot. */
private const val MAX_TEXT = 1000
