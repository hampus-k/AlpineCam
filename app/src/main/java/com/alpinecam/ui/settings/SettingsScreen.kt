package com.alpinecam.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alpinecam.R
import com.alpinecam.data.VideoResolution
import com.alpinecam.data.sslk.SslkAccount
import com.alpinecam.data.youtube.YouTubeSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val video by vm.video.collectAsStateWithLifecycle()
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val account by vm.sslkAccount.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val youtube by vm.youtube.collectAsStateWithLifecycle()
    val consent by vm.consent.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.onConsentResult(result.data)
    }
    LaunchedEffect(consent) {
        consent?.let { consentLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(m.res, *m.args.toTypedArray()))
        vm.messageShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            caps?.let { c ->
                Text(stringResource(R.string.resolution), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.resolutions.forEach { r ->
                        FilterChip(
                            selected = video.resolution == r,
                            onClick = { vm.setResolution(r) },
                            label = { Text(resolutionLabel(r)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Text(stringResource(R.string.frame_rate), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.frameRates.forEach { fps ->
                        FilterChip(
                            selected = video.frameRate == fps,
                            onClick = { vm.setFrameRate(fps) },
                            label = { Text(stringResource(R.string.fps_label, fps)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Text(stringResource(R.string.settings_hint), style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            YouTubeSection(youtube, vm)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SslkSection(account, busy, vm)
        }
    }
}

/** Valfri inloggning för YouTube-synken. */
@Composable
private fun YouTubeSection(settings: YouTubeSettings, vm: SettingsViewModel) {
    Text(stringResource(R.string.youtube_title), style = MaterialTheme.typography.titleMedium)
    if (settings.connected) {
        Text(stringResource(R.string.youtube_connected), style = MaterialTheme.typography.bodyLarge)
    } else {
        Text(stringResource(R.string.youtube_intro), style = MaterialTheme.typography.bodyMedium)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.youtube_wifi_only), Modifier.weight(1f))
        Switch(checked = settings.wifiOnly, onCheckedChange = vm::setYoutubeWifiOnly)
    }
    if (settings.connected) {
        OutlinedButton(onClick = vm::disconnectYoutube, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.youtube_disconnect))
        }
        Text(stringResource(R.string.youtube_disconnect_hint), style = MaterialTheme.typography.bodySmall)
    } else {
        Button(onClick = vm::connectYoutube, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.youtube_connect))
        }
    }
}

private val dateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private fun formatMillis(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dateTime)

/** Inloggning mot SSLK Pass (SP-01) och hämtning av åkare (SP-02). */
@Composable
private fun SslkSection(account: SslkAccount, busy: Boolean, vm: SettingsViewModel) {
    Text(stringResource(R.string.sslk_title), style = MaterialTheme.typography.titleMedium)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (account.loggedIn) {
        Text(stringResource(R.string.sslk_logged_in_as, account.username), style = MaterialTheme.typography.bodyLarge)
        Text(account.baseUrl, style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.sslk_valid_until, formatMillis(account.expiresAt)), style = MaterialTheme.typography.bodyMedium)
        Text(
            if (account.lastRiderSync > 0) stringResource(R.string.sslk_last_sync, formatMillis(account.lastRiderSync))
            else stringResource(R.string.sslk_never_synced),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = vm::sslkSync, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.sslk_sync_riders))
        }
        OutlinedButton(onClick = vm::sslkLogout, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.sslk_logout))
        }
        return
    }
    Text(stringResource(R.string.sslk_intro), style = MaterialTheme.typography.bodyMedium)
    if (account.loggedInAt > 0) {
        Text(stringResource(R.string.sslk_expired), color = MaterialTheme.colorScheme.error)
    }
    var url by rememberSaveable { mutableStateOf(account.baseUrl) }
    var username by rememberSaveable { mutableStateOf(account.username) }
    var password by remember { mutableStateOf("") }
    OutlinedTextField(
        url, { url = it },
        label = { Text(stringResource(R.string.sslk_url)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        username, { username = it },
        label = { Text(stringResource(R.string.sslk_username)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        password, { password = it },
        label = { Text(stringResource(R.string.sslk_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { vm.sslkLogin(url, username, password) },
        enabled = !busy && username.isNotBlank() && password.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text(stringResource(R.string.sslk_login)) }
}

private fun resolutionLabel(r: VideoResolution) = when (r) {
    VideoResolution.HD -> "720p"
    VideoResolution.FHD -> "1080p"
    VideoResolution.UHD -> "4K"
}
