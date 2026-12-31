package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
    Shift(-3, -2) to listOf(R.string.sound_clarinet),
    Shift(-5, -3) to listOf(R.string.ex_altoflute),
    Shift(2, 1) to listOf(R.string.sound_trumpet),
    Shift(-1, 0) to listOf(R.string.sound_flute),
    Shift(-8, -4) to listOf(R.string.ex_altoflute),
    Shift(-12, -7) to listOf(R.string.sound_doublebass),
)

/** So heißt die Stimmung: der Ton, der bei einem notierten C klingt (deutsch „B“, englisch „B♭“, französisch „si♭“). */
@Composable
private fun tone(s: Shift?) = noteLabel(s?.tone ?: Pitch(0, 5, 0))

/**
 * Was die App über die Stimmung erkannt hat, sichtbar über den Noten (Gideon 31.12.2026): „B♭ Trompete · Notiert für B“. Antippen führt zur
 * Auswahl, dort lässt es sich ändern oder abschalten. Danach bleibt die Zeile stehen, solange der gelesene Name etwas anderes sagt.
 * Reine Oktaven (Gitarre, Kontrabass) sind keine Nachricht wert.
 */
@Composable
internal fun WrittenForChip(score: Score, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = LocalInk.current
    val lines = score.ensemble?.lines.orEmpty().filter { !score.drumStaff(it.staff) }
    val tuned = lines.mapNotNull { it.shift }.filter { it.chromatic % 12 != 0 }
    val name = lines.singleOrNull()?.name.orEmpty()
    val off = tuned.isEmpty() && remember(name) { com.nicedevelopments.vomblatt.model.PartNames.known(name)?.shift?.let { it.chromatic % 12 != 0 } == true }
    if (!com.nicedevelopments.vomblatt.model.PartNames.tunable(score) || tuned.isEmpty() && !off) return
    val what = if (off) stringResource(R.string.as_written) else stringResource(R.string.written_for_key, tuned.map { tone(it) }.distinct().joinToString(", "))
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(ink.raised).clickable(role = Role.Button, onClickLabel = stringResource(R.string.written_for), onClick = onClick)
            .heightIn(min = 40.dp).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (name.isEmpty()) what else "$name · $what", style = Type.label, color = ink.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Outlined.KeyboardArrowDown, null, tint = ink.ink2, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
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
            if (st == null) Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(null, stringResource(R.string.all_voices)) { staff = -1 }
                for (v in voices) Choice(voiceName(ens!!, v.staff), tone(v.shift)) { staff = v.staff }
            } else Column(Modifier.verticalScroll(remember(st) { androidx.compose.foundation.ScrollState(0) }).selectableGroup()) {
                Text(stringResource(R.string.written_for_desc), style = Type.small, color = ink.ink2)
                Spacer(Modifier.height(14.dp))
                val now = if (st >= 0) listOf(ens?.line(st)?.shift) else if (voices.isEmpty()) listOf(null) else voices.map { it.shift }.distinct()
                for ((shift, who) in TUNINGS) {
                    val on = now.size == 1 && now[0] == shift
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(if (on) ink.ink else Color.Transparent)
                            .border(1.dp, if (on) ink.ink else ink.line, RoundedCornerShape(14.dp))
                            .selectable(on, role = Role.RadioButton) { if (on) onClose() else onPick(st.takeIf { it >= 0 }, shift) }
                            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tone(shift), style = Type.item, color = if (on) ink.bg else ink.ink, modifier = Modifier.width(58.dp))
                        Column(Modifier.weight(1f)) {
                            if (shift == null) Text(stringResource(R.string.as_written), style = Type.body, color = if (on) ink.bg else ink.ink)
                            Text(who.map { stringResource(it) }.joinToString(", "), style = Type.small, color = if (on) ink.bg else ink.ink2)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
