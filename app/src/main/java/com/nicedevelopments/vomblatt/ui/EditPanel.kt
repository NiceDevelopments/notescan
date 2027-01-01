package com.nicedevelopments.vomblatt.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowUp
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.Chord
import com.nicedevelopments.vomblatt.model.Divisi
import com.nicedevelopments.vomblatt.model.NoteType
import com.nicedevelopments.vomblatt.model.Orn
import com.nicedevelopments.vomblatt.model.PedalType
import com.nicedevelopments.vomblatt.model.Pitch
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.ScoreEdit
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlinx.coroutines.launch

/** Was das Korrektur-Panel auslösen kann; alles bezieht sich auf die gewählte Note bzw. den ganzen Akkord. */
internal interface EditActions {
    fun close()
    fun undo()
    fun redo()
    /** Ton im Akkord wählen, [ScoreEdit.ALL] = alle. */
    fun pick(noteIndex: Int)
    fun step(d: Int)
    fun octave(d: Int)
    fun alter(a: Int)
    fun duration(t: NoteType, dots: Int)
    fun delete()
    fun after()
    /** Klaviertaste (wie notiert): Ton dazu oder weg. */
    fun key(midi: Int)
    /** Schlag auf einer Schlagzeugzeile dazu (dort gibt es keine Tasten). */
    fun add()
    fun tie(after: Boolean)
    fun slur()
    fun change(f: (Score, Long) -> Score)
    fun finger(f: Int)
    fun pedal(press: Boolean)
    /** Mit der Nachbarnote tauschen. */
    fun move(dir: Int)
    /** Vorige bzw. nächste Note wählen. */
    fun go(dir: Int)
    fun otherHand()
    /** Probehören ab dem Zeitbalken bzw. ab dem Takt der gewählten Note; noch einmal = anhalten. */
    fun play()
    /** Alle Korrekturen des Stücks verwerfen (mit Rückfrage). */
    fun discard()
}

/**
 * Korrektur einer Note. Umbau vom 01.01.2027 (Gideon: „nicht vollständig, funktioniert nicht, nicht intuitiv“): Ganz oben steht, um
 * welchen Ton es geht – jeder Ton des Akkords ist ein Knopf, dazu „Alle“ –, gleich darunter Löschen. Alles trägt ein Wort oder steht
 * unter einer Überschrift.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditPanel(
    score: Score,
    /** So, wie er im Notenbild steht (notierte Tonhöhen). */
    chord: Chord, noteIndex: Int, act: EditActions,
    canUndo: Boolean, canRedo: Boolean,
    /** Man sucht gerade das andere Ende eines Bindebogens. */
    slurring: Boolean,
    playing: Boolean, ready: Boolean,
    /** Das Stück weicht von der Erkennung ab: Korrekturen lassen sich verwerfen. */
    edited: Boolean,
    pedalHere: PedalType?,
    /** Was im Takt nicht aufgeht: (System, Ticks), positiv = fehlt. */
    balance: List<Pair<Int, Int>>,
    percussion: Boolean,
    /** Höchste Höhe; ohne Angabe rollt das Panel nicht selbst (seitlich im Querformat). */
    room: Dp = Dp.Unspecified,
) {
    val ink = LocalInk.current
    val ctx = LocalContext.current
    val all = noteIndex < 0
    val note = chord.notes.getOrNull(noteIndex)
    val rest = chord.isRest
    val several = chord.notes.size > 1
    // Im Chorsatz gehört die Note einer Stimme, keiner Hand (Gideon 31.12.2026)
    val singers = remember(score) { Divisi.singers(score) }
    val owner = remember(score, chord.id, noteIndex) { Divisi.owners(score)[chord.id]?.let { it.getOrNull(noteIndex) ?: it.firstOrNull() } ?: 0 }
    val choir = score.ensemble == null && 1 in score.staves && singers.isNotEmpty()
    // Panel wächst, schrumpft aber nicht: sonst wandern die Knöpfe, und der zweite Tipp trifft einen anderen (Fable-Prüfung 3)
    var tallest by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val rolls = room != Dp.Unspecified
    var keys by remember(chord.id) { mutableStateOf(false) }

    val bar = score.chordById(chord.id)?.first
    // War der Takt einmal falsch, bleibt die Zeile stehen: sonst rutschen beim Berichtigen die Knöpfe unter dem Finger weg
    var told by remember(bar) { mutableStateOf(false) }
    LaunchedEffect(bar, balance) { if (balance.isNotEmpty()) told = true }

    Column(if (rolls) Modifier.heightIn(max = room) else Modifier) {
        // Warum der rote Punkt? Was im Takt fehlt bzw. zu viel ist, steht zuoberst (Gideon 01.01.2027)
        if (told || balance.isNotEmpty()) {
            val tone = glide(if (balance.isEmpty()) ink.ink2 else ink.warn)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 7.dp)) {
                if (balance.isEmpty()) Text(stringResource(R.string.measure_fits), style = Type.label, color = tone)
                for ((staff, ticks) in balance) {
                    val amount = ScoreEdit.pieces(kotlin.math.abs(ticks)).map { (t, d) -> noteTypeLabel(t, d > 0) }.joinToString(" + ")
                    Text(stringResource(if (ticks > 0) R.string.measure_missing else R.string.measure_extra, staffLabel(staff, score, singers), amount), style = Type.label, color = tone)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                // Der Ton selbst steht in der Zeile darunter
                Text(noteTypeLabel(chord.type, chord.dots > 0), style = Type.item, color = ink.ink, maxLines = 1, softWrap = false, modifier = Modifier.fit(0.5f))
                Text(staffLabel(chord.staff, score, singers, if (all) 0 else owner), style = Type.label, color = ink.ink2, maxLines = 1, softWrap = false, modifier = Modifier.fit(0.5f))
            }
            IconAction(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo), { if (canUndo) act.undo() }, Modifier.alpha(if (canUndo) 1f else 0.35f), size = 44.dp)
            IconAction(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo), { if (canRedo) act.redo() }, Modifier.alpha(if (canRedo) 1f else 0.35f), size = 44.dp)
            // Probehören; ins Notenbild tippen setzt den Zeitbalken
            Box(
                Modifier.size(48.dp).alpha(if (ready) 1f else 0.35f).clip(CircleShape).background(ink.accentSoft).clickable(enabled = ready, role = Role.Button) { act.play() },
                contentAlignment = Alignment.Center,
            ) { PlayIcon(playing, ink.accent, 26.dp) }
            Spacer(Modifier.size(6.dp))
            // „Fertig“ statt ✕: Ein Kreuz sieht nach Verwerfen aus, gespeichert ist aber längst
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(ink.accent).clickable(role = Role.Button) { act.close() }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.done), style = Type.label, color = ink.onAccent, maxLines = 1) }
        }
        Spacer(Modifier.height(8.dp))
        // Welcher Ton? Von tief nach hoch wie auf der Tastatur; bleibt stehen, auch wenn der Rest gerollt ist
        Line {
            val (back, on) = remember(score, chord.id) { (ScoreEdit.next(score, chord.id, -1) != null) to (ScoreEdit.next(score, chord.id, 1) != null) }
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.note_prev), { act.go(-1) }, Modifier.alpha(if (back) 1f else 0.35f), size = 44.dp)
            if (rest) ToneChip(stringResource(R.string.rest), true, Modifier.weight(1f)) { }
            chord.notes.forEachIndexed { i, n -> ToneChip(pitchLabel(n.pitch), !all && i == noteIndex, Modifier.weight(1f)) { act.pick(i) } }
            if (several) ToneChip(stringResource(R.string.all_tones), all, Modifier.weight(1.1f)) { act.pick(ScoreEdit.ALL) }
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.note_next), { act.go(1) }, Modifier.alpha(if (on) 1f else 0.35f), size = 44.dp)
        }
        Spacer(Modifier.height(8.dp))
        if (slurring) {
            Text(
                stringResource(R.string.slur_pick), style = Type.body, color = ink.ink,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.accentSoft).padding(horizontal = 14.dp, vertical = 10.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        // Eine Pause hat andere Knöpfe als eine Note: wieder von oben zeigen
        val scroll = rememberScrollState()
        LaunchedEffect(rest) { scroll.scrollTo(0) }
        // Niedriges Panel: Klaviatur ganz nach oben, sonst liegt sie unter dem auslaufenden Rand
        LaunchedEffect(keys) { if (keys && rolls && room < 400.dp) { kotlinx.coroutines.delay(320); scroll.animateScrollTo(with(density) { 56.dp.roundToPx() }) } }
        val body: @Composable () -> Unit = {
            Column(Modifier.heightIn(min = with(density) { tallest.toDp() }).onSizeChanged { if (it.height > tallest && !keys) tallest = it.height }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Line {
                    Deed(
                        when {
                            rest -> stringResource(R.string.delete_rest)
                            all && several -> stringResource(R.string.delete_chord)
                            else -> stringResource(R.string.delete_tone, note?.let { pitchLabel(it.pitch) } ?: "")
                        },
                        Icons.Outlined.DeleteOutline, warn = true, Modifier.weight(1f),
                    ) { act.delete() }
                    Deed(
                        stringResource(if (rest) R.string.insert_note else R.string.add_note), Icons.Outlined.Add, on = keys, modifier = Modifier.weight(1f),
                    ) { if (percussion) act.add() else keys = !keys }
                }
                AnimatedVisibility(keys && !percussion) { ToneKeys(chord) { act.key(it) } }
                if (!rest) {
                    Head(R.string.sec_pitch)
                    Line {
                        Caption(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.higher), stringResource(R.string.step_up)) { act.step(1) }
                        Caption(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.lower), stringResource(R.string.step_down)) { act.step(-1) }
                        Caption(Icons.Outlined.KeyboardDoubleArrowUp, stringResource(R.string.octave), stringResource(R.string.octave_up)) { act.octave(1) }
                        Caption(Icons.Outlined.KeyboardDoubleArrowDown, stringResource(R.string.octave), stringResource(R.string.octave_down)) { act.octave(-1) }
                    }
                    if (!percussion) Line {
                        val now = if (all) null else note?.pitch?.alter
                        for ((sym, a, name) in listOf(
                            Triple("\uE264", -2, R.string.acc_double_flat), Triple("\uE260", -1, R.string.acc_flat), Triple("\uE261", 0, R.string.acc_natural),
                            Triple("\uE262", 1, R.string.acc_sharp), Triple("\uE263", 2, R.string.acc_double_sharp),
                        )) SymbolPill(sym, stringResource(name), now == a, { act.alter(a) }, Modifier.weight(1f).alpha(if (all && several) 0.35f else 1f))
                    }
                }
                // Der Ton ist einzeln gewählt, der Wert gilt trotzdem für alle
                Head(if (several) R.string.sec_value_chord else if (chord.notes.isEmpty()) R.string.sec_value_rest else R.string.sec_value)
                Line {
                    for ((t, sym) in if (rest) listOf(NoteType.WHOLE to "\uE4F4", NoteType.HALF to "\uE4F5", NoteType.QUARTER to "\uE4E5", NoteType.EIGHTH to "\uE4E6", NoteType.SIXTEENTH to "\uE4E7", NoteType.THIRTY_SECOND to "\uE4E8")
                        else listOf(NoteType.WHOLE to "\uECA2", NoteType.HALF to "\uECA3", NoteType.QUARTER to "\uECA5", NoteType.EIGHTH to "\uECA7", NoteType.SIXTEENTH to "\uECA9", NoteType.THIRTY_SECOND to "\uECAB"))
                        SymbolPill(sym, noteTypeLabel(t, false), chord.type == t && !chord.wholeMeasureRest, { act.duration(t, chord.dots) }, Modifier.weight(1f))
                }
                Line {
                    Choice(stringResource(R.string.dotted), chord.dots > 0) { act.duration(chord.type, if (chord.dots > 0) 0 else 1) }
                    val can = ScoreEdit.triplet(score, chord.id) != null
                    Choice(stringResource(R.string.triplet), chord.tuplet == 3, can) {
                        if (can) act.change { s, id -> ScoreEdit.toggleTriplet(s, id) } else Toast.makeText(ctx, R.string.triplet_no, Toast.LENGTH_LONG).show()
                    }
                }
                if (!rest) {
                    Head(R.string.sec_ties)
                    val next = ScoreEdit.tied(score, chord.id, noteIndex, true)
                    val prev = ScoreEdit.tied(score, chord.id, noteIndex, false)
                    Line {
                        Choice(stringResource(R.string.tie_next), next == true, next != null) {
                            if (next != null) act.tie(true) else Toast.makeText(ctx, R.string.tie_no, Toast.LENGTH_LONG).show()
                        }
                        if (prev != null) Choice(stringResource(R.string.tie_prev), prev) { act.tie(false) }
                        Choice(stringResource(R.string.slur), slurring || score.slurs.any { it.from == chord.id || it.to == chord.id }) { act.slur() }
                    }
                    Head(R.string.sec_marks)
                    Line {
                        SymbolPill("\uE4A0", stringResource(R.string.accent), chord.accent, { act.change { s, id -> ScoreEdit.toggleAccent(s, id) } }, Modifier.weight(1f))
                        SymbolPill("\uE4A2", stringResource(R.string.staccato), chord.staccato, { act.change { s, id -> ScoreEdit.toggleStaccato(s, id) } }, Modifier.weight(1f))
                        for ((sym, o, name) in listOf(
                            Triple("\uE4A4", Orn.TENUTO, R.string.tenuto), Triple("\uE4C0", Orn.FERMATA, R.string.fermata), Triple("\uE566", Orn.TRILL, R.string.trill),
                        ) + (if (several) listOf(Triple("\uE634", Orn.ARPEGGIO, R.string.arpeggio)) else emptyList()))
                            SymbolPill(sym, stringResource(name), o in chord.orn, { act.change { s, id -> ScoreEdit.toggleOrn(s, id, o) } }, Modifier.weight(1f))
                    }
                }
                Head(R.string.sec_pedal)
                Line {
                    Choice(stringResource(R.string.pedal_down), pedalHere == PedalType.DOWN || pedalHere == PedalType.CHANGE) { act.pedal(true) }
                    val can = pedalHere == PedalType.UP || score.chordById(chord.id)?.let { (mi, c) -> score.pedalDownBefore(mi, c.start) } == true
                    Choice(stringResource(R.string.pedal_up), pedalHere == PedalType.UP, can) { if (can) act.pedal(false) else Toast.makeText(ctx, R.string.pedal_no, Toast.LENGTH_LONG).show() }
                }
                Head(R.string.sec_place)
                Line {
                    for ((d, name) in listOf(-1 to R.string.move_earlier, 1 to R.string.move_later))
                        Deed(stringResource(name), null, modifier = Modifier.weight(1f).alpha(if (ScoreEdit.neighbor(score, chord.id, d) != null) 1f else 0.35f)) { act.move(d) }
                }
                Line {
                    Deed(stringResource(R.string.note_after), Icons.Outlined.Add, modifier = Modifier.weight(1f)) { act.after() }
                    if (!rest && chord.staff < 2 && (score.ensemble == null || 1 in score.staves))
                        Deed(stringResource(if (choir) R.string.other_staff else R.string.other_hand), null, modifier = Modifier.weight(1f)) { act.otherHand() }
                }
                // Für das Spielen unerheblich, deshalb zuletzt (Gideon 01.01.2027)
                if (note != null && !percussion) {
                    Head(R.string.sec_finger)
                    Line { for (f in 1..5) Choice("$f", note.finger == f) { act.finger(f) } }
                }
                Text(stringResource(R.string.edit_hint), style = Type.label, color = ink.ink2)
                if (edited) Line { Deed(stringResource(R.string.discard_edits), null, warn = true, modifier = Modifier.weight(1f)) { act.discard() } }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (rolls) ScrollList(scroll = scroll) { body() } else body()
    }
}

@Composable
private fun Line(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
private fun Head(text: Int) = Text(stringResource(text), style = Type.small, color = LocalInk.current.ink2, modifier = Modifier.padding(top = 4.dp).semantics { heading() })

/** Ein Ton des Akkords: gewählt = Kobalt wie im Notenbild. */
@Composable
private fun ToneChip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = LocalInk.current
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(glide(if (on) ink.accent else ink.accentSoft)).selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.item, color = glide(if (on) ink.onAccent else ink.accent), maxLines = 1, softWrap = false, modifier = Modifier.fit(0.5f)) }
}

/** Knopf, der etwas tut (Löschen, Dazu, Verschieben). */
@Composable
private fun Deed(text: String, icon: ImageVector?, warn: Boolean = false, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    val ink = LocalInk.current
    val color = if (on) ink.accent else if (warn) ink.warn else ink.ink
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) ink.accentSoft else ink.raised).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.size(6.dp)) }
        Text(text, style = Type.label, color = color, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f, fill = false).fit())
    }
}

/** Ein- und ausschaltbar; [can] = falsch: blass, ein Tipp erklärt, warum es hier nicht geht. */
@Composable
private fun RowScope.Choice(text: String, on: Boolean, can: Boolean = true, onClick: () -> Unit) {
    val ink = LocalInk.current
    Box(
        Modifier.weight(1f).height(48.dp).alpha(if (can) 1f else 0.45f).clip(RoundedCornerShape(24.dp)).background(glide(if (on) ink.ink else ink.raised))
            .selectable(on, role = Role.Checkbox, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.label, color = glide(if (on) ink.bg else ink.ink), maxLines = 1, softWrap = false, modifier = Modifier.fit()) }
}

@Composable
private fun RowScope.Caption(icon: ImageVector, text: String, label: String, onClick: () -> Unit) {
    val ink = LocalInk.current
    Column(
        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp)).background(ink.raised).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = ink.ink, modifier = Modifier.size(24.dp))
        Text(text, style = Type.small, color = ink.ink2, maxLines = 1, softWrap = false, modifier = Modifier.fit())
    }
}

/**
 * Zwei Oktaven zum Antippen: Die Töne des Akkords leuchten, ein Tipp nimmt einen Ton dazu oder weg.
 * Die Pfeile rücken um eine Oktave, Wischen verschiebt die Klaviatur mit dem Finger; sie kommt immer auf einer ganzen Taste zur Ruhe.
 */
@Composable
private fun ToneKeys(chord: Chord, onKey: (Int) -> Unit) {
    val ink = LocalInk.current
    val on = chord.notes.map { it.pitch.midi }.toSet()
    // Erste sichtbare weiße Taste (0 = C1); Mitte des Akkords etwa in der Mitte, bei einer Pause nach dem System
    val pos = remember(chord.id) {
        val base = Math.floorDiv((if (on.isEmpty()) (if (chord.staff == 1) 50 else 72) else (on.min() + on.max()) / 2) - 6, 12) * 12
        Animatable(((base - 24) / 12 * 7f).coerceIn(FIRST_KEY, LAST_KEY)).apply { updateBounds(FIRST_KEY, LAST_KEY) }
    }
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(onKey)
    val hint = stringResource(R.string.keys_hint)
    val cs = (1..8).map { pitchLabel(Pitch(0, it, 0)) }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER } }
    var wide by remember { mutableStateOf(1f) }
    fun octave(d: Int) { scope.launch { pos.animateTo((Math.round(pos.targetValue) + 7f * d).coerceIn(FIRST_KEY, LAST_KEY), tween(260, easing = ARRIVE)) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.octave_down), { octave(-1) }, size = 40.dp)
            androidx.compose.foundation.Canvas(
                Modifier.weight(1f).height(104.dp).clipToBounds().semantics { contentDescription = hint }
                    .onSizeChanged { wide = (it.width / KEYS.toFloat()).coerceAtLeast(1f) }
                    .draggable(
                        rememberDraggableState { d -> scope.launch { pos.snapTo(pos.value - d / wide) } }, Orientation.Horizontal,
                        onDragStopped = { v ->
                            val to = Math.round(exponentialDecay<Float>(1.6f).calculateTargetValue(pos.value, -v / wide)).toFloat().coerceIn(FIRST_KEY, LAST_KEY)
                            scope.launch { pos.animateTo(to, spring(stiffness = Spring.StiffnessMediumLow), -v / wide) }
                        },
                    )
                    .pointerInput(chord.id) {
                        detectTapGestures { p ->
                            val w = size.width / KEYS.toFloat()
                            val x = pos.value + p.x / w
                            // Schwarze Taste: sitzt auf der Grenze vor der weißen Taste i
                            val i = Math.round(x)
                            val black = (whiteMidi(i) - 1).takeIf { p.y < size.height * 0.6f && it % 12 in BLACKS && kotlin.math.abs(x - i) < 0.36f }
                            now(black ?: whiteMidi(kotlin.math.floor(x).toInt()))
                        }
                    },
            ) {
                val w = size.width / KEYS
                val gap = 1.5.dp.toPx()
                val r = CornerRadius(4.dp.toPx())
                val from = kotlin.math.floor(pos.value).toInt()
                paint.textSize = 10.dp.toPx()
                for (i in from..from + KEYS) {
                    val m = whiteMidi(i)
                    val x = (i - pos.value) * w
                    drawRoundRect(if (m in on) ink.accent else if (ink.dark) ink.ink2 else ink.raised, Offset(x + gap / 2, 0f), Size(w - gap, size.height), r)
                    if (m % 12 == 0) cs.getOrNull(m / 12 - 2)?.let {
                        paint.color = (if (m in on) ink.onAccent else if (ink.dark) ink.bg else ink.ink2).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(it, x + w / 2, size.height - 8.dp.toPx(), paint)
                    }
                }
                for (i in from..from + KEYS + 1) {
                    val m = whiteMidi(i) - 1
                    if (m % 12 !in BLACKS) continue
                    drawRoundRect(if (m in on) ink.accent else if (ink.dark) ink.raised else ink.ink, Offset((i - pos.value) * w - w * 0.31f, 0f), Size(w * 0.62f, size.height * 0.6f), CornerRadius(3.dp.toPx()))
                }
            }
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.octave_up), { octave(1) }, size = 40.dp)
        }
        Text(hint, style = Type.label, color = ink.ink2)
    }
}

/** Sichtbare weiße Tasten; verschiebbar von A0 bis C8 (Umfang eines Klaviers). */
private const val KEYS = 14
private const val FIRST_KEY = -2f
private const val LAST_KEY = 36f

/** Tonhöhe der i-ten weißen Taste, 0 = C1. */
private fun whiteMidi(i: Int) = 24 + Math.floorDiv(i, 7) * 12 + intArrayOf(0, 2, 4, 5, 7, 9, 11)[Math.floorMod(i, 7)]

private val BLACKS = setOf(1, 3, 6, 8, 10)
