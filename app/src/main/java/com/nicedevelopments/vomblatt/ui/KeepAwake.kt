package com.nicedevelopments.vomblatt.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay

/** So lange bleibt der Bildschirm nach dem Öffnen und nach dem Ende der Wiedergabe noch an. */
private const val AFTER_MS = 3 * 60_000L

/**
 * Bildschirm wach halten, solange das Stück spielt, und noch [AFTER_MS] danach. Ohne Nachlauf wurde er nach dem letzten Ton
 * dunkel, sobald die Abschaltzeit des Handys um war (oft nur 30 s; Gideon, 30.12.2026).
 */
@Composable
fun KeepAwake(playing: Boolean) {
    val view = LocalView.current
    LaunchedEffect(view, playing) {
        view.keepScreenOn = true
        if (!playing) { delay(AFTER_MS); view.keepScreenOn = false }
    }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
}
