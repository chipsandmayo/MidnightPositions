package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.BuildConfig
import com.chipsandmayo.midnightpositions.capture.AlarmScheduler
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.update.UpdateManager
import com.chipsandmayo.midnightpositions.ads.AdsManager
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.sed.SedStore
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: String,
    onThemeChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenLegal: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val perms = rememberPermStatus()

    var hour by remember { mutableIntStateOf(AppSettings.captureHour(ctx)) }
    var minute by remember { mutableIntStateOf(AppSettings.captureMinute(ctx)) }
    var pickTime by remember { mutableStateOf(false) }

    var updateStatus by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<UpdateManager.Release?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var checking by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ---- Appearance ----
            SettingsCard("Appearance") {
                listOf(
                    AppSettings.THEME_SYSTEM to "Follow phone setting",
                    AppSettings.THEME_LIGHT to "Light",
                    AppSettings.THEME_DARK to "Dark",
                ).forEach { (key, text) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onThemeChange(key) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = themeMode == key, onClick = { onThemeChange(key) })
                        Text(text)
                    }
                }
            }

            // ---- Position format ----
            SettingsCard("Position format") {
                Text(
                    "How positions are shown in the app, notifications and PDFs. When entering a position you can use any of the three, or paste one in any format.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                com.chipsandmayo.midnightpositions.data.CoordFormat.entries.forEach { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { AppSettings.setCoordFormat(ctx, f) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = com.chipsandmayo.midnightpositions.data.Coords.format == f,
                            onClick = { AppSettings.setCoordFormat(ctx, f) }
                        )
                        Column {
                            Text(f.title)
                            Text(f.example, style = MaterialTheme.typography.bodySmall,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                        }
                    }
                }
            }

            // ---- Automatic capture ----
            SettingsCard("Automatic position") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily capture time (ship's time)")
                        Text(
                            String.format(Locale.US, "%02d:%02d", hour, minute),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    OutlinedButton(onClick = { pickTime = true }) { Text("Change") }
                }
                Text(
                    "Follows the phone's clock, so when you change ship's time (time zone) the next capture moves with it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                StatusLine("Location “Allow all the time”", perms.location && perms.background)
                StatusLine("Notifications", perms.notifications)
                StatusLine("Exact alarms", perms.exactAlarm)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusLine("Battery optimisation off", perms.battery, Modifier.weight(1f))
                    if (!perms.battery) TextButton(onClick = { requestIgnoreBattery(ctx) }) { Text("Fix") }
                }
            }

            // ---- PDF details ----
            SettingsCard("Details printed on the PDF") {
                PrefField("Seafarer name", AppSettings.KEY_NAME)
                PrefField("Rank", AppSettings.KEY_RANK)
                PrefField("Vessel name", AppSettings.KEY_VESSEL)
                PrefField("IMO number", AppSettings.KEY_IMO)
            }

            // ---- Updates ----
            if (!BuildConfig.SELF_UPDATE) SettingsCard("App updates") {
                Text("Installed version ${BuildConfig.VERSION_NAME}")
                Text(
                    "Updates are installed through Google Play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (BuildConfig.SELF_UPDATE) SettingsCard("App updates") {
                Text("Installed version ${BuildConfig.VERSION_NAME}")
                Button(
                    enabled = !checking && progress == null,
                    onClick = {
                        checking = true
                        updateStatus = "Checking…"
                        release = null
                        scope.launch {
                            val r = runCatching { UpdateManager.latest() }
                            checking = false
                            r.onSuccess {
                                if (it.versionCode > BuildConfig.VERSION_CODE) {
                                    release = it
                                    updateStatus = "Version ${it.versionName} is available."
                                } else {
                                    updateStatus = "You're on the latest version."
                                }
                            }.onFailure {
                                updateStatus = "Couldn't check for updates (no internet?)."
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Refresh, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Check for updates")
                }
                updateStatus?.let { Text(it) }
                release?.let { r ->
                    Button(
                        enabled = progress == null,
                        onClick = {
                            progress = 0f
                            scope.launch {
                                val f = runCatching { UpdateManager.download(ctx, r.apkUrl) { p -> progress = p } }
                                progress = null
                                f.onSuccess {
                                    if (!UpdateManager.install(ctx, it)) {
                                        updateStatus = "Allow installs from Midnight Positions, then tap Update again."
                                    }
                                }.onFailure { updateStatus = "Download failed: ${it.message}" }
                            }
                        }
                    ) { Text("Update to ${r.versionName}") }
                }
                progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }

                HorizontalDivider()
                Text("Download link", style = MaterialTheme.typography.labelLarge)
                Text(UpdateManager.DOWNLOAD_URL, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { clipboard.setText(AnnotatedString(UpdateManager.DOWNLOAD_URL)) }) {
                        Text("Copy link")
                    }
                    FilledTonalButton(onClick = {
                        ctx.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, "Midnight Positions app: ${UpdateManager.DOWNLOAD_URL}"),
                                "Share download link"
                            )
                        )
                    }) {
                        Icon(Icons.Default.Share, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }
            // ---- About & legal ----
            var confirmWipe by remember { mutableStateOf(false) }
            SettingsCard("About & legal") {
                TextButton(onClick = { onOpenLegal("terms") }) { Text("Terms of use & disclaimer") }
                TextButton(onClick = { onOpenLegal("privacy") }) { Text("Privacy policy") }
                TextButton(onClick = { onOpenLegal("licences") }) { Text("Open-source licences") }
                if (AdsManager.privacyOptionsRequired(ctx)) {
                    TextButton(onClick = { ctx.findActivity()?.let { AdsManager.showPrivacyOptions(it) } }) {
                        Text("Ad privacy choices")
                    }
                }
                HorizontalDivider()
                TextButton(onClick = { confirmWipe = true }) {
                    Text("Delete all my data", color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "Midnight Positions ${BuildConfig.VERSION_NAME}. Not for navigation. Not tax advice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (confirmWipe) {
                AlertDialog(
                    onDismissRequest = { confirmWipe = false },
                    title = { Text("Delete all data?") },
                    text = {
                        Text("This permanently deletes every position, your tax-days settings and past trips, and the details entered above. It can't be undone. Export a PDF first if you want to keep a copy.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            PositionRepository.all(ctx).forEach { NotificationHelper.cancel(ctx, it) }
                            PositionRepository.deleteAll(ctx)
                            SedStore.clear(ctx)
                            AppSettings.clearPersonal(ctx)
                            confirmWipe = false
                            onBack()
                        }) { Text("Delete everything", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } }
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pickTime) {
        val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            title = { Text("Capture time") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    hour = state.hour; minute = state.minute
                    AppSettings.setCaptureTime(ctx, hour, minute)
                    AlarmScheduler.scheduleNext(ctx)
                    pickTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

@Composable
private fun StatusLine(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    Text(
        (if (ok) "✓  " else "✗  ") + text,
        modifier = modifier,
        color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
    )
}

@Composable
private fun PrefField(label: String, key: String) {
    val ctx = LocalContext.current
    var v by remember { mutableStateOf(AppSettings.text(ctx, key)) }
    OutlinedTextField(
        value = v,
        onValueChange = { v = it; AppSettings.setText(ctx, key, it) },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
