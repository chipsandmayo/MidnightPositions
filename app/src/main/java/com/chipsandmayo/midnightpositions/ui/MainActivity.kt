package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository

sealed interface Screen {
    data object Home : Screen
    /** ids == null means every stored position */
    data class Map(val ids: List<String>?) : Screen
    data object Settings : Screen
    data object Export : Screen
}

class MainActivity : ComponentActivity() {
    private val launchIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchIntent.value = intent
        setContent {
            var themeMode by remember { mutableStateOf(AppSettings.theme(this)) }
            val dark = when (themeMode) {
                AppSettings.THEME_DARK -> true
                AppSettings.THEME_LIGHT -> false
                else -> isSystemInDarkTheme()
            }
            MidnightTheme(dark) {
                AppRoot(
                    intent = launchIntent.value,
                    onIntentHandled = { launchIntent.value = null },
                    themeMode = themeMode,
                    onThemeChange = { themeMode = it; AppSettings.setTheme(this, it) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchIntent.value = intent
    }
}

@Composable
fun AppRoot(
    intent: Intent?,
    onIntentHandled: () -> Unit,
    themeMode: String,
    onThemeChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val entries by PositionRepository.entries.collectAsState()
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var editing by remember { mutableStateOf<PositionEntry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var addAt by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    LaunchedEffect(intent) {
        val i = intent ?: return@LaunchedEffect
        val id = i.getStringExtra(NotificationHelper.EXTRA_ID)
        if (id != null) {
            when (i.action) {
                NotificationHelper.ACTION_MAP -> screen = Screen.Map(listOf(id))
                NotificationHelper.ACTION_EDIT -> {
                    screen = Screen.Home
                    editing = PositionRepository.get(context, id)
                }
                else -> screen = Screen.Home
            }
        }
        onIntentHandled()
    }

    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            entries = entries,
            onOpenMap = { screen = Screen.Map(it) },
            onEdit = { editing = it },
            onAdd = { adding = true },
            onSettings = { screen = Screen.Settings },
            onExport = { screen = Screen.Export },
        )
        is Screen.Map -> {
            val ids = s.ids.orEmpty()
            val list = if (s.ids == null) entries else entries.filter { it.id in ids }
            MapScreen(
                entries = list,
                showAll = s.ids == null,
                onBack = { screen = Screen.Home },
                onEdit = { editing = it },
                onAddAt = { lat, lon -> addAt = lat to lon },
            )
        }
        Screen.Settings -> SettingsScreen(
            themeMode = themeMode,
            onThemeChange = onThemeChange,
            onBack = { screen = Screen.Home },
        )
        Screen.Export -> ExportScreen(onBack = { screen = Screen.Home })
    }

    editing?.let { e ->
        EntryEditDialog(initial = e, onDismiss = { editing = null }, onSaved = { editing = null })
    }
    if (adding) {
        EntryEditDialog(initial = null, onDismiss = { adding = false }, onSaved = { adding = false })
    }
    addAt?.let { (lat, lon) ->
        EntryEditDialog(
            initial = null,
            onDismiss = { addAt = null },
            onSaved = { addAt = null },
            prefillLat = lat,
            prefillLon = lon,
        )
    }
}
