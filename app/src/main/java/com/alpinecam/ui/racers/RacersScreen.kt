package com.alpinecam.ui.racers

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.data.RacerRepository
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.listName
import com.alpinecam.data.db.fromSslk
import com.alpinecam.data.db.fullName
import com.alpinecam.data.sslk.SslkRepository
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RacersScreen(vm: RacersViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var editingRacer by remember { mutableStateOf<RacerRow?>(null) }
    var creatingRacer by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GroupEntity?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importCsv)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportCsv)
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(m.res, *m.args.toTypedArray()))
        vm.messageShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.racers_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (state.sslkLoggedIn) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sslk_sync_riders)) },
                                enabled = !state.sslkBusy,
                                onClick = {
                                    menuOpen = false
                                    vm.syncSslk()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.import_csv)) },
                            onClick = {
                                menuOpen = false
                                importLauncher.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_csv)) },
                            onClick = {
                                menuOpen = false
                                exportLauncher.launch("alpinecam-akare-${LocalDate.now()}.csv")
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                if (tab == 0) {
                    creatingRacer = true
                } else {
                    editingGroup = GroupEntity(name = "", club = "", color = vm.nextGroupColor())
                }
            }) {
                Icon(Icons.Default.Add, stringResource(if (tab == 0) R.string.add_racer else R.string.add_group))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.sslkBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_racers)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_groups)) })
            }
            if (tab == 0) {
                RacerList(state, vm, onEdit = { editingRacer = it })
            } else {
                GroupList(state.groups, onEdit = { editingGroup = it })
            }
        }
    }

    if (creatingRacer || editingRacer != null) {
        RacerDialog(
            initial = editingRacer,
            groups = state.groups.map { it.group },
            onDismiss = { creatingRacer = false; editingRacer = null },
            onSave = { racer, groupIds ->
                vm.saveRacer(racer, groupIds)
                creatingRacer = false
                editingRacer = null
            },
            onArchive = { racer, archived ->
                vm.setArchived(racer, archived)
                editingRacer = null
            },
        )
    }

    editingGroup?.let { group ->
        GroupDialog(
            initial = group,
            onDismiss = { editingGroup = null },
            onSave = { vm.saveGroup(it); editingGroup = null },
            onDelete = { vm.deleteGroup(it); editingGroup = null },
        )
    }
}

@Composable
private fun RacerList(state: RacersUiState, vm: RacersViewModel, onEdit: (RacerRow) -> Unit) {
    Column {
        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text(stringResource(R.string.search_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = state.groupFilter == null,
                    onClick = { vm.setGroupFilter(null) },
                    label = { Text(stringResource(R.string.all)) },
                )
            }
            items(state.groups, key = { it.group.id }) { row ->
                FilterChip(
                    selected = state.groupFilter == row.group.id,
                    onClick = { vm.setGroupFilter(row.group.id) },
                    label = { Text(row.group.name) },
                    leadingIcon = { ColorDot(Color(row.group.color)) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.show_archived), Modifier.weight(1f))
            Switch(checked = state.showArchived, onCheckedChange = vm::setShowArchived)
        }
        if (state.racers.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_racers))
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            items(state.racers, key = { it.racer.id }) { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable { onEdit(row) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.racer.listName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val details = listOfNotNull(
                            if (row.racer.fromSslk) stringResource(R.string.sslk_badge) else null,
                            row.racer.club.ifBlank { null }?.takeUnless { row.racer.fromSslk && it == SslkRepository.CLUB },
                            row.racer.birthYear?.toString(),
                            if (row.racer.archived) stringResource(R.string.archived) else null,
                        )
                        if (details.isNotEmpty()) Text(details.joinToString(" · "))
                    }
                    row.groups.forEach { g ->
                        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(Color(g.color))
                            Text(g.name, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun GroupList(groups: List<GroupRow>, onEdit: (GroupEntity) -> Unit) {
    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_groups))
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        items(groups, key = { it.group.id }) { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable { onEdit(row.group) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(row.group.color)))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(row.group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (row.group.club.isNotBlank()) Text(row.group.club)
                }
                Text(stringResource(R.string.member_count, row.memberCount))
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun ColorDot(color: Color, size: Int = 12) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RacerDialog(
    initial: RacerRow?,
    groups: List<GroupEntity>,
    onDismiss: () -> Unit,
    onSave: (RacerEntity, Set<Long>) -> Unit,
    onArchive: (RacerEntity, Boolean) -> Unit,
) {
    val racer = initial?.racer
    var first by rememberSaveable { mutableStateOf(racer?.firstName.orEmpty()) }
    var last by rememberSaveable { mutableStateOf(racer?.lastName.orEmpty()) }
    var club by rememberSaveable { mutableStateOf(racer?.club.orEmpty()) }
    var year by rememberSaveable { mutableStateOf(racer?.birthYear?.toString().orEmpty()) }
    var selectedGroups by remember { mutableStateOf(initial?.groups.orEmpty().map { it.id }.toSet()) }
    val valid = first.isNotBlank() || last.isNotBlank()
    // SSLK-åkare ändras bara i SSLK Pass (SP-03).
    val readOnly = racer?.fromSslk == true

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (racer == null) R.string.add_racer else R.string.edit_racer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (readOnly) {
                    Text(stringResource(R.string.sslk_racer_readonly), style = MaterialTheme.typography.bodyMedium)
                    Text(racer!!.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(initial!!.groups.joinToString(", ") { it.name })
                    if (racer.archived) Text(stringResource(R.string.archived))
                    return@Column
                }
                OutlinedTextField(first, { first = it }, label = { Text(stringResource(R.string.first_name)) }, singleLine = true)
                OutlinedTextField(last, { last = it }, label = { Text(stringResource(R.string.last_name)) }, singleLine = true)
                OutlinedTextField(club, { club = it }, label = { Text(stringResource(R.string.club)) }, singleLine = true)
                OutlinedTextField(
                    year,
                    { v -> year = v.filter { it.isDigit() }.take(4) },
                    label = { Text(stringResource(R.string.birth_year_optional)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (groups.isNotEmpty()) {
                    Text(stringResource(R.string.groups), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach { g ->
                            FilterChip(
                                selected = g.id in selectedGroups,
                                onClick = {
                                    selectedGroups = if (g.id in selectedGroups) selectedGroups - g.id else selectedGroups + g.id
                                },
                                label = { Text(g.name) },
                                leadingIcon = { ColorDot(Color(g.color)) },
                            )
                        }
                    }
                }
                if (racer != null) {
                    TextButton(onClick = { onArchive(racer, !racer.archived) }) {
                        Text(stringResource(if (racer.archived) R.string.unarchive else R.string.archive))
                    }
                }
            }
        },
        confirmButton = {
            if (readOnly) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
            } else TextButton(
                enabled = valid,
                onClick = {
                    val base = racer ?: RacerEntity(firstName = "", lastName = "", club = "")
                    onSave(
                        base.copy(
                            firstName = first.trim(),
                            lastName = last.trim(),
                            club = club.trim(),
                            birthYear = year.toIntOrNull(),
                        ),
                        selectedGroups,
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            if (!readOnly) TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupDialog(
    initial: GroupEntity,
    onDismiss: () -> Unit,
    onSave: (GroupEntity) -> Unit,
    onDelete: (GroupEntity) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var club by rememberSaveable { mutableStateOf(initial.club) }
    var color by rememberSaveable { mutableStateOf(initial.color) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.add_group else R.string.edit_group)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.group_name)) }, singleLine = true)
                OutlinedTextField(club, { club = it }, label = { Text(stringResource(R.string.club)) }, singleLine = true)
                Text(stringResource(R.string.color), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RacerRepository.GROUP_COLORS.forEach { c ->
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(
                                    width = if (c == color) 4.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                                .clickable { color = c },
                        )
                    }
                }
                if (initial.id != 0L) {
                    TextButton(onClick = { onDelete(initial) }) {
                        Text(stringResource(R.string.delete_group), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(initial.copy(name = name.trim(), club = club.trim(), color = color)) },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
