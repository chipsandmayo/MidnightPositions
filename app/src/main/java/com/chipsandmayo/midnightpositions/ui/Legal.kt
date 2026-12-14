package com.chipsandmayo.midnightpositions.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.chipsandmayo.midnightpositions.BuildConfig

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

const val PRIVACY_URL = "https://github.com/chipsandmayo/MidnightPositions/blob/main/PRIVACY.md"
const val TERMS_URL = "https://github.com/chipsandmayo/MidnightPositions/blob/main/TERMS.md"

/** In-app copies of the documents in the repository (PRIVACY.md, TERMS.md). Keep them in step. */
object LegalTexts {
    private val contact get() = BuildConfig.CONTACT_EMAIL.ifBlank { "the developer (see the Google Play listing)" }

    val terms: String
        get() = """
TERMS OF USE AND DISCLAIMER
Last updated: 14 December 2026

Midnight Positions ("the app") is provided by ${BuildConfig.DEVELOPER_NAME}. By using the app you agree to these terms.

1. What the app is for
The app is a personal record-keeping tool. It records your phone's GPS position, helps you keep a log of midnight positions, and estimates days spent outside the UK.

2. Not for navigation
Do not use the app for navigation or for any safety-of-life purpose. Positions come from your phone and may be wrong.

3. Not tax, legal or financial advice
The "Seafarers' tax days" feature follows the method in HMRC helpsheet HS205 as closely as the developer could. It is an aid for your own records only. It is not tax advice and does not decide whether you qualify for the Seafarers' Earnings Deduction or any other relief.

The "inside/outside UK 12 nm" result is an approximation. It is measured from a simplified coastline, not from the official UK baselines, and can be wrong, especially near the limit. You are responsible for checking your days against your own evidence, such as your discharge book and the ship's logs. Ask HMRC or a qualified tax adviser if you are unsure.

4. Not affiliated
The app is not made by, endorsed by or connected with HM Revenue & Customs, the UK Government, any shipping company, the OpenStreetMap Foundation or Google.

5. No warranty
The app is provided "as is", without warranties of any kind. This includes no warranty that it is accurate, complete, uninterrupted or fit for a particular purpose, to the extent the law allows.

6. Limitation of liability
To the extent the law allows, the developer is not liable for any loss arising from your use of the app or reliance on its results. This includes tax assessed, penalties, interest, lost earnings or lost data. Nothing in these terms limits liability for death or personal injury caused by negligence, for fraud, or for anything else that cannot be limited under the law of England and Wales. Your statutory rights as a consumer are not affected.

7. Your data
Your records are stored on your phone. Keep your own backups, for example by exporting PDFs. See the Privacy Policy for details.

8. Advertising
The Google Play version shows a small advert provided by Google AdMob. See the Privacy Policy.

9. Changes and law
These terms may be updated with new versions of the app. They are governed by the law of England and Wales.

Contact: $contact
""".trimIndent()

    val privacy: String
        get() = """
PRIVACY POLICY
Last updated: 14 December 2026

This policy explains what Midnight Positions ("the app"), provided by ${BuildConfig.DEVELOPER_NAME}, does with your information.

1. Summary
Your positions and settings are stored only on your phone. The developer runs no server, has no access to your records and does not sell your data. Some features contact third-party services, as listed below.

2. Information the app stores on your phone
- Precise location (GPS). The app takes your position at the daily capture time (ship's midnight by default), even when the app is closed. It also does so when you press "Take now" or "My GPS".
- Positions you enter, edit or import, with dates, times, notes and the at-sea/country label.
- Scanned documents: photos, images or PDFs you choose to import are read on your phone. Only the positions you approve are kept.
- Details you type in Settings (name, rank, vessel, IMO number), which are printed on your PDFs.
- Seafarers' tax days settings and any past trips you enter.

This information stays in the app's private storage on your phone. Android's own backup may include it in your Google account backup if backup is turned on for your phone.

3. Services the app contacts
- Map tiles: OpenStreetMap's tile servers (or the map provider named on the map) when you open a map. They receive your IP address and the map area being viewed. https://osmfoundation.org/wiki/Privacy_Policy
- Place names: when your phone is online, the app asks your phone's geocoder (provided by Google) for the nearest town to a position. That sends the coordinates to Google. https://policies.google.com/privacy
- Text recognition: Google ML Kit reads scanned documents on your phone. Google may collect limited usage and diagnostic information. https://developers.google.com/ml-kit/terms
- Advertising (Google Play version only): Google AdMob shows a small banner. It may collect your device's advertising ID, IP address, device information, approximate location based on IP address, and ad interactions. This is used to show and measure ads and prevent fraud. In the UK, EEA and Switzerland you are asked for consent through Google's consent form, and you can change your choice in Settings → Ad privacy choices. Your GPS positions are never given to advertisers. https://policies.google.com/technologies/partner-sites
- Updates (direct download version only): the app checks GitHub for new versions when you press "Check for updates". https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement

4. Sharing
Nothing is shared unless you choose to export or share a PDF, or copy text out of the app.

5. Keeping and deleting your information
Your information stays on your phone until you delete it. Delete single positions in the app, or use Settings → Delete all my data, or uninstall the app.

6. Your rights
Under UK data protection law you can ask about personal data held about you. The developer holds none of your records. For advertising data, use Ad privacy choices in Settings or contact Google.

7. Children
The app is intended for adults working at sea and is not directed at children.

8. Changes
This policy may be updated with new versions of the app. The date above shows the latest version.

Contact: $contact
""".trimIndent()
}

class LibraryNotice(val name: String, val licence: String, val url: String)

val LIBRARIES = listOf(
    LibraryNotice("Android Jetpack (AndroidX, Jetpack Compose, Material 3)", "Apache License 2.0", "https://developer.android.com/jetpack"),
    LibraryNotice("Kotlin and kotlinx.coroutines", "Apache License 2.0", "https://kotlinlang.org"),
    LibraryNotice("osmdroid", "Apache License 2.0", "https://github.com/osmdroid/osmdroid"),
    LibraryNotice("Map data © OpenStreetMap contributors", "Open Database License (ODbL)", "https://www.openstreetmap.org/copyright"),
    LibraryNotice("Country borders: Natural Earth", "Public domain", "https://www.naturalearthdata.com"),
    LibraryNotice("Google ML Kit Text Recognition", "ML Kit Terms of Service", "https://developers.google.com/ml-kit/terms"),
    LibraryNotice("Google Mobile Ads SDK and User Messaging Platform", "Google APIs Terms of Service", "https://developers.google.com/terms"),
)

private fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

/** Shows the terms or privacy policy, or the open-source licences. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalScreen(doc: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val title = when (doc) {
        "terms" -> "Terms of use"
        "privacy" -> "Privacy policy"
        else -> "Open-source licences"
    }
    val apache = remember {
        runCatching { ctx.assets.open("licenses/apache-2.0.txt").bufferedReader().readText() }.getOrNull()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        if (doc == "terms" || doc == "privacy") {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(if (doc == "terms") LegalTexts.terms else LegalTexts.privacy, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LIBRARIES) { lib ->
                    Card(Modifier.fillMaxWidth().clickable { openUrl(ctx, lib.url) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(lib.name, fontWeight = FontWeight.Medium)
                            Text(lib.licence, style = MaterialTheme.typography.bodySmall)
                            Text(lib.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                item {
                    Text("Apache License 2.0", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                    if (apache != null) {
                        Text(apache, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                    } else {
                        TextButton(onClick = { openUrl(ctx, "https://www.apache.org/licenses/LICENSE-2.0") }) {
                            Text("Read the licence at apache.org")
                        }
                    }
                }
            }
        }
    }
}

/** First-run acceptance of the disclaimer and terms. */
@Composable
fun TermsDialog(onRead: (String) -> Unit, onAccept: () -> Unit) {
    var ticked by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Before you start") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Midnight Positions is a personal record-keeping tool. Do not use it for navigation.",
                    "The Seafarers' tax days feature and the UK 12 nm check are estimates to help you keep records. They are not tax advice, and the app is not connected with HMRC.",
                    "Check your days against your own evidence, such as your discharge book and the ship's logs.",
                    "Your positions are stored only on this phone.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onRead("terms") }) { Text("Terms of use") }
                    TextButton(onClick = { onRead("privacy") }) { Text("Privacy policy") }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { ticked = !ticked },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = ticked, onCheckedChange = { ticked = it })
                    Text("I have read and agree to the terms of use and privacy policy")
                }
            }
        },
        confirmButton = { TextButton(enabled = ticked, onClick = onAccept) { Text("Continue") } }
    )
}

/**
 * Google Play "prominent disclosure": shown in the app right before asking for location,
 * explaining that location is collected in the background.
 */
@Composable
fun LocationDisclosureDialog(background: Boolean, onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (background) "Location all the time" else "Location access") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Midnight Positions collects location data to record your position at ship's midnight every day " +
                        "and to work out whether you are at sea, in a country's waters or inside the UK 12 nm limit, " +
                        "even when the app is closed or not in use.",
                    fontWeight = FontWeight.Medium
                )
                Text("Your positions are stored only on this phone. They are not sent to the developer and are never used for advertising.")
                if (background) Text(
                    "On the next screen, choose “Allow all the time” so the midnight position can be taken while the app is closed.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onContinue) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } }
    )
}
