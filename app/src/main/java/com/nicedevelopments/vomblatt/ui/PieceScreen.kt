package com.nicedevelopments.vomblatt.ui

import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowUp
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.audio.PianoEngine
import com.nicedevelopments.vomblatt.data.Library
import com.nicedevelopments.vomblatt.data.PieceInfo
import com.nicedevelopments.vomblatt.model.Divisi
import com.nicedevelopments.vomblatt.model.Chord
import com.nicedevelopments.vomblatt.model.NoteType
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.ScoreEdit
import com.nicedevelopments.vomblatt.model.TPQ
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.nicedevelopments.vomblatt.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

@Composable
fun PieceScreen(
    initial: PieceInfo,
    library: Library,
    engine: PianoEngine,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    dark: Boolean,
    onDark: (Boolean) -> Unit,
) {
    val ink = LocalInk.current
    val pro = com.nicedevelopments.vomblatt.pro.rememberPro()
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf(initial) }
    var score by remember { mutableStateOf<Score?>(null) }
    var play by remember { mutableStateOf(com.nicedevelopments.vomblatt.data.PlayState(null)) }
    var broken by remember { mutableStateOf(false) }
    LaunchedEffect(initial.id) {
        val loaded = withContext(Dispatchers.IO) { runCatching { library.loadScore(initial) to library.playState(initial) } }
            .onFailure { android.util.Log.e("VomBlatt", "Stück öffnen", it); broken = true }.getOrNull()
        if (loaded != null) { play = loaded.second; score = loaded.first }
    }
    if (broken) AlertDialog(
        onDismissRequest = onBack,
        title = { Text(initial.title, style = Type.item) },
        text = { Text(stringResource(R.string.err_import), style = Type.body) },
        confirmButton = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
    )
    val s = score ?: run { Box(Modifier.fillMaxSize().background(ink.bg)); return }

    val perf = remember(s) { Performance.build(s) }
    var ready by remember { mutableStateOf(false) }
    var pos by remember { mutableDoubleStateOf(0.0) }
    val shownPerf = remember { arrayOfNulls<Performance>(1) }
    // Klang je Hand und Begleitung (Pro), je Stück gemerkt
    var sounds by remember(initial.id) { mutableStateOf(
        // mehrstimmiger Satz: anfangs das Instrument, das neben den Noten steht
        if (pro.isPro.value) play.sounds.let { p -> score?.ensemble?.let { e -> com.nicedevelopments.vomblatt.model.PartNames.preset(e, p) } ?: p }
        else com.nicedevelopments.vomblatt.model.Sounds()) }
    /** Töne laden und an die Wiedergabe geben: erst die der ersten Takte, dann ist das Stück spielbereit; der Rest lädt weiter. */
    suspend fun applySounds(perf: Performance, snd: com.nicedevelopments.vomblatt.model.Sounds) = withContext(Dispatchers.IO) {
        val band = snd.band?.let { com.nicedevelopments.vomblatt.model.Accompaniment.build(s, perf, it, snd.bandFull) }.orEmpty()
        val notes = snd.spread(perf.notes)
        val voicing = snd.voicing(notes)
        val soon = perf.tickOfMeasure(minOf(4, s.measures.size - 1)) + 1
        val tones = notes.indices.filter { voicing[it] >= 0 }.map { notes[it].tick to (snd.of(notes[it]) to voicing[it]) } +
            band.map { it.tick to (snd.of(it.staff) to it.midi) }
        engine.bank.preload(tones.filter { it.first < soon }.map { it.second }.toSet())
        // inzwischen schon ein anderer Klang gewählt: dieser gilt nicht mehr
        kotlin.coroutines.coroutineContext.ensureActive()
        engine.setSounds(snd, perf, band, snd.bandMix(notes.filterIndexed { i, _ -> voicing[i] >= 0 }, band, s.tempo))
        ready = true
        engine.bank.preload(tones.map { it.second }.toSet())
        kotlin.coroutines.coroutineContext.ensureActive()
        engine.bank.keep(tones.map { it.second.first }.toSet())
    }
    LaunchedEffect(perf) {
        // Nach einer Korrektur an derselben notierten Stelle bleiben (auch wenn sich davor Längen geändert haben)
        val old = shownPerf[0]
        shownPerf[0] = perf
        if (old == null) engine.setPerformance(perf)
        else {
            val at = if (engine.playing.value) null else old.locate(pos.toInt())?.let { (mi, t) -> perf.tickAt(mi, t, pos.toInt()) }
            engine.setPerformance(perf, keep = true, at = at)
            if (at != null) pos = at.toDouble()
        }
        // Erst die Töne der ersten Takte, dann sofort spielbereit; der Rest lädt weiter.
        applySounds(perf, sounds)
    }
    val playing by engine.playing.collectAsState()
    KeepAwake(playing)
    PlaybackGuard(engine, playing)
    // Flüssige Anzeige: pro Bild mit Tempo-Geschwindigkeit fortschreiben, sanft an die Audio-Position
    // angleichen. Der Audio-Thread meldet seine Position nur schubweise – direkt angezeigt ruckelt es.
    LaunchedEffect(playing) {
        var last = 0L
        var least = 9.0; var most = 0.0; var worstGap = 0.0; var frames = 0 // nur Testfassung: läuft die Zeit gleichmäßig?
        while (true) {
            val now = withFrameNanos { it }
            val before = pos
            val target = engine.heardAt(now)
            if (playing && last != 0L) {
                pos = com.nicedevelopments.vomblatt.audio.shownNext(pos, target, (now - last) / 1e9 * engine.bpm * TPQ / 60.0, engine.waiting)
            } else pos = target
            if (com.nicedevelopments.vomblatt.BuildConfig.DEBUG && playing && last != 0L) {
                val v = (pos - before) / ((now - last) / 1e9 * engine.bpm * TPQ / 60.0)
                if (frames > 60) { least = minOf(least, v); most = maxOf(most, v); worstGap = maxOf(worstGap, (now - last) / 1e6) }
                if (++frames % 600 == 0) { android.util.Log.d("VomBlatt", "Zeitlauf: Tempo %.2f–%.2f, größter Bildabstand %.0f ms".format(least, most, worstGap)); least = 9.0; most = 0.0; worstGap = 0.0 }
            }
            last = now
            if (!playing) break
        }
    }

    var tempo by remember(initial.id) { mutableIntStateOf(play.tempo ?: s.tempo) }
    LaunchedEffect(tempo) { engine.bpm = tempo.toDouble() }
    // Stumme Hände und eigenes Tempo gehören zu Pro und werden je Stück gemerkt
    val isPro = pro.isPro.value
    val hasLeft = 1 in s.staves
    var right by remember { mutableStateOf(play.right || !isPro) }
    var left by remember { mutableStateOf(play.left || !isPro) }
    var voice by remember { mutableStateOf(play.voice || !isPro) }
    val ens = s.ensemble
    // Stimmen mit eigenem Knopf; stehen zwei auf einer Notenzeile, hat jede ihren
    val singers = remember(s) { Divisi.singers(s) }
    val chips = singers.size > 1 || ens != null && hasLeft
    var muted by remember { mutableStateOf(if (isPro) play.muted else emptySet()) }
    // Vierstimmiger Satz auf zwei Systemen: Es singen Stimmen, keine Hände – dann gibt es nur deren Knöpfe (Gideon 31.12.2026)
    val choir = ens == null && hasLeft && singers.isNotEmpty()
    val hands = hasLeft && !choir
    fun switchHand(staff: Int) {
        if (staff == 1) { if (right || !left) left = !left } else if (left || !right) right = !right
    }
    var tuning by remember { mutableIntStateOf(if (isPro) play.tuning else 0) }
    LaunchedEffect(tuning) { engine.tuning = tuning }
    val firstSounds = remember { sounds }
    LaunchedEffect(sounds) { if (sounds != firstSounds || ready) applySounds(perf, sounds) }
    LaunchedEffect(tempo, right, left, voice, sounds, muted, tuning) {
        val st = com.nicedevelopments.vomblatt.data.PlayState(tempo.takeIf { it != s.tempo }, right, left, voice, if (isPro) sounds else play.sounds, muted, if (isPro) tuning else play.tuning)
        if (st == play) return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        play = st; library.savePlayState(info, st)
    }
    var metro by remember { mutableStateOf(false) }
    LaunchedEffect(muted) { engine.muted = muted }
    LaunchedEffect(right, left, voice, metro, choir) { engine.playRight = right || choir; engine.playLeft = left || choir; engine.playVoice = voice; engine.metronome = metro }
    var loop by remember { mutableStateOf<IntRange?>(null) }
    var loopPick by remember { mutableStateOf<Int?>(null) } // -1: Anfang wählen, sonst gewählter Anfang
    LaunchedEffect(loop, perf) {
        engine.loop = loop?.let { r -> perf.tickOfMeasure(r.first)..perf.endOfMeasure(r.last) }
    }
    // Klaviatur über den Umfang des Stücks, mindestens drei Oktaven (sonst wären die Tasten riesig)
    val keys = remember(perf) {
        val tones = perf.notes.filter { !it.drum }
        val lo = (tones.minOfOrNull { it.midi } ?: 48) - 2; val hi = (tones.maxOfOrNull { it.midi } ?: 72) + 2
        val pad = (36 - (hi - lo)).coerceAtLeast(0)
        (lo - pad / 2).coerceAtLeast(21)..(hi + pad - pad / 2).coerceAtMost(108)
    }
    fun jumpTo(t: Int) { engine.seek(t); pos = t.toDouble() }
    fun toStart() = jumpTo(loop?.let { perf.tickOfMeasure(it.first) } ?: 0)
    fun toggleLoop() { if (loop != null || loopPick != null) { loop = null; loopPick = null } else pro.require { loopPick = -1 } }

    var view by remember { mutableIntStateOf(0) }
    // Bleistift-Notizen vom Foto: einmal laden, Ein/Aus wird gemerkt
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("vomblatt", android.content.Context.MODE_PRIVATE) }
    // Einstellungen der App; auch hier zu ändern und dann sofort gültig
    val app = remember { ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    var settings by remember { mutableStateOf(false) }
    var dynamicLines by remember { mutableStateOf(app.getInt("lineMode", 0) == 1) }
    var mine by remember { mutableStateOf(app.getString("myShift", null) != null) }
    LaunchedEffect(Unit) { engine.withCountIn = app.getBoolean("countIn", false) }
    var showNotes by remember { mutableStateOf(prefs.getBoolean("notes", true)) }
    // Notennamen über den Noten, null = aus
    var nameOf by remember { mutableStateOf(NoteNames.of(ctx)) }
    var showClean by remember { mutableStateOf(prefs.getBoolean("cleanPhoto", true)) }
    // Zähler der Nachträge (Fingersätze, Notizen, aufgehelltes Foto), die nach dem Öffnen dazukommen
    var added by remember(info.id) { mutableIntStateOf(0) }
    val notesLayer by produceState<Pair<android.graphics.Bitmap, List<com.nicedevelopments.vomblatt.model.SystemGeom>>?>(null, info.id, added) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!info.notes.exists() || !info.layout.exists()) return@runCatching null
                val b = android.graphics.BitmapFactory.decodeFile(info.notes.absolutePath) ?: return@runCatching null
                b to com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems()
            }.getOrNull()
        }
    }
    // Notenzeilen des Fotos (auch ohne Notiz-Ebene): Notenbild im Original-Layout
    val photoSystems by produceState<List<com.nicedevelopments.vomblatt.model.SystemGeom>?>(null, info.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { if (info.layout.exists()) com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems() else null }.getOrNull()
        }
    }
    var selected by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var listen by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var transposing by remember { mutableStateOf(false) }
    var tunedFor by remember { mutableStateOf(false) }
    var choosingSound by remember { mutableStateOf(false) }
    var explained by remember { mutableStateOf(false) }
    // Zurück schließt zuerst die Korrektur bzw. die Schleifenwahl
    androidx.activity.compose.BackHandler(selected != null || loopPick != null) { selected = null; loopPick = null }

    // Was klingt gerade?
    val sounding = remember(pos, perf) {
        val t = pos.toInt()
        perf.notes.filter { it.tick <= t && t < it.tick + it.length }
    }
    val activeChords = remember(sounding) { sounding.map { it.chordId }.toSet() }
    val located = perf.locate(pos.toInt())
    // Wiederholung, Klammer, D.C., D.S., Coda, Schleife: weicher, sehr kurzer Übergang (nur beim Abspielen und wenn das
    // Handy Bewegungen nicht abgeschaltet hat)
    val jump = if (!playing || !android.animation.ValueAnimator.areAnimatorsEnabled()) null
        else Jump.next(perf, pos, loop?.let { perf.tickOfMeasure(it.first)..perf.endOfMeasure(it.last) }, tempo * TPQ / 60000.0)
    val suspicious = remember(s) { s.measures.indices.filter { s.measures[it].suspicious() }.toSet() }

    // Bitte um eine Bewertung: erst nach einer Weile Zuhören, am Ende des Stücks oder beim Zurückgehen (ui/PlayReview.kt)
    val visit = remember(info.id) { PlayReview.Visit(info.photo.exists()).also { PlayReview.visit = it } }
    androidx.compose.runtime.SideEffect { visit.bars = s.measures.size; visit.odd = suspicious.size }
    val busy by androidx.compose.runtime.rememberUpdatedState(selected != null || loopPick != null || menu || renaming || confirmDelete || export || confirmDiscard || transposing || choosingSound || settings)
    val totalTicks by androidx.compose.runtime.rememberUpdatedState(perf.totalTicks)
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    LaunchedEffect(playing) {
        val before = visit.listened(android.os.SystemClock.elapsedRealtime())
        visit.playing(playing, android.os.SystemClock.elapsedRealtime())
        if (playing || before == 0L) return@LaunchedEffect
        kotlinx.coroutines.delay(1500) // der letzte Ton darf ausklingen; wer gleich weiterspielt, wird nicht gestört
        if (!busy && activity != null && engine.positionTick >= totalTicks - 1) PlayReview.afterListening(activity)
    }

    // Korrektur: Verlauf zum Rückgängigmachen; beim Ziehen mit gedrücktem Finger die Ausgangsfassung
    val history = remember { mutableStateListOf<Score>() }
    val future = remember { mutableStateListOf<Score>() } // zum Wiederholen nach Rückgängig
    var holdBase by remember { mutableStateOf<Score?>(null) }
    var holdChanged by remember { mutableStateOf(false) }
    var holdNote by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    // Notenwert für neu gesetzte Noten: zuletzt gewählter, sonst Viertel
    var insertTicks by remember { mutableStateOf(com.nicedevelopments.vomblatt.model.TPQ) }
    fun pushHistory(old: Score) { history.add(old); if (history.size > 80) history.removeAt(0); future.clear() }
    fun save(ns: Score) { library.saveLater(info, ns) { info = it } }
    // Nachtrag der Erkennung in den offenen Stand und den Verlauf übernehmen; nicht mitten in einer Ziehbewegung
    LaunchedEffect(initial.id) {
        library.completed.collect { c ->
            if (c == null || c.info.id != initial.id) return@collect
            snapshotFlow { holdBase }.first { it == null }
            fun with(x: Score) = com.nicedevelopments.vomblatt.model.LateMarks.merge(c.early, c.full, x)
            val now = score ?: return@collect
            val ns = with(now)
            history.indices.forEach { history[it] = with(history[it]) }
            future.indices.forEach { future[it] = with(future[it]) }
            info = c.info; added++
            if (ns !== now) { score = ns; save(ns) }
            library.completed.compareAndSet(c, null)
        }
    }
    // Jede Änderung setzt auf dem neuesten Stand auf (nicht auf dem beim Zeichnen gemerkten – sonst gingen
    // Korrekturen verloren, Fable-Prüfung 19.11.)
    fun edit(f: (Score) -> Score) {
        val cur = score ?: return
        val ns = com.nicedevelopments.vomblatt.model.SameBars.sync(cur, f(cur))
        if (ns == cur) return
        pushHistory(cur)
        score = ns
        save(ns)
    }
    fun preview(chordId: Long, noteIndex: Int, sc: Score = s) {
        sc.chordById(chordId)?.second?.let { c ->
            c.notes.getOrNull(noteIndex)?.let { n ->
                val same = perf.notes.filter { it.chordId == chordId }   // im Klang der Stimme, der die Note gehört
                engine.preview(n, c.staff, (same.firstOrNull { it.midi == n.key } ?: same.firstOrNull())?.part ?: 0)
            }
        }
    }
    /** Änderung, nach der die Auswahl dem Ton folgen soll (Tonhöhe, Oktave, andere Hand …). */
    fun editFollow(f: (Score) -> Pair<Score, Pair<Long, Int>?>) {
        val cur = score ?: return
        val (made, sel) = f(cur)
        val ns = com.nicedevelopments.vomblatt.model.SameBars.sync(cur, made)
        if (sel == null || ns == cur) return
        pushHistory(cur); score = ns; save(ns)
        selected = sel; preview(sel.first, sel.second, ns)
    }
    fun followSelection(sc: Score) {
        val sel = selected ?: return
        val c = sc.chordById(sel.first)?.second
        selected = when {
            c == null -> null
            sel.second >= c.notes.size -> sel.first to (c.notes.size - 1)
            else -> sel
        }
    }
    // Nach Rückgängig/Wiederholen die geänderte Stelle wählen – das Notenbild rollt dorthin (Fable-Prüfung 2:
    // „Rückgängig ist blind“, wenn die Änderung außerhalb des Bildes lag)
    fun showChange(from: Score, to: Score) {
        val id = ScoreEdit.changedChord(from, to) ?: ScoreEdit.changedChord(to, from)?.takeIf { to.chordById(it) != null }
        // Die gewählte Note selbst geändert (Notenwert, Tonhöhe …)? Dann bleibt sie gewählt.
        selected?.let { sel ->
            val c = to.chordById(sel.first)?.second
            if (c != null && from.chordById(sel.first)?.second != c) { selected = sel.first to sel.second.coerceAtMost(c.notes.size - 1).coerceAtLeast(0); return }
        }
        if (id == null) { followSelection(to); return }
        val c = to.chordById(id)?.second ?: run { followSelection(to); return }
        val keep = selected?.takeIf { it.first == id }?.second
        selected = id to (keep?.coerceAtMost(c.notes.size - 1) ?: 0).coerceAtLeast(0)
    }
    fun redo() {
        val cur = score ?: return
        val next = future.removeLastOrNull() ?: return
        history.add(cur); score = next; save(next); showChange(cur, next)
    }
    fun undo() {
        val cur = score ?: return
        val prev = history.removeLastOrNull() ?: return
        future.add(cur)
        score = prev; save(prev); showChange(cur, prev)
    }


    val editPanel: @Composable (Pair<Long, Int>) -> Unit = { sel ->
            // so, wie es im Notenbild steht (transponierende Stimmen)
            val chord = s.written.chordById(sel.first)?.second
            if (chord != null) EditPanel(
                score = s,
                chord, sel.second,
                onClose = { selected = null },
                canUndo = history.isNotEmpty(), onUndo = { undo() },
                canRedo = future.isNotEmpty(), onRedo = { redo() },
                balance = ScoreEdit.balance(s.measures[s.chordById(sel.first)?.first ?: 0]),
                // Tonhöhe: die Auswahl folgt dem Ton (im Akkord ändert sich sonst die Reihenfolge)
                onStep = { d ->
                    editFollow { st ->
                        val (mi, c) = st.chordById(sel.first) ?: return@editFollow st to null
                        val p = c.notes.getOrNull(sel.second)?.pitch?.shiftDiatonic(d) ?: return@editFollow st to null
                        val to = p.copy(alter = com.nicedevelopments.vomblatt.model.keyAlter(st.measures[mi].fifths, p.step))
                        val ns = ScoreEdit.step(st, sel.first, sel.second, d)
                        ns to (sel.first to ScoreEdit.indexOf(ns, sel.first, to.midi))
                    }
                },
                onOctave = { d ->
                    editFollow { st ->
                        val to = st.chordById(sel.first)?.second?.notes?.getOrNull(sel.second)?.pitch?.shiftDiatonic(7 * d)
                            ?: return@editFollow st to null
                        val ns = ScoreEdit.octave(st, sel.first, sel.second, d)
                        ns to (sel.first to ScoreEdit.indexOf(ns, sel.first, to.midi))
                    }
                },
                onAlter = { a -> edit { ScoreEdit.setAlter(it, sel.first, sel.second, a) }; preview(sel.first, sel.second, score!!) },
                onDuration = { t, d ->
                    insertTicks = com.nicedevelopments.vomblatt.model.dotted(t.ticks, d)
                    edit { ScoreEdit.setDuration(it, sel.first, t, d) }
                },
                onMove = { dir -> edit { ScoreEdit.swapWithNeighbor(it, sel.first, dir) } },
                onOtherHand = { editFollow { ScoreEdit.moveToStaff(it, sel.first, sel.second) } },
                onDelete = {
                    edit { ScoreEdit.deleteNote(it, sel.first, sel.second) }
                    // Panel bleibt offen (auch wenn eine Pause daraus wird) – sonst wäre Rückgängig weg
                    // (entfällt eine überzählige Note ganz, geht die Auswahl zur letzten des Takts)
                    val now = score!!
                    selected = if (now.chordById(sel.first) != null) sel.first to 0
                        else s.chordById(sel.first)?.let { (mi, c) -> now.measures[mi].chords.filter { it.staff == c.staff }.maxByOrNull { it.start } }?.let { it.id to 0 }
                },
                onAdd = {
                    edit { ScoreEdit.addNote(it, sel.first) }
                    val c2 = score!!.chordById(sel.first)?.second
                    if (c2 != null) { val ni = c2.notes.indices.maxBy { c2.notes[it].pitch.diatonic }; selected = sel.first to ni; preview(sel.first, ni, score!!) }
                },
                onAccent = { edit { ScoreEdit.toggleAccent(it, sel.first) } },
                pedalHere = s.chordById(sel.first)?.let { (mi, c) -> s.pedals.firstOrNull { it.measure == mi && it.tick == c.start }?.type },
                onPedal = { press ->
                    edit { st -> st.chordById(sel.first)?.let { (mi, c) -> ScoreEdit.togglePedal(st, mi, c.start, press) } ?: st }
                },
                onTie = { edit { ScoreEdit.toggleTie(it, sel.first, sel.second) } },
            )
    }
    // Die gewählte Note gibt es nicht mehr (z. B. nach Rückgängig): Korrektur schließen
    LaunchedEffect(s, selected) { selected?.let { if (s.chordById(it.first) == null) selected = null } }

    // Querformat: Noten bekommen die Höhe, Bedienung in einer kompakten Zeile, ohne Klaviatur
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && cfg.screenHeightDp < 600
    // Breiter Bildschirm: die Korrektur steht neben den Noten statt darunter
    val narrow = cfg.screenWidthDp < 420
    val sidePanel = landscape || cfg.screenWidthDp >= 840
    Column(Modifier.fillMaxSize().background(ink.bg)) {
        // Kopf
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), { engine.pause(); onBack() })
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                // Schmales Handy: lange Titel zweizeilig und etwas kleiner statt nach wenigen Buchstaben abgeschnitten
                val long = narrow && s.title.length > 12
                Text(
                    s.title, style = if (long) Type.item.copy(fontSize = 14.sp, lineHeight = 17.sp) else Type.item, color = ink.ink,
                    maxLines = if (long) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                Text((if (s.keyName.isEmpty()) "" else keyLabel(s.measures.firstOrNull()?.fifths ?: 0, s.minor) + " · ") + barCount(s).let { pluralStringResource(R.plurals.measures, it, it) }, style = Type.small, color = ink.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (info.hasPhoto) Segmented(listOf(stringResource(R.string.view_score), stringResource(R.string.view_photo)), view, { view = it }, tight = narrow)
            Box {
                IconAction(Icons.Outlined.MoreVert, stringResource(R.string.more_actions), { menu = true })
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename), style = Type.body) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.sound), style = Type.body) }, onClick = { menu = false; pro.require { choosingSound = true } })
                    DropdownMenuItem(text = { Text(stringResource(R.string.transpose), style = Type.body) }, onClick = { menu = false; pro.require { transposing = true } })
                    // Trompete, Horn, Saxophon …: Die Noten klingen anders, als sie dastehen. Eine Korrektur, deshalb frei; beim Klavier gibt es sie nicht
                    if (remember(s) { com.nicedevelopments.vomblatt.model.PartNames.tunable(s) }) DropdownMenuItem(text = { Text(stringResource(R.string.written_for), style = Type.body) }, onClick = { menu = false; tunedFor = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.export), style = Type.body) }, onClick = { menu = false; pro.require { export = true } })
                    DropdownMenuItem(text = { Text(stringResource(R.string.send_listen), style = Type.body) }, onClick = { menu = false; pro.require { listen = true } })
                    if (remember(info.id, added) { info.clean.exists() }) DropdownMenuItem(
                        text = { Text(if (showClean) stringResource(R.string.show_original_photo) else stringResource(R.string.brighten_photo), style = Type.body) },
                        onClick = { menu = false; showClean = !showClean; prefs.edit().putBoolean("cleanPhoto", showClean).apply() },
                    )
                    // PDF-Seiten haben keine Handschrift, nur unverstandenen Druck; der bleibt immer stehen
                    if (notesLayer != null && info.clean.exists()) DropdownMenuItem(
                        text = { Text(if (showNotes) stringResource(R.string.hide_annotations) else stringResource(R.string.show_annotations), style = Type.body) },
                        onClick = { menu = false; showNotes = !showNotes; prefs.edit().putBoolean("notes", showNotes).apply() },
                    )
                    if (remember(s) { !com.nicedevelopments.vomblatt.engrave.SheetEngraver.fits(s) }) DropdownMenuItem(
                        text = { Text(stringResource(if (nameOf != null) R.string.hide_note_names else R.string.show_note_names), style = Type.body) },
                        onClick = { menu = false; NoteNames.set(ctx, nameOf == null); nameOf = NoteNames.of(ctx) },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.settings), style = Type.body) }, onClick = { menu = false; settings = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.discard_edits), style = Type.body) }, onClick = { menu = false; confirmDiscard = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete_piece), style = Type.body, color = ink.warn) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }

        // Quer ist die Höhe knapp: Dort steht dasselbe im Menü
        if (!landscape) WrittenForChip(s, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), mine) { tunedFor = true }

        // Inhalt
        Row(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            if (view == 0) ScoreArea(s, activeChords, selected?.first, located, loop, suspicious, frac = perf.beyond(pos),
                notes = notesLayer?.let { (b, g) -> Triple(b, info.notesScale, g) }, showNotes = showNotes,
                photoSystems = photoSystems, playing = playing, pos = pos, jump = jump, perf = perf, selectedNote = selected?.second ?: -1, added = added, dynamicLines = dynamicLines, nameOf = nameOf,
                // Gedrückt halten: auf einer Note auswählen, an leerer Stelle eine neue Note setzen;
                // weiter nach oben/unten ziehen ändert die Tonhöhe (gespeichert beim Loslassen)
                onHold = { h ->
                    if (loopPick != null) return@ScoreArea
                    when (h) {
                        is Hold.Head -> {
                            selected = h.chordId to h.noteIndex
                            holdBase = score; holdNote = h.chordId to h.noteIndex; holdChanged = false
                            if (h.noteIndex >= 0) preview(h.chordId, h.noteIndex)
                        }
                        is Hold.Spot -> {
                            // neue Noten nur, wenn korrigiert wird (Panel offen) – sonst entstand beim zögerlichen
                            // Scrollen versehentlich eine Note (Fable-Prüfung 19.11.)
                            val sel0 = selected ?: return@ScoreArea
                            val cur = score ?: return@ScoreArea
                            val m = cur.measures.getOrNull(h.measure) ?: return@ScoreArea
                            val bottomLine = m.clefAt(h.staff, h.tick).bottom
                            // Notenwert wie die gerade bearbeitete Note (dort lässt er sich vorher wählen)
                            val want = cur.chordById(sel0.first)?.second?.let { if (it.tuplet != 0) com.nicedevelopments.vomblatt.model.dotted(it.type.ticks, it.dots) else it.duration } ?: insertTicks
                            val (made, sel) = ScoreEdit.insertAt(cur, h.measure, h.staff, h.tick, h.pos + bottomLine, want)
                            if (sel == null) return@ScoreArea
                            val ns = com.nicedevelopments.vomblatt.model.SameBars.sync(cur, made)
                            pushHistory(cur); score = ns
                            selected = sel; holdBase = ns; holdNote = sel; holdChanged = true
                            preview(sel.first, sel.second, ns)
                        }
                    }
                },
                onHoldMove = { steps ->
                    val base = holdBase ?: return@ScoreArea
                    val (id, ni) = holdNote ?: return@ScoreArea
                    if (ni < 0) return@ScoreArea
                    val (mi, c) = base.chordById(id) ?: return@ScoreArea
                    val from = c.notes.getOrNull(ni)?.pitch ?: return@ScoreArea
                    val to = from.shiftDiatonic(steps).let { p ->
                        if (steps == 0) from else p.copy(alter = com.nicedevelopments.vomblatt.model.keyAlter(base.measures[mi].fifths, p.step))
                    }
                    if (!holdChanged && steps != 0) { pushHistory(base); holdChanged = true }
                    val ns = if (steps == 0) base else com.nicedevelopments.vomblatt.model.SameBars.sync(base, ScoreEdit.step(base, id, ni, steps))
                    score = ns
                    val idx = ScoreEdit.indexOf(ns, id, to.midi)
                    if (idx >= 0) { selected = id to idx; preview(id, idx, ns) }
                },
                onHoldEnd = {
                    // hin- und wieder zurückgezogen: nichts geändert, kein leerer Schritt zum Rückgängigmachen
                    if (holdChanged && history.lastOrNull() == score) history.removeAt(history.lastIndex)
                    else if (holdChanged) score?.let { save(it) }
                    holdBase = null; holdNote = null; holdChanged = false
                },
                onTapMeasure = { mi, tick ->
                    val lp = loopPick
                    when {
                        lp == -1 -> loopPick = mi
                        lp != null -> { loop = minOf(lp, mi)..maxOf(lp, mi); loopPick = null; jumpTo(perf.tickOfMeasure(minOf(lp, mi))) }
                        // Tippen: Abspielmarker genau an die getippte Stelle (bei Wiederholungen der nächstgelegene Durchgang)
                        else -> {
                            selected = null; jumpTo(perf.tickAt(mi, tick, pos.toInt()))
                            // einmal je Besuch erklären, was der rote Punkt bedeutet
                            if (mi in suspicious && !playing && !explained) {
                                explained = true
                                android.widget.Toast.makeText(ctx, R.string.suspicious_hint, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                })
            else PhotoArea(info, s, activeChords, located, clean = remember(showClean, info.id, added) { showClean && info.clean.exists() }, playing = playing, pos = pos, jump = jump, frac = perf.beyond(pos), nameOf = nameOf)
        }
            val side = selected
            if (sidePanel && side != null) Column(
                Modifier.width(356.dp).fillMaxHeight().background(ink.surface).verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
            ) { editPanel(side) }
        }

        // Steuerung bzw. Korrektur
        if (!(landscape && selected != null)) Column(
            Modifier
                .fillMaxWidth()
                .sheetShadow(26.dp)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(ink.surface)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = if (landscape) 4.dp else 14.dp)
        ) {
            val sel = selected.takeIf { !sidePanel }
            AnimatedContent(sel != null, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "panel") { editing ->
                if (editing && sel != null) {
                    editPanel(sel)
                } else if (landscape) {
                    Column {
                        if (loopPick != null) Text(
                            if (loopPick == -1) stringResource(R.string.loop_pick_first) else stringResource(R.string.loop_pick_last),
                            style = Type.label, color = ink.accent,
                        )
                        if (chips) VoiceChips(singers, muted, !isPro, hands = ens != null && hasLeft && (right || left)) { pro.require { muted = it } }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hands) HandToggle(left = true, locked = !isPro, on = left, color = ink.leftHand) { pro.require { switchHand(1) } }
                            IconAction(Icons.Outlined.SkipPrevious, stringResource(R.string.to_start), { toStart() }, size = 40.dp)
                            Timeline(pos, perf.totalTicks, Modifier.weight(1f)) { t -> jumpTo(t) }
                            s.third?.let { VoiceToggle(it, voice, locked = !isPro) { pro.require { voice = !voice } } }
                            TempoStepper(tempo, sheetTempo = s.tempo, allowed = { pro.require(it) }) { t -> if (t != tempo) pro.require { tempo = t } }
                            ToggleTile(Icons.Outlined.Repeat, stringResource(R.string.loop), loop != null || loopPick != null, { toggleLoop() }, locked = !isPro)
                            PlayButton(playing, ready) { if (playing) engine.pause() else engine.play() }
                            ToggleTile(Icons.Outlined.Timer, stringResource(R.string.metronome), metro, { pro.require { metro = !metro } }, locked = !isPro)
                            if (hands) HandToggle(left = false, locked = !isPro, on = right, color = ink.accent) { pro.require { switchHand(0) } }
                        }
                    }
                } else {
                    Column {
                        KeyboardStrip(
                            low = keys.first, high = keys.last,
                            right = sounding.filter { !it.drum && !it.silent(muted) }.filter { if (ens == null) it.staff == 0 else it.staff != 1 }.map { it.midi }.toSet(),
                            left = sounding.filter { it.staff == 1 && !it.drum && !it.silent(muted) }.map { it.midi }.toSet(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconAction(Icons.Outlined.SkipPrevious, stringResource(R.string.to_start), { toStart() }, size = 40.dp)
                            Timeline(pos, perf.totalTicks, Modifier.weight(1f)) { t -> jumpTo(t) }
                            s.third?.let { VoiceToggle(it, voice, locked = !isPro) { pro.require { voice = !voice } } }
                            TempoStepper(tempo, sheetTempo = s.tempo, allowed = { pro.require(it) }) { t -> if (t != tempo) pro.require { tempo = t } }
                        }
                        if (chips) VoiceChips(singers, muted, !isPro, hands = ens != null && hasLeft && (right || left)) { pro.require { muted = it } }
                        Spacer(Modifier.height(if (chips) 10.dp else 6.dp))
                        if (loopPick != null) {
                            Text(
                                if (loopPick == -1) stringResource(R.string.loop_pick_first) else stringResource(R.string.loop_pick_last),
                                style = Type.label, color = ink.accent, modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (hands) Arrangement.SpaceBetween else Arrangement.SpaceEvenly) {
                            // Wie am Klavier: linke Hand links, rechte Hand rechts – Farben wie auf der Klaviatur.
                            if (hands) HandToggle(left = true, locked = !isPro, on = left, color = ink.leftHand) { pro.require { switchHand(1) } }
                            ToggleTile(Icons.Outlined.Repeat, stringResource(R.string.loop), loop != null || loopPick != null, { toggleLoop() }, locked = !isPro)
                            PlayButton(playing, ready) { if (playing) engine.pause() else engine.play() }
                            ToggleTile(Icons.Outlined.Timer, stringResource(R.string.metronome), metro, { pro.require { metro = !metro } }, locked = !isPro)
                            if (hands) HandToggle(left = false, locked = !isPro, on = right, color = ink.accent) { pro.require { switchHand(0) } }
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(s.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename_title), style = Type.item) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, textStyle = Type.body) },
            confirmButton = { TextButton({ renaming = false; edit { it.copy(title = text.trim().ifEmpty { it.title }) } }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_edits) + "?", style = Type.item) },
            text = { Text(stringResource(R.string.discard_body), style = Type.body) },
            confirmButton = { TextButton({
                confirmDiscard = false; selected = null; history.clear(); future.clear()
                library.resetLater(info) { sc, i -> score = sc; info = i }
            }) { Text(stringResource(R.string.discard), color = ink.warn) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text(stringResource(R.string.keep)) } },
        )
    }
    if (export) ExportDialog(s, perf, tempo) { export = false }
    if (listen) {
        // Was man gerade hört: Stimmen nur nennen, wenn welche stumm sind, Takte nur bei gesetzter Schleife
        val names = singers.mapIndexed { i, g -> singerName(g, i) }.filterIndexed { i, _ -> chips && singers[i].key !in muted } + listOfNotNull(
            if (!hands || !left) null else stringResource(R.string.left_hand), if (!hands || !right) null else stringResource(R.string.right_hand),
            s.third.takeIf { voice }?.let { stringResource(it.label) })
        val all = (!chips || singers.none { it.key in muted }) && (!hands || left && right) && (s.third == null || voice)
        val bars = loop?.let { r -> s.numbers.let { n -> if (r.first == r.last) stringResource(R.string.bar_n, n[r.first]) else stringResource(R.string.bars_from_to, n[r.first], n[r.last]) } }
        ListenDialog(engine, s.title, listOfNotNull(names.joinToString(", ").takeIf { !all && it.isNotEmpty() }, bars).joinToString(" · ")) { listen = false }
    }
    if (settings) SettingsDialog(
        dark, onDark, onPro = if (pro.isPro.value) ({ settings = false; pro.sheet.value = true }) else null,
        onChanged = { engine.withCountIn = app.getBoolean("countIn", false); dynamicLines = app.getInt("lineMode", 0) == 1; mine = app.getString("myShift", null) != null; nameOf = NoteNames.of(ctx) },
    ) { settings = false }
    if (choosingSound) SoundDialog(s, sounds, { sounds = it }) { choosingSound = false }
    if (tunedFor) WrittenForDialog(s, { tunedFor = false }) { staff, shift ->
        tunedFor = false
        edit { com.nicedevelopments.vomblatt.model.PartNames.retune(it, staff, shift) }
    }
    LaunchedEffect(transposing) { if (transposing) withContext(Dispatchers.IO) { engine.prepareReference() } }
    if (transposing) TransposeDialog(
        s, tuning,
        // sofort hörbar: im laufenden Stück gleich mit, sonst als Vergleichston
        onTune = { engine.tuning = it; if (!playing) engine.referenceTone() },
        onClose = { transposing = false; engine.tuning = tuning },
    ) { n, cents ->
        transposing = false
        tuning = cents
        if (n != 0) edit { com.nicedevelopments.vomblatt.model.Transpose.apply(it, n) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title, s.title), style = Type.item) },
            text = { Text(stringResource(R.string.delete_body), style = Type.body) },
            confirmButton = { TextButton({ confirmDelete = false; engine.pause(); onDeleted() }) { Text(stringResource(R.string.delete), color = ink.warn) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.keep)) } },
        )
    }
}

@Composable
private fun PlayButton(playing: Boolean, ready: Boolean, onClick: () -> Unit) {
    val ink = LocalInk.current
    Box(
        Modifier.size(64.dp).then(if (ready) Modifier.lifted(CircleShape, 2.dp) else Modifier).clip(CircleShape).background(if (ready) ink.accent else ink.raised).clickable(enabled = ready, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // die Töne werden noch geladen
        if (!ready) androidx.compose.material3.CircularProgressIndicator(Modifier.size(30.dp), color = ink.ink2, strokeWidth = 2.5.dp)
        else Icon(
            if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            if (playing) stringResource(R.string.pause) else stringResource(R.string.play),
            tint = if (ready) ink.onAccent else ink.ink3, modifier = Modifier.size(34.dp),
        )
    }
}

/**
 * Hand an/aus. Zeigt den Handrücken so, wie man ihn beim Spielen von oben sieht:
 * linke Hand mit dem Daumen nach rechts, rechte Hand mit dem Daumen nach links.
 */
@Composable
private fun HandToggle(left: Boolean, on: Boolean, color: androidx.compose.ui.graphics.Color, locked: Boolean = false, onClick: () -> Unit) {
    val ink = LocalInk.current
    val name = if (left) stringResource(R.string.left_hand) else stringResource(R.string.right_hand)
    val muteLabel = stringResource(R.string.hand_mute, name)
    val unmuteLabel = stringResource(R.string.hand_unmute, name)
    Column(
        Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) color.copy(alpha = 0.16f) else ink.bg.copy(alpha = 0f))
            .clickable(onClickLabel = if (on) muteLabel else unmuteLabel, onClick = onClick)
            .semantics { toggleableState = ToggleableState(on) }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.BackHand, contentDescription = name,
                tint = if (on) color else ink.ink3,
                modifier = Modifier.size(24.dp).graphicsLayer { if (left) scaleX = -1f },
            )
            if (!on) Canvas(Modifier.size(24.dp)) {
                drawLine(ink.ink3, Offset(size.width * 0.12f, size.height * 0.12f), Offset(size.width * 0.88f, size.height * 0.88f), 2.dp.toPx())
            }
            if (locked) LockMark()
        }
        Spacer(Modifier.height(3.dp))
        Text(if (on) (if (left) stringResource(R.string.hand_left_short) else stringResource(R.string.hand_right_short)) else stringResource(R.string.hand_muted), style = Type.small, color = if (on) color else ink.ink3, maxLines = 1)
    }
}

/** Stimme neben den beiden Händen (Gesang, Melodie, Orgelpedal, Bass) an/aus. */
@Composable
private fun VoiceToggle(third: com.nicedevelopments.vomblatt.model.Third, on: Boolean, locked: Boolean, onClick: () -> Unit) {
    val sung = third == com.nicedevelopments.vomblatt.model.Third.SONG
    ToggleTile(if (sung) (if (on) Icons.Outlined.Mic else Icons.Outlined.MicOff) else if (on) Icons.Outlined.MusicNote else Icons.Outlined.MusicOff, stringResource(third.label), on, onClick, locked = locked)
}

/** Stimmen einzeln an/aus, von oben nach unten wie auf dem Blatt; zwei auf einer Notenzeile haben je einen Knopf. [hands]: Daneben klingt noch das Klavier. */
@Composable
private fun VoiceChips(singers: List<Divisi.Singer>, muted: Set<Int>, locked: Boolean, hands: Boolean, onChange: (Set<Int>) -> Unit) {
    val ink = LocalInk.current
    val names = singers.mapIndexed { i, g -> singerName(g, i) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        // Alle gleich breit über die ganze Zeile; bei langen Namen nach Bedarf; passt auch das nicht, lässt sich die Reihe schieben
        val need = with(androidx.compose.ui.platform.LocalDensity.current) { names.map { measurer.measure(it, Type.label, maxLines = 1).size.width.toDp() + CHIP_REST } }
        val room = maxWidth - CHIP_GAP * (singers.size - 1)
        val even = need.max() * singers.size <= room
        val fits = even || need.fold(0.dp) { a, b -> a + b } <= room
        Row(if (fits) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
            singers.forEachIndexed { i, g ->
                val on = g.key !in muted
                // Eine Stimme bleibt immer an
                val last = on && !hands && singers.count { it.key !in muted } <= 1
                Row(
                    (if (fits) Modifier.weight(if (even) 1f else need[i].value) else Modifier)
                        .clip(RoundedCornerShape(14.dp)).background(if (on) ink.accentSoft else ink.bg.copy(alpha = 0f))
                        .toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { if (!last) onChange(if (on) muted + g.key else muted - g.key) }
                        .heightIn(min = 44.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (on) Icons.Outlined.MusicNote else Icons.Outlined.MusicOff, null, tint = if (on) ink.accent else ink.ink2, modifier = Modifier.size(18.dp))
                        if (locked) LockMark()
                    }
                    Text(names[i], style = Type.label, color = if (on) ink.accent else ink.ink2, maxLines = 1)
                }
            }
        }
    }
}

private val CHIP_GAP = 6.dp
/** Rand, Symbol und Abstand neben dem Namen, ein Hauch Luft gegen Rundung. */
private val CHIP_REST = 41.dp

/** Zahl der Takte, wie sie im Notenbild gezählt werden (ein Auftakt zählt nicht). */
private fun barCount(s: Score): Int = s.numbers.lastOrNull()?.takeIf { it > 0 } ?: s.measures.size

/** Runder Knopf für − und +: antippen = ein Schritt, gedrückt halten = zehn. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onStep: (Int) -> Unit) {
    val ink = LocalInk.current
    Box(
        Modifier.alpha(if (enabled) 1f else 0.35f).size(36.dp).clip(CircleShape).background(ink.raised)
            .combinedClickable(onClickLabel = label, onLongClick = { onStep(10) }) { onStep(1) },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = ink.ink, modifier = Modifier.size(18.dp)) }
}

/** „−14“, „0“, „+3“ mit richtigem Minus. */
private fun signed(n: Int) = (if (n > 0) "+" else if (n < 0) "−" else "") + kotlin.math.abs(n)

/**
 * Feinstimmung: anfangs nur eine Zeile mit dem Wert; ein Tipp ersetzt sie durch − und + (Gideon 29.12.: die Knöpfe sieht nur, wer wirklich
 * stimmen will). Beide sind gleich hoch, der Dialog springt also nicht.
 */
@Composable
private fun FineTuning(cents: Int, onChange: (Int) -> Unit) {
    val ink = LocalInk.current
    var open by remember { mutableStateOf(false) }
    val max = com.nicedevelopments.vomblatt.model.Sounds.MAX_TUNING
    fun step(by: Int) { val v = (cents + by).coerceIn(-max, max); if (v != cents) onChange(v) }
    AnimatedContent(open, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "Feinstimmung") { tuning ->
        if (tuning) Row(
            Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        ) {
            StepButton(Icons.Outlined.Remove, stringResource(R.string.lower), cents > -max) { step(-it) }
            Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(signed(cents), style = Type.number, color = if (cents == 0) ink.ink else ink.accent)
                Text(stringResource(R.string.cents), style = Type.small, color = ink.ink2)
            }
            StepButton(Icons.Outlined.Add, stringResource(R.string.higher), cents < max) { step(it) }
        } else Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.fine_tuning), style = Type.body, color = ink.ink, modifier = Modifier.weight(1f))
            Text(
                pluralStringResource(R.plurals.cents_value, kotlin.math.abs(cents), signed(cents)),
                style = Type.body, color = if (cents == 0) ink.ink2 else ink.accent,
            )
            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = ink.ink2, modifier = Modifier.padding(start = 4.dp).size(20.dp))
        }
    }
}

/** Transponieren: Halbtöne wählen, die neue Tonart steht darunter; ganz unten die Feinstimmung, die nur den Klang ändert. */
@Composable
private fun TransposeDialog(s: Score, tuning: Int, onTune: (Int) -> Unit, onClose: () -> Unit, onApply: (Int, Int) -> Unit) {
    val ink = LocalInk.current
    val range = remember(s) { com.nicedevelopments.vomblatt.model.Transpose.range(s) }
    var n by remember { mutableIntStateOf(0) }
    var cents by remember { mutableIntStateOf(tuning) }
    val from = s.measures.firstOrNull()?.fifths ?: 0
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.transpose), style = Type.item) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconAction(Icons.Outlined.Remove, stringResource(R.string.lower), { if (n > range.first) n-- }, Modifier.alpha(if (n > range.first) 1f else 0.35f), filled = true)
                    Text(signed(n), style = Type.display, color = ink.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.width(92.dp))
                    IconAction(Icons.Outlined.Add, stringResource(R.string.higher), { if (n < range.last) n++ }, Modifier.alpha(if (n < range.last) 1f else 0.35f), filled = true)
                }
                Text(stringResource(R.string.semitones), style = Type.label, color = ink.ink2)
                Spacer(Modifier.height(16.dp))
                Text(
                    keyLabel(from, s.minor) + if (n != 0) "  →  " + keyLabel(com.nicedevelopments.vomblatt.model.Transpose.key(from, n), s.minor) else "",
                    style = Type.item, color = ink.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(ink.line))
                FineTuning(cents) { cents = it; onTune(it) }
            }
        },
        confirmButton = { TextButton({ onApply(n, cents) }, enabled = n != 0 || cents != tuning) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Zeitleiste: zeigt, wo man im Stück ist; Ziehen springt an die Stelle. */
@Composable
private fun Timeline(pos: Double, total: Int, modifier: Modifier = Modifier, onSeek: (Int) -> Unit) {
    val ink = LocalInk.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val value = dragging ?: if (total > 0) (pos / total).toFloat().coerceIn(0f, 1f) else 0f
    Slider(
        value = value,
        onValueChange = { dragging = it },
        onValueChangeFinished = { dragging?.let { onSeek((it * total).toInt()) }; dragging = null },
        modifier = modifier,
        colors = SliderDefaults.colors(thumbColor = ink.ink, activeTrackColor = ink.ink, inactiveTrackColor = ink.line),
    )
}

/** Tempo als Zahl: − / +, lang drücken in Zehnerschritten, Tippen auf die Zahl = Eingabe über die Zahlentastatur. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TempoStepper(tempo: Int, sheetTempo: Int, allowed: (() -> Unit) -> Unit, onChange: (Int) -> Unit) {
    val ink = LocalInk.current
    var typing by remember { mutableStateOf(false) }
    fun set(v: Int) = onChange(v.coerceIn(TEMPO_RANGE))
    if (typing) TempoDialog(tempo, sheetTempo, onClose = { typing = false }) { typing = false; set(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(ink.raised)
                .combinedClickable(onClickLabel = stringResource(R.string.slower), onLongClick = { set(tempo - 10) }) { set(tempo - 1) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Remove, stringResource(R.string.slower), tint = ink.ink, modifier = Modifier.size(18.dp)) }
        Column(
            Modifier.width(58.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.tempo)) { allowed { typing = true } },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("$tempo", style = Type.number, color = if (tempo == sheetTempo) ink.ink else ink.accent)
            Text("♩ / min", style = Type.small, color = ink.ink3)
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(ink.raised)
                .combinedClickable(onClickLabel = stringResource(R.string.faster), onLongClick = { set(tempo + 10) }) { set(tempo + 1) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Add, stringResource(R.string.faster), tint = ink.ink, modifier = Modifier.size(18.dp)) }
    }
}

private val TEMPO_RANGE = 20..240

/** Tempo eintippen: öffnet gleich die Zahlentastatur, die alte Zahl ist markiert und wird beim Tippen ersetzt. */
@Composable
private fun TempoDialog(tempo: Int, sheetTempo: Int, onClose: () -> Unit, onApply: (Int) -> Unit) {
    val ink = LocalInk.current
    var field by remember { mutableStateOf(TextFieldValue("$tempo", TextRange(0, "$tempo".length))) }
    val value = field.text.toIntOrNull()?.takeIf { it in TEMPO_RANGE }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus(); keyboard?.show() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tempo), style = Type.item) },
        text = {
            Column {
                OutlinedTextField(
                    field,
                    { v -> if (v.text.length <= 3 && v.text.all { it.isDigit() }) field = v },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true, textStyle = Type.number,
                    suffix = { Text("♩ / min", style = Type.label, color = ink.ink3) },
                    supportingText = { Text("${TEMPO_RANGE.first} – ${TEMPO_RANGE.last}", style = Type.small) },
                    isError = field.text.isNotEmpty() && value == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { value?.let(onApply) }),
                )
                if (tempo != sheetTempo) TextButton({ onApply(sheetTempo) }) { Text(stringResource(R.string.tempo_from_sheet) + ": $sheetTempo") }
            }
        },
        confirmButton = { TextButton({ value?.let(onApply) }, enabled = value != null) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ScoreArea(
    s: Score, active: Set<Long>, selected: Long?, located: Pair<Int, Int>?, loop: IntRange?, suspicious: Set<Int>,
    /** Bruchteil des laufenden Ticks: der Zeitbalken läuft stufenlos statt in Tick-Schritten. */
    frac: Float = 0f,
    onHold: (Hold) -> Unit, onTapMeasure: (Int, Int) -> Unit,
    onHoldMove: (Int) -> Unit = {}, onHoldEnd: () -> Unit = {},
    selectedNote: Int = -1,
    notes: Triple<android.graphics.Bitmap, Float, List<com.nicedevelopments.vomblatt.model.SystemGeom>>? = null,
    showNotes: Boolean = true,
    /** Notenzeilen des Fotos: Notenbild im Original-Layout. */
    photoSystems: List<com.nicedevelopments.vomblatt.model.SystemGeom>? = null,
    playing: Boolean = false,
    pos: Double = 0.0,
    jump: Jump? = null,
    perf: Performance? = null,
    /** Zähler der Nachträge (Fingersätze, Notizen), die beim offenen Stück dazukommen. */
    added: Int = 0,
    /** Zwei oder drei Takte je Zeile wie auf dem Blatt statt immer zwei. */
    dynamicLines: Boolean = false,
    /** Notennamen über den Noten, null = aus. */
    nameOf: ((com.nicedevelopments.vomblatt.model.Pitch) -> String)? = null,
) {
    val font = rememberMusicFont()
    val density = LocalDensity.current.density
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val uiFont = remember { androidx.core.content.res.ResourcesCompat.getFont(ctx, com.nicedevelopments.vomblatt.R.font.instrument_sans) }
        // Notizen als Ganzes; der Notensatz bricht nie mitten durch eine Notiz um (auch wenn sie ausgeblendet ist –
        // sonst springen die Zeilen beim Ein-/Ausblenden)
        val marks = remember(notes, s) {
            notes?.let { (b, sc, g) -> runCatching { noteMarks(b, sc, g, s) }.onFailure { android.util.Log.w("VomBlatt", "Notizen", it) }.getOrDefault(emptyList()) } ?: emptyList()
        }
        val keep = remember(marks) { keepTogether(marks) }
        val room = remember(marks) { pictureRoom(marks, photoSystems, s) }
        val layout = remember(s, w, constraints.maxHeight, keep, room, photoSystems, dynamicLines, nameOf) { engrave(s, w, density, font, uiFont, keep, room, photoSystems, dynamicLines, constraints.maxHeight.toFloat(), nameOf) }
        val cursor = located?.let { (mi, t) -> playCursor(layout, mi, t + frac, jump) }
        val sysIndex = cursor?.let { c -> layout.measures.firstOrNull { it.index == c.measure }?.system }
        // Mitscrollen beim Abspielen, gleichmäßig nach der Zeit (ReadingView); bei Sprüngen gleitet der Ausschnitt weich mit
        val vp = constraints.maxHeight
        val reading = remember(layout, s, vp, scroll.maxValue) { ReadingView(layout, s, vp.toFloat(), scroll.maxValue.toFloat()) }
        val plan = remember(reading, perf) { perf?.let { ReadingPlan(reading, layout, it, vp.toFloat(), scroll.maxValue.toFloat()) } }
        // passt die ganze Schleife ins Bild, bleibt der Ausschnitt ruhig stehen
        val loopTop = remember(reading, loop) { loop?.let { reading.whole(it) } }
        val viewTop = located?.takeIf { playing }?.let { (mi, t) -> loopTop?.takeIf { mi in loop!! } ?: if (loop == null) plan?.top(pos, jump) else reading.top(mi, t + frac, pos, jump) }
        // Hat man selbst gescrollt, hält sich die App zurück, bis der Finger weg und der Schwung ausgelaufen ist
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(scroll) {
            scroll.interactionSource.interactions.collectLatest { i ->
                if (i is DragInteraction.Start) held = true
                else if (i is DragInteraction.Stop || i is DragInteraction.Cancel) {
                    repeat(2) { withFrameNanos { } } // der Schwung beginnt erst nach dem Loslassen
                    snapshotFlow { scroll.isScrollInProgress }.first { !it }
                    held = false
                }
            }
        }
        val follow = remember { FollowView() }
        LaunchedEffect(playing) { if (playing) follow.start(scroll.value, FollowView.START_MS, System.nanoTime()) }
        LaunchedEffect(viewTop, pos, held) {
            if (viewTop == null) return@LaunchedEffect
            val gliding = loopTop == null && jump != null && located.first == jump.from && jump.view(pos) > 0f
            // Beim Vorzählen rührt sich [pos] nicht: trotzdem jetzt schon hingleiten, nicht erst mit dem ersten Ton
            while (true) {
                follow.step(viewTop, scroll.value, vp.toFloat(), gliding, held, System.nanoTime())?.let { scroll.scrollTo(it.coerceIn(0, scroll.maxValue)) }
                if (held || follow.settled) break
                withFrameNanos { }
            }
        }
        // Korrektur: die gewählte Note muss über dem Panel zu sehen sein
        LaunchedEffect(selected, selectedNote, layout, vp) {
            if (playing || selected == null) return@LaunchedEffect
            val h = layout.heads.firstOrNull { it.chordId == selected && (selectedNote < 0 || it.noteIndex == selectedNote) } ?: return@LaunchedEffect
            val top = scroll.value; val margin = vp * 0.12f
            if (h.y < top + margin || h.y > top + vp - margin)
                scroll.animateScrollTo((h.y - vp * 0.4f).toInt().coerceIn(0, scroll.maxValue))
        }
        // angehalten: nur nachziehen, wenn der Balken aus dem Bild geraten ist (z. B. nach Spulen)
        LaunchedEffect(sysIndex, playing) {
            if (playing || sysIndex == null) return@LaunchedEffect
            val sb = layout.systems[sysIndex]
            if (sb.top < scroll.value || sb.bottom > scroll.value + vp * 0.85f)
                scroll.animateScrollTo((sb.top - vp * 0.12f).toInt().coerceAtLeast(0))
        }
        // Nachtrag (Fingersätze, Notizen brauchen Platz über und unter den Zeilen): Das Notenbild gleitet an seine neue Stelle,
        // statt zu springen; weiter unten im Stück bleibt die gelesene Zeile einfach stehen
        val shift = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        val shown = remember { arrayOfNulls<com.nicedevelopments.vomblatt.engrave.Layout>(1) }
        val addedAt = remember(added) { if (added > 0) System.nanoTime() else 0L }
        remember(layout) {
            val old = shown[0]; shown[0] = layout
            if (old != null && added > 0 && System.nanoTime() - addedAt < 2_000_000_000L) shift.floatValue -= movedBy(old, layout, scroll.value.toFloat())
        }
        LaunchedEffect(layout) {
            if (shift.floatValue == 0f) return@LaunchedEffect
            if (!playing && scroll.value > 0) {
                val from = scroll.value
                scroll.scrollTo((from - shift.floatValue).toInt().coerceIn(0, scroll.maxValue)); shift.floatValue += scroll.value - from
            }
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) shift.floatValue = 0f
            else androidx.compose.animation.core.animate(shift.floatValue, 0f, animationSpec = tween(380)) { v, _ -> shift.floatValue = v }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            val pieces = remember(layout, marks, showNotes) {
                notes?.let { (_, _, g) -> runCatching { notesPieces(if (showNotes) marks else marks.filter { it.print }, g, s, layout) }.onFailure { android.util.Log.w("VomBlatt", "Notizen", it) }.getOrDefault(emptyList()) } ?: emptyList()
            }
            ScoreCanvas(layout, font, active, selected, cursor, loop, suspicious, onHold, onTapMeasure, Modifier.graphicsLayer { translationY = shift.floatValue }, notes = pieces, onHoldMove = onHoldMove, onHoldEnd = onHoldEnd, selectedNote = selectedNote)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PhotoArea(
    info: PieceInfo, s: Score, active: Set<Long>, located: Pair<Int, Int>?, clean: Boolean = false,
    playing: Boolean = false, pos: Double = 0.0, jump: Jump? = null, frac: Float = 0f,
    nameOf: ((com.nicedevelopments.vomblatt.model.Pitch) -> String)? = null,
) {
    val ink = LocalInk.current
    val bmp by produceState<ImageBitmap?>(null, info.id, clean) {
        value = withContext(Dispatchers.IO) { runCatching { Library.decodePhoto(if (clean) info.clean else info.photo, 2400).asImageBitmap() }.getOrNull() }
    }
    val path = remember(info.id, s) {
        PhotoPath(s, runCatching { com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems() }.getOrDefault(emptyList()), info.sourceW)
    }
    val points = remember(s) {
        s.measures.flatMap { m -> m.chords.flatMap { c -> c.notes.mapNotNull { n -> if (n.imgX != null && n.imgY != null) Triple(c.id, n.imgX, n.imgY) else null } } }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val b = bmp ?: run {
            androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center).size(34.dp), color = ink.ink2, strokeWidth = 2.5.dp)
            return@BoxWithConstraints
        }
        // Ganze Seite, wenn sie dabei lesbar bleibt; mehrere Seiten untereinander und Querformat: auf die Breite
        val fit = minOf(w / b.width, h / b.height)
        val base = if (fit < 0.7f * w / b.width) w / b.width else fit
        var zoom by remember(base) { mutableFloatStateOf(1f) }
        var offset by remember(base) { mutableStateOf(Offset.Zero) }
        // nie aus dem Bild schieben; was kleiner als die Fläche ist, steht mittig
        fun hold(o: Offset, z: Float): Offset {
            val cw = b.width * base * z; val ch = b.height * base * z
            return Offset(
                if (cw <= w) (w - cw) / 2 else o.x.coerceIn(w - cw, 0f),
                if (ch <= h) (h - ch) / 2 else o.y.coerceIn(h - ch, 0f),
            )
        }
        val k = if (info.sourceW > 0) b.width.toFloat() / info.sourceW else 1f
        val here = located?.let { (mi, t) -> path.at(mi, t + frac, onward = jump?.from != mi) }
        val there = if (jump != null && located?.first == jump.from) path.at(jump.to, 0f) else null
        // Beim Abspielen mitgehen: verlässt die laufende Zeile das Bild, rückt sie sanft nach oben
        val aim = if (there != null && jump!!.view(pos) > 0f) there else here
        // … aber nie gegen den Finger: erst nach dem Loslassen, und eine Berührung hält die Bewegung an
        var touching by remember { mutableStateOf(false) }
        LaunchedEffect(playing, aim?.top, zoom, base) {
            val c = aim ?: return@LaunchedEffect
            if (!playing) return@LaunchedEffect
            snapshotFlow { touching }.first { !it }
            val z = base * zoom * k
            val o = hold(offset, zoom)
            val top = o.y + c.top * z; val bottom = o.y + c.bottom * z
            if (top >= h * 0.04f && bottom <= h * 0.8f) return@LaunchedEffect
            val goal = hold(Offset(o.x, h * 0.12f - c.top * z), zoom).y
            val glide = launch {
                androidx.compose.animation.core.animate(o.y, goal, animationSpec = tween(if (there != null) Jump.VIEW_MS.toInt() else 420, easing = { Jump.ease(it.toDouble()) })) { v, _ -> offset = Offset(offset.x, v) }
            }
            val stop = launch { snapshotFlow { touching }.first { it }; glide.cancel() }
            glide.join(); stop.cancel()
        }
        val label = stringResource(R.string.original_photo)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val namePaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.instrument_sans)?.let { android.graphics.Typeface.create(it, android.graphics.Typeface.BOLD) }; textAlign = android.graphics.Paint.Align.CENTER; strokeJoin = android.graphics.Paint.Join.ROUND } }
        val names by produceState<List<PhotoName>>(emptyList(), b, s, nameOf) {
            value = if (nameOf == null) emptyList() else withContext(Dispatchers.Default) {
                runCatching {
                    val measure = android.graphics.Paint(namePaint).apply { textSize = 100f }
                    photoNames(s, com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems(), b.asAndroidBitmap(), k, nameOf) { measure.measureText(it) / 100f }
                }.onFailure { android.util.Log.w("VomBlatt", "Notennamen im Foto", it) }.getOrDefault(emptyList())
            }
        }
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = label }.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    touching = true
                    try { do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed }) } finally { touching = false }
                }
            }.pointerInput(base, b) {
                detectTransformGestures { centroid, pan, z, _ ->
                    val nz = (zoom * z).coerceIn(1f, 5f)
                    val o = hold(offset, zoom)
                    offset = hold(centroid + pan - (centroid - o) * (nz / zoom), nz); zoom = nz
                }
            },
        ) {
            val o = hold(offset, zoom); val scale = base * zoom
            drawImage(
                b, dstOffset = androidx.compose.ui.unit.IntOffset(o.x.toInt(), o.y.toInt()),
                dstSize = androidx.compose.ui.unit.IntSize((b.width * scale).toInt(), (b.height * scale).toInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
            )
            fun at(x: Float, y: Float) = Offset(o.x + x * k * scale, o.y + y * k * scale)
            here?.let { c ->
                drawLine(ink.accent.copy(alpha = 0.18f), at(c.x, c.top), at(c.x, c.bottom), 10.dp.toPx())
                drawLine(ink.accent, at(c.x, c.top), at(c.x, c.bottom), 2.5.dp.toPx())
            }
            // Notennamen: dunkles Blau mit hellem Rand, damit man sie vom Druck unterscheidet und nichts darunter verschwindet
            if (names.isNotEmpty()) for (n in names) {
                val q = at(n.x, n.y); val size = n.size * k * scale
                if (q.y < -size || q.y > this.size.height + size || q.x < -4 * size || q.x > this.size.width + 4 * size) continue
                val c = drawContext.canvas.nativeCanvas
                namePaint.textSize = size
                namePaint.style = android.graphics.Paint.Style.STROKE; namePaint.strokeWidth = size * 0.22f; namePaint.color = 0xD9FFFFFF.toInt()
                c.drawText(n.text, q.x, q.y, namePaint)
                namePaint.style = android.graphics.Paint.Style.FILL; namePaint.color = if (n.chordId in active) 0xFF2B4BDB.toInt() else 0xFF2A3550.toInt()
                c.drawText(n.text, q.x, q.y, namePaint)
            }
            for ((id, x, y) in points) if (id in active) {
                drawCircle(ink.accent.copy(alpha = 0.28f), 16.dp.toPx(), at(x, y))
                drawCircle(ink.accent, 6.dp.toPx(), at(x, y))
            }
        }
    }
}

/** Wem das System gehört: Hand, benannte Stimme oder im Chorsatz „Sopran + Alt“; [part]: nur die obere bzw. untere Stimme darauf. */
@Composable
private fun staffLabel(staff: Int, score: Score, singers: List<Divisi.Singer>, part: Int = 0): String {
    val mine = singers.withIndex().filter { (_, g) -> g.staff == staff && g.bit != 0 && (part == 0 || part and g.bit != 0) }
    // „Trompete 1+2“ bleibt, wie es gedruckt ist, solange beide gemeint sind
    if (mine.isEmpty() || mine.size > 1 && score.ensemble != null) return staffName(staff, score)
    return mine.map { (i, g) -> singerName(g, i) }.joinToString(" + ")
}

@Composable
private fun staffName(staff: Int, score: Score): String = score.ensemble?.takeIf { e -> e.voices.any { it.staff == staff } }?.let { voiceName(it, staff) } ?: stringResource(when (staff) {
    0 -> R.string.right_hand_lower
    1 -> R.string.left_hand_lower
    score.below?.staff -> if (score.below.pedal) R.string.organ_pedal else R.string.bass_voice
    else -> if (score.lyrics.isNotEmpty()) R.string.voice else R.string.melody
})

@Composable
private fun EditPanel(
    score: Score, chord: Chord, noteIndex: Int,
    onClose: () -> Unit, onStep: (Int) -> Unit, onAlter: (Int) -> Unit, onDuration: (NoteType, Int) -> Unit,
    onDelete: () -> Unit, onAdd: () -> Unit, onAccent: () -> Unit, onTie: () -> Unit,
    pedalHere: com.nicedevelopments.vomblatt.model.PedalType? = null, onPedal: (Boolean) -> Unit = {},
    canUndo: Boolean = false, onUndo: () -> Unit = {},
    canRedo: Boolean = false, onRedo: () -> Unit = {},
    /** Was im Takt nicht aufgeht: (System, Ticks), positiv = fehlt. */
    balance: List<Pair<Int, Int>> = emptyList(),
    onOctave: (Int) -> Unit = {}, onMove: (Int) -> Unit = {}, onOtherHand: () -> Unit = {},
) {
    val ink = LocalInk.current
    val note = chord.notes.getOrNull(noteIndex)
    // Im Chorsatz gehört die Note einer Stimme, keiner Hand (Gideon 31.12.2026)
    val singers = remember(score) { Divisi.singers(score) }
    val owner = remember(score, chord.id, noteIndex) { Divisi.owners(score)[chord.id]?.let { it.getOrNull(noteIndex) ?: it.firstOrNull() } ?: 0 }
    val choir = score.ensemble == null && 1 in score.staves && singers.isNotEmpty()
    // Panel wächst, schrumpft aber nicht: sonst springen Rückgängig & Co. auf dem Bildschirm, sobald Bilanzzeile oder
    // Umbruch wechseln, und der zweite Tipp trifft einen anderen Knopf (Fable-Prüfung 3)
    var tallest by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    Column(
        Modifier
            .heightIn(min = with(density) { tallest.toDp() })
            .onSizeChanged { if (it.height > tallest) tallest = it.height },
    ) {
        // Knöpfe oben fest – bricht der Text um, wandert Rückgängig nicht mit
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (note == null) stringResource(R.string.rest) else pitchLabel(note.pitch),
                    style = Type.title, color = ink.ink,
                )
                Text(
                    noteTypeLabel(chord.type, chord.dots > 0) +
                        (if (chord.notes.size > 1) " · " + pluralStringResource(R.plurals.chord_notes, chord.notes.size, chord.notes.size) else "") +
                        " · " + staffLabel(chord.staff, score, singers, owner),
                    style = Type.label, color = ink.ink2,
                )
            }
            IconAction(
                Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo), { if (canUndo) onUndo() },
                Modifier.alpha(if (canUndo) 1f else 0.35f),
            )
            IconAction(
                Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo), { if (canRedo) onRedo() },
                Modifier.alpha(if (canRedo) 1f else 0.35f),
            )
            IconAction(Icons.Outlined.Close, stringResource(R.string.done), onClose, filled = true)
        }
        Spacer(Modifier.height(10.dp))
        // Tonhöhe: Stammtonschritt, Oktave, Vorzeichen (auch durch Ziehen mit gedrücktem Finger im Notenbild)
        if (note != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                IconAction(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.step_up), { onStep(1) }, size = 42.dp, filled = true)
                IconAction(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.step_down), { onStep(-1) }, size = 42.dp, filled = true)
                IconAction(Icons.Outlined.KeyboardDoubleArrowUp, stringResource(R.string.octave_up), { onOctave(1) }, size = 42.dp, filled = true)
                IconAction(Icons.Outlined.KeyboardDoubleArrowDown, stringResource(R.string.octave_down), { onOctave(-1) }, size = 42.dp, filled = true)
                Spacer(Modifier.weight(1f))
                SymbolPill("", stringResource(R.string.acc_flat), note.pitch.alter == -1, { onAlter(-1) }, Modifier.width(42.dp))
                SymbolPill("", stringResource(R.string.acc_natural), note.pitch.alter == 0, { onAlter(0) }, Modifier.width(42.dp))
                SymbolPill("", stringResource(R.string.acc_sharp), note.pitch.alter == 1, { onAlter(1) }, Modifier.width(42.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(NoteType.WHOLE to "", NoteType.HALF to "", NoteType.QUARTER to "", NoteType.EIGHTH to "", NoteType.SIXTEENTH to "").forEach { (t, sym) ->
                SymbolPill(sym, noteTypeLabel(t, false), chord.type == t, { onDuration(t, chord.dots) }, Modifier.weight(1f))
            }
            SymbolPill("", stringResource(R.string.dotted), chord.dots > 0, { onDuration(chord.type, if (chord.dots > 0) 0 else 1) }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        // Zeit und Hand: mit der Nachbarnote tauschen, ins andere System
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.move_earlier), { onMove(-1) }, size = 44.dp, filled = true)
            IconAction(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.move_later), { onMove(1) }, size = 44.dp, filled = true)
            if (note != null && chord.staff < 2 && (score.ensemble == null || 1 in score.staves)) SecondaryButton(stringResource(if (choir) R.string.other_staff else R.string.other_hand), Icons.Outlined.SwapVert, onOtherHand, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        // Gegenstücke nebeneinander: Ton dazu / Ton weg
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(if (note == null) stringResource(R.string.insert_note) else stringResource(R.string.add_note), Icons.Outlined.Add, onAdd, Modifier.weight(1f))
            if (note != null) SecondaryButton(
                if (chord.notes.size > 1) stringResource(R.string.remove_note) else stringResource(R.string.make_rest), Icons.Outlined.Remove, onDelete, Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        // Zeichen und Haltepedal an dieser Stelle (Pedal gilt für beide Hände) – bricht um, damit nichts abgeschnitten ist
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (note != null) {
                Pill(stringResource(R.string.accent), chord.accent, onAccent)
                Pill(stringResource(R.string.tie), note.tieStart, onTie)
            }
            Pill(
                stringResource(R.string.pedal_down),
                pedalHere == com.nicedevelopments.vomblatt.model.PedalType.DOWN ||
                    pedalHere == com.nicedevelopments.vomblatt.model.PedalType.CHANGE,
                { onPedal(true) },
            )
            Pill(stringResource(R.string.pedal_up), pedalHere == com.nicedevelopments.vomblatt.model.PedalType.UP, { onPedal(false) })
        }
        // Warum der rote Punkt? Was im Takt fehlt bzw. zu viel ist, je Hand
        for ((staff, ticks) in balance) {
            val hand = staffLabel(staff, score, singers)
            val amount = ScoreEdit.pieces(kotlin.math.abs(ticks)).map { (t, d) -> noteTypeLabel(t, d > 0) }.joinToString(" + ")
            Spacer(Modifier.height(6.dp))
            Text(
                if (ticks > 0) stringResource(R.string.measure_missing, hand, amount) else stringResource(R.string.measure_extra, hand, amount),
                style = Type.label, color = ink.warn,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.edit_hint), style = Type.small, color = ink.ink3)
    }
}
