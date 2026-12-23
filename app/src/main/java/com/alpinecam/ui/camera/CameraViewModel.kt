package com.alpinecam.ui.camera

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.camera.CameraController
import com.alpinecam.camera.RecordingEvent
import com.alpinecam.data.MediaStorage
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.ParticipantRacer
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.SessionStatus
import com.alpinecam.domain.ZoomScale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Ett nyss sparat klipp som kan ångras inom [UNDO_WINDOW_MS]. */
data class UndoInfo(val clipId: Long, val racerId: Long?, val label: String, val runNumber: Int?)

data class CameraUiState(
    val session: SessionEntity? = null,
    val participants: List<ParticipantRacer> = emptyList(),
    /** Grupper per åkare, för att visa grupp och färg i kameravyn. */
    val groupsByRacer: Map<Long, List<GroupEntity>> = emptyMap(),
    /** Vald åkare. Null betyder "okänd åkare". */
    val selectedRacerId: Long? = null,
    val cameraReady: Boolean = false,
    val cameraError: Boolean = false,
    val frameRate: Int = 0,
    val photoSupported: Boolean = true,
    val isRecording: Boolean = false,
    val busy: Boolean = false,
    val recordingMs: Long = 0,
    val batteryPercent: Int? = null,
    val freeBytes: Long = -1,
    val undo: UndoInfo? = null,
    val photoFlash: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val selectedRacer: RacerEntity? get() = participants.firstOrNull { it.racer.id == selectedRacerId }?.racer
    val lowStorage: Boolean get() = freeBytes in 0 until MediaStorage.LOW_STORAGE_BYTES
}

class CameraViewModel(private val container: AppContainer, private val sessionId: Long) : ViewModel() {
    private val controller = CameraController(container.appContext)
    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()
    val zoom = controller.zoom

    private var initialSelectionDone = false
    private var undoJob: Job? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBatteryChanged(intent)
    }

    init {
        viewModelScope.launch {
            container.sessions.setStatus(sessionId, SessionStatus.ONGOING)
        }
        viewModelScope.launch {
            combine(
                container.sessions.observe(sessionId),
                container.sessions.observeParticipants(sessionId),
                container.racers.groups,
                container.racers.memberships,
            ) { session, participants, groups, memberships ->
                val groupsById = groups.associateBy { it.id }
                val byRacer = memberships.groupBy({ it.racerId }, { it.groupId })
                    .mapValues { (_, ids) -> ids.mapNotNull { groupsById[it] } }
                Triple(session, participants, byRacer)
            }.collect { (session, participants, byRacer) ->
                _state.update { s ->
                    val selected = when {
                        !initialSelectionDone -> participants.firstOrNull()?.racer?.id
                        s.selectedRacerId != null && participants.none { it.racer.id == s.selectedRacerId } -> null
                        else -> s.selectedRacerId
                    }
                    s.copy(session = session, participants = participants, groupsByRacer = byRacer, selectedRacerId = selected)
                }
                initialSelectionDone = true
            }
        }
        viewModelScope.launch {
            while (isActive) {
                _state.update { it.copy(freeBytes = container.storage.freeBytes()) }
                delay(5_000)
            }
        }
        ContextCompat.registerReceiver(
            container.appContext,
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let(::onBatteryChanged)
    }

    private fun onBatteryChanged(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        _state.update { it.copy(batteryPercent = percent) }
        // Stoppa och spara innan telefonen stänger av sig (NF-04).
        if (percent <= CRITICAL_BATTERY_PERCENT && controller.isRecording) controller.stopRecording()
    }

    suspend fun bindCamera(owner: LifecycleOwner, previewView: PreviewView) {
        try {
            val bound = controller.bind(owner, previewView, container.settings.video.value)
            _state.update {
                it.copy(cameraReady = true, cameraError = false, frameRate = bound.frameRate, photoSupported = bound.photoSupported)
            }
        } catch (e: Exception) {
            _state.update { it.copy(cameraReady = false, cameraError = true) }
        }
    }

    fun unbindCamera() {
        controller.unbind()
        _state.update { it.copy(cameraReady = false) }
    }

    /**
     * Väljer åkare. Under en inspelning taggas det pågående klippet om till den valda åkaren
     * (om man valde fel vid start och ser vem det är först under åket).
     */
    fun selectRacer(racerId: Long?) {
        if (racerId != null && _state.value.participants.none { it.racer.id == racerId }) return
        _state.update { it.copy(selectedRacerId = racerId) }
    }

    private fun recordingListener(clip: ClipEntity): (RecordingEvent) -> Unit = { event ->
        when (event) {
            is RecordingEvent.Progress -> _state.update { it.copy(recordingMs = event.durationMs) }
            is RecordingEvent.Finished -> onRecordingFinished(clip, event)
        }
    }

    /** Start/stopp, från skärmknappen eller en volymknapp. */
    fun toggleRecording() {
        val s = _state.value
        if (s.isRecording) {
            controller.stopRecording()
            return
        }
        if (s.busy || !s.cameraReady) return
        val session = s.session ?: return
        _state.update { it.copy(busy = true, saveFailed = false) }
        dismissUndo()
        viewModelScope.launch {
            val racer = s.selectedRacer
            val clip = container.clips.beginClip(session, racer, ClipType.VIDEO)
            val started = controller.startRecording(clip.fileName, clip.relativePath, recordingListener(clip))
            if (started) {
                _state.update { it.copy(isRecording = true, busy = false, recordingMs = 0) }
            } else {
                container.clips.discard(clip.id)
                _state.update { it.copy(busy = false, saveFailed = true) }
            }
        }
    }

    private fun onRecordingFinished(clip: ClipEntity, event: RecordingEvent.Finished) {
        // Den åkare som är vald när inspelningen stoppas gäller, även om den byttes under åket.
        val racer = _state.value.selectedRacer
        _state.update { it.copy(isRecording = false, recordingMs = 0) }
        // appScope: klippet ska sparas även om kameravyn just stängdes.
        container.appScope.launch {
            val uri = event.uri
            if (uri == null) {
                container.clips.discard(clip.id)
                _state.update { it.copy(saveFailed = true) }
                return@launch
            }
            container.clips.finishClip(clip.id, uri, event.durationMs)
            // Byte av åkare under inspelningen: tagga om, så att åknummer och filnamn räknas om.
            if (racer?.id != clip.racerId) container.clips.retag(clip.id, racer?.id)
            val runNumber = container.clips.get(clip.id)?.runNumber ?: clip.runNumber
            showUndo(UndoInfo(clip.id, racer?.id, racer?.let { "${it.firstName} ${it.lastName}" }.orEmpty(), runNumber))
            advanceFrom(racer?.id)
        }
    }

    /** Efter stopp väljs nästa åkare i startordningen (IN-04). */
    private fun advanceFrom(racerId: Long?) {
        _state.update { s ->
            if (s.participants.isEmpty() || s.selectedRacerId != racerId) return@update s
            val index = s.participants.indexOfFirst { it.racer.id == racerId }
            val next = if (index < 0) s.selectedRacerId else s.participants[(index + 1) % s.participants.size].racer.id
            s.copy(selectedRacerId = next)
        }
    }

    fun takePhoto() {
        val s = _state.value
        val session = s.session ?: return
        if (!s.cameraReady || !controller.canTakePhoto) return
        viewModelScope.launch {
            val clip = container.clips.beginClip(session, s.selectedRacer, ClipType.PHOTO)
            _state.update { it.copy(photoFlash = true) }
            controller.takePhoto(clip.fileName, clip.relativePath) { uri ->
                container.appScope.launch {
                    if (uri != null) {
                        container.clips.finishClip(clip.id, uri, 0)
                    } else {
                        container.clips.discard(clip.id)
                        _state.update { it.copy(saveFailed = true) }
                    }
                }
            }
            delay(150)
            _state.update { it.copy(photoFlash = false) }
        }
    }

    private fun showUndo(info: UndoInfo) {
        undoJob?.cancel()
        _state.update { it.copy(undo = info) }
        undoJob = viewModelScope.launch {
            delay(UNDO_WINDOW_MS)
            _state.update { if (it.undo == info) it.copy(undo = null) else it }
        }
    }

    fun dismissUndo() {
        undoJob?.cancel()
        _state.update { it.copy(undo = null) }
    }

    /** Ångrar senaste klippet (felstart) och väljer tillbaka samma åkare (IN-08). */
    fun undoLast() {
        val info = _state.value.undo ?: return
        dismissUndo()
        viewModelScope.launch {
            container.clips.discard(info.clipId)
            if (!_state.value.isRecording) _state.update { it.copy(selectedRacerId = info.racerId) }
        }
    }

    fun clearSaveFailed() = _state.update { it.copy(saveFailed = false) }

    fun setZoom(ratio: Float) = controller.setZoom(ratio)
    fun zoomBy(factor: Float) = controller.setZoom(zoom.value.ratio * factor)

    /** Zoomar mjukt in eller ut tills korutinen avbryts, dvs. tills volymknappen släpps. */
    suspend fun zoomWhileHeld(zoomIn: Boolean) {
        val step = ZoomScale.factor((if (zoomIn) 1 else -1) * KEY_ZOOM_DOUBLINGS_PER_S * KEY_ZOOM_STEP_MS / 1000f)
        while (true) {
            zoomBy(step)
            delay(KEY_ZOOM_STEP_MS)
        }
    }

    override fun onCleared() {
        container.appContext.unregisterReceiver(batteryReceiver)
        controller.unbind()
        super.onCleared()
    }

    private companion object {
        const val UNDO_WINDOW_MS = 10_000L
        const val CRITICAL_BATTERY_PERCENT = 3

        /** 1x till 5x på drygt två sekunder. */
        const val KEY_ZOOM_DOUBLINGS_PER_S = 1.1f
        const val KEY_ZOOM_STEP_MS = 33L
    }
}
