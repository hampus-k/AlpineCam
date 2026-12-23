package com.alpinecam.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.SessionWithCounts
import com.alpinecam.ui.common.sslkErrorMessage
import com.alpinecam.ui.common.sslkSyncMessage
import com.alpinecam.ui.racers.UiMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val sessions: StateFlow<List<SessionWithCounts>?> = container.sessions.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val groups: StateFlow<List<GroupEntity>> = container.racers.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val sslkLoggedIn: StateFlow<Boolean> = container.sslk.account.map { it.loggedIn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), container.sslk.account.value.loggedIn)

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    /** Startsidan visas: nytt datum om det blivit en ny dag, och nya pass från SSLK Pass (SP-12). */
    fun onShown() {
        _today.value = LocalDate.now()
        container.appScope.launch { container.sslk.autoSync() }
    }

    /** Hämtar åkare och kommande pass från SSLK Pass nu. */
    fun syncSslk() {
        if (_syncing.value) return
        viewModelScope.launch {
            _syncing.value = true
            _message.value = try {
                sslkSyncMessage(container.sslk.sync())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sslkErrorMessage(e)
            } finally {
                _syncing.value = false
            }
        }
    }

    fun messageShown() {
        _message.value = null
    }

    /** Snabbstart med alla aktiva åkare ([groupId] null) eller en grupps aktiva åkare. */
    fun quickStart(groupId: Long?, onStarted: (Long) -> Unit) {
        viewModelScope.launch {
            val racerIds = container.racers.activeRacerIds(groupId)
            onStarted(container.sessions.quickStart(racerIds))
        }
    }
}
