package com.alpinecam.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.data.db.SessionWithCounts
import com.alpinecam.ui.common.disciplineLabel
import com.alpinecam.ui.common.formatDate
import com.alpinecam.ui.common.statusLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onOpenSession: (Long) -> Unit,
    onNewSession: () -> Unit,
    onQuickStarted: (Long) -> Unit,
    onRacers: () -> Unit,
    onSettings: () -> Unit,
) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    var showQuickStart by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onRacers) {
                        Icon(Icons.Default.Groups, contentDescription = stringResource(R.string.racers_title))
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { showQuickStart = true },
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.quick_start), Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = onNewSession,
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(stringResource(R.string.plan_session), Modifier.padding(start = 8.dp))
                }
            }
            val list = sessions
            when {
                list == null -> Unit
                list.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.no_sessions), style = MaterialTheme.typography.bodyLarge)
                }
                else -> LazyColumn(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(list, key = { it.session.id }) { item ->
                        SessionCard(item, onClick = { onOpenSession(item.session.id) })
                    }
                }
            }
        }
    }

    if (showQuickStart) {
        AlertDialog(
            onDismissRequest = { showQuickStart = false },
            title = { Text(stringResource(R.string.quick_start_title)) },
            text = {
                LazyColumn {
                    item {
                        QuickStartOption(stringResource(R.string.quick_start_all), null) {
                            showQuickStart = false
                            vm.quickStart(null, onQuickStarted)
                        }
                    }
                    items(groups, key = { it.id }) { g ->
                        QuickStartOption(g.name, Color(g.color)) {
                            showQuickStart = false
                            vm.quickStart(g.id, onQuickStarted)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showQuickStart = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun QuickStartOption(label: String, color: Color?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(color))
        }
        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SessionCard(item: SessionWithCounts, onClick: () -> Unit) {
    val s = item.session
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatDate(s.date),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(statusLabel(s.status), style = MaterialTheme.typography.labelLarge)
            }
            Text(
                listOf(s.location.ifBlank { stringResource(R.string.no_location) }, disciplineLabel(s.discipline))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(R.string.session_counts, item.participantCount, item.clipCount),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
