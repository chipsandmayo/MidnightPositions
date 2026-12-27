package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.ads.AdsManager
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import java.time.LocalDate
import java.time.YearMonth

sealed interface Screen {
    data object Home : Screen
    /** ids == null means every stored position */
    data class Map(val ids: List<String>?) : Screen
    data class Month(val month: YearMonth, val selected: LocalDate? = null) : Screen
    data object Settings : Screen
    data class Export(val start: LocalDate? = null, val end: LocalDate? = null) : Screen
    data object Import : Screen
    data object Sed : Screen
    data object Hs205Import : Screen
    data class Legal(val doc: String) : Screen
}

/** Open the add dialog, optionally with the date and/or position already filled in. */
data class AddRequest(val date: LocalDate? = null, val lat: Double? = null, val lon: Double? = null)

class MainActivity : ComponentActivity() {
    private val launchIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchIntent.value = intent
        if (AppSettings.termsAccepted(this)) AdsManager.gatherConsent(this)
        setContent {
            var themeMode by remember { mutableStateOf(AppSettings.theme(this)) }
            val dark = when (themeMode) {
                AppSettings.THEME_DARK -> true
                AppSettings.THEME_LIGHT -> false
                else -> isSystemInDarkTheme()
            }
            MidnightTheme(dark) {
                AppRoot(
                    onTermsAccepted = { AdsManager.gatherConsent(this) },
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
    onTermsAccepted: () -> Unit,
    intent: Intent?,
    onIntentHandled: () -> Unit,
    themeMode: String,
    onThemeChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val entries by PositionRepository.entries.collectAsState()
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val screen = stack.last()
    fun go(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replaceTop(s: Screen) { stack[stack.lastIndex] = s }
    var editing by remember { mutableStateOf<PositionEntry?>(null) }
    var addRequest by remember { mutableStateOf<AddRequest?>(null) }
    var scanFor by remember { mutableStateOf<PositionEntry?>(null) }
    var scanned by remember { mutableStateOf<Pair<PositionEntry, Pair<Double, Double>>?>(null) }
    var termsOk by remember { mutableStateOf(AppSettings.termsAccepted(context)) }

    LaunchedEffect(intent) {
        val i = intent ?: return@LaunchedEffect
        val id = i.getStringExtra(NotificationHelper.EXTRA_ID)
        if (i.action == NotificationHelper.ACTION_SED) go(Screen.Sed)
        if (id != null) {
            when (i.action) {
                NotificationHelper.ACTION_MAP -> go(Screen.Map(listOf(id)))
                NotificationHelper.ACTION_EDIT -> editing = PositionRepository.get(context, id)
                NotificationHelper.ACTION_SCAN -> scanFor = PositionRepository.get(context, id)
                else -> {}
            }
        }
        onIntentHandled()
    }

    BackHandler(enabled = stack.size > 1) { back() }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            entries = entries,
            onOpenMap = { go(Screen.Map(it)) },
            onEdit = { editing = it },
            onAdd = { addRequest = AddRequest() },
            onSettings = { go(Screen.Settings) },
            onExport = { go(Screen.Export()) },
            onImport = { go(Screen.Import) },
            onOpenMonth = { go(Screen.Month(it)) },
            onOpenSed = { go(Screen.Sed) },
            onScan = { scanFor = it },
        )
        is Screen.Month -> MonthScreen(
            month = s.month,
            selected = s.selected,
            allEntries = entries,
            onBack = { back() },
            onChange = { m, d -> replaceTop(Screen.Month(m, d)) },
            onOpenMap = { go(Screen.Map(it)) },
            onEdit = { editing = it },
            onAdd = { addRequest = it },
            onExport = { a, b -> go(Screen.Export(a, b)) },
            onScan = { scanFor = it },
        )
        is Screen.Map -> {
            val ids = s.ids.orEmpty()
            val list = if (s.ids == null) entries else entries.filter { it.id in ids }
            MapScreen(
                entries = list,
                showAll = s.ids == null,
                onBack = { back() },
                onEdit = { editing = it },
                onAddAt = { lat, lon -> addRequest = AddRequest(lat = lat, lon = lon) },
            )
        }
        Screen.Settings -> SettingsScreen(
            themeMode = themeMode,
            onThemeChange = onThemeChange,
            onBack = { back() },
            onOpenLegal = { go(Screen.Legal(it)) },
        )
        is Screen.Export -> ExportScreen(onBack = { back() }, initialStart = s.start, initialEnd = s.end)
        Screen.Import -> ImportScreen(onBack = { back() })
        Screen.Sed -> SedScreen(entries = entries, onBack = { back() }, onImportHs205 = { go(Screen.Hs205Import) })
        Screen.Hs205Import -> Hs205ImportScreen(onBack = { back() })
        is Screen.Legal -> LegalScreen(s.doc, onBack = { back() })
    }

    if (!termsOk && screen !is Screen.Legal) {
        TermsDialog(
            onRead = { go(Screen.Legal(it)) },
            onAccept = {
                AppSettings.setTermsAccepted(context)
                termsOk = true
                onTermsAccepted()
            }
        )
    }

    scanFor?.let { e ->
        ScanPositionDialog(
            onDismiss = { scanFor = null },
            onFound = { lat, lon -> scanFor = null; scanned = e to (lat to lon) }
        )
    }
    scanned?.let { (e, p) ->
        // check what was read, then save (confirms the position)
        EntryEditDialog(
            initial = e, overrideLat = p.first, overrideLon = p.second,
            onDismiss = { scanned = null }, onSaved = { scanned = null }
        )
    }

    editing?.let { e ->
        EntryEditDialog(initial = e, onDismiss = { editing = null }, onSaved = { editing = null })
    }
    addRequest?.let { r ->
        EntryEditDialog(
            initial = null,
            onDismiss = { addRequest = null },
            onSaved = { addRequest = null },
            prefillLat = r.lat,
            prefillLon = r.lon,
            prefillDate = r.date,
        )
    }
}
