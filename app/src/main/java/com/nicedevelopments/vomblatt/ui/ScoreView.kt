package com.nicedevelopments.vomblatt.ui

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.res.ResourcesCompat
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.engrave.Layout
import com.nicedevelopments.vomblatt.engrave.Op
import com.nicedevelopments.vomblatt.engrave.TextStyle
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import kotlin.math.abs
import kotlin.math.min

class MusicFont(val typeface: Typeface)

@Composable
fun rememberMusicFont(): MusicFont {
    val ctx = LocalContext.current
    return remember { MusicFont(Typeface.createFromAsset(ctx.assets, "fonts/Bravura.otf")) }
}

/** Setzt die Partitur für eine Breite (Pixel). Teuer – nur bei Änderungen neu rechnen. */
fun engrave(
    sheet: Score, widthPx: Float, density: Float, font: MusicFont, uiTypeface: Typeface?, keep: Set<Int> = emptySet(), room: Map<Int, Float> = emptyMap(),
    /** Notenzeilen des Fotos: dann im Original-Layout setzen (Zeilen, Takte, Notenspalten wie auf dem Blatt). */
    photo: List<com.nicedevelopments.vomblatt.model.SystemGeom>? = null,
    /** Einstellung „Takte je Zeile“: false = immer 2, true = je Fotozeile 2 oder 3. */
    dynamicLines: Boolean = false,
    /** Sichtbare Höhe: ist der Bildschirm breit (Querformat, Tablet), kommen so viele Takte in eine Zeile, dass ganze Zeilen zu sehen sind. */
    viewportPx: Float = 0f,
    /** Notennamen über den Noten, null = aus. */
    nameOf: ((com.nicedevelopments.vomblatt.model.Pitch) -> String)? = null,
    /** Wie weit Zeichnungen aus dem Foto über und unter ihre Zeile ragen ([notesReach]). */
    reach: Map<Int, Pair<Float, Float>> = emptyMap(),
): Layout {
    val score = MusicNames.chords(sheet)
    val wide = widthPx / density > 600f
    if (!wide || viewportPx <= 0f) return engrave(score, widthPx, density, font, uiTypeface, keep, room, photo, dynamicLines, 2, 1f, nameOf, reach)
    // Tablet: zwei Zeilen im Bild, Handy im Querformat: eine ganze
    val limit = if (viewportPx / density > 480f) viewportPx * 0.48f else viewportPx * 0.98f
    fun tallest(l: Layout) = l.systems.maxOfOrNull { it.bottom - it.top } ?: 0f
    var best = engrave(score, widthPx, density, font, uiTypeface, keep, room, photo, dynamicLines, 2, 1f, nameOf, reach)
    if (best.photoFrame != null) {
        var n = 3
        while (tallest(best) > limit && n <= 6) best = engrave(score, widthPx, density, font, uiTypeface, keep, room, photo, dynamicLines, n++, 1f, nameOf, reach)
    }
    // passt es noch nicht (freier Satz, dichte Takte): Noten etwas kleiner, höchstens auf 70 %
    val t = tallest(best)
    if (t > limit) best = engrave(score, widthPx, density, font, uiTypeface, keep, room, photo, dynamicLines, if (best.photoFrame != null) 6 else 2, (limit / t).coerceIn(0.7f, 1f), nameOf, reach)
    return best
}

private fun engrave(
    score: Score, widthPx: Float, density: Float, font: MusicFont, uiTypeface: Typeface?, keep: Set<Int>, room: Map<Int, Float>,
    photo: List<com.nicedevelopments.vomblatt.model.SystemGeom>?, dynamicLines: Boolean, perLine: Int, shrink: Float,
    nameOf: ((com.nicedevelopments.vomblatt.model.Pitch) -> String)?, reach: Map<Int, Pair<Float, Float>>,
): Layout {
    val topPad = 6f * density
    val sheet = com.nicedevelopments.vomblatt.engrave.SheetEngraver.fits(score)
    val spFree = (widthPx / density).let { w -> if (w > 600) 8f else 6.2f } * density * shrink
    // weitere Stimmen (Gesang) haben im Foto kein eigenes System in der Seitengeometrie: freier Satz
    val frame = photo?.takeIf { !sheet && score.staves.none { it >= 2 } }?.let { g ->
        // Maße der Zeichen in Linienabständen (für die Platzverteilung)
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font.typeface; textSize = 4f }
        val unit = Engraver(1f, { unitPaint.measureText(it) })
        runCatching {
            com.nicedevelopments.vomblatt.engrave.OriginalLayout.build(score, g, widthPx, topPad, spFree, dynamicLines, perLine, unit) { sp0 -> 12f * density + sp0 * 1.2f }
        }.onFailure { android.util.Log.w("VomBlatt", "Original-Layout", it) }.getOrNull()
    }
    val sp = frame?.sp ?: if (sheet) com.nicedevelopments.vomblatt.engrave.SheetEngraver.size(score, widthPx - 12f * density, spFree) else spFree
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font.typeface; textSize = sp * 4 }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = uiTypeface }
    val bold = uiTypeface?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    val measure = { t: String, size: Float, style: TextStyle ->
        text.textSize = size
        text.typeface = if (style == TextStyle.BOLD || style == TextStyle.BOLD_EXPR) bold else uiTypeface
        text.measureText(t)
    }
    val layout = if (sheet) com.nicedevelopments.vomblatt.engrave.SheetEngraver(sp, { paint.measureText(it) }, measure).layout(score, widthPx, marginX = 8f * density, topPad = topPad)
        else Engraver(sp, { paint.measureText(it) }, measure, { glyphBounds(paint, it) }, nameOf).layout(score, widthPx, marginX = 12f * density + sp * 1.2f, topPad = topPad, keep = keep, fixed = frame?.fixed, room = room, reach = reach)
    if (frame != null) { frame.bind(layout); layout.photoFrame = frame }
    if (com.nicedevelopments.vomblatt.BuildConfig.DEBUG) {
        // Prüfung Note für Note: steht der Zeitbalken beim Notenanfang genau über der Note?
        var worst = 0f; var where = ""
        for ((mi, slots) in layout.slotX) for ((t, x) in slots.dropLast(1)) {
            val cx = cursorX(layout, mi, t.toFloat()) ?: continue
            if (abs(cx - x) > worst) { worst = abs(cx - x); where = "Takt ${mi + 1} Tick $t – Spalten " + slots.joinToString { (tt, xx) -> "$tt:%.0f".format(xx) } }
        }
        android.util.Log.d("VomBlatt", "Zeitbalken-Prüfung: größte Abweichung %.1f px (%.2f Linienabstände) bei %s".format(worst, worst / sp, where))
        // Läuft er gleichmäßig? Kleinstes und größtes Tempo je Zeile gegenüber ihrem Mittel, größter Wechsel von Tick zu Tick
        for ((sys, boxes) in layout.measures.groupBy { it.system }) {
            val xs = boxes.sortedBy { it.index }.flatMap { mb -> (0 until score.measures[mb.index].length).mapNotNull { cursorX(layout, mb.index, it.toFloat()) } }
            val v = xs.zipWithNext { a, b -> b - a }
            android.util.Log.d("VomBlatt", "Zeile ${sys + 1}: Takte ${boxes.minOf { it.index } + 1}–${boxes.maxOf { it.index } + 1}, Höhe ${layout.systems[sys].top.toInt()}–${layout.systems[sys].bottom.toInt()}, Noten ab " +
                boxes.sortedBy { it.index }.joinToString { b -> layout.slotX[b.index]?.firstOrNull()?.second?.toInt().toString() + "/" + b.rect.right.toInt() })
            if (v.size > 2) android.util.Log.d("VomBlatt", "Zeitbalken-Tempo Zeile ${sys + 1}: %.2f–%.2f des Mittels, größter Wechsel %.2f".format(
                v.min() / v.average(), v.max() / v.average(), v.zipWithNext { a, b -> abs(a - b) }.max() / v.average()))
        }
        // Wie weit mussten Noten vom gleichmäßigen Zeitabstand abweichen (Vorzeichen, Schlüssel)?
        var shift = 0f; var shiftWhere = ""; var shifted = 0
        for ((mi, slots) in layout.slotX) {
            val real = slots.dropLast(1)
            if (real.size < 3 || real.last().first <= real.first().first) continue
            val rate = (real.last().second - real.first().second) / (real.last().first - real.first().first)
            for ((t, x) in real) {
                val d = abs(x - (real.first().second + rate * (t - real.first().first)))
                if (d > sp * 0.3f) shifted++
                if (d > shift) { shift = d; shiftWhere = "Takt ${mi + 1} Tick $t" }
            }
        }
        android.util.Log.d("VomBlatt", "Notenabstand: %d Noten weichen > 0,3 Linienabstände vom Zeitabstand ab, höchstens %.2f bei %s".format(shifted, shift / sp, shiftWhere))
    }
    return layout
}

internal fun glyphBounds(paint: Paint, glyph: String, k: Float = 1f): FloatArray {
    val r = android.graphics.Rect(); paint.getTextBounds(glyph, 0, glyph.length, r)
    return floatArrayOf(r.left * k, r.top * k, r.right * k, r.bottom * k)
}

/** Zeitbalken: notierter Takt und Lage im Notenbild. */
data class Cursor(val measure: Int, val x: Float)

/** Wo im Notenbild gedrückt gehalten wurde: auf einer Note oder an einer leeren Stelle eines Systems. */
sealed interface Hold {
    data class Head(val chordId: Long, val noteIndex: Int) : Hold
    /** [pos]: Halbzwischenräume über der untersten Notenlinie (0 = unterste Linie), [tick] im Takt [measure]. */
    data class Spot(val measure: Int, val staff: Int, val tick: Int, val pos: Int) : Hold
}

/** Nächstgelegenes Sechzehntel. */
internal fun sixteenth(tick: Int): Int = (com.nicedevelopments.vomblatt.model.TPQ / 4).let { (tick + it / 2) / it * it }

/** Note unter dem Finger, sonst die Stelle im nächstgelegenen Takt und System (Zeit nach den Notenspalten, Höhe nach den Linien). */
fun holdAt(layout: Layout, x: Float, y: Float): Hold? {
    layout.heads.filter { it.rect.contains(x, y) }
        .minByOrNull { abs(it.y - y) + abs(it.x - x) * 0.5f }
        ?.let { return Hold.Head(it.chordId, it.noteIndex) }
    // knapp daneben ist dieselbe Note gemeint, keine neue
    layout.heads.filter { x > it.rect.left - layout.sp * 0.7f && x < it.rect.right + layout.sp * 0.7f && abs(it.y - y) < layout.sp * 2.5f }
        .minByOrNull { abs(it.y - y) }?.let { return Hold.Head(it.chordId, it.noteIndex) }
    val mb = layout.measures.firstOrNull { it.rect.contains(x, y) } ?: layout.measures.minByOrNull { m ->
        val dx = maxOf(m.rect.left - x, 0f, x - m.rect.right)
        val dy = maxOf(m.rect.top - y, 0f, y - m.rect.bottom)
        dx * 4 + dy
    } ?: return null
    val sys = layout.systems.getOrNull(mb.system) ?: return null
    val sp = layout.sp
    // das nächstgelegene System (ein einziges bei einstimmigen Noten)
    val staff = (sys.rows ?: sys.staffTops.indices.toList()).filter { it != 1 || sys.staffTops[1] != sys.staffTops[0] }.minByOrNull { abs(y - sys.staffTops[it] - 2 * sp) } ?: 0
    val pos = 8 - kotlin.math.round((y - sys.staffTops[staff]) / (sp / 2)).toInt()
    // auf eine Notenspalte in der Nähe einrasten, sonst auf Sechzehntel
    val raw = tickAtX(layout, mb.index, x)
    val onSlot = layout.slotX[mb.index]?.any { it.first == raw } == true
    val tick = if (onSlot) raw else sixteenth(raw)
    return Hold.Spot(mb.index, staff, tick, pos)
}

/** Beim Korrigieren: der Ton, den ein Tipp bei ([x], [y]) meint – großzügig, weil Köpfe im Akkord kaum größer sind als eine Fingerkuppe.
 *  Weiter weg ist es eine freie Stelle, dort wandert der Zeitbalken hin. */
fun pickAt(layout: Layout, x: Float, y: Float): Hold.Head? = layout.heads
    .map { h -> h to maxOf(h.rect.left - x, 0f, x - h.rect.right) * 0.8f + abs(h.y - y) * (if (h.noteIndex < 0) 0.5f else 1f) }
    .minByOrNull { it.second }?.takeIf { it.second < layout.sp * 3.2f }?.let { (h, _) -> Hold.Head(h.chordId, h.noteIndex) }

@Composable
fun ScoreCanvas(
    layout: Layout,
    font: MusicFont,
    active: Set<Long>,
    selected: Long?,
    cursor: Cursor?,
    loop: IntRange?,
    suspicious: Set<Int>,
    /** Gedrückt halten: auf einer Note bzw. an einer leeren Stelle (dort entsteht eine neue Note). */
    onHold: (Hold) -> Unit,
    onTapMeasure: (measure: Int, tick: Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Zeilen, die gerade an ihre neue Stelle gleiten. */
    glide: RowGlide? = null,
    /** Weiter gedrückt nach oben/unten gezogen: Stammtonschritte seit Beginn (+ = höher). */
    onHoldMove: (Int) -> Unit = {},
    /** Finger losgelassen. */
    onHoldEnd: () -> Unit = {},
    /** Gewählter Ton im gewählten Akkord (wird hinterlegt, damit man ihn im Akkord erkennt). */
    selectedNote: Int = -1,
    /** Korrigiert man gerade, wählt schon ein Tipp den Ton aus; sonst null. */
    onPick: ((Hold.Head) -> Unit)? = null,
    /** Eingepasste Bleistift-Notizen aus dem Foto (leer = ausgeblendet). */
    notes: List<NotesPiece> = emptyList(),
    /** Deckkraft der Zeichnungen, während sie einblenden; erst beim Zeichnen gelesen, damit nur die Zeichenfläche neu malt. */
    notesAlpha: () -> Float = { 1f },
) {
    val ink = LocalInk.current
    val density = LocalDensity.current.density
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val currentLayout = rememberUpdatedState(layout)
    val currentTap = rememberUpdatedState(onTapMeasure)
    val currentHold = rememberUpdatedState(onHold)
    val currentMove = rememberUpdatedState(onHoldMove)
    val currentEnd = rememberUpdatedState(onHoldEnd)
    val currentPick = rememberUpdatedState(onPick)
    val labelTypeface = remember { ResourcesCompat.getFont(ctx, R.font.instrument_sans) }
    val painter = remember { OpPainter(font.typeface, labelTypeface) }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val notePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    // Bleistift gut lesbar, aber von den schwarzen Noten unterscheidbar: Farbe auf den Bereich helles
    // Anthrazit (dunkelste Stelle ≈ #5A5E64) bis Hellgrau abbilden, Deckkraft etwa verdoppeln
    val darkenFilter = remember {
        android.graphics.ColorMatrixColorFilter(floatArrayOf(
            0.35f, 0f, 0f, 0f, 76f,
            0f, 0.35f, 0f, 0f, 80f,
            0f, 0f, 0.35f, 0f, 86f,
            0f, 0f, 0f, 1.6f, 0f,
        ))
    }
    // Dunkelmodus: dasselbe hell auf dunkel (hellstes Grau statt Weiß)
    val invertFilter = remember {
        android.graphics.ColorMatrixColorFilter(floatArrayOf(
            -0.35f, 0f, 0f, 0f, 200f,
            0f, -0.35f, 0f, 0f, 200f,
            0f, 0f, -0.35f, 0f, 204f,
            0f, 0f, 0f, 1.6f, 0f,
        ))
    }
    val printFilter = remember(ink) { android.graphics.PorterDuffColorFilter(ink.ink.toArgb(), android.graphics.PorterDuff.Mode.SRC_IN) }
    val byRow = remember(layout, glide) {
        if (glide == null) null else layout.ops.groupBy { op ->
            layout.rowAt(when (op) {
                is Op.Glyph -> op.y; is Op.Label -> op.y; is Op.Shape -> op.y
                is Op.Line -> (op.y1 + op.y2) / 2; is Op.Curve -> (op.y1 + op.y2) / 2; is Op.Poly -> op.pts[1]
            })
        }
    }
    val heightDp = with(LocalDensity.current) { layout.height.toDp() }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(heightDp)
            // Schlüssel Unit: Ändert sich das Notenbild während des Ziehens (neue Tonhöhe), darf die Geste nicht neu
            // starten – Layout und Rückmeldungen werden deshalb immer frisch gelesen
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Erst nach dem Aufsetzen des Fingers lesen: Dieser Block beginnt schon am Ende der vorigen Geste – sonst zählte die
                    // Lage der Noten von vor der letzten Änderung, und der Finger traf daneben (Prüfung 01.01.2027)
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val layout = currentLayout.value
                    val onTapMeasure = currentTap.value
                    val onHold = currentHold.value
                    val onHoldMove = { n: Int -> currentMove.value(n) }
                    val onHoldEnd = { currentEnd.value() }
                    var up = false
                    var moved = false
                    val waited = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { up = true; break }
                            if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) { moved = true; break }
                        }
                    }
                    if (waited != null) {
                        // Tippen: Abspielmarker an diese Stelle (auf eine Notenspalte in der Nähe einrasten) – im Takt
                        // oder, über/unter den Linien und zwischen den Zeilen, im nächstgelegenen. Wischen: scrollen.
                        if (up && !moved) {
                            val pos = down.position
                            // beim Korrigieren: nahe einer Note wählt der Tipp sie aus, sonst setzt er den Zeitbalken
                            currentPick.value?.let { pick -> pickAt(layout, pos.x, pos.y)?.let { pick(it); return@awaitEachGesture } }
                            (layout.measures.firstOrNull { it.rect.contains(pos.x, pos.y) } ?: layout.measures.minByOrNull { m ->
                                val dx = maxOf(m.rect.left - pos.x, 0f, pos.x - m.rect.right)
                                val dy = maxOf(m.rect.top - pos.y, 0f, pos.y - m.rect.bottom)
                                dx * 4 + dy
                            })?.let { mb -> onTapMeasure(mb.index, tapTick(layout, mb.index, pos.x)) }
                        }
                        return@awaitEachGesture
                    }
                    // Gedrückt halten: Note auswählen bzw. an leerer Stelle eine neue setzen; weiter nach oben/unten
                    // ziehen ändert die Tonhöhe stufenweise (eine Stufe je ~0,7 Linienabstände)
                    val target = holdAt(layout, down.position.x, down.position.y) ?: return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onHold(target)
                    val stepPx = layout.sp * 0.7f
                    var last = 0
                    // auch wenn die Geste abbricht (Anruf, Ansicht gewechselt): Änderung speichern
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            ch.consume()
                            val steps = kotlin.math.round(-(ch.position.y - down.position.y) / stepPx).toInt()
                            if (steps != last) {
                                last = steps
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onHoldMove(steps)
                            }
                        }
                    } finally { onHoldEnd() }
                }
            }
    ) {
        val c = drawContext.canvas.nativeCanvas
        val sp = layout.sp
        val inkC = ink.ink.toArgb()
        val accentC = ink.accent.toArgb()
        fun inRow(row: Int, draw: () -> Unit) {
            val dy = glide?.at(row) ?: 0f
            if (dy == 0f) draw() else { c.save(); c.translate(0f, dy); draw(); c.restore() }
        }

        // Bleistift-Notizen vom Foto, leicht zurückgenommen; im Dunkelmodus hell statt dunkel
        if (notes.isNotEmpty()) {
            notePaint.alpha = (255 * notesAlpha()).toInt().coerceIn(0, 255)
            // unter allem anderen: die Zeichnung als unverändertes Bild (im Original-Layout nur gerade gezogen)
            for (p in notes) inRow(if (glide == null || glide.rest == 0f) 0 else layout.rowAt(p.middle)) {
                val clip = p.clip
                // unverstandener Druck steht so schwarz da wie die Noten
                notePaint.colorFilter = if (p.print) printFilter else if (ink.dark) invertFilter else darkenFilter
                if (clip != null) { c.save(); c.clipRect(clip) }
                c.drawBitmap(p.bitmap, p.matrix, notePaint)
                if (clip != null) c.restore()
            }
        }
        // gewählter Ton: kräftige Hinterlegung, und nur er ist blau; ist der ganze Akkord gemeint, sind es alle Töne
        val chosen = if (selected == null) emptyList() else layout.heads.filter { it.chordId == selected && (selectedNote < 0 || it.noteIndex == selectedNote) }
        for (h in chosen) inRow(layout.rowAt(h.y)) {
            fillPaint.color = ink.accent.copy(alpha = 0.24f).toArgb()
            val r = h.rect
            if (h.noteIndex < 0) c.drawRoundRect(r.left, r.top, r.right, r.bottom, sp * 0.5f, sp * 0.5f, fillPaint)
            else c.drawRoundRect(r.left - sp * 0.5f, h.y - sp * 0.62f, r.right + sp * 0.5f, h.y + sp * 0.62f, sp * 0.62f, sp * 0.62f, fillPaint)
        }
        val single = chosen.singleOrNull()?.takeIf { h -> h.noteIndex >= 0 && layout.heads.count { it.chordId == h.chordId } > 1 }
        // Schleifenbereich
        if (loop != null) {
            fillPaint.color = ink.accentSoft.toArgb()
            for (mb in layout.measures) if (mb.index in loop) inRow(mb.system) {
                val s = layout.systems[mb.system]
                c.drawRect(mb.rect.left, s.staffTops.min() - sp * 1.2f, mb.rect.right, s.staffTops.max() + sp * 5.2f, fillPaint)
            }
        }
        // Cursor
        if (cursor != null) {
            layout.measures.firstOrNull { it.index == cursor.measure }?.let { mb -> inRow(mb.system) {
                val s = layout.systems[mb.system]
                // Zeitbalken: eine feine Linie mit leichtem Schein, über das ganze Klaviersystem
                val x = cursor.x + sp * 0.6f
                val t = s.staffTops.min()
                val b = s.staffTops.max()
                fillPaint.color = ink.accent.copy(alpha = 0.14f).toArgb()
                c.drawRect(x - sp * 0.45f, t - sp * 1.5f, x + sp * 0.45f, b + sp * 5.5f, fillPaint)
                fillPaint.color = ink.accent.toArgb()
                c.drawRect(x - sp * 0.09f, t - sp * 1.5f, x + sp * 0.09f, b + sp * 5.5f, fillPaint)
            } }
        }
        // Hinweis auf Takte, deren Notenwerte nicht aufgehen
        if (suspicious.isNotEmpty()) {
            fillPaint.color = ink.warn.toArgb()
            for (mb in layout.measures) if (mb.index in suspicious) inRow(mb.system) {
                val s = layout.systems[mb.system]
                c.drawCircle(mb.rect.right - sp * 0.9f, s.staffTops.min() - sp * 1.6f, sp * 0.42f, fillPaint)
            }
        }

        val nameC = ink.ink2.toArgb()
        val colour = { op: Op ->
            val lit = op.chordId >= 0 && (op.chordId in active || op.chordId == selected && (single == null ||
                // Kopf und sein Vorzeichen links davon
                op is Op.Glyph && abs(op.y - single.y) < sp * 0.3f && op.x > single.rect.left - sp * 2.5f && op.x < single.rect.right))
            if (lit) accentC else if (op is Op.Label && op.style == TextStyle.NAME) nameC else inkC
        }
        if (glide == null || byRow == null || glide.rest == 0f) painter.draw(c, layout.ops, sp, ink.ink3.toArgb(), colour)
        else for ((row, ops) in byRow) inRow(row) { painter.draw(c, ops, sp, ink.ink3.toArgb(), colour) }
    }
}

/** Zeichnet den fertigen Notensatz auf eine Android-Zeichenfläche – Bildschirm und PDF. */
class OpPainter(music: Typeface, private val label: Typeface?) {
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = music }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.BUTT }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = label }
    private val bold = label?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    private val path = Path()

    fun draw(c: android.graphics.Canvas, ops: List<Op>, sp: Float, muted: Int, color: (Op) -> Int) {
        for (op in ops) {
            val col = color(op)
            when (op) {
                is Op.Line -> {
                    linePaint.color = col; linePaint.strokeWidth = op.width
                    c.drawLine(op.x1, op.y1, op.x2, op.y2, linePaint)
                }
                is Op.Glyph -> {
                    glyphPaint.color = col
                    glyphPaint.textSize = sp * 4 * op.scale
                    if (op.scaleY != 1f) {
                        c.save(); c.scale(1f, op.scaleY, op.x, op.y)
                        c.drawText(op.text, op.x, op.y, glyphPaint)
                        c.restore()
                    } else c.drawText(op.text, op.x, op.y, glyphPaint)
                }
                is Op.Poly -> {
                    fillPaint.color = col
                    path.reset(); path.moveTo(op.pts[0], op.pts[1])
                    var i = 2
                    while (i < op.pts.size) { path.lineTo(op.pts[i], op.pts[i + 1]); i += 2 }
                    path.close(); c.drawPath(path, fillPaint)
                }
                is Op.Shape -> {
                    fillPaint.color = col
                    path.reset(); path.fillType = Path.FillType.EVEN_ODD
                    for (p in op.parts) {
                        // abgepauster Umriss: durch die Kantenmitten gerundet, sonst sieht man die Bildpunkte des Fotos
                        val n = p.size / 2
                        path.moveTo((p[2 * n - 2] + p[0]) / 2, (p[2 * n - 1] + p[1]) / 2)
                        for (i in 0 until n) { val j = (i + 1) % n; path.quadTo(p[2 * i], p[2 * i + 1], (p[2 * i] + p[2 * j]) / 2, (p[2 * i + 1] + p[2 * j + 1]) / 2) }
                        path.close()
                    }
                    c.drawPath(path, fillPaint); path.fillType = Path.FillType.WINDING
                }
                is Op.Curve -> {
                    fillPaint.color = col
                    val dx = op.x2 - op.x1
                    val h = min(sp * 1.3f, dx * 0.16f + sp * 0.35f) * (if (op.up) -1 else 1)
                    val t = op.thickness * (if (op.up) -1 else 1)
                    path.reset()
                    path.moveTo(op.x1, op.y1)
                    path.cubicTo(op.x1 + dx * 0.25f, op.y1 + h, op.x2 - dx * 0.25f, op.y2 + h, op.x2, op.y2)
                    path.cubicTo(op.x2 - dx * 0.25f, op.y2 + h - t, op.x1 + dx * 0.25f, op.y1 + h - t, op.x1, op.y1)
                    path.close(); c.drawPath(path, fillPaint)
                }
                is Op.Label -> {
                    labelPaint.color = if (op.style == TextStyle.MUTED) muted else col; labelPaint.textSize = op.size
                    // Vortragsangaben („dolce“, „rit.“) kursiv, Tempo und Formteile fett wie im Druck
                    labelPaint.textSkewX = if (op.style == TextStyle.EXPR || op.style == TextStyle.BOLD_EXPR) -0.22f else 0f
                    labelPaint.typeface = if (op.style == TextStyle.BOLD || op.style == TextStyle.BOLD_EXPR) bold else label
                    c.drawText(op.text, op.x, op.y, labelPaint)
                }
            }
        }
    }
}

/**
 * Zeitbalken für Takt und Tick. Kurz vor dem Zeilenende wechselt er schon in die nächste Zeile und nimmt dort Anlauf ([ScorePath.ahead]) –
 * so, dass er die erste Note genau beim Erklingen erreicht. Am Stückende bleibt er am Schluss stehen.
 */
fun cursorAt(layout: Layout, measure: Int, tick: Float): Cursor? {
    val x = cursorX(layout, measure, tick) ?: return null
    scorePath(layout).ahead(measure, tick, measure + 1)?.let { return Cursor(measure + 1, it) }
    val mb = layout.measures.firstOrNull { it.index == measure } ?: return Cursor(measure, x)
    val sys = layout.systems.getOrNull(mb.system) ?: return Cursor(measure, x)
    return Cursor(measure, minOf(x, sys.x1 - layout.sp * 0.6f)) // der Balken wird um so viel rechts von x gezeichnet
}

/** Umkehrung von [cursorX]: notierte Stelle (Tick) im Takt, über der der Zeitbalken bei [x] steht; nahe Notenspalten rasten ein. */
fun tickAtX(layout: Layout, measure: Int, x: Float): Int {
    val slots = layout.slotX[measure] ?: return 0
    val length = slots.last().first.coerceAtLeast(1)
    slots.dropLast(1).minByOrNull { abs(it.second - x) }?.let { (t, sx) -> if (abs(sx - x) < layout.sp * 1.2f) return t }
    var best = 0; var bestD = Float.MAX_VALUE
    fun look(range: IntProgression) {
        for (t in range) {
            val d = abs((cursorX(layout, measure, t.toFloat()) ?: continue) - x)
            if (d < bestD) { bestD = d; best = t }
        }
    }
    // erst grob, dann um die beste Stelle herum genau: Ein Takt hat über zehntausend Ticks
    val coarse = com.nicedevelopments.vomblatt.model.TPQ / 24
    look(0 until length step coarse)
    look(maxOf(0, best - coarse)..minOf(length - 1, best + coarse) step 4)
    return best
}

/** Stelle zum Antippen: wie [tickAtX], am Zeilenende aber nie so spät, dass die Marke schon in der nächsten Zeile stünde. */
fun tapTick(layout: Layout, measure: Int, x: Float): Int {
    var t = tickAtX(layout, measure, x)
    while (t > 0 && cursorAt(layout, measure, t.toFloat())?.measure != measure) t = maxOf(0, t - com.nicedevelopments.vomblatt.model.TPQ / 24)
    return t
}

/** x-Position des Zeitbalkens aus Takt und Tick, auf der durchgehenden Bahn der Zeile ([ScorePath]). */
fun cursorX(layout: Layout, measure: Int, tick: Float): Float? = scorePath(layout).x(measure, tick)

private fun scorePath(layout: Layout): ScorePath = layout.path as? ScorePath ?: ScorePath(layout).also { layout.path = it }
