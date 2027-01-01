package com.nicedevelopments.vomblatt.ui

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import com.nicedevelopments.vomblatt.ui.theme.capped

/*
 * Einstellungen als eigene Seite (Gideon, 30.12.2026, nach dem Vorbild von Sheet to Tabs): Abschnitte und drei Zeilenarten –
 * [SettingRow] (Name links, gewählter Wert rechts zum Aufklappen), [OnOffRow] (Schalter) und [SettingLink] (führt weiter). Keine Erklärtexte.
 */

/** Seite über die ganze Fläche, aus der Bibliothek und aus einem Stück heraus. */
@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    val ink = LocalInk.current
    Dialog(onBack, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                androidx.core.view.WindowCompat.getInsetsController(w, view).run {
                    val light = ink.bg.luminance() > .5f
                    isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light
                }
            }
        }
        Box(Modifier.fillMaxSize().background(ink.bg).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack)
                    Text(title, style = Type.title, color = ink.ink, modifier = Modifier.padding(start = 8.dp))
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp).padding(bottom = 24.dp), content = content)
            }
        }
    }
}

/** Überschrift eines Abschnitts; ab dem zweiten mit Trennlinie davor. */
@Composable
internal fun SettingSection(title: String?, first: Boolean = false) {
    val ink = LocalInk.current
    if (!first) Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(ink.line))
    if (title != null) Text(title, style = Type.item.capped(1.2f), color = ink.accent, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
}

private fun String.capital() = replaceFirstChar { it.titlecase() }

/** Das Feld rechts mit dem gewählten Wert; [sub] steht klein darunter. */
@Composable
private fun ValueField(value: String, sub: String? = null) {
    val ink = LocalInk.current
    Row(
        Modifier.widthIn(max = 210.dp).clip(RoundedCornerShape(10.dp)).background(ink.raised).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(value, style = Type.body.copy(fontWeight = FontWeight(600)).capped(1.2f), color = ink.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = Type.label.capped(1.2f), color = ink.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ExpandMore, null, tint = ink.ink2, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/** Wie [SettingRow], der Wert wird aber in einem eigenen Dialog gewählt, weil es dort etwas zu erklären gibt. */
@Composable
internal fun SettingDialogRow(title: String, sub: String, value: String, valueSub: String?, onClick: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = Type.body.capped(1.2f), color = ink.ink)
            Text(sub, style = Type.label.capped(1.2f), color = ink.ink2, modifier = Modifier.padding(top = 2.dp))
        }
        ValueField(value, valueSub)
    }
}

/** Eine Einstellung: links der Name, rechts der gewählte Wert. Tippen klappt die Auswahl auf. [always]: auch der schon angezeigte Wert lässt sich wählen. */
@Composable
internal fun SettingRow(title: String, options: List<String>, selected: Int, sub: String? = null, short: List<String> = options, always: Boolean = false, onPick: (Int) -> Unit) {
    val ink = LocalInk.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { open = true }.heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = Type.body.capped(1.2f), color = ink.ink)
            if (sub != null) Text(sub, style = Type.label.capped(1.2f), color = ink.ink2, modifier = Modifier.padding(top = 2.dp))
        }
        Box {
            ValueField(short[selected].capital())
            DropdownMenu(open, { open = false }, shadowElevation = MENU_RISE) {
                options.forEachIndexed { i, t ->
                    DropdownMenuItem(
                        text = { Text(t.capital(), style = Type.body.copy(fontWeight = FontWeight(if (i == selected) 600 else 400)), color = if (i == selected) ink.accent else ink.ink) },
                        onClick = { open = false; if (always || i != selected) onPick(i) },
                    )
                }
            }
        }
    }
}

/** An/Aus: ein Schalter, ein Tipp genügt (Gideon 01.01.2027). */
@Composable
internal fun OnOffRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) = SettingsSwitch(title, on, onChange)

/** Zeile, die weiterführt. */
@Composable
internal fun SettingLink(title: String, sub: String? = null, onClick: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body.capped(1.2f), color = ink.ink)
            if (sub != null) Text(sub, style = Type.label.capped(1.2f), color = ink.ink2, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = ink.ink2, modifier = Modifier.padding(end = 6.dp))
    }
}

/**
 * Einstellungen der App, aus der Bibliothek und aus einem geöffneten Stück; [onChanged] meldet dem Stück jede Änderung.
 * Sicherung und Lizenzen gibt es nur in der Bibliothek (sonst null). NoteScan Pro steht hier erst nach dem Kauf, vorher im Menü.
 */
@Composable
internal fun SettingsDialog(
    dark: Boolean,
    onDark: (Boolean) -> Unit,
    onPro: (() -> Unit)?,
    onBackup: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
    onLicenses: (() -> Unit)? = null,
    onChanged: () -> Unit = {},
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val app = remember { context.getSharedPreferences("app", Context.MODE_PRIVATE) }
    var bars by remember { mutableStateOf(app.getInt("lineMode", 0).coerceIn(0, 1)) }
    var countIn by remember { mutableStateOf(app.getBoolean("countIn", false)) }
    var mine by remember { mutableStateOf(com.nicedevelopments.vomblatt.model.Shift.parse(app.getString("myShift", null))) }
    var pickMine by remember { mutableStateOf(false) }
    var names by remember { mutableStateOf(if (!NoteNames.on(context)) 0 else if (NoteNames.syllables(context)) 2 else 1) }
    val look = remember { context.getSharedPreferences("vomblatt", Context.MODE_PRIVATE) }
    var brighten by remember { mutableStateOf(look.getBoolean("cleanPhoto", true)) }
    var notes by remember { mutableStateOf(look.getBoolean("notes", true)) }
    var moreApps by remember { mutableStateOf(false) }
    // Das geöffnete Stück ist immer links → rechts festgehalten; diese Seite folgt der Sprache
    val rtl = LocalConfiguration.current.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        SettingsPage(stringResource(R.string.settings), onClose) {
            SettingSection(stringResource(R.string.set_display), first = true)
            SettingRow(stringResource(R.string.set_theme), listOf(stringResource(R.string.set_light), stringResource(R.string.set_dark)), if (dark) 1 else 0) { onDark(it == 1) }
            SettingRow(
                stringResource(R.string.settings_bars_per_line), listOf(stringResource(R.string.settings_always_2), stringResource(R.string.settings_2_or_3)), bars,
                sub = stringResource(R.string.settings_lines_note),
            ) { bars = it; app.edit().putInt("lineMode", it).apply(); onChanged() }

            // Notennamen über den Noten
            SettingRow(
                stringResource(R.string.note_names), listOf(stringResource(R.string.off), NoteNames.sample(context, false), NoteNames.sample(context, true)), names,
            ) { names = it; NoteNames.set(context, it > 0, if (it > 0) it == 2 else NoteNames.syllables(context)); onChanged() }
            // Ohne Wahl gilt H und auf Deutsch steht „int.“ dabei; deshalb zählt auch ein Tipp auf das angezeigte H
            if (MusicNames.choice(stringResource(R.string.ui_language))) SettingRow(
                stringResource(R.string.h_or_b), listOf(stringResource(R.string.h_local), stringResource(R.string.b_world)), if (MusicNames.useH == false) 1 else 0,
                short = listOf("H", "B"), always = true,
            ) { MusicNames.choose(context, it == 0); onChanged() }
            // aus: Stücke zeigen anfangs keine Handschrift; im Menü des Stücks lässt sie sich jederzeit einblenden
            OnOffRow(stringResource(R.string.show_annotations), notes) { notes = it; look.edit().putBoolean("notes", it).apply(); onChanged() }
            OnOffRow(stringResource(R.string.photo_brighten), brighten) { brighten = it; look.edit().putBoolean("cleanPhoto", it).apply(); onChanged() }

            SettingSection(stringResource(R.string.set_playback))
            OnOffRow(stringResource(R.string.count_in), countIn) { countIn = it; app.edit().putBoolean("countIn", it).apply(); onChanged() }
            // Wer immer dasselbe transponierende Instrument spielt (Trompetenschule ohne Namen auf dem Blatt)
            SettingDialogRow(
                stringResource(R.string.set_my_instrument), stringResource(R.string.set_my_instrument_note),
                mine?.let { tunedInstrument(it) } ?: stringResource(R.string.off), mine?.let { tunedExamples(it) },
            ) { pickMine = true }

            if (onBackup != null || onRestore != null) SettingSection(stringResource(R.string.set_pieces))
            onBackup?.let { SettingLink(stringResource(R.string.backup), onClick = it) }
            onRestore?.let { SettingLink(stringResource(R.string.restore), onClick = it) }

            SettingSection(stringResource(R.string.set_about))
            onPro?.let { SettingLink(stringResource(R.string.pro_title), onClick = it) }
            SettingLink(stringResource(R.string.rate_app)) { PlayReview.rate(context) }
            SettingLink(stringResource(R.string.more_apps)) { moreApps = true }
            SettingLink(stringResource(R.string.privacy_policy)) { runCatching { uri.openUri("https://nicedevelopments.github.io/notescan/") } }
            onLicenses?.let { SettingLink(stringResource(R.string.licenses), onClick = it) }
        }
        if (pickMine) MyInstrumentDialog(mine, { pickMine = false }) {
            pickMine = false; mine = it; app.edit().putString("myShift", it?.store()).apply(); onChanged()
        }
        if (moreApps) MoreAppsDialog { moreApps = false }
    }
}
