package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import com.nicedevelopments.vomblatt.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

private val CREDITS = listOf(
    R.string.lic_piano_title to R.string.lic_piano,
    R.string.lic_guitar_title to R.string.lic_guitar,
    R.string.lic_electric_title to R.string.lic_electric,
    R.string.lic_instruments_title to R.string.lic_instruments,
    R.string.lic_omr_title to R.string.lic_omr,
    R.string.lic_music_font_title to R.string.lic_music_font,
    R.string.lic_font_title to R.string.lic_font,
)

/** Weitere mitgelieferte Bausteine – Eigennamen und Lizenzkürzel, deshalb nicht übersetzt. */
private val COMPONENTS = listOf(
    "ONNX Runtime" to "Microsoft · MIT",
    "OpenCV" to "Apache-2.0",
    "Python 3.10" to "Python Software Foundation · PSF-2.0",
    "NumPy" to "BSD-3-Clause",
    "Pillow" to "MIT-CMU",
    "typing_extensions" to "PSF-2.0",
    "Chaquopy" to "Chaquo Ltd · MIT",
    "Kotlin, AndroidX, Jetpack Compose, CameraX" to "JetBrains, Google · Apache-2.0",
    "ML Kit Text Recognition" to "Google · ML Kit Terms of Service",
    "Google Play Billing, Play In-App Review" to "Google · Android SDK License, Play Core SDK Terms",
)

const val SOURCE_URL = "https://github.com/NiceDevelopments/notescan"

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val ink = LocalInk.current
    Column(
        Modifier.fillMaxSize().background(ink.bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.licenses), style = Type.display, color = ink.ink)
        Spacer(Modifier.height(20.dp))
        for ((title, text) in CREDITS) {
            Text(stringResource(title), style = Type.item, color = ink.ink)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(text), style = Type.body, color = ink.ink2)
            Spacer(Modifier.height(18.dp))
        }
        Text(stringResource(R.string.lic_more_title), style = Type.item, color = ink.ink)
        Spacer(Modifier.height(4.dp))
        for ((name, by) in COMPONENTS) {
            Text(name, style = Type.body, color = ink.ink, modifier = Modifier.padding(top = 6.dp))
            Text(by, style = Type.label, color = ink.ink2)
        }
        Spacer(Modifier.height(18.dp))
        // NoteScan selbst ist quelloffen (AGPL-3.0, wegen homr)
        val uri = androidx.compose.ui.platform.LocalUriHandler.current
        SecondaryButton(stringResource(R.string.source_code) + " · AGPL-3.0", null, { runCatching { uri.openUri(SOURCE_URL) } })
        Spacer(Modifier.height(24.dp))
    }
}
