package com.alpinecam.ui.session

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.alpinecam.data.youtube.YouTubeSyncStatus
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.AlpineCamApp
import com.alpinecam.R
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.ParticipantRacer
import com.alpinecam.data.db.fullName
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.FileNaming
import com.alpinecam.data.sslk.PublishStatus
import com.alpinecam.data.sslk.SslkRepository
import com.alpinecam.domain.SessionStatus
import com.alpinecam.domain.YouTubeLinks
import com.alpinecam.ui.common.disciplineLabel
import com.alpinecam.ui.common.formatDateTime
import com.alpinecam.ui.common.formatDuration
import com.alpinecam.ui.common.statusLabel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    vm: SessionDetailViewModel,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onCamera: () -> Unit,
    onAnalyze: (Long) -> Unit,
    onDeleted: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val analyzedClips by vm.analyzedClips.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(0) }
    var deleteDialogCount by remember { mutableStateOf<Int?>(null) }
    var confirmDeleteClips by remember { mutableStateOf<Set<Long>?>(null) }
    var retagClip by remember { mutableStateOf<ClipEntity?>(null) }
    var youtubeClip by remember { mutableStateOf<ClipEntity?>(null) }
    val picker by vm.picker.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    // Notisen visar uppladdningens förlopp. Synken körs även om användaren säger nej.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.syncToYoutube()
    }
    val startYoutubeSync = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.syncToYoutube()
        }
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(m.res, *m.args.toTypedArray()))
        vm.messageShown()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.verifyFiles() }
    LaunchedEffect(deleted) { if (deleted) onDeleted() }

    val session = state.session
    val selecting = state.selection.isNotEmpty()

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text(stringResource(R.string.selected_count, state.selection.size)) },
                    navigationIcon = {
                        IconButton(onClick = vm::clearSelection) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) }
                    },
                    actions = {
                        IconButton(onClick = { confirmDeleteClips = state.selection }) {
                            Icon(Icons.Default.Delete, stringResource(R.string.delete))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(session?.let { formatDateTime(it.date, it.startTime) }.orEmpty()) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                    },
                    actions = {
                        IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, stringResource(R.string.edit_session)) }
                        IconButton(onClick = { scope.launch { deleteDialogCount = vm.totalClipCount() } }) {
                            Icon(Icons.Default.Delete, stringResource(R.string.delete_session))
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (session == null) return@Scaffold
        // Allt ligger i samma lista, så att knapparna alltid går att rulla fram, även liggande.
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "session") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        listOf(session.location.ifBlank { stringResource(R.string.no_location) }, disciplineLabel(session.discipline))
                            .joinToString(" · "),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(statusLabel(session.status), style = MaterialTheme.typography.labelLarge)
                    if (session.note.isNotBlank()) Text(session.note, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onCamera, modifier = Modifier.weight(1f).heightIn(min = 64.dp)) {
                            Icon(Icons.Default.CameraAlt, null)
                            Text(stringResource(R.string.open_camera), Modifier.padding(start = 8.dp))
                        }
                        if (session.status == SessionStatus.FINISHED) {
                            OutlinedButton(
                                onClick = { vm.setStatus(SessionStatus.ONGOING) },
                                modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                            ) { Text(stringResource(R.string.reopen_session)) }
                        } else {
                            OutlinedButton(
                                onClick = { vm.setStatus(SessionStatus.FINISHED) },
                                modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                            ) {
                                Icon(Icons.Default.CheckCircle, null)
                                Text(stringResource(R.string.finish_session), Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
                if (state.youtubeConnected || state.youtubePending > 0) {
                    YouTubePanel(state, onSync = startYoutubeSync, onCancel = vm::cancelYoutubeSync)
                }
                if (state.sslkLoggedIn || session.sslkSessionId != null) {
                    SslkPanel(state, session, onPick = vm::openSslkPicker, onPublish = vm::publishToSslk)
                }
            }
            item(key = "tabs") {
                TabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.tab_clips, state.clipCount)) })
                    Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.tab_participants, state.participants.size)) })
                }
            }
            if (tab == 0) {
                clipItems(
                    state = state,
                    analyzedClips = analyzedClips,
                    onAnalyze = onAnalyze,
                    onToggleSelect = vm::toggleSelection,
                    onRetag = { retagClip = it },
                    onYoutube = { youtubeClip = it },
                    onDelete = { confirmDeleteClips = setOf(it.id) },
                )
            } else {
                participantItems(state.participants, onMove = vm::moveParticipant)
            }
        }
    }

    deleteDialogCount?.let { count ->
        var alsoFiles by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { deleteDialogCount = null },
            title = { Text(stringResource(R.string.delete_session_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.delete_session_text, count))
                    if (count > 0) {
                        Row(
                            Modifier.fillMaxWidth().clickable { alsoFiles = !alsoFiles },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(alsoFiles, { alsoFiles = it })
                            Text(stringResource(R.string.delete_clips_too, count))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { deleteDialogCount = null; vm.deleteSession(alsoFiles) }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteDialogCount = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    confirmDeleteClips?.let { ids ->
        AlertDialog(
            onDismissRequest = { confirmDeleteClips = null },
            title = { Text(stringResource(R.string.delete_clips_title, ids.size)) },
            text = { Text(stringResource(R.string.delete_clips_text)) },
            confirmButton = {
                TextButton(onClick = { vm.deleteClips(ids); confirmDeleteClips = null }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteClips = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    youtubeClip?.let { clip ->
        YoutubeLinkDialog(
            clip = clip,
            onDismiss = { youtubeClip = null },
            onSave = { link -> vm.setYoutubeLink(clip.id, link).also { ok -> if (ok) youtubeClip = null } },
        )
    }

    picker?.let { p ->
        AlertDialog(
            onDismissRequest = vm::closeSslkPicker,
            title = { Text(stringResource(R.string.sslk_pick_session)) },
            text = {
                val list = p.candidates
                when {
                    list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> LazyColumn {
                        if (list.isEmpty()) item { Text(stringResource(R.string.sslk_no_sessions)) }
                        items(list, key = { it.id }) { s ->
                            RetagOption(SslkRepository.titleOf(s), s.id == session?.sslkSessionId) { vm.linkSslkSession(s) }
                        }
                        if (session?.sslkSessionId != null) {
                            item { RetagOption(stringResource(R.string.sslk_unlink_session), false) { vm.linkSslkSession(null) } }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::closeSslkPicker) { Text(stringResource(R.string.cancel)) } },
        )
    }

    retagClip?.let { clip ->
        AlertDialog(
            onDismissRequest = { retagClip = null },
            title = { Text(stringResource(R.string.retag_title)) },
            text = {
                LazyColumn {
                    item {
                        RetagOption(stringResource(R.string.unknown_racer), clip.racerId == null) {
                            vm.retag(clip.id, null); retagClip = null
                        }
                    }
                    items(state.participants, key = { it.racer.id }) { p ->
                        RetagOption(p.racer.fullName, clip.racerId == p.racer.id) {
                            vm.retag(clip.id, p.racer.id); retagClip = null
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { retagClip = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RetagOption(label: String, current: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 16.dp),
    )
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.clipItems(
    state: SessionDetailState,
    analyzedClips: Set<Long>,
    onAnalyze: (Long) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onRetag: (ClipEntity) -> Unit,
    onYoutube: (ClipEntity) -> Unit,
    onDelete: (ClipEntity) -> Unit,
) {
    if (state.clipGroups.isEmpty()) {
        item(key = "no-clips") { EmptyText(R.string.no_clips) }
        return
    }
    val selecting = state.selection.isNotEmpty()
    state.clipGroups.forEach { group ->
        item(key = "header-${group.racer?.id ?: "unknown"}") {
            Text(
                group.racer?.fullName ?: stringResource(R.string.unknown_racer),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        items(group.clips, key = { it.id }) { clip ->
            val context = LocalContext.current
            var menuOpen by remember { mutableStateOf(false) }
            val selected = clip.id in state.selection
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .combinedClickable(
                        onClick = {
                            if (selecting) onToggleSelect(clip.id) else onAnalyze(clip.id)
                        },
                        onLongClick = { onToggleSelect(clip.id) },
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClipThumbnail(clip)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    val runText = clip.runNumber?.let { stringResource(R.string.run_number, it) }
                    val kind = if (clip.type == ClipType.VIDEO) formatDuration(clip.durationMs) else stringResource(R.string.photo)
                    Text(
                        listOfNotNull(runText, kind).joinToString(" · "),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        Instant.ofEpochMilli(clip.startedAt).atZone(ZoneId.systemDefault()).format(timeFormat),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val badges = listOfNotNull(
                        if (clip.id in analyzedClips) stringResource(R.string.analysis_badge) else null,
                        if (clip.youtubeId != null) stringResource(R.string.youtube_badge) else null,
                        when {
                            clip.sslkVideoId != null && (clip.sslkNeedsUpdate || clip.id in state.sslkPendingAnalyses) -> stringResource(R.string.sslk_needs_update)
                            clip.sslkVideoId != null -> stringResource(R.string.sslk_published)
                            else -> null
                        },
                    )
                    if (badges.isNotEmpty()) {
                        Text(badges.joinToString(" · "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    if (clip.status == ClipStatus.MISSING) {
                        Text(
                            stringResource(R.string.clip_missing),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.open_externally)) },
                            onClick = { menuOpen = false; openClip(context, clip) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.retag)) },
                            onClick = { menuOpen = false; onRetag(clip) },
                        )
                        clip.youtubeId?.let { id ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.copy_link)) },
                                onClick = {
                                    menuOpen = false
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(ClipData.newPlainText("YouTube", YouTubeLinks.shareUrl(id)))
                                    Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                        if (clip.type == ClipType.VIDEO) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.youtube_link)) },
                                onClick = { menuOpen = false; onYoutube(clip) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            onClick = { menuOpen = false; onDelete(clip) },
                        )
                    }
                }
            }
            HorizontalDivider()
        }
    }
}

/** Uppladdning av passets videoklipp till YouTube. */
@Composable
private fun YouTubePanel(state: SessionDetailState, onSync: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val status = state.youtubeStatus
        val working = status is YouTubeSyncStatus.Waiting || status is YouTubeSyncStatus.Running
        if (!state.youtubeConnected) {
            Text(stringResource(R.string.youtube_not_connected), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onSync,
                enabled = state.youtubePending > 0 && !working,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text(
                    if (state.youtubePending > 0) stringResource(R.string.youtube_sync, state.youtubePending)
                    else stringResource(R.string.youtube_sync_none)
                )
            }
            if (working) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.youtube_sync_cancel))
                }
            }
        }
        when (status) {
            YouTubeSyncStatus.Idle -> Unit
            is YouTubeSyncStatus.Waiting -> {
                if (status.retrying) {
                    Text(stringResource(R.string.youtube_retrying), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(if (status.wifiOnly) R.string.youtube_waiting_wifi else R.string.youtube_waiting))
                }
            }
            is YouTubeSyncStatus.Running -> {
                val p = status.progress
                if (p == null) {
                    Text(stringResource(R.string.youtube_sync_starting))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text(stringResource(R.string.youtube_sync_progress, p.clipIndex, p.clipCount, p.percent))
                    LinearProgressIndicator(progress = { p.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
            is YouTubeSyncStatus.Done -> {
                val r = status.result
                Text(stringResource(R.string.youtube_sync_done, r.uploaded))
                if (r.dailyLimit && state.youtubePending > 0) {
                    Text(stringResource(R.string.youtube_daily_limit, state.youtubePending), color = MaterialTheme.colorScheme.error)
                } else if (r.failed > 0) {
                    Text(stringResource(R.string.youtube_clips_failed, r.failed), color = MaterialTheme.colorScheme.error)
                }
            }
            is YouTubeSyncStatus.Failed -> Text(
                when {
                    status.needsLogin -> stringResource(R.string.youtube_sync_needs_login)
                    status.reason != null -> stringResource(R.string.youtube_sync_failed_reason, status.reason)
                    else -> stringResource(R.string.youtube_sync_failed)
                },
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** SSLK-pass och publicering för passet (SP-04, SP-05). */
@Composable
private fun SslkPanel(
    state: SessionDetailState,
    session: com.alpinecam.data.db.SessionEntity,
    onPick: () -> Unit,
    onPublish: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.sslk_session), style = MaterialTheme.typography.labelLarge)
                Text(session.sslkSessionTitle ?: stringResource(R.string.sslk_session_none), style = MaterialTheme.typography.bodyLarge)
            }
            if (state.sslkLoggedIn) {
                TextButton(onClick = onPick, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(if (session.sslkSessionId == null) R.string.sslk_link_session else R.string.sslk_change_session))
                }
            }
        }
        val status = state.publishStatus
        val working = status is PublishStatus.Waiting || status is PublishStatus.Running
        if (state.sslkLoggedIn) {
            Button(
                onClick = onPublish,
                enabled = state.sslkPending > 0 && !working,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    if (state.sslkPending > 0) stringResource(R.string.sslk_publish, state.sslkPending)
                    else stringResource(R.string.sslk_publish_none)
                )
            }
        }
        when (status) {
            PublishStatus.Idle -> Unit
            PublishStatus.Waiting -> Text(stringResource(R.string.sslk_publish_waiting))
            PublishStatus.Running -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is PublishStatus.Done -> {
                val r = status.result
                Text(stringResource(R.string.sslk_publish_done, r.created, r.updated, r.deleted))
                r.errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            is PublishStatus.Failed -> Text(
                if (status.loggedOut) stringResource(R.string.sslk_expired) else stringResource(R.string.sslk_publish_failed, status.message),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.sslkMissingYoutube > 0) {
            Text(stringResource(R.string.sslk_publish_hint, state.sslkMissingYoutube), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Klistra in en YouTube-länk på ett klipp, tills YouTube-synken finns i appen. */
@Composable
private fun YoutubeLinkDialog(clip: ClipEntity, onDismiss: () -> Unit, onSave: (String) -> Boolean) {
    var link by rememberSaveable { mutableStateOf(clip.youtubeId?.let { YouTubeLinks.shareUrl(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.youtube_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.youtube_link_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; invalid = false },
                    singleLine = true,
                    isError = invalid,
                    supportingText = { if (invalid) Text(stringResource(R.string.youtube_link_invalid)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (clip.youtubeId != null) {
                    TextButton(onClick = { onSave("") }) { Text(stringResource(R.string.remove)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { invalid = !onSave(link) }, enabled = link.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ClipThumbnail(clip: ClipEntity) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, clip.uri, clip.status) {
        val uri = clip.uri
        value = if (uri != null && clip.status == ClipStatus.DONE) {
            (context.applicationContext as AlpineCamApp).container.storage.thumbnail(Uri.parse(uri), Size(320, 180))
        } else {
            null
        }
    }
    Box(
        Modifier.width(112.dp).height(63.dp).background(Color.DarkGray),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                if (clip.type == ClipType.VIDEO) Icons.Default.Videocam else Icons.Default.Photo,
                null,
                tint = Color.White,
            )
        }
    }
}

/** Öppnar klippet i telefonens egen spelare eller bildvisare (IN-12). */
private fun openClip(context: android.content.Context, clip: ClipEntity) {
    val uri = clip.uri ?: return
    if (clip.status == ClipStatus.MISSING) {
        Toast.makeText(context, R.string.clip_missing, Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), FileNaming.mimeType(clip.type))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_player, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun EmptyText(@StringRes text: Int) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Text(stringResource(text)) }
}

private fun LazyListScope.participantItems(participants: List<ParticipantRacer>, onMove: (Long, Int) -> Unit) {
    if (participants.isEmpty()) {
        item(key = "no-participants") { EmptyText(R.string.no_participants) }
        return
    }
    itemsIndexed(participants, key = { _, p -> "participant-${p.racer.id}" }) { index, p ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${index + 1}.", Modifier.width(36.dp), style = MaterialTheme.typography.titleMedium)
            Text(p.racer.fullName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onMove(p.racer.id, -1) }, enabled = index > 0) {
                Icon(Icons.Default.ArrowUpward, stringResource(R.string.move_up))
            }
            IconButton(onClick = { onMove(p.racer.id, 1) }, enabled = index < participants.lastIndex) {
                Icon(Icons.Default.ArrowDownward, stringResource(R.string.move_down))
            }
        }
        HorizontalDivider()
    }
}
