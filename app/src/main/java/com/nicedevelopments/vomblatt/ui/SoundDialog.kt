package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.Accompaniment
import com.nicedevelopments.vomblatt.model.Instrument
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.Sounds
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type

private val Instrument.label: Int get() = when (this) {
    Instrument.PIANO -> R.string.sound_piano
    Instrument.STEEL -> R.string.sound_steel
    Instrument.BASS -> R.string.sound_bass
}

/** Klang (Pro): Instrument je Hand und Gesang, dazu Gitarre und Bass aus den Akkordsymbolen. Wirkt sofort, auch beim Abspielen. */
@Composable
fun SoundDialog(score: Score, sounds: Sounds, onChange: (Sounds) -> Unit, onClose: () -> Unit) {
    val ink = LocalInk.current
    val staves = score.staves
    val chords = remember(score) { Accompaniment.possible(score) }
    @Composable fun choice(title: String?, options: List<Instrument?>, now: Instrument?, off: String = "", pick: (Instrument?) -> Unit) {
        if (title != null) { Text(title, style = Type.label, color = ink.ink2); Spacer(Modifier.height(6.dp)) }
        // umbrechende Knöpfe: alle Klänge auf einen Blick, auch in Sprachen mit langen Namen
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
            for (o in options) {
                val on = o == now
                Text(
                    if (o == null) off else stringResource(o.label), style = Type.label, color = if (on) ink.bg else ink.ink2,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) ink.ink else ink.bg.copy(alpha = 0f)).border(1.dp, if (on) ink.ink else ink.line, RoundedCornerShape(18.dp))
                        .selectable(on, role = Role.RadioButton) { pick(o) }.padding(horizontal = 13.dp, vertical = 9.dp),
                )
            }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.sound), style = Type.item) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val hands = listOf(Instrument.PIANO, Instrument.STEEL)
                if (staves.any { it >= 2 }) {
                    choice(stringResource(R.string.voice), hands, sounds.voice) { onChange(sounds.copy(voice = it!!)) }
                    Spacer(Modifier.height(16.dp))
                }
                // nur ein Notensystem: keine Hände unterscheiden
                choice(if (1 in staves) stringResource(R.string.right_hand) else null, hands, sounds.right) { onChange(sounds.copy(right = it!!)) }
                if (1 in staves) {
                    Spacer(Modifier.height(16.dp))
                    choice(stringResource(R.string.left_hand), hands + Instrument.BASS, sounds.left) { onChange(sounds.copy(left = it!!)) }
                    if (sounds.left == Instrument.BASS) { Spacer(Modifier.height(6.dp)); Text(stringResource(R.string.sound_bass_desc), style = Type.small, color = ink.ink2) }
                }
                Spacer(Modifier.height(22.dp))
                if (chords) {
                    choice(stringResource(R.string.accompaniment), listOf(null, Instrument.STEEL), sounds.band, stringResource(R.string.accompaniment_off)) { onChange(sounds.copy(band = it)) }
                    Spacer(Modifier.height(6.dp))
                } else { Text(stringResource(R.string.accompaniment), style = Type.label, color = ink.ink2); Spacer(Modifier.height(6.dp)) }
                Text(stringResource(if (chords) R.string.accompaniment_desc else R.string.accompaniment_none), style = Type.small, color = ink.ink2)
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.done)) } },
    )
}
