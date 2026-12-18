package com.alpinecam.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.SessionWithCounts
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val sessions: StateFlow<List<SessionWithCounts>?> = container.sessions.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val groups: StateFlow<List<GroupEntity>> = container.racers.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Snabbstart med alla aktiva åkare ([groupId] null) eller en grupps aktiva åkare. */
    fun quickStart(groupId: Long?, onStarted: (Long) -> Unit) {
        viewModelScope.launch {
            val racerIds = container.racers.activeRacerIds(groupId)
            onStarted(container.sessions.quickStart(racerIds))
        }
    }
}
