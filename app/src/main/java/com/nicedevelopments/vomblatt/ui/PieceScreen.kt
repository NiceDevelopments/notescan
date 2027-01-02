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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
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
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.gestures.draggable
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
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
        if (loaded != null) { play = loaded.second; score = loaded.first; library.readTextLater(initial) }
    }
    if (broken) AlertDialog(
        onDismissRequest = onBack,
        title = { Text(initial.title, style = Type.item) },
        text = { Text(stringResource(R.string.err_import), style = Type.body) },
        confirmButton = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
    )
    val s = score ?: run { Opening(initial.title, onBack); return }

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
    /** Knopf einer Stimme gedrückt gehalten: nur sie klingt; noch einmal halten, und alle sind wieder an (Gideon 02.01.2027). */
    fun solo(key: Int) = pro.require {
        val others = singers.map { it.key }.toSet() - key
        val alone = muted.containsAll(others) && key !in muted && (ens == null || !hasLeft || !right && !left)
        muted = if (alone) emptySet() else others
        if (ens != null && hasLeft) { right = alone; left = alone }
    }
    var tuning by remember { mutableIntStateOf(if (isPro) play.tuning else 0) }
    LaunchedEffect(tuning) { engine.tuning = tuning }
    // Notizen ein/aus gilt für dieses Stück, sonst gilt die Einstellung
    var ownNotes by remember { mutableStateOf(play.notes) }
    val firstSounds = remember { sounds }
    LaunchedEffect(sounds) { if (sounds != firstSounds || ready) applySounds(perf, sounds) }
    LaunchedEffect(tempo, right, left, voice, sounds, muted, tuning, ownNotes) {
        val st = com.nicedevelopments.vomblatt.data.PlayState(tempo.takeIf { it != s.tempo }, right, left, voice, if (isPro) sounds else play.sounds, muted, if (isPro) tuning else play.tuning, ownNotes)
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
    val app = remember { ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    // Partitur mit vielen Notenzeilen: Die Klaviatur ist eingeklappt, damit die Noten den Platz bekommen; am Griff lässt sie sich herausziehen
    val crowd = s.rows.size >= CROWD
    var showKeys by remember { mutableStateOf(app.getBoolean("crowdKeys", false)) }
    val prefs = remember { ctx.getSharedPreferences("vomblatt", android.content.Context.MODE_PRIVATE) }
    // Einstellungen der App; auch hier zu ändern und dann sofort gültig
    var settings by remember { mutableStateOf(false) }
    var dynamicLines by remember { mutableStateOf(app.getInt("lineMode", 0) == 1) }
    var mine by remember { mutableStateOf(app.getString("myShift", null) != null) }
    LaunchedEffect(Unit) { engine.withCountIn = app.getBoolean("countIn", false) }
    var notesDefault by remember { mutableStateOf(prefs.getBoolean("notes", true)) }
    val showNotes = ownNotes ?: notesDefault
    // Notennamen über den Noten, null = aus
    var nameOf by remember { mutableStateOf(NoteNames.of(ctx)) }
    var showClean by remember { mutableStateOf(prefs.getBoolean("cleanPhoto", true)) }
    // Zähler der Nachträge (Fingersätze, Notizen, aufgehelltes Foto), die nach dem Öffnen dazukommen
    var added by remember(info.id) { mutableIntStateOf(0) }
    // Beim Öffnen wartet das Notenbild, bis Notenzeilen und Notizen des Fotos geladen sind (Bruchteil einer Sekunde): Sonst stand es erst ohne sie da
    // und sprang dann hart an seine endgültige Stelle (Gideon 02.01.2027)
    var notesRead by remember(info.id) { mutableStateOf(!info.notes.exists() || !info.layout.exists()) }
    var linesRead by remember(info.id) { mutableStateOf(!info.layout.exists()) }
    LaunchedEffect(info.id) { kotlinx.coroutines.delay(2500); notesRead = true; linesRead = true }
    val rawNotesLayer by produceState<Pair<android.graphics.Bitmap, List<com.nicedevelopments.vomblatt.model.SystemGeom>>?>(null, info.id, added) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!info.notes.exists() || !info.layout.exists()) return@runCatching null
                val b = android.graphics.BitmapFactory.decodeFile(info.notes.absolutePath) ?: return@runCatching null
                b to com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems()
            }.getOrNull()
        }
        notesRead = true
    }
    // Notenzeilen des Fotos (auch ohne Notiz-Ebene): Notenbild im Original-Layout
    val rawPhotoSystems by produceState<List<com.nicedevelopments.vomblatt.model.SystemGeom>?>(null, info.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { if (info.layout.exists()) com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems() else null }.getOrNull()
        }
        linesRead = true
    }
    // Chorsatz auf zwei Systemen ohne Klammer: je zwei gehören zusammen
    val notesLayer = remember(rawNotesLayer, s.staves, s.ensemble) { rawNotesLayer?.let { (b, g) -> b to com.nicedevelopments.vomblatt.model.SystemGeom.paired(s, g).first } }
    val photoSystems = remember(rawPhotoSystems, s.staves, s.ensemble) { rawPhotoSystems?.let { com.nicedevelopments.vomblatt.model.SystemGeom.paired(s, it).first } }
    /** Akkord und Ton darin; Ton −1 = ganzer Akkord bzw. Pause. */
    var selected by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    /** Takte, die im Notenbild gerade ganz zu sehen sind. */
    val inView = remember { arrayOfNulls<IntRange>(1) }
    /** Anfang eines Bindebogens, dessen Ende man gerade antippt. */
    var slurFrom by remember { mutableStateOf<Long?>(null) }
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
    // Dass man Noten korrigieren kann, sieht man ihnen nicht an: einmal sagen, bis es jemand weggetippt oder gemacht hat
    var tip by remember { mutableStateOf(!app.getBoolean("editTip", false)) }
    fun tipDone() { if (tip) { tip = false; app.edit().putBoolean("editTip", true).apply() } }
    LaunchedEffect(selected != null) { if (selected != null) tipDone() }
    // „Korrekturen verwerfen“ nur, wenn es welche gibt; nachgesehen wird beim Öffnen des Menüs
    val edited by produceState(false, selected != null, s) { if (selected != null) value = withContext(Dispatchers.IO) { library.edited(info, s) } }
    // Zurück schließt zuerst die Korrektur bzw. die Schleifenwahl
    // Noten korrigiert: Beim Verlassen fragen, ob die Änderungen bleiben (Gideon 01.01.2027). Gespeichert wird trotzdem laufend, damit
    // bei einem Absturz nichts verloren geht; „Nein“ stellt [before] wieder her, den Stand vor der ersten Korrektur dieses Besuchs
    var before by remember { mutableStateOf<Score?>(null) }
    var askSave by remember { mutableStateOf(false) }
    val unsure = before.let { it != null && it != s }
    androidx.activity.compose.BackHandler(unsure) { engine.pause(); askSave = true }
    androidx.activity.compose.BackHandler(selected != null || loopPick != null) { if (slurFrom != null) slurFrom = null else { selected = null; loopPick = null } }

    // Probehören beim Korrigieren: Takt, in dem der Zeitbalken steht. Null = noch nicht gesetzt, dann beginnt es im Takt der gewählten Note
    var cue by remember { mutableStateOf<Int?>(null) }
    fun measureOf(sel: Pair<Long, Int>?) = sel?.let { s.chordById(it.first)?.first }
    LaunchedEffect(selected?.first) {
        val at = measureOf(selected)
        // eine ganz andere Stelle gewählt: von dort hören, nicht vom alten Balken
        if (at == null || cue?.let { at !in it..it + 2 } == true) cue = null
    }
    LaunchedEffect(playing) {
        if (!playing && selected != null) cue = perf.locate(pos.toInt())?.first?.takeIf { pos < perf.totalTicks - 1 }
    }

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
        else Jump.next(perf, pos, loop?.let { perf.tickOfMeasure(it.first)..perf.endOfMeasure(it.last) }, tempo * TPQ / 60000.0, if (crowd) Jump.FAR_MS else Jump.VIEW_MS)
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
    fun pushHistory(old: Score) { if (before == null) before = old; history.add(old); if (history.size > 80) history.removeAt(0); future.clear() }
    fun save(ns: Score) { library.saveLater(info, ns) { info = it } }
    // Nachtrag der Erkennung in den offenen Stand und den Verlauf übernehmen; nicht mitten in einer Ziehbewegung
    LaunchedEffect(initial.id) {
        library.completed.collect { c ->
            if (c == null || c.info.id != initial.id) return@collect
            snapshotFlow { holdBase }.first { it == null }
            fun with(x: Score) = c.into(x)
            val now = score ?: return@collect
            val ns = with(now)
            history.indices.forEach { history[it] = with(history[it]) }
            future.indices.forEach { future[it] = with(future[it]) }
            before = before?.let(::with)
            info = c.info; added++
            if (ns !== now) { score = ns; save(ns) }
            library.completed.compareAndSet(c, null)
        }
    }
    // Jede Änderung setzt auf dem neuesten Stand auf (nicht auf dem beim Zeichnen gemerkten – sonst gingen
    // Korrekturen verloren, Fable-Prüfung 19.11.)
    // [whole]: Umbenennen, Transponieren, „Notiert für“ – eigens bestätigt, deshalb beim Verlassen keine Frage und auch nach „Nein“ gültig
    fun edit(whole: Boolean = false, f: (Score) -> Score) {
        val cur = score ?: return
        val ns = com.nicedevelopments.vomblatt.model.SameBars.sync(cur, f(cur))
        if (ns == cur) return
        val b = before
        pushHistory(cur)
        if (whole) before = b?.let(f)
        score = ns
        save(ns)
    }
    fun preview(chordId: Long, noteIndex: Int, sc: Score = s) {
        sc.chordById(chordId)?.second?.let { c ->
            for (n in if (noteIndex < 0) c.notes else listOfNotNull(c.notes.getOrNull(noteIndex))) {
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
            else -> sel.first to c.fit(sel.second)
        }
    }
    // Nach Rückgängig/Wiederholen die geänderte Stelle wählen – das Notenbild rollt dorthin (Fable-Prüfung 2:
    // „Rückgängig ist blind“, wenn die Änderung außerhalb des Bildes lag)
    fun showChange(from: Score, to: Score) {
        val id = ScoreEdit.changedChord(from, to) ?: ScoreEdit.changedChord(to, from)?.takeIf { to.chordById(it) != null }
        // Die gewählte Note selbst geändert (Notenwert, Tonhöhe …)? Dann bleibt sie gewählt.
        selected?.let { sel ->
            val c = to.chordById(sel.first)?.second
            if (c != null && from.chordById(sel.first)?.second != c) { selected = sel.first to c.fit(sel.second); return }
        }
        if (id == null) { followSelection(to); return }
        val c = to.chordById(id)?.second ?: run { followSelection(to); return }
        val keep = selected?.takeIf { it.first == id }?.second
        selected = id to c.fit(keep ?: 0)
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


    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && cfg.screenHeightDp < 600
    // Breiter Bildschirm: die Korrektur steht neben den Noten statt darunter
    val narrow = cfg.screenWidthDp < 420
    val small = landscape && cfg.screenWidthDp < 680
    val sidePanel = landscape || cfg.screenWidthDp >= 840
    val editPanel: @Composable (Pair<Long, Int>) -> Unit = { sel ->
            // so, wie es im Notenbild steht (transponierende Stimmen)
            val chord = s.written.chordById(sel.first)?.second
            val one = sel.second >= 0
            val act = object : EditActions {
                override fun close() { selected = null; slurFrom = null }
                override fun undo() = undo()
                override fun redo() = redo()
                override fun pick(noteIndex: Int) { selected = sel.first to noteIndex; preview(sel.first, noteIndex) }
                // Tonhöhe: die Auswahl folgt dem Ton (im Akkord ändert sich sonst die Reihenfolge)
                private fun follow(steps: Int, octave: Boolean = false, f: (Score) -> Score) = editFollow { st ->
                    val (mi, c) = st.chordById(sel.first) ?: return@editFollow st to null
                    val ns = f(st)
                    if (!one) return@editFollow ns to sel
                    val p = c.notes.getOrNull(sel.second)?.pitch?.shiftDiatonic(steps) ?: return@editFollow st to null
                    val to = if (octave) p else p.copy(alter = com.nicedevelopments.vomblatt.model.keyAlter(st.measures[mi].fifths, p.step))
                    ns to (sel.first to ScoreEdit.indexOf(ns, sel.first, to.midi))
                }
                override fun step(d: Int) = (if (one) ScoreEdit.free(s, sel.first, sel.second, d) else d).let { n -> follow(n) { ScoreEdit.step(it, sel.first, sel.second, n) } }
                override fun octave(d: Int) = follow(7 * d, octave = true) { ScoreEdit.octave(it, sel.first, sel.second, d) }
                // Ein Vorzeichen für alle Töne zugleich ergibt keinen Sinn
                override fun alter(a: Int) { if (one || chord!!.notes.size == 1) { edit { ScoreEdit.setAlter(it, sel.first, sel.second, a) }; preview(sel.first, sel.second, score!!) } }
                override fun duration(t: NoteType, dots: Int) {
                    insertTicks = com.nicedevelopments.vomblatt.model.dotted(t.ticks, dots)
                    edit { ScoreEdit.setDuration(it, sel.first, t, dots) }
                }
                override fun delete() {
                    val (mi, c) = s.chordById(sel.first) ?: return
                    edit { ScoreEdit.deleteNote(it, sel.first, sel.second) }
                    // Das Panel bleibt offen, sonst wäre Rückgängig weg; ist die Note ganz fort, geht die Auswahl an ihre Stelle
                    val now = score!!
                    val here = now.chordById(sel.first)?.second
                    selected = if (here != null) sel.first to here.fit(sel.second)
                        else now.measures[mi].chords.filter { it.staff == c.staff }.let { v -> v.firstOrNull { it.start == c.start } ?: v.maxByOrNull { it.start } }?.let { it.id to it.fit(0) }
                }
                override fun after() {
                    var made: Long? = null
                    edit { st -> ScoreEdit.insertAfter(st, sel.first, sel.second).let { (ns, id) -> made = id; ns } }
                    made?.let { selected = it to (if (one) 0 else ScoreEdit.ALL); preview(it, if (one) 0 else ScoreEdit.ALL, score!!) }
                }
                override fun key(midi: Int) {
                    val had = s.written.chordById(sel.first)?.second?.notes?.any { it.pitch.midi == midi } == true
                    edit { ScoreEdit.toggleKey(it, sel.first, midi) }
                    val now = score!!.written.chordById(sel.first)?.second ?: return
                    val i = now.notes.indexOfFirst { it.pitch.midi == midi }
                    selected = sel.first to (if (i >= 0) i else now.fit(sel.second))
                    if (!had && i >= 0) preview(sel.first, i, score!!)
                }
                override fun add() {
                    edit { ScoreEdit.addNote(it, sel.first) }
                    val c2 = score!!.chordById(sel.first)?.second ?: return
                    val ni = c2.notes.indices.maxBy { c2.notes[it].pitch.diatonic }; selected = sel.first to ni; preview(sel.first, ni, score!!)
                }
                override fun tie(after: Boolean) = edit { ScoreEdit.toggleTie(it, sel.first, sel.second, after) }
                override fun slur() {
                    if (slurFrom != null) slurFrom = null
                    else if (s.slurs.any { it.from == sel.first || it.to == sel.first }) edit { ScoreEdit.dropSlurs(it, sel.first) }
                    else slurFrom = sel.first
                }
                override fun change(f: (Score, Long) -> Score) = edit { f(it, sel.first) }
                override fun finger(f: Int) = edit { ScoreEdit.setFinger(it, sel.first, sel.second, f) }
                override fun pedal(press: Boolean) = edit { st -> st.chordById(sel.first)?.let { (mi, c) -> ScoreEdit.togglePedal(st, mi, c.start, press) } ?: st }
                override fun move(dir: Int) = edit { ScoreEdit.swapWithNeighbor(it, sel.first, dir) }
                override fun go(dir: Int) {
                    val id = ScoreEdit.next(s, sel.first, dir) ?: return
                    val c = s.chordById(id)!!.second
                    val i = if (c.notes.size > 1 && !one) ScoreEdit.ALL else c.notes.lastIndex
                    selected = id to i; preview(id, i)
                }
                override fun play() {
                    if (playing) { engine.pause(); return }
                    if (cue == null) s.chordById(sel.first)?.first?.let { cue = it; jumpTo(perf.tickOfMeasure(it)) }
                    engine.play()
                }
                override fun discard() { confirmDiscard = true }
                override fun otherHand() = editFollow { ScoreEdit.moveToStaff(it, sel.first, sel.second) }
            }
            if (chord != null) EditPanel(
                s, chord, sel.second, act, history.isNotEmpty(), future.isNotEmpty(), slurFrom != null, playing, ready, edited,
                pedalHere = s.chordById(sel.first)?.let { (mi, c) -> s.pedals.firstOrNull { it.measure == mi && it.tick == c.start }?.type },
                balance = ScoreEdit.balance(s.measures[s.chordById(sel.first)?.first ?: 0]),
                percussion = s.chordById(sel.first)?.let { (mi, c) -> s.measures[mi].clefAt(c.staff, c.start) == com.nicedevelopments.vomblatt.model.Clef.PERCUSSION } == true,
                room = if (sidePanel) androidx.compose.ui.unit.Dp.Unspecified else (cfg.screenHeightDp * 0.54f).dp,
            )
    }
    // Die gewählte Note gibt es nicht mehr (z. B. nach Rückgängig): Korrektur schließen
    LaunchedEffect(s, selected) { selected?.let { if (s.chordById(it.first) == null) selected = null } }

    /** Korrektur aus dem Menü: an der Note, die gerade dran ist, sonst der nächsten dahinter. */
    fun correct() {
        engine.pause(); view = 0; loopPick = null
        // steht die Marke außerhalb des Bilds, gilt, was man gerade sieht
        val at = (perf.locate(pos.toInt()) ?: (0 to 0)).let { m -> inView[0]?.takeIf { m.first !in it }?.let { it.first to 0 } ?: m }
        val all = s.measures.flatMapIndexed { mi, m -> m.chords.filter { !it.isRest }.map { mi to it } }.sortedWith(compareBy({ it.first }, { it.second.start }, { it.second.staff }))
        (all.firstOrNull { (mi, c) -> mi > at.first || mi == at.first && c.end > at.second } ?: all.lastOrNull())?.let { (_, c) -> selected = c.id to c.notes.indices.maxBy { i -> c.notes[i].pitch.midi } }
    }

    // Querformat: Noten bekommen die Höhe, Bedienung in einer kompakten Zeile, ohne Klaviatur
    Column(Modifier.fillMaxSize().background(ink.bg).clearSides()) {
        // Kopf
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), { engine.pause(); if (unsure) askSave = true else onBack() })
            // Partitur mit transponierenden Stimmen: Die Zeile unter dem Titel sagt es und öffnet die Auswahl; antippen lässt sich der ganze Titel
            val tuned = writtenForShort(s)
            Column(Modifier.weight(1f).then(if (tuned == null) Modifier else Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = stringResource(R.string.written_for)) { tunedFor = true }).padding(horizontal = 4.dp)) {
                PieceTitle(s.title, narrow)
                val key = if (s.keyName.isEmpty()) "" else keyLabel(s.measures.firstOrNull()?.fifths ?: 0, s.minor)
                val bars = barCount(s).let { pluralStringResource(R.plurals.measures, it, it) }
                // Passt beides nicht nebeneinander, steht nur die Tonart da statt „20 Ta…“
                var short by remember(key, bars, cfg.screenWidthDp) { mutableStateOf(false) }
                if (tuned != null) TunedLine(listOf(listOf(key, bars), listOf(key)).map { l -> l.filter { it.isNotEmpty() }.joinToString(" · ") }.filter { it.isNotEmpty() }, tuned.first, tuned.second)
                else Text(if (short) key else listOf(key, bars).filter { it.isNotEmpty() }.joinToString(" · "), style = Type.small, color = ink.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (it.hasVisualOverflow && key.isNotEmpty()) short = true })
            }
            // Große Schrift auf schmalem Handy: Der Umschalter wächst nur wenig mit, sonst bleiben dem Titel drei Buchstaben
            if (info.hasPhoto) LocalDensity.current.let { d -> androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides if (narrow) androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(1.1f)) else d) {
                Segmented(listOf(stringResource(R.string.view_score), stringResource(R.string.view_photo)), view, { view = it }, tight = narrow)
            } }
            Box {
                IconAction(Icons.Outlined.MoreVert, stringResource(R.string.more_actions), { menu = true })
                DropdownMenu(menu, { menu = false }, shadowElevation = MENU_RISE) {
                    // Vier Gruppen: was klingt | was hinausgeht | das Stück | Löschen (Gideon 01.01.2027)
                    MenuItem(stringResource(R.string.sound), locked = !isPro) { menu = false; pro.require { choosingSound = true } }
                    MenuItem(stringResource(R.string.transpose), locked = !isPro) { menu = false; pro.require { transposing = true } }
                    // Trompete, Horn, Saxophon …: Die Noten klingen anders, als sie dastehen. Eine Korrektur, deshalb frei; beim Klavier gibt es sie nicht
                    if (remember(s) { com.nicedevelopments.vomblatt.model.PartNames.tunable(s) }) MenuItem(stringResource(R.string.written_for)) { menu = false; tunedFor = true }
                    MenuItem(stringResource(R.string.edit_notes)) { menu = false; correct() }
                    MenuLine()
                    MenuItem(stringResource(R.string.export), locked = !isPro) { menu = false; pro.require { export = true } }
                    MenuItem(stringResource(R.string.send_listen), locked = !isPro) { menu = false; pro.require { listen = true } }
                    MenuLine()
                    // PDF-Seiten haben keine Handschrift, nur unverstandenen Druck; der bleibt immer stehen. Notennamen und aufgehelltes
                    // Foto stehen in den Einstellungen, „Korrekturen verwerfen“ im Korrektur-Menü – dieses hier soll kurz bleiben (Gideon 01.01.2027)
                    if (notesLayer != null && remember(info.id, added) { info.clean.exists() })
                        MenuItem(stringResource(R.string.annotations), on = showNotes) { menu = false; ownNotes = (!showNotes).takeIf { it != notesDefault } }
                    MenuItem(stringResource(R.string.rename)) { menu = false; renaming = true }
                    MenuItem(stringResource(R.string.settings)) { menu = false; settings = true }
                    MenuLine()
                    MenuItem(stringResource(R.string.delete_piece), color = ink.warn) { menu = false; confirmDelete = true }
                }
            }
        }

        // Quer ist die Höhe knapp: Dort steht dasselbe im Menü
        if (!landscape) WrittenForChip(s, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), mine) { tunedFor = true }

        // Inhalt
        Row(Modifier.weight(1f).fillMaxWidth()) {
        // Notenbild und Foto blenden ein, auch beim Öffnen des Stücks
        val come = remember(view) { androidx.compose.animation.core.Animatable(0f) }
        val set = notesRead && linesRead
        LaunchedEffect(come, set || view != 0) { if (set || view != 0) come.animateTo(1f, tween(200)) }
        Box(Modifier.weight(1f).graphicsLayer { alpha = come.value }) {
            if (view == 0 && set) ScoreArea(s, if (selected == null || playing) activeChords else emptySet(), selected?.first, located.takeIf { selected == null || playing || cue != null }, loop,
                onView = { inView[0] = it },
                onPick = if (selected == null) null else { h ->
                    slurFrom?.let { a -> edit { ScoreEdit.addSlur(it, a, h.chordId) }; slurFrom = null }
                    selected = h.chordId to h.noteIndex
                    preview(h.chordId, h.noteIndex)
                }, suspicious = suspicious, frac = perf.beyond(pos),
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
                onHoldMove = { dragged ->
                    val base = holdBase ?: return@ScoreArea
                    val (id, ni) = holdNote ?: return@ScoreArea
                    val steps = ScoreEdit.free(base, id, ni, dragged)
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
                        // beim Korrigieren bleibt das Menü offen, nur der Zeitbalken wandert
                        selected != null -> { cue = mi; jumpTo(perf.tickAt(mi, tick, pos.toInt())) }
                        else -> {
                            jumpTo(perf.tickAt(mi, tick, pos.toInt()))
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
                Modifier.width((cfg.screenWidthDp * 0.5f).coerceIn(264f, 356f).dp).fillMaxHeight().background(ink.surface).verticalScroll(rememberScrollState())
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
                .padding(horizontal = if (small) 8.dp else 16.dp, vertical = if (landscape) 4.dp else 14.dp)
        ) {
            val sel = selected.takeIf { !sidePanel }
            val shownSel = remember { arrayOfNulls<Pair<Long, Int>>(1) }
            if (sel != null) shownSel[0] = sel
            // Das Blatt wächst bzw. schrumpft weich, der neue Inhalt steigt dabei leicht auf
            AnimatedContent(sel != null, transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(300, easing = ARRIVE)) { it / 12 }) togetherWith fadeOut(tween(120)) using
                    SizeTransform(clip = false) { _, _ -> tween(300, easing = ARRIVE) }
            }, label = "panel") { editing ->
                // Das gehende Menü zeigt weiter die zuletzt gewählte Note
                if (editing) {
                    shownSel[0]?.let { editPanel(it) }
                } else if (landscape) {
                    Column {
                        if (loopPick != null) Text(
                            if (loopPick == -1) stringResource(R.string.loop_pick_first) else stringResource(R.string.loop_pick_last),
                            style = Type.label, color = ink.accent,
                        )
                        if (chips) VoiceChips(singers, muted, !isPro, hands = ens != null && hasLeft && (right || left), onSolo = { solo(it) }) { pro.require { muted = it } }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 2.dp else 6.dp)) {
                            // Kleines Handy quer: ohne Zeitleiste (ins Notenbild tippen geht weiter), die Knöpfe teilen sich den Platz
                            val part = if (small) Modifier.weight(1f, fill = false) else Modifier
                            if (hands) HandToggle(left = true, locked = !isPro, on = left, color = ink.leftHand, modifier = part) { pro.require { switchHand(1) } }
                            IconAction(Icons.Outlined.SkipPrevious, stringResource(R.string.to_start), { toStart() })
                            if (small) Spacer(Modifier.weight(0.01f)) else Timeline(pos, perf.totalTicks, Modifier.weight(1f)) { t -> jumpTo(t) }
                            s.third?.let { VoiceToggle(it, voice, locked = !isPro, modifier = part) { pro.require { voice = !voice } } }
                            TempoStepper(tempo, sheetTempo = s.tempo, allowed = { pro.require(it) }) { t -> if (t != tempo) pro.require { tempo = t } }
                            ToggleTile(Icons.Outlined.Repeat, stringResource(R.string.loop), loop != null || loopPick != null, { toggleLoop() }, part, locked = !isPro)
                            PlayButton(playing, ready) { if (playing) engine.pause() else engine.play() }
                            ToggleTile(Icons.Outlined.Timer, stringResource(R.string.metronome), metro, { pro.require { metro = !metro } }, part, locked = !isPro)
                            if (hands) HandToggle(left = false, locked = !isPro, on = right, color = ink.accent, modifier = part) { pro.require { switchHand(0) } }
                        }
                    }
                } else {
                    Column {
                        AnimatedVisibility(tip && info.hasPhoto && view == 0 && !playing, exit = fadeOut(tween(100)) + shrinkVertically(tween(240, easing = ARRIVE))) { EditTip { tipDone() } }
                        if (crowd) Handle(showKeys) { showKeys = it; app.edit().putBoolean("crowdKeys", it).apply() }
                        AnimatedVisibility(showKeys || !crowd, enter = expandVertically(tween(300, easing = ARRIVE)) + fadeIn(tween(200)), exit = shrinkVertically(tween(240, easing = ARRIVE)) + fadeOut(tween(120))) { Column {
                        KeyboardStrip(
                            low = keys.first, high = keys.last,
                            right = sounding.filter { !it.drum && !it.silent(muted) }.filter { if (ens == null) it.staff == 0 else it.staff != 1 }.map { it.midi }.toSet(),
                            left = sounding.filter { it.staff == 1 && !it.drum && !it.silent(muted) }.map { it.midi }.toSet(),
                        )
                        Spacer(Modifier.height(12.dp))
                        } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconAction(Icons.Outlined.SkipPrevious, stringResource(R.string.to_start), { toStart() })
                            Timeline(pos, perf.totalTicks, Modifier.weight(1f)) { t -> jumpTo(t) }
                            s.third?.let { VoiceToggle(it, voice, locked = !isPro) { pro.require { voice = !voice } } }
                            TempoStepper(tempo, sheetTempo = s.tempo, allowed = { pro.require(it) }) { t -> if (t != tempo) pro.require { tempo = t } }
                        }
                        if (chips) VoiceChips(singers, muted, !isPro, hands = ens != null && hasLeft && (right || left), onSolo = { solo(it) }) { pro.require { muted = it } }
                        Spacer(Modifier.height(if (chips) 10.dp else 6.dp))
                        if (loopPick != null) {
                            Text(
                                if (loopPick == -1) stringResource(R.string.loop_pick_first) else stringResource(R.string.loop_pick_last),
                                style = Type.label, color = ink.accent, modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (hands) Arrangement.SpaceBetween else Arrangement.SpaceEvenly) {
                            // gleiche Anteile neben dem Abspielknopf: Auf schmalen Bildschirmen wird alles etwas enger, nichts fällt über den Rand
                            val part = Modifier.weight(1f, fill = false)
                            // Wie am Klavier: linke Hand links, rechte Hand rechts – Farben wie auf der Klaviatur.
                            if (hands) HandToggle(left = true, locked = !isPro, on = left, color = ink.leftHand, modifier = part) { pro.require { switchHand(1) } }
                            ToggleTile(Icons.Outlined.Repeat, stringResource(R.string.loop), loop != null || loopPick != null, { toggleLoop() }, part, locked = !isPro)
                            PlayButton(playing, ready) { if (playing) engine.pause() else engine.play() }
                            ToggleTile(Icons.Outlined.Timer, stringResource(R.string.metronome), metro, { pro.require { metro = !metro } }, part, locked = !isPro)
                            if (hands) HandToggle(left = false, locked = !isPro, on = right, color = ink.accent, modifier = part) { pro.require { switchHand(0) } }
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
            confirmButton = { TextButton({ renaming = false; edit(whole = true) { it.copy(title = text.trim().ifEmpty { it.title }) } }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_edits) + "?", style = Type.item) },
            text = { Text(stringResource(R.string.discard_body), style = Type.body) },
            confirmButton = { TextButton({
                confirmDiscard = false; selected = null; history.clear(); future.clear(); before = null
                library.resetLater(info) { sc, i -> score = sc; info = i; library.readTextLater(i) }
            }) { Text(stringResource(R.string.discard), color = ink.warn) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text(stringResource(R.string.keep)) } },
        )
    }
    if (askSave) {
        AlertDialog(
            onDismissRequest = { askSave = false },
            title = { Text(stringResource(R.string.save_changes), style = Type.item) },
            text = { Text(stringResource(R.string.save_changes_note), style = Type.body) },
            confirmButton = { TextButton({ askSave = false; onBack() }) { Text(stringResource(R.string.yes)) } },
            dismissButton = { TextButton({ askSave = false; before?.let { score = it; save(it) }; onBack() }) { Text(stringResource(R.string.no)) } },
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
        onChanged = { engine.withCountIn = app.getBoolean("countIn", false); dynamicLines = app.getInt("lineMode", 0) == 1; mine = app.getString("myShift", null) != null; nameOf = NoteNames.of(ctx); showClean = prefs.getBoolean("cleanPhoto", true)
            prefs.getBoolean("notes", true).let { if (it != notesDefault) { notesDefault = it; ownNotes = null } } },
    ) { settings = false }
    if (choosingSound) SoundDialog(s, sounds, { sounds = it }) { choosingSound = false }
    if (tunedFor) WrittenForDialog(s, { tunedFor = false }) { staff, shift ->
        tunedFor = false
        edit(whole = true) { com.nicedevelopments.vomblatt.model.PartNames.retune(it, staff, shift) }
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
        if (n != 0) edit(whole = true) { com.nicedevelopments.vomblatt.model.Transpose.apply(it, n) }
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

/** Eintrag im Menü eines Stücks: [on] = Schalter mit Häkchen, [locked] = gehört zu NoteScan Pro. */
@Composable
private fun MenuItem(text: String, on: Boolean? = null, locked: Boolean = false, color: androidx.compose.ui.graphics.Color = LocalInk.current.ink, onClick: () -> Unit) {
    val ink = LocalInk.current
    DropdownMenuItem(
        text = { Text(text, style = Type.body, color = color) }, onClick = onClick,
        modifier = if (on == null) Modifier else Modifier.semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) },
        trailingIcon = if (on == true) ({ Icon(Icons.Outlined.Check, null, tint = ink.accent, modifier = Modifier.size(20.dp)) })
            else if (locked) ({ Icon(Icons.Outlined.Lock, stringResource(R.string.pro_title), tint = ink.ink3, modifier = Modifier.size(16.dp)) }) else null,
    )
}

@Composable
private fun MenuLine() = Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(LocalInk.current.line))

/** Einmaliger Hinweis über der Klaviatur; ein Tipp darauf, das Kreuz oder die erste Korrektur schließt ihn für immer. */
@Composable
private fun EditTip(onClose: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(14.dp)).background(ink.accentSoft).clickable(onClick = onClose).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.edit_tip), style = Type.label.copy(lineHeight = 18.sp), color = ink.ink, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        IconAction(Icons.Outlined.Close, stringResource(R.string.done), onClose)
    }
}

/** Solange das Stück geladen wird: Titel und Zurück stehen sofort da, das Rädchen erst, wenn es länger dauert. */
@Composable
private fun Opening(title: String, onBack: () -> Unit) {
    val ink = LocalInk.current
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); slow = true }
    Column(Modifier.fillMaxSize().background(ink.bg)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack)
            Text(title, style = Type.item, color = ink.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (slow) androidx.compose.material3.CircularProgressIndicator(color = ink.accent, trackColor = ink.line)
        }
    }
}

@Composable
private fun PlayButton(playing: Boolean, ready: Boolean, onClick: () -> Unit) {
    val ink = LocalInk.current
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.yields(press).size(64.dp).then(if (ready) Modifier.lifted(CircleShape, 2.dp) else Modifier).clip(CircleShape).background(glide(if (ready) ink.accent else ink.raised)).clickable(press, androidx.compose.material3.ripple(), enabled = ready, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // die Töne werden noch geladen
        if (!ready) androidx.compose.material3.CircularProgressIndicator(Modifier.size(30.dp), color = ink.ink2, strokeWidth = 2.5.dp)
        else PlayIcon(playing, ink.onAccent, 34.dp)
    }
}

/**
 * Hand an/aus. Zeigt den Handrücken so, wie man ihn beim Spielen von oben sieht:
 * linke Hand mit dem Daumen nach rechts, rechte Hand mit dem Daumen nach links.
 */
@Composable
private fun HandToggle(left: Boolean, on: Boolean, color: androidx.compose.ui.graphics.Color, locked: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = LocalInk.current
    val name = if (left) stringResource(R.string.left_hand) else stringResource(R.string.right_hand)
    val muteLabel = stringResource(R.string.hand_mute, name)
    val unmuteLabel = stringResource(R.string.hand_unmute, name)
    Column(
        modifier
            .width(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(glide(color.copy(alpha = if (on) 0.16f else 0f)))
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
        Text(if (on) (if (left) stringResource(R.string.hand_left_short) else stringResource(R.string.hand_right_short)) else stringResource(R.string.hand_muted), style = Type.small, color = if (on) color else ink.ink3, maxLines = 1, modifier = Modifier.padding(horizontal = 3.dp).fit())
    }
}

/** Stimme neben den beiden Händen (Gesang, Melodie, Orgelpedal, Bass) an/aus. */
@Composable
private fun VoiceToggle(third: com.nicedevelopments.vomblatt.model.Third, on: Boolean, locked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val sung = third == com.nicedevelopments.vomblatt.model.Third.SONG
    ToggleTile(if (sung) (if (on) Icons.Outlined.Mic else Icons.Outlined.MicOff) else if (on) Icons.Outlined.MusicNote else Icons.Outlined.MusicOff, stringResource(third.label), on, onClick, modifier, locked = locked)
}

/** Stimmen einzeln an/aus, von oben nach unten wie auf dem Blatt; zwei auf einer Notenzeile haben je einen Knopf. Gedrückt halten = nur diese Stimme ([onSolo]). [hands]: Daneben klingt noch das Klavier. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun VoiceChips(singers: List<Divisi.Singer>, muted: Set<Int>, locked: Boolean, hands: Boolean, onSolo: (Int) -> Unit, onChange: (Set<Int>) -> Unit) {
    val ink = LocalInk.current
    val names = singers.mapIndexed { i, g -> singerName(g, i) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val only = stringResource(R.string.solo_voice)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        // Alle gleich breit über die ganze Zeile; bei langen Namen nach Bedarf; passt auch das nicht, lässt sich die Reihe schieben
        val plain = with(androidx.compose.ui.platform.LocalDensity.current) { names.map { measurer.measure(it, Type.label, maxLines = 1).size.width.toDp() } }
        val room = maxWidth - CHIP_GAP * (singers.size - 1)
        // schmaler Bildschirm: erst die Ränder enger, die Schrift darf dabei um ein Zehntel kleiner werden
        val tight = plain.fold(0.dp) { a, b -> a + b + CHIP_REST } > room
        val rest = if (tight) CHIP_REST - 14.dp else CHIP_REST
        val need = plain.map { it * (if (tight) 0.9f else 1f) + rest }
        val even = need.max() * singers.size <= room
        val fits = even || need.fold(0.dp) { a, b -> a + b } <= room
        val slide = rememberScrollState()
        Row(if (fits) Modifier.fillMaxWidth() else Modifier.fadeSides(slide).horizontalScroll(slide), horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
            singers.forEachIndexed { i, g ->
                val on = g.key !in muted
                // Eine Stimme bleibt immer an
                val last = on && !hands && singers.count { it.key !in muted } <= 1
                Row(
                    (if (fits) Modifier.weight(if (even) 1f else need[i].value) else Modifier)
                        .clip(RoundedCornerShape(14.dp)).background(glide(if (on) ink.accentSoft else ink.accentSoft.copy(alpha = 0f)))
                        .semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) }
                        .combinedClickable(
                            role = androidx.compose.ui.semantics.Role.Switch, onLongClickLabel = only,
                            onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onSolo(g.key) },
                        ) { if (!last) onChange(if (on) muted + g.key else muted - g.key) }
                        .heightIn(min = 44.dp).padding(horizontal = if (tight) 3.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (tight) 2.dp else 6.dp, Alignment.CenterHorizontally),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (on) Icons.Outlined.MusicNote else Icons.Outlined.MusicOff, null, tint = if (on) ink.accent else ink.ink2, modifier = Modifier.size(18.dp))
                        if (locked) LockMark()
                    }
                    Text(names[i], style = Type.label, color = if (on) ink.accent else ink.ink2, maxLines = 1, modifier = Modifier.fit())
                }
            }
        }
    }
}

private val CHIP_GAP = 6.dp
/** Rand, Symbol und Abstand neben dem Namen, ein Hauch Luft gegen Rundung. */
private val CHIP_REST = 41.dp

/** Ab so vielen Notenzeilen untereinander ist die Klaviatur eingeklappt. */
private const val CROWD = 5

/** Griff am oberen Rand des Blatts (wie in Sheet to Tabs): tippen oder ziehen klappt die Klaviatur ein und aus. */
@Composable
private fun Handle(open: Boolean, onOpen: (Boolean) -> Unit) {
    val ink = LocalInk.current
    val text = stringResource(if (open) R.string.keyboard_hide else R.string.keyboard_show)
    val far = with(LocalDensity.current) { 10.dp.toPx() }
    val pulled = remember { floatArrayOf(0f) }
    val now = androidx.compose.runtime.rememberUpdatedState(onOpen)
    val drag = androidx.compose.foundation.gestures.rememberDraggableState { d ->
        pulled[0] += d
        if (pulled[0] > far) { now.value(false); pulled[0] = 0f } else if (pulled[0] < -far) { now.value(true); pulled[0] = 0f }
    }
    // Der Griff liegt im Rand des Blatts und kostet fast keine Höhe; tippen lässt sich die ganze Breite
    androidx.compose.ui.layout.Layout(
        content = {
            Box(
                Modifier.fillMaxWidth().height(32.dp)
                    .draggable(drag, androidx.compose.foundation.gestures.Orientation.Vertical, onDragStarted = { pulled[0] = 0f })
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = text, role = androidx.compose.ui.semantics.Role.Button) { onOpen(!open) }
                    .semantics { contentDescription = text },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(ink.ink3)) }
        },
    ) { all, c ->
        val p = all[0].measure(c.copy(minHeight = 0))
        layout(p.width, 10.dp.roundToPx()) { p.place(0, -14.dp.roundToPx()) }
    }
}

/** Titel in der Kopfzeile. Schmales Handy: lange Titel zweizeilig und kleiner statt nach wenigen Buchstaben abgeschnitten, nie mitten im Wort getrennt („Wald-Polk|a“). */
@Composable
private fun PieceTitle(title: String, narrow: Boolean) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints {
        val w = constraints.maxWidth; val d = LocalDensity.current
        val (style, lines) = remember(title, narrow, w, d) {
            val one = Type.item to 1
            val ways = (if (narrow && title.length > 12) emptyList() else listOf(one)) + listOf(14f, 13f, 12f, 11f, 10f, 9f).map { Type.item.copy(fontSize = it.sp, lineHeight = (it * 1.21f).sp) to 2 }
            val all = ways.map { it to measurer.measure(title, it.first, maxLines = it.second, constraints = androidx.compose.ui.unit.Constraints(maxWidth = w), density = d) }
            fun whole(l: androidx.compose.ui.text.TextLayoutResult) = l.lineCount < 2 || !splitsWord(title, l.getLineEnd(0))
            (all.firstOrNull { (_, l) -> !l.hasVisualOverflow && whole(l) } ?: all.firstOrNull { (k, l) -> k.second == 2 && whole(l) } ?: all.last()).first
        }
        Text(title, style = style, color = LocalInk.current.ink, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Zweite Zeile der Kopfzeile in Partituren: [what] als kleiner grauer Knopf wie die Zeile über Einzelstimmen – als bloßer Text mit Pfeil sah ihm niemand an,
 * dass man ihn antippen kann (Gideon 02.01.2027). Davor Tonart und Taktzahl, soweit Platz ist ([before], die längste Fassung zuerst). Notfalls wird er
 * etwas kleiner, zuletzt steht nur [least] da.
 */
@Composable
private fun TunedLine(before: List<String>, what: String, least: String) {
    val ink = LocalInk.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(top = 3.dp)) {
        val d = LocalDensity.current
        fun wide(t: String) = measurer.measure(t, Type.small, maxLines = 1).size.width
        val room = constraints.maxWidth - with(d) { 42.dp.toPx() }
        val lead = before.firstOrNull { wide(it) + with(d) { 8.dp.toPx() } + wide(what) <= room }
        val text = if (wide(what) * 0.62f <= room) what else least
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (lead != null) Text(lead, style = Type.small, color = ink.ink2, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
            Row(
                Modifier.weight(1f, fill = false).clip(RoundedCornerShape(9.dp)).background(ink.raised).heightIn(min = 28.dp).padding(start = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = Type.small, color = ink.ink, maxLines = 1, modifier = Modifier.weight(1f, fill = false).fit())
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = ink.ink2, modifier = Modifier.padding(start = 7.dp).size(18.dp))
            }
        }
    }
}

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
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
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
        // sichtbar 36 dp, antippbar 48
        Box(
            Modifier.size(width = 40.dp, height = 48.dp).clip(CircleShape)
                .combinedClickable(onClickLabel = stringResource(R.string.slower), onLongClick = { set(tempo - 10) }) { set(tempo - 1) },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(36.dp).clip(CircleShape).background(ink.raised), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Remove, stringResource(R.string.slower), tint = ink.ink, modifier = Modifier.size(18.dp)) } }
        Column(
            Modifier.width(58.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.tempo)) { allowed { typing = true } },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("$tempo", style = Type.number, color = if (tempo == sheetTempo) ink.ink else ink.accent, maxLines = 1, modifier = Modifier.fit())
            PerMinute(Type.small, ink.ink3, Modifier.fit())
        }
        // sichtbar 36 dp, antippbar 48
        Box(
            Modifier.size(width = 40.dp, height = 48.dp).clip(CircleShape)
                .combinedClickable(onClickLabel = stringResource(R.string.faster), onLongClick = { set(tempo + 10) }) { set(tempo + 1) },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(36.dp).clip(CircleShape).background(ink.raised), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, stringResource(R.string.faster), tint = ink.ink, modifier = Modifier.size(18.dp)) } }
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
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    field,
                    { v -> if (v.text.length <= 3 && v.text.all { it.isDigit() }) field = v },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true, textStyle = Type.number,
                    suffix = { PerMinute(Type.label, ink.ink3) },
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
    onPick: ((Hold.Head) -> Unit)? = null,
    onView: (IntRange?) -> Unit = {},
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
        val reach = remember(marks) { notesReach(marks, photoSystems, s) }
        // Die Höhe zählt nur auf breiten Bildschirmen (siehe engrave); hochkant würde sonst bei jedem Bild der Panel-Bewegung neu gesetzt
        val high = if (w / density > 600f) constraints.maxHeight else 0
        val layout = remember(s, w, high, keep, room, reach, photoSystems, dynamicLines, nameOf, MusicNames.useH) { engrave(s, w, density, font, uiFont, keep, room, photoSystems, dynamicLines, high.toFloat(), nameOf, reach) }
        val cursor = located?.let { (mi, t) -> playCursor(layout, mi, t + frac, jump) }
        val sysIndex = cursor?.let { c -> layout.measures.firstOrNull { it.index == c.measure }?.system }
        // Mitscrollen beim Abspielen, gleichmäßig nach der Zeit (ReadingView); bei Sprüngen gleitet der Ausschnitt weich mit
        val vp = constraints.maxHeight
        // Während das untere Blatt wächst, ändert sich die Höhe mit jedem Bild: erst rechnen, wenn sie steht
        var calm by remember(layout) { mutableStateOf(vp to scroll.maxValue) }
        LaunchedEffect(layout, vp, scroll.maxValue) { kotlinx.coroutines.delay(40); calm = vp to scroll.maxValue }
        val reading = remember(layout, s, calm) { ReadingView(layout, s, calm.first.toFloat(), calm.second.toFloat()) }
        val plan = remember(reading, perf) { perf?.let { ReadingPlan(reading, layout, it, calm.first.toFloat(), calm.second.toFloat()) } }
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
        LaunchedEffect(layout, vp) {
            snapshotFlow { scroll.value }.collect { top ->
                val seen = layout.measures.filter { m -> layout.systems[m.system].let { it.top >= top - layout.sp * 4 && it.bottom <= top + vp + layout.sp * 4 } }
                onView(if (seen.isEmpty()) null else seen.minOf { it.index }..seen.maxOf { it.index })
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
            // Füllt die Zeile den Ausschnitt fast ganz (Korrektur-Menü offen), zählt nur, dass ihr Anfang oben steht – sonst rutschte sie
            // bei jedem Anhalten nach unten aus dem Bild
            if (sb.bottom - sb.top > vp * 0.8f) {
                if (kotlin.math.abs(sb.top - scroll.value) > vp * 0.15f) scroll.animateScrollTo(sb.top.toInt().coerceIn(0, scroll.maxValue))
            } else if (sb.top < scroll.value || sb.bottom > scroll.value + vp * 0.85f)
                scroll.animateScrollTo((sb.top - vp * 0.12f).toInt().coerceAtLeast(0))
        }
        // Nachtrag (Fingersätze, Notizen brauchen Platz über und unter den Zeilen): Das Notenbild gleitet an seine neue Stelle,
        // statt zu springen; weiter unten im Stück bleibt die gelesene Zeile einfach stehen
        // (jede Zeile ihren eigenen Weg, die oberste sichtbare bleibt dabei stehen)
        val before = remember { arrayOfNulls<RowGlide>(1) }
        val shown = remember { arrayOfNulls<com.nicedevelopments.vomblatt.engrave.Layout>(1) }
        val addedAt = remember(added) { if (added > 0) System.nanoTime() else 0L }
        val moving = remember(layout) {
            val old = shown[0]; shown[0] = layout
            val late = old != null && added > 0 && System.nanoTime() - addedAt < 4_000_000_000L && android.animation.ValueAnimator.areAnimatorsEnabled()
            (if (late) RowGlide.between(old!!, layout, before[0], scroll.value.toFloat()) else null).also { before[0] = it }
        }
        LaunchedEffect(layout) {
            if (moving == null) return@LaunchedEffect
            if (moving.top > 0f) {
                scroll.scrollTo((moving.top + moving.anchor).toInt().coerceAtLeast(0))
                moving.scrolled = scroll.value - moving.top   // was die Ansicht mitgeht, müssen die Zeilen nicht mehr gleiten
            }
            androidx.compose.animation.core.animate(1f, 0f, animationSpec = tween(RowGlide.MS, easing = androidx.compose.animation.core.EaseInOutCubic)) { v, _ -> moving.rest = v }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            val pieces = remember(layout, marks, showNotes) {
                notes?.let { (_, _, g) -> runCatching { notesPieces(if (showNotes) marks else marks.filter { it.print }, g, s, layout) }.onFailure { android.util.Log.w("VomBlatt", "Notizen", it) }.getOrDefault(emptyList()) } ?: emptyList()
            }
            // Notizen kommen Sekunden nach den Noten dazu: Sie erscheinen weich, statt hereinzuplatzen (Gideon: mindestens eine Sekunde)
            val seen = remember { androidx.compose.animation.core.Animatable(if (added > 0 || pieces.isEmpty()) 0f else 1f) }
            LaunchedEffect(pieces.isEmpty()) {
                if (pieces.isEmpty()) seen.snapTo(0f)
                else if (seen.value < 1f) seen.animateTo(1f, tween(1700, easing = androidx.compose.animation.core.EaseInOutSine))
            }
            ScoreCanvas(layout, font, active, selected, cursor, loop, suspicious, onHold, onTapMeasure, glide = moving, notes = pieces, notesAlpha = { seen.value }, onHoldMove = onHoldMove, onHoldEnd = onHoldEnd, onPick = onPick, selectedNote = selectedNote)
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
        PhotoPath(s, runCatching { com.nicedevelopments.vomblatt.model.SystemGeom.paired(s, com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems()).first }.getOrDefault(emptyList()), info.sourceW)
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
                    photoNames(s, com.nicedevelopments.vomblatt.model.SystemGeom.paired(s, com.nicedevelopments.vomblatt.recognize.Overlay.parse(info.layout.readText()).systems()).first, b.asAndroidBitmap(), k, nameOf) { measure.measureText(it) / 100f }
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
internal fun staffLabel(staff: Int, score: Score, singers: List<Divisi.Singer>, part: Int = 0): String {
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

/** Tonindex, den es in diesem Akkord gibt; unter 0 bleibt „alle“. */
private fun Chord.fit(i: Int): Int = if (i < 0) ScoreEdit.ALL else i.coerceAtMost(notes.size - 1).coerceAtLeast(0)
