package com.sparklab.feature.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.SparkScreen

/**
 * Privacy notice with a kid view and a grown-up view. Port of
 * src/app/privacy/page.tsx.
 *
 * Like the web, the wording is hand-written English rather than i18n
 * strings, because the text itself is the legally meaningful artifact.
 * The child view is copied verbatim. The grown-up view is copied verbatim
 * except where the web describes browser storage ("Where it's stored",
 * "Changes", parent-controls access); those passages are adapted to the
 * Android app and marked ANDROID below. Both platforms' notices are
 * pending the same external privacy/legal review (compliance/posture.md).
 */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    var parentView by rememberSaveable { mutableStateOf(false) }
    SparkScreen(title = stringResource(R.string.settings_privacy_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !parentView,
                        onClick = { parentView = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    ) { Text("For kids") }
                    SegmentedButton(
                        selected = parentView,
                        onClick = { parentView = true },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        icon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    ) { Text("For grown-ups") }
                }
                Spacer(Modifier.size(20.dp))
                if (parentView) ParentView() else KidView()
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.size(10.dp))
        Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun KidView() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("What SparkLab knows about you")
        Text(
            "Hi! Here's the deal — SparkLab only remembers things that help you keep playing. Nothing fancy.",
            style = MaterialTheme.typography.bodyLarge,
        )
        KidPoint("Your name and your lab badge", "The name you typed in and the color and accessory you picked. Just so we can say hi when you come back.")
        KidPoint("Which missions you finished", "So you don't have to start over every time.")
        KidPoint("What you discovered", "Every molecule you build shows up in your notebook.")
        KidPoint("That's it. Really.", "No ads. No tracking. We never share what you do.")
        Surface(color = Color(0xFFF0F9FF), border = BorderStroke(1.dp, Color(0xFFBAE6FD)), shape = RoundedCornerShape(12.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("A grown-up can delete everything any time.") }
                    append(" If you want to wipe your stuff and start fresh, ask a parent — they have a button for that.")
                },
                modifier = Modifier.padding(14.dp),
                color = Color(0xFF0C4A6E),
            )
        }
    }
}

@Composable
private fun KidPoint(title: String, body: String) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp)) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(10.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun H2(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp).semantics { heading() })

@Composable
private fun P(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

/** Bullet with an optional bold lead-in, like the web's <li><strong>…</strong> …</li>. */
@Composable
private fun Li(lead: String?, rest: String) {
    Row(Modifier.padding(start = 6.dp)) {
        Text("•  ")
        Text(
            buildAnnotatedString {
                if (lead != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(lead) }
                append(rest)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ParentView() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Title("Privacy notice")
        // Same version line as the web notice (the Android passages are marked ANDROID below).
        Text(
            "Last updated 2027-01-01.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        H2("What SparkLab is")
        P("SparkLab is an interactive chemistry learning game for all ages, including children. Because children use it, we design all of SparkLab for children's privacy, following U.S. COPPA and the UK Children's Code. The same protections apply to every player.")

        H2("Who we are and how to reach us")
        P("SparkLab is made and run by Stefan Miljevic, an individual developer. For any privacy question or request, write to stefanmiljevic958@gmail.com. If you write to us, we receive your email address and message. We use them only to help you and delete them when they are no longer needed.")

        H2("What SparkLab saves about a player")
        P("All of this stays on your device. None of it is sent to us.")
        Li("Display name", " (free-form text the player enters at profile creation). Stored locally only. We recommend not entering a real name.")
        Li("Avatar customization", " (color + accessory choice).")
        Li("Age band", " (8–10, 11–14 or 15+) to suggest suitable missions.")
        Li("Mission progress", " — stars, attempt counts, completion timestamps, hint usage, mastery quiz answers.")
        Li("Discoveries", " — labels of molecules and atoms the player has built.")
        Li("Telemetry events", " — predefined event types (mission start/complete, leaving a mission unfinished, hint use, mastery checks). No free-text. Stored locally only.")
        Li("Settings", " — sound, motion, contrast and language.")

        H2("What SparkLab saves about a grown-up")
        P("Only if you create a grown-up account: your email address, a scrambled (hashed) form of your password, and when you created the account and last signed in. They stay on this device and are used only to unlock the grown-up dashboard. We never see them, so we can't reset a forgotten password.")

        H2("What we do not collect")
        Li(null, "Real names, birthdates, addresses, phone numbers, photos, or voice from a player.")
        Li(null, "Any identifier from third-party advertising or analytics SDKs — we don't use any.")
        Li(null, "Anything from a player profile. It never leaves the device, and there is no cloud sync in this version.")

        // ANDROID: adapted from the web's IndexedDB/localStorage paragraph.
        H2("Where it's stored")
        P("On your device, in SparkLab's private app storage, which other apps cannot read. The Android app does not request internet access, and Android cloud backup and device-to-device transfer of SparkLab data are turned off. Uninstalling SparkLab, or clearing its storage in Android Settings, also clears SparkLab data. The Delete all data button in the parent dashboard removes everything immediately.")

        H2("How long we keep it")
        Li("Profile + progress data:", " until you delete it.")
        Li("Telemetry events:", " rolling 90-day window. Oldest events are dropped automatically. You can clear immediately.")
        Li("Saved scenes (autosave):", " one per unfinished mission, restored when the player returns and deleted when the mission is completed.")

        H2("Parent controls")
        Li(null, "The parent dashboard requires email + password to enter.")
        Li(null, "You can view or delete any player profile.")
        // ANDROID: export goes through the system "Save as" dialog instead of a browser download.
        Li(null, "You can export all data as a JSON file, saved wherever you choose.")
        Li(null, "You can delete all data (irreversibly) with a password challenge.")

        H2("No advertising or behavioral tracking")
        P("SparkLab does not show ads, run advertising SDKs, or share data with advertising networks. This is a hard rule in the codebase, not a default that could change silently.")

        // The web also has a "When you visit the website" section, which doesn't apply here.
        // ANDROID: the web says new wording appears "the next time the app loads"; on Android it arrives with an app update.
        H2("Changes")
        P("When we change this notice, we update the date at the top. There's no remote update mechanism — you'll see new wording after the next app update.")
    }
}
