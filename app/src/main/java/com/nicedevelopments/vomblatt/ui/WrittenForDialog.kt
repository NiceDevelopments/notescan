package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.Pitch
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.Shift
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type

/** Übliche Stimmungen; die Instrumente dahinter sagen, welche Oktave gemeint ist (B-Trompete oder Tenorsaxophon). */
private val TUNINGS: List<Pair<Shift?, List<Int>>> = listOf(
    null to listOf(R.string.sound_flute, R.string.sound_oboe, R.string.sound_violin),
    Shift(-2, -1) to listOf(R.string.sound_trumpet, R.string.sound_clarinet),
    Shift(-14, -8) to listOf(R.string.ex_tenorsax, R.string.ex_bassclarinet),
    Shift(-9, -5) to listOf(R.string.sound_altosax),
    Shift(3, 2) to listOf(R.string.ex_smallclarinet),
    Shift(-21, -12) to listOf(R.string.ex_baritonesax, R.string.sound_tuba),
    Shift(-7, -4) to listOf(R.string.sound_horn),
    Shift(-1, -1) to listOf(R.string.sound_horn),
    Shift(-3, -2) to listOf(R.string.sound_clarinet),
    Shift(-5, -3) to listOf(R.string.ex_altoflute),
    Shift(2, 1) to listOf(R.string.sound_trumpet),
    Shift(-1, 0) to listOf(R.string.sound_flute),
    Shift(-8, -4) to listOf(R.string.ex_altoflute),
    Shift(-12, -7) to listOf(R.string.sound_doublebass),
)

/** Auswahl für „Mein Instrument“ in den Einstellungen; reine Oktaven (Kontrabass, Gitarre) stehen nicht dabei, dort ist nichts zu verwechseln. */
internal val MY_TUNINGS: List<Shift?> = TUNINGS.map { it.first }.filter { it == null || it.chromatic % 12 != 0 }

/** „B-Instrument (int. B♭)“, „B♭ instrument“ */
@Composable
internal fun tunedInstrument(s: Shift): String = stringResource(R.string.tuned_instrument, tone(s)).replaceFirstChar { it.titlecase() } + worldLabel(s.tone)

/** „Trompete, Klarinette“ */
@Composable
internal fun tunedExamples(s: Shift?): String = TUNINGS.firstOrNull { it.first == s }?.second.orEmpty().map { stringResource(it) }.joinToString(", ")

/** So heißt die Stimmung: der Ton, der bei einem notierten C klingt (deutsch „B“, englisch „B♭“, französisch „si♭“). */
@Composable
private fun tone(s: Shift?) = noteLabel(s?.tone ?: Pitch(0, 5, 0))

/** Wie [tone], aber auf Deutsch „B♭“ statt „B“: in der kurzen Zeile ist kein Platz für eine Erklärung, und mit ♭ ist es nie ein H. */
@Composable
private fun clearTone(s: Shift?): String = if (s?.tone?.let { it.step == 6 && it.alter == -1 && worldLabel(it).isNotEmpty() } == true) "B♭" else tone(s)

/**
 * Was die App über die Stimmung erkannt hat, sichtbar über den Noten (Gideon 31.12.2026): „B♭ Trompete · C klingt als B♭“. Antippen führt zur
 * Auswahl, dort lässt es sich ändern oder abschalten. Danach bleibt die Zeile stehen, solange der gelesene Name etwas anderes sagt.
 * [mine]: In den Einstellungen ist ein Instrument gewählt. Reine Oktaven (Gitarre, Kontrabass) sind keine Nachricht wert.
 */
@Composable
internal fun WrittenForChip(score: Score, modifier: Modifier = Modifier, mine: Boolean = false, onClick: () -> Unit) {
    val ink = LocalInk.current
    val lines = score.ensemble?.lines.orEmpty().filter { !score.drumStaff(it.staff) }
    if (lines.size > 1) return   // steht dort in der Kopfzeile ([writtenForShort])
    val tuned = lines.mapNotNull { it.shift }.filter { it.chromatic % 12 != 0 }
    val name = lines.singleOrNull()?.name.orEmpty()
    val off = tuned.isEmpty() && remember(name) { com.nicedevelopments.vomblatt.model.PartNames.known(name)?.shift?.let { it.chromatic % 12 != 0 } == true } ||
        // Wer ein Instrument eingestellt hat, sieht auch, dass es hier nicht gilt, und kann es mit einem Tipp ändern
        tuned.isEmpty() && mine && name.isEmpty() && lines.size <= 1
    if (!com.nicedevelopments.vomblatt.model.PartNames.tunable(score) || tuned.isEmpty() && !off) return
    val what = if (off) stringResource(R.string.as_written) else {
        val tones = tuned.map { clearTone(it) }.distinct()
        // „Notiert für B“ ließ offen, was gemeint ist (Gideon 01.01.2027); bei mehreren Stimmungen bleibt es bei der Aufzählung
        if (tones.size == 1) stringResource(R.string.sounds_as, tone(null), tones[0]) else stringResource(R.string.written_for_key, tones.joinToString(", "))
    }
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(ink.raised).clickable(role = Role.Button, onClickLabel = stringResource(R.string.written_for), onClick = onClick)
            .heightIn(min = 40.dp).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (name.isEmpty()) what else "${MusicNames.instrument(name)} · $what", style = Type.label, color = ink.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Outlined.KeyboardArrowDown, null, tint = ink.ink2, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/**
 * In Partituren braucht das Notenbild jede Zeile Platz: „Notiert für C♭, E♭, B♭“ steht dort klein unter dem Titel statt in einer eigenen Zeile
 * (Gideon 01.01.2027). Ausgeschrieben, weil bloße Tonnamen neben der Tonart wie eine weitere Tonart aussehen; die Tonnamen allein (zweiter Wert) nur, wenn sonst nichts hineinpasst. Null, wenn alle Stimmen klingend notiert sind.
 */
@Composable
internal fun writtenForShort(score: Score): Pair<String, String>? {
    val lines = score.ensemble?.lines.orEmpty().filter { !score.drumStaff(it.staff) }
    if (lines.size < 2 || !com.nicedevelopments.vomblatt.model.PartNames.tunable(score)) return null
    val tones = lines.mapNotNull { it.shift }.filter { it.chromatic % 12 != 0 }.map { clearTone(it) }.distinct()
    return if (tones.isEmpty()) null else tones.joinToString(", ").let { stringResource(R.string.written_for_key, it) to it }
}

/**
 * „Notiert für …“ von Hand (Gideon 31.12.2026): Steht der Name nicht auf dem Blatt oder kennt die App ihn nicht, sagt man hier, wofür die Noten
 * gedacht sind. Bei mehreren Stimmen erst die Stimme wählen. [onPick]: System oder null für alle.
 */
@Composable
internal fun WrittenForDialog(score: Score, onClose: () -> Unit, onPick: (Int?, Shift?) -> Unit) {
    val ink = LocalInk.current
    val ens = score.ensemble
    val voices = ens?.voices.orEmpty().filter { !score.drumStaff(it.staff) }
    val many = voices.size > 1
    // -1: alle Stimmen, null: noch nicht gewählt
    var staff by remember { mutableStateOf(if (many) null else -1) }
    AlertDialog(
        onDismissRequest = { if (many && staff != null) staff = null else onClose() },
        title = {
            val st = staff
            if (!many || st == null) Text(stringResource(R.string.written_for), style = Type.item)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), { staff = null }, Modifier.offset(x = (-12).dp))
                Text(if (st < 0) stringResource(R.string.all_voices) else voiceName(ens!!, st), style = Type.item)
            }
        },
        text = {
            val st = staff
            // je Ansicht ein eigener Rollstand: die Liste beginnt oben
            if (st == null) ScrollList {
                Choice(null, stringResource(R.string.all_voices)) { staff = -1 }
                for (v in voices) Choice(voiceName(ens!!, v.staff), tone(v.shift) + (v.shift?.let { worldLabel(it.tone) } ?: "")) { staff = v.staff }
            } else ScrollList(Modifier.selectableGroup(), remember(st) { androidx.compose.foundation.ScrollState(0) }) {
                Text(stringResource(R.string.written_for_desc), style = Type.body, color = ink.ink2)
                Spacer(Modifier.height(14.dp))
                val now = if (st >= 0) listOf(ens?.line(st)?.shift) else if (voices.isEmpty()) listOf(null) else voices.map { it.shift }.distinct()
                for ((shift, who) in TUNINGS) {
                    val on = now.size == 1 && now[0] == shift
                    TuningRow(shift?.let { tunedInstrument(it) } ?: stringResource(R.string.as_written), who.map { stringResource(it) }.joinToString(", "), on) {
                        if (on) onClose() else onPick(st.takeIf { it >= 0 }, shift)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Eine Stimmung zur Auswahl: groß, wie man solche Instrumente nennt, klein darunter Beispiele. */
@Composable
private fun TuningRow(title: String, examples: String, on: Boolean, onClick: () -> Unit) {
    val ink = LocalInk.current
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(if (on) ink.ink else Color.Transparent)
            .border(1.dp, if (on) ink.ink else ink.line, RoundedCornerShape(14.dp))
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = Type.item, color = if (on) ink.bg else ink.ink)
        Text(examples, style = Type.label, color = if (on) ink.bg else ink.ink2)
    }
}

/** „Mein Instrument“ in den Einstellungen: oben steht, wozu das gut ist (Gideon 31.12.2026), darunter die Stimmungen. */
@Composable
internal fun MyInstrumentDialog(mine: Shift?, onClose: () -> Unit, onPick: (Shift?) -> Unit) {
    val ink = LocalInk.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.set_my_instrument), style = Type.item) },
        text = {
            ScrollList(Modifier.selectableGroup()) {
                Text(
                    // mit selbst gewählter Schreibweise ist nichts mehr zu erklären
                    stringResource(R.string.set_my_instrument_why, tone(null), tone(Shift(-2, -1))).let { if (MusicNames.useH == null) it else it.replace(" (international B♭)", "") },
                    style = Type.body, color = ink.ink2)
                Spacer(Modifier.height(14.dp))
                for (s in MY_TUNINGS) TuningRow(
                    s?.let { tunedInstrument(it) } ?: stringResource(R.string.off), if (s == null) stringResource(R.string.as_written) else tunedExamples(s), s == mine,
                ) { if (s == mine) onClose() else onPick(s) }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
