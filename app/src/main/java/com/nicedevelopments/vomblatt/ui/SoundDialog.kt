package com.nicedevelopments.vomblatt.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.Divisi
import com.nicedevelopments.vomblatt.model.Instrument
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.Sounds
import com.nicedevelopments.vomblatt.model.Third
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type

private val Instrument.label: Int get() = when (this) {
    Instrument.PIANO -> R.string.sound_piano
    Instrument.EPIANO -> R.string.sound_epiano
    Instrument.HARPSICHORD -> R.string.sound_harpsichord
    Instrument.ORGAN -> R.string.sound_organ
    Instrument.STEEL -> R.string.sound_steel
    Instrument.ELECTRIC -> R.string.sound_electric
    Instrument.LEADGUITAR -> R.string.sound_leadguitar
    Instrument.HARP -> R.string.sound_harp
    Instrument.BASS -> R.string.sound_bass
    Instrument.DOUBLEBASS -> R.string.sound_doublebass
    Instrument.VIOLIN -> R.string.sound_violin
    Instrument.CELLO -> R.string.sound_cello
    Instrument.STRINGS -> R.string.sound_strings
    Instrument.FLUTE -> R.string.sound_flute
    Instrument.RECORDER -> R.string.sound_recorder
    Instrument.CLARINET -> R.string.sound_clarinet
    Instrument.OBOE -> R.string.sound_oboe
    Instrument.ALTOSAX -> R.string.sound_altosax
    Instrument.TRUMPET -> R.string.sound_trumpet
    Instrument.HORN -> R.string.sound_horn
    Instrument.TROMBONE -> R.string.sound_trombone
    Instrument.TUBA -> R.string.sound_tuba
    Instrument.VIBRAPHONE -> R.string.sound_vibraphone
    Instrument.MARIMBA -> R.string.sound_marimba
    Instrument.GLOCKENSPIEL -> R.string.sound_glockenspiel
    Instrument.ACCORDION -> R.string.sound_accordion
    Instrument.HARMONICA -> R.string.sound_harmonica
    Instrument.CHOIR -> R.string.sound_choir
    Instrument.DRUMS -> R.string.sound   // steht nirgends zur Wahl
}

private val GROUPS = listOf(
    R.string.sound_g_keys to listOf(Instrument.PIANO, Instrument.EPIANO, Instrument.HARPSICHORD, Instrument.ORGAN),
    R.string.sound_g_strings to listOf(
        Instrument.STEEL, Instrument.ELECTRIC, Instrument.LEADGUITAR, Instrument.BASS, Instrument.DOUBLEBASS, Instrument.HARP,
        Instrument.VIOLIN, Instrument.CELLO, Instrument.STRINGS,
    ),
    R.string.sound_g_winds to listOf(
        Instrument.FLUTE, Instrument.RECORDER, Instrument.CLARINET, Instrument.OBOE, Instrument.ALTOSAX, Instrument.TRUMPET, Instrument.HORN,
        Instrument.TROMBONE, Instrument.TUBA,
    ),
    R.string.sound_g_mallets to listOf(Instrument.VIBRAPHONE, Instrument.MARIMBA, Instrument.GLOCKENSPIEL),
    R.string.sound_g_other to listOf(Instrument.ACCORDION, Instrument.HARMONICA, Instrument.CHOIR),
)

/** Name der Stimme neben den beiden Händen. */
internal val Third.label: Int get() = when (this) {
    Third.SONG -> R.string.voice
    Third.MELODY -> R.string.melody
    Third.PEDAL -> R.string.organ_pedal
    Third.BASS -> R.string.bass_voice
}

/** Name einer Stimme im mehrstimmigen Satz: der gedruckte, sonst „Stimme 2“. */
@Composable
internal fun voiceName(e: com.nicedevelopments.vomblatt.model.Ensemble, staff: Int): String =
    e.line(staff)?.name?.ifEmpty { null }?.let(MusicNames::instrument) ?: stringResource(R.string.voice_n, e.voices.indexOfFirst { it.staff == staff } + 1)

/** Name einer Stimme in der Leiste: der gedruckte, im gemischten Chor Sopran bis Bass, sonst „Stimme 2“ ([index] von oben). */
@Composable
internal fun singerName(g: Divisi.Singer, index: Int): String = g.name.ifEmpty { null }?.let(MusicNames::instrument) ?: when (g.role) {
    0 -> stringResource(R.string.soprano)
    1 -> stringResource(R.string.alto)
    2 -> stringResource(R.string.tenor)
    3 -> stringResource(R.string.bass_voice)
    else -> stringResource(R.string.voice_n, index + 1)
}

private enum class Part { VOICE, ALL, RIGHT, LEFT, BAND, LINE }

/**
 * Instrument (Pro): eins für das ganze Stück; nur auf Wunsch je Hand ein eigenes (Gideon 27.12.2026). Gesang über dem Klavier hat immer
 * sein eigenes. Dazu eine Begleitung aus den Akkorden: jedes Instrument, das Akkorde trägt. Wirkt sofort, auch beim Abspielen.
 */
@Composable
fun SoundDialog(score: Score, sounds: Sounds, onChange: (Sounds) -> Unit, onClose: () -> Unit) {
    val ink = LocalInk.current
    val hands = 1 in score.staves
    var open by remember { mutableStateOf<Part?>(null) }
    // mehrstimmiger Satz: jede Stimme für sich
    val ens = score.ensemble
    // … auch wenn zwei auf einer Notenzeile stehen (Gideon 31.12.2026: „4 verschiedene Spuren“, also vier Instrumente)
    val singers = remember(score) { Divisi.singers(score) }
    var singer by remember { mutableStateOf(0) }
    val choir = ens == null && hands && singers.isNotEmpty()
    var split by remember { mutableStateOf(hands && (sounds.left != sounds.right || choir && singers.any { it.key in sounds.parts || it.key in sounds.lower } || (0 in sounds.lower) != (1 in sounds.lower))) }
    @Composable fun name(part: Part): String? = when (part) {
        Part.VOICE -> stringResource((score.third ?: Third.MELODY).label)
        // nur ein Notensystem: keine Hände zu unterscheiden, der Fenstertitel sagt schon alles
        Part.ALL -> if (hands && !choir) stringResource(R.string.both_hands) else null
        Part.RIGHT -> stringResource(R.string.right_hand)
        Part.LEFT -> stringResource(R.string.left_hand)
        Part.BAND -> stringResource(R.string.accompaniment)
        Part.LINE -> singers.getOrNull(singer)?.let { singerName(it, singer) }
    }
    fun now(part: Part) = when (part) { Part.VOICE -> sounds.voice; Part.LEFT -> sounds.left; Part.BAND -> sounds.band; Part.LINE -> sounds.of(singers[singer]); else -> sounds.right }
    /** Unter welchen Schlüsseln [Sounds.lower] die Oktave dieser Stimme führt. */
    fun keys(part: Part): Set<Int> = when (part) {
        Part.LINE -> setOf(singers[singer].key)
        Part.LEFT -> setOf(1); Part.RIGHT -> setOf(0); Part.ALL -> setOf(0, 1)
        Part.VOICE -> setOf(Sounds.THIRD)
        Part.BAND -> emptySet()
    }
    fun Sounds.octave(part: Part, i: Instrument): Sounds = when {
        i == now(part) -> this
        // Die Tuba spielt den Bass eines vierstimmigen Satzes eine Oktave tiefer als notiert; abschalten geht gleich darunter
        i == Instrument.TUBA && part == Part.LINE && choir && singers[singer].role == 3 -> copy(lower = lower + keys(part))
        // jedes andere Instrument fängt wieder in der gedruckten Lage an
        else -> copy(lower = lower - keys(part))
    }
    fun pick(part: Part, i: Instrument?) = onChange(if (i == null) sounds.copy(band = null) else when (part) {
        Part.VOICE -> sounds.copy(voice = i)
        // Das Orgelpedal geht mit, solange es nicht eigens gewählt ist
        Part.ALL -> sounds.copy(right = i, left = i, voice = if (score.third == Third.PEDAL && sounds.voice == sounds.right) i else sounds.voice)
        Part.LINE -> sounds.copy(parts = sounds.parts + (singers[singer].key to i))
        Part.RIGHT -> sounds.copy(right = i)
        Part.LEFT -> sounds.copy(left = i)
        // gehaltene Klänge begleiten zuerst mit liegenden Akkorden, alles andere zerlegt
        Part.BAND -> sounds.copy(band = i, bandFull = if (sounds.band?.held == i.held) sounds.bandFull else i.held)
    }.let { s -> if (i == null) s else s.octave(part, i) })
    @Composable fun value(i: Instrument, part: Part): String = stringResource(i.label) + if (i in Sounds.DEEP && sounds.lower.containsAll(keys(part)) && part != Part.BAND) lowerMark() else ""
    val part = open
    AlertDialog(
        onDismissRequest = { if (open != null) open = null else onClose() },
        title = {
            if (part == null) Text(stringResource(R.string.sound), style = Type.item)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), { open = null }, Modifier.offset(x = (-12).dp))
                Text(name(part) ?: stringResource(R.string.sound), style = Type.item)
            }
        },
        text = {
            // je Ansicht ein eigener Rollstand: die Liste beginnt oben
            if (part != null) ScrollList(scroll = remember(part) { androidx.compose.foundation.ScrollState(0) }) {
                // Ein Bass spielt nur die tiefste Linie – für die rechte Hand oder beide zusammen bliebe von der Musik nichts übrig
                val bass = part == Part.LEFT || part == Part.LINE || part == Part.VOICE && (score.third == Third.PEDAL || score.third == Third.BASS) || !hands && part == Part.ALL
                if (part == Part.BAND) {
                    // nur hier: Wer ohne Begleitung spielt, soll den Text nicht jedes Mal lesen (Gideon 27.12.2026)
                    Text(stringResource(R.string.accompaniment_desc), style = Type.small, color = ink.ink2)
                    Spacer(Modifier.height(16.dp))
                    Chips(listOf(null), sounds.band, stringResource(R.string.accompaniment_off)) { pick(part, null) }
                    Spacer(Modifier.height(24.dp))
                }
                for ((title, group) in GROUPS) {
                    val all = group.filter { if (part == Part.BAND) it in Sounds.FOR_BAND else bass || !it.line }
                    if (all.isEmpty()) continue
                    Text(stringResource(title), style = Type.title.copy(fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = 0.sp), color = ink.ink, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(8.dp))
                    Chips(all, now(part), "") { pick(part, it) }
                    if (part != Part.BAND && now(part) in Sounds.DEEP && now(part) in all) {
                        // Nach der Wahl rollt die Liste so weit, dass man den Schalter sieht (er liegt sonst unter dem Rand)
                        val seen = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }; val under = with(LocalDensity.current) { 88.dp.toPx() }
                        LaunchedEffect(now(part)) { withFrameNanos { }; seen.bringIntoView(androidx.compose.ui.geometry.Rect(0f, 0f, 1f, 2 * under)) }
                        Column(Modifier.bringIntoViewRequester(seen)) {
                            Spacer(Modifier.height(8.dp))
                            SettingsSwitch(stringResource(R.string.play_octave_lower), sounds.lower.containsAll(keys(part))) { on ->
                                onChange(sounds.copy(lower = if (on) sounds.lower + keys(part) else sounds.lower - keys(part)))
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
                if (now(part)?.line == true) Text(stringResource(R.string.sound_bass_desc), style = Type.small, color = ink.ink2)
            } else ScrollList {
                val parts = buildList {
                    // wie auf dem Blatt: Stimmen über den Händen, Pedal und Bass darunter
                    val under = score.third == Third.PEDAL || score.third == Third.BASS
                    if (score.third != null && !under) add(Part.VOICE)
                    if (ens != null && !hands) return@buildList
                    if (!hands && score.drumStaff(0)) return@buildList   // nur Schlagzeug: Der Klang steht fest
                    if (split && choir) return@buildList   // je Stimme eine Zeile, siehe unten
                    if (split) { add(Part.RIGHT); add(Part.LEFT) } else add(Part.ALL)
                    if (under) add(Part.VOICE)
                }
                if (ens != null || choir && split) singers.forEachIndexed { i, g ->
                    if (!score.drumStaff(g.staff)) Choice(singerName(g, i), stringResource(sounds.of(g).label) + if (sounds.of(g) in Sounds.DEEP && sounds.low(g.staff, g.bit)) lowerMark() else "") { singer = i; open = Part.LINE }
                }
                for (p in parts) Choice(name(p), value(now(p)!!, p)) { open = p }
                if (hands) SettingsSwitch(stringResource(if (choir) R.string.voices_separate else R.string.hands_separate), split) { on ->
                    split = on
                    if (!on && choir) sounds.of(singers[0]).let { i -> onChange(sounds.copy(right = i, left = i, parts = sounds.parts - singers.map { it.key }.toSet(), lower = if (sounds.low(singers[0].staff, singers[0].bit)) setOf(0, 1) else emptySet())) }
                    else if (!on) onChange(sounds.copy(left = sounds.right, lower = if (0 in sounds.lower) sounds.lower + 1 else sounds.lower - 1))
                    // Je Stimme getrennt: Was für alle galt, gilt jetzt für jede einzeln und lässt sich so auch einzeln abwählen
                    else if (choir && 0 in sounds.lower) onChange(sounds.copy(lower = singers.map { it.key }.toSet()))
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.accompaniment), style = Type.item, color = ink.ink, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Choice(null, sounds.band?.let { stringResource(it.label) } ?: stringResource(R.string.accompaniment_off)) { open = Part.BAND }
                if (sounds.band != null) {
                    val broken = stringResource(R.string.accompaniment_broken); val full = stringResource(R.string.accompaniment_full)
                    Chips(listOf(false, true), sounds.bandFull, { if (it) full else broken }) { onChange(sounds.copy(bandFull = it)) }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.done)) } },
    )
}

/** „ · eine Oktave tiefer“ hinter dem Namen des Instruments. */
@Composable
private fun lowerMark(): String = " · " + stringResource(R.string.octave_down).replaceFirstChar { it.lowercase() }

/** Zeile, die zur Auswahl führt: [title] klein darüber, darunter die jetzige Wahl. */
@Composable
internal fun Choice(title: String?, value: String, onClick: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, ink.line, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            title?.let { Text(it, style = Type.small, color = ink.ink2) }
            Text(value, style = Type.item, color = ink.ink)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = ink.ink2)
    }
}

/** Umbrechende Knöpfe, einer davon gewählt – auch in Sprachen mit langen Namen alles auf einen Blick. [off]: Text für null. */
@Composable
private fun Chips(options: List<Instrument?>, now: Instrument?, off: String, pick: (Instrument?) -> Unit) {
    val names = options.associateWith { if (it == null) off else stringResource(it.label) }
    Chips(options, now, { names.getValue(it) }, pick)
}

@Composable
private fun <T> Chips(options: List<T>, now: T, name: (T) -> String, pick: (T) -> Unit) {
    val ink = LocalInk.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
        for (o in options) {
            val on = o == now
            // sichtbar so flach wie bisher, antippbar auf 48 dp Höhe
            Box(Modifier.heightIn(min = 48.dp).selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) { pick(o) }, contentAlignment = Alignment.Center) { Text(
                name(o), style = Type.label, color = if (on) ink.bg else ink.ink2,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) ink.ink else ink.bg.copy(alpha = 0f)).border(1.dp, if (on) ink.ink else ink.line, RoundedCornerShape(18.dp))
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) }
        }
    }
}
