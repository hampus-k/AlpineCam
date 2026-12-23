package com.alpinecam.ui.racers

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.R
import com.alpinecam.data.RacerRepository
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.ui.common.sslkErrorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RacerRow(val racer: RacerEntity, val groups: List<GroupEntity>)

data class GroupRow(val group: GroupEntity, val memberCount: Int)

data class RacersUiState(
    val racers: List<RacerRow> = emptyList(),
    val groups: List<GroupRow> = emptyList(),
    val query: String = "",
    val sslkLoggedIn: Boolean = false,
    val sslkBusy: Boolean = false,
    val groupFilter: Long? = null,
    val showArchived: Boolean = false,
)

/** Ett meddelande till användaren: en strängresurs och dess argument. */
data class UiMessage(val res: Int, val args: List<Any> = emptyList())

class RacersViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.racers
    private val filters = MutableStateFlow(Triple("", null as Long?, false))

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    private val sslkBusy = MutableStateFlow(false)

    private val base = combine(
        repo.racers, repo.groups, repo.memberships, filters,
    ) { racers, groups, memberships, (query, groupFilter, showArchived) ->
        val groupsById = groups.associateBy { it.id }
        val groupsByRacer = memberships.groupBy({ it.racerId }, { it.groupId })
        val q = query.trim().lowercase()
        val rows = racers
            .filter { showArchived || !it.archived }
            .filter { groupFilter == null || groupFilter in groupsByRacer[it.id].orEmpty() }
            .filter { q.isEmpty() || "${it.firstName} ${it.lastName}".lowercase().contains(q) }
            .map { r -> RacerRow(r, groupsByRacer[r.id].orEmpty().mapNotNull { groupsById[it] }) }
        val counts = memberships.groupingBy { it.groupId }.eachCount()
        RacersUiState(
            racers = rows,
            groups = groups.map { GroupRow(it, counts[it.id] ?: 0) },
            query = query,
            groupFilter = groupFilter,
            showArchived = showArchived,
        )
    }

    val state: StateFlow<RacersUiState> = combine(base, container.sslk.account, sslkBusy) { s, account, busy ->
        s.copy(sslkLoggedIn = account.loggedIn, sslkBusy = busy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RacersUiState())

    /** Hämtar åkarna från SSLK Pass (SP-02). */
    fun syncSslk() {
        if (sslkBusy.value) return
        viewModelScope.launch {
            sslkBusy.value = true
            _message.value = try {
                val r = container.sslk.sync().riders
                UiMessage(R.string.sslk_sync_done, listOf(r.created, r.updated, r.archived))
            } catch (e: Exception) {
                sslkErrorMessage(e)
            } finally {
                sslkBusy.value = false
            }
        }
    }

    fun setQuery(q: String) = filters.value.let { filters.value = it.copy(first = q) }
    fun setGroupFilter(id: Long?) = filters.value.let { filters.value = it.copy(second = id) }
    fun setShowArchived(show: Boolean) = filters.value.let { filters.value = it.copy(third = show) }

    fun saveRacer(racer: RacerEntity, groupIds: Set<Long>) {
        viewModelScope.launch { repo.saveRacer(racer, groupIds) }
    }

    fun setArchived(racer: RacerEntity, archived: Boolean) {
        viewModelScope.launch { repo.setArchived(racer, archived) }
    }

    fun saveGroup(group: GroupEntity) {
        viewModelScope.launch { repo.saveGroup(group) }
    }

    fun deleteGroup(group: GroupEntity) {
        viewModelScope.launch {
            if (!repo.deleteGroup(group)) _message.value = UiMessage(R.string.group_not_empty)
        }
    }

    fun nextGroupColor(): Int =
        RacerRepository.GROUP_COLORS[state.value.groups.size % RacerRepository.GROUP_COLORS.size]

    fun importCsv(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val text = withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                } ?: ""
                val result = repo.importCsv(text)
                if (result.badLines.isEmpty()) {
                    UiMessage(R.string.import_done, listOf(result.created, result.updated))
                } else {
                    UiMessage(
                        R.string.import_done_with_errors,
                        listOf(result.created, result.updated, result.badLines.joinToString(", ")),
                    )
                }
            } catch (e: Exception) {
                UiMessage(R.string.import_failed)
            }
            _message.value = message
        }
    }

    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            val message = try {
                val csv = repo.exportCsv()
                withContext(Dispatchers.IO) {
                    container.appContext.contentResolver.openOutputStream(uri, "wt")
                        ?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                }
                UiMessage(R.string.export_done)
            } catch (e: Exception) {
                UiMessage(R.string.export_failed)
            }
            _message.value = message
        }
    }

    fun messageShown() {
        _message.value = null
    }
}
