package com.alpinecam.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.ParticipantRacer
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.data.sslk.PublishStatus
import com.alpinecam.data.sslk.SslkPublishWorker
import com.alpinecam.data.youtube.YouTubeSyncStatus
import com.alpinecam.data.youtube.YouTubeSyncWorker
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.SessionStatus
import com.alpinecam.domain.SslkAction
import com.alpinecam.domain.SslkPublish
import com.alpinecam.domain.SslkSession
import com.alpinecam.domain.YouTubeLinks
import com.alpinecam.ui.common.sslkErrorMessage
import com.alpinecam.ui.racers.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Klipp grupperade per åkare. [racer] null betyder "okänd åkare". */
data class ClipGroup(val racer: RacerEntity?, val clips: List<ClipEntity>)

data class SessionDetailState(
    val session: SessionEntity? = null,
    val participants: List<ParticipantRacer> = emptyList(),
    val clipGroups: List<ClipGroup> = emptyList(),
    val clipCount: Int = 0,
    val selection: Set<Long> = emptySet(),
    val sslkLoggedIn: Boolean = false,
    /** Antal filmer och analyser som skapas, uppdateras eller tas bort i SSLK Pass vid publicering. */
    val sslkPending: Int = 0,
    /** Klipp med en analys som ska publiceras. */
    val sslkPendingAnalyses: Set<Long> = emptySet(),
    /** Klipp på SSLK-åkare som saknar YouTube-länk. */
    val sslkMissingYoutube: Int = 0,
    val publishStatus: PublishStatus = PublishStatus.Idle,
    val youtubeConnected: Boolean = false,
    val youtubeWifiOnly: Boolean = true,
    /** Videoklipp som inte är uppladdade till YouTube än. */
    val youtubePending: Int = 0,
    val youtubeStatus: YouTubeSyncStatus = YouTubeSyncStatus.Idle,
)

/** Val av SSLK-pass att koppla (SP-04). [candidates] null medan listan hämtas. */
data class SslkPicker(val candidates: List<SslkSession>? = null)

class SessionDetailViewModel(private val container: AppContainer, private val sessionId: Long) : ViewModel() {
    private val selection = MutableStateFlow<Set<Long>>(emptySet())

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private val base = combine(
        container.sessions.observe(sessionId),
        container.sessions.observeParticipants(sessionId),
        container.clips.observeForSession(sessionId),
        container.racers.racers,
        selection,
    ) { session, participants, clips, racers, selected ->
        val racersById = racers.associateBy { it.id }
        val order = participants.mapIndexed { i, p -> p.racer.id to i }.toMap()
        val groups = clips.groupBy { it.racerId }
            .map { (racerId, list) -> ClipGroup(racerId?.let { racersById[it] }, list) }
            .sortedWith(
                compareBy<ClipGroup> { it.racer == null }
                    .thenBy { order[it.racer?.id] ?: Int.MAX_VALUE }
                    .thenBy { it.racer?.lastName?.lowercase() }
            )
        SessionDetailState(
            session = session,
            participants = participants,
            clipGroups = groups,
            clipCount = clips.size,
            selection = selected.filter { id -> clips.any { it.id == id } }.toSet(),
            sslkPending = clips.count { c ->
                val sslkId = c.racerId?.let { racersById[it] }?.sslkId
                SslkPublish.action(c.youtubeId, sslkId, c.sslkVideoId, c.sslkNeedsUpdate) != SslkAction.NONE
            },
            youtubePending = clips.count { c ->
                c.type == ClipType.VIDEO && c.status == ClipStatus.DONE && c.uri != null && c.youtubeId == null
            },
            sslkMissingYoutube = clips.count { c ->
                c.youtubeId == null && c.racerId?.let { racersById[it] }?.sslkId != null
            },
        )
    }

    private val withAnalyses = combine(
        base,
        container.analyses.observeForSession(sessionId),
        container.analyses.observeDeletionCount(sessionId),
    ) { s, analyses, deletions ->
        val session = s.session ?: return@combine s
        val clips = s.clipGroups.flatMap { group -> group.clips.map { it to group.racer } }
        val pending = container.sslk.pendingAnalyses(session, clips, analyses)
        s.copy(sslkPending = s.sslkPending + pending.values.sum() + deletions, sslkPendingAnalyses = pending.keys)
    }

    val state: StateFlow<SessionDetailState> = combine(
        withAnalyses,
        container.sslk.account,
        SslkPublishWorker.status(container.appContext, sessionId),
        container.youtube.store.settings,
        YouTubeSyncWorker.status(container.appContext, sessionId),
    ) { s, account, publish, youtube, youtubeStatus ->
        s.copy(
            sslkLoggedIn = account.loggedIn,
            publishStatus = publish,
            youtubeConnected = youtube.connected,
            youtubeWifiOnly = youtube.wifiOnly,
            youtubeStatus = youtubeStatus,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetailState())

    /** Klipp som har en åkaranalys. */
    val analyzedClips: StateFlow<Set<Long>> = container.analyses.observeAnalyzedClipIds(sessionId)
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _picker = MutableStateFlow<SslkPicker?>(null)
    val picker: StateFlow<SslkPicker?> = _picker.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    fun messageShown() {
        _message.value = null
    }

    /** Hämtar SSLK-passen runt passets datum och visar valet (SP-04). */
    fun openSslkPicker() {
        val date = state.value.session?.date ?: return
        _picker.value = SslkPicker()
        viewModelScope.launch {
            try {
                _picker.value = SslkPicker(container.sslk.sessionCandidates(date))
            } catch (e: Exception) {
                _picker.value = null
                _message.value = sslkErrorMessage(e)
            }
        }
    }

    fun closeSslkPicker() {
        _picker.value = null
    }

    fun linkSslkSession(s: SslkSession?) {
        _picker.value = null
        viewModelScope.launch { container.sslk.linkSession(sessionId, s) }
    }

    /** Köar uppladdningen till YouTube; den körs när telefonen har (wifi-)nät. */
    fun syncToYoutube() =
        YouTubeSyncWorker.enqueue(container.appContext, sessionId, container.youtube.store.settings.value.wifiOnly)

    fun cancelYoutubeSync() = YouTubeSyncWorker.cancel(container.appContext, sessionId)

    /** Köar publiceringen; den körs när telefonen har nät (SP-05, SP-07). */
    fun publishToSslk() = SslkPublishWorker.enqueue(container.appContext, sessionId)

    /** Sparar en inklistrad YouTube-länk. Returnerar false om länken inte går att läsa. */
    fun setYoutubeLink(clipId: Long, link: String): Boolean {
        val id = if (link.isBlank()) null else YouTubeLinks.parseId(link) ?: return false
        viewModelScope.launch { container.sslk.setYoutubeId(clipId, id) }
        return true
    }

    /** Kontrollerar att filerna finns kvar. Körs när skärmen visas. */
    fun verifyFiles() {
        viewModelScope.launch { container.clips.verifyFiles(sessionId) }
    }

    fun setStatus(status: SessionStatus) {
        viewModelScope.launch { container.sessions.setStatus(sessionId, status) }
    }

    fun moveParticipant(racerId: Long, delta: Int) {
        viewModelScope.launch { container.sessions.moveParticipant(sessionId, racerId, delta) }
    }

    fun toggleSelection(clipId: Long) = selection.update { if (clipId in it) it - clipId else it + clipId }
    fun clearSelection() {
        selection.value = emptySet()
    }

    fun deleteClips(ids: Set<Long>) {
        viewModelScope.launch {
            container.clips.delete(ids)
            selection.update { it - ids }
        }
    }

    fun retag(clipId: Long, racerId: Long?) {
        viewModelScope.launch { container.clips.retag(clipId, racerId) }
    }

    suspend fun totalClipCount(): Int = container.sessions.clipCount(sessionId)

    fun deleteSession(deleteFiles: Boolean) {
        viewModelScope.launch {
            container.sslk.dismissSession(sessionId)
            container.sessions.delete(sessionId, deleteFiles)
            _deleted.value = true
        }
    }
}
