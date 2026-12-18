package com.alpinecam.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.ParticipantRacer
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.domain.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
)

class SessionDetailViewModel(private val container: AppContainer, private val sessionId: Long) : ViewModel() {
    private val selection = MutableStateFlow<Set<Long>>(emptySet())

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    val state: StateFlow<SessionDetailState> = combine(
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
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetailState())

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
            container.sessions.delete(sessionId, deleteFiles)
            _deleted.value = true
        }
    }
}
