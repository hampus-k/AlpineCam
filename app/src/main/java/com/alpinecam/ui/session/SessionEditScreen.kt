package com.alpinecam.ui.session

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.data.db.listName
import com.alpinecam.domain.Discipline
import com.alpinecam.ui.common.disciplineLabel
import com.alpinecam.ui.common.formatDate
import com.alpinecam.ui.racers.ColorDot
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionEditScreen(vm: SessionEditViewModel, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showDatePicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (s.isNew) R.string.new_session else R.string.edit_session)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(enabled = s.loaded, onClick = { vm.save(onSaved) }) {
                        Text(stringResource(R.string.save), fontWeight = FontWeight.Bold)
                    }
                },
            )
        },
    ) { padding ->
        if (!s.loaded) return@Scaffold
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedButton(onClick = { showDatePicker = true }, enabled = !s.managedBySslk, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Icon(Icons.Default.CalendarMonth, null)
                    Text(formatDate(s.date), Modifier.padding(start = 8.dp))
                }
            }
            item {
                OutlinedTextField(
                    s.location, vm::setLocation,
                    enabled = !s.managedBySslk,
                    supportingText = if (s.managedBySslk) {
                        { Text(stringResource(R.string.sslk_session_readonly)) }
                    } else {
                        null
                    },
                    label = { Text(stringResource(R.string.location)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Column {
                    Text(stringResource(R.string.discipline), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Discipline.entries.forEach { d ->
                            FilterChip(
                                selected = s.discipline == d,
                                onClick = { vm.setDiscipline(d) },
                                label = { Text(disciplineLabel(d)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    s.note, vm::setNote,
                    label = { Text(stringResource(R.string.note)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
            item { Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.participants_selected, s.selected.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = vm::selectAll) { Text(stringResource(R.string.all)) }
                    TextButton(onClick = vm::selectNone) { Text(stringResource(R.string.none)) }
                }
                if (s.groups.isNotEmpty()) {
                    Text(stringResource(R.string.add_whole_group), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.groups.forEach { g ->
                            val members = s.groupMembers[g.id].orEmpty()
                            FilterChip(
                                selected = members.isNotEmpty() && s.selected.containsAll(members),
                                onClick = { vm.toggleGroup(g.id) },
                                label = { Text("${g.name} (${members.size})") },
                                leadingIcon = { ColorDot(Color(g.color)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            } }
            if (s.racers.isEmpty()) {
                item { Text(stringResource(R.string.no_racers_hint)) }
            }
            items(s.racers, key = { it.id }) { r ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { vm.toggleRacer(r.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = r.id in s.selected, onCheckedChange = { vm.toggleRacer(r.id) })
                    Text(r.listName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    if (r.club.isNotBlank()) Text(r.club, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = s.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

