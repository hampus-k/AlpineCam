package com.alpinecam.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.data.db.managedBySslk
import com.alpinecam.domain.Discipline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class SessionEditState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    /** Datum och plats kommer från SSLK Pass och ändras där (SP-10). */
    val managedBySslk: Boolean = false,
    val date: LocalDate = LocalDate.now(),
    val location: String = "",
    val discipline: Discipline = Discipline.SL,
    val note: String = "",
    /** Åkare som kan väljas: aktiva, plus arkiverade som redan är med i passet. */
    val racers: List<RacerEntity> = emptyList(),
    val groups: List<GroupEntity> = emptyList(),
    val groupMembers: Map<Long, Set<Long>> = emptyMap(),
    val selected: Set<Long> = emptySet(),
)

class SessionEditViewModel(private val container: AppContainer, private val sessionId: Long?) : ViewModel() {
    private val _state = MutableStateFlow(SessionEditState())
    val state: StateFlow<SessionEditState> = _state.asStateFlow()
    private var original: SessionEntity? = null
    private var originalSelected: Set<Long> = emptySet()

    init {
        viewModelScope.launch {
            val session = sessionId?.let { container.sessions.get(it) }
            original = session
            val selected = sessionId?.let { container.sessions.participantIds(it).toSet() }.orEmpty()
            originalSelected = selected
            val racers = container.racers.racers.first().filter { !it.archived || it.id in selected }
            val activeIds = racers.filter { !it.archived }.map { it.id }.toSet()
            val groupMembers = container.racers.memberships.first()
                .filter { it.racerId in activeIds }
                .groupBy({ it.groupId }, { it.racerId })
                .mapValues { it.value.toSet() }
            _state.value = SessionEditState(
                loaded = true,
                isNew = session == null,
                managedBySslk = session?.managedBySslk == true,
                date = session?.date ?: LocalDate.now(),
                location = session?.location.orEmpty(),
                discipline = session?.discipline ?: Discipline.SL,
                note = session?.note.orEmpty(),
                racers = racers,
                groups = container.racers.groups.first(),
                groupMembers = groupMembers,
                selected = selected,
            )
        }
    }

    fun setDate(date: LocalDate) = _state.update { it.copy(date = date) }
    fun setLocation(v: String) = _state.update { it.copy(location = v) }
    fun setDiscipline(d: Discipline) = _state.update { it.copy(discipline = d) }
    fun setNote(v: String) = _state.update { it.copy(note = v) }

    fun toggleRacer(id: Long) = _state.update {
        it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id)
    }

    /** Lägger till hela gruppen, eller tar bort den om alla redan är valda. */
    fun toggleGroup(groupId: Long) = _state.update {
        val members = it.groupMembers[groupId].orEmpty()
        val allIn = members.isNotEmpty() && it.selected.containsAll(members)
        it.copy(selected = if (allIn) it.selected - members else it.selected + members)
    }

    fun selectAll() = _state.update { s -> s.copy(selected = s.selected + s.racers.filter { !it.archived }.map { it.id }) }
    fun selectNone() = _state.update { it.copy(selected = emptySet()) }

    fun save(onSaved: (Long) -> Unit) {
        val s = _state.value
        viewModelScope.launch {
            val base = original ?: SessionEntity(date = s.date)
            val id = container.sessions.save(
                base.copy(
                    date = s.date,
                    location = s.location.trim(),
                    discipline = s.discipline,
                    note = s.note.trim(),
                    participantsEdited = base.participantsEdited || (base.sslkImported && s.selected != originalSelected),
                ),
                s.selected,
            )
            onSaved(id)
        }
    }
}
