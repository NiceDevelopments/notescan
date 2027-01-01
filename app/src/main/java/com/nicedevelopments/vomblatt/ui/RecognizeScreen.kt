package com.nicedevelopments.vomblatt.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.data.Library
import com.nicedevelopments.vomblatt.recognize.Overlay
import com.nicedevelopments.vomblatt.recognize.Progress
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.nicedevelopments.vomblatt.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/** Nur auf diesem Bildschirm: Scanner-Hellblau mit Leuchten, auf leicht bläulich abgedunkeltem Foto. */
private val SCAN_CYAN = androidx.compose.ui.graphics.Color(0xFF3FD4FF)
private val SCAN_GLOW = androidx.compose.ui.graphics.Color(0xFFB8F2FF)
private val SCAN_TINT = androidx.compose.ui.graphics.Color(0xFF0A2238)
private val HEX = Array(256) { "%02X".format(it) }

/** Was sich beim Zeichnen von Bild zu Bild nicht ändert: Notenlinien als Pfade, Kästchen um die Köpfe als Punkt- und Linienlisten. */
private class MarkCache {
    /** Notenköpfe einer Zeile (letzte Gruppe: außerhalb aller Zeilen): Mitte je Kopf (x,y), je vier Linien um ihn herum. */
    class Heads(val index: IntArray, val at: FloatArray, val frame: FloatArray, val label: Array<String>)
    class Marks(val lines: List<Path>, val heads: List<Heads>)

    private var key: List<Any>? = null
    private var made: Marks? = null
    private var points = emptyArray<FloatArray>()
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    fun dot(color: androidx.compose.ui.graphics.Color, alpha: Float, width: Float, round: Boolean) = paint.apply {
        this.color = color.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb(); strokeWidth = width
        strokeCap = if (round) android.graphics.Paint.Cap.ROUND else android.graphics.Paint.Cap.SQUARE
    }

    fun buckets(size: Int): Array<FloatArray> { if (points.isEmpty() || points[0].size < size) points = Array(4) { FloatArray(size) }; return points }

    fun of(ov: Overlay, dx: Float, dy: Float, k: Float, r: Float): Marks {
        val now = listOf<Any>(ov, dx, dy, k, r)
        made?.let { if (now == key) return it }
        val lines = ov.staffLines.map { staff ->
            Path().apply { for (l in staff) for (j in 0 until l.size - 1 step 2) if (j == 0) moveTo(dx + l[0] * k, dy + l[1] * k) else lineTo(dx + l[j] * k, dy + l[j + 1] * k) }
        }
        val rows = List(ov.staffBoxes.size + 1) { ArrayList<Int>() }
        for (i in 0 until ov.noteCount) rows[ov.staffBoxes.indexOfFirst { it.contains(ov.notes[2 * i], ov.notes[2 * i + 1]) }.let { if (it < 0) rows.size - 1 else it }].add(i)
        val heads = rows.map { row ->
            val at = FloatArray(2 * row.size); val f = FloatArray(16 * row.size)
            row.forEachIndexed { q, i ->
                val x = dx + ov.notes[2 * i] * k; val y = dy + ov.notes[2 * i + 1] * k
                at[2 * q] = x; at[2 * q + 1] = y
                floatArrayOf(x - r, y - r, x + r, y - r, x + r, y - r, x + r, y + r, x + r, y + r, x - r, y + r, x - r, y + r, x - r, y - r).copyInto(f, 16 * q)
            }
            Heads(row.toIntArray(), at, f, Array(row.size) { "N-%04d".format(row[it]) })
        }
        return Marks(lines, heads).also { key = now; made = it }
    }
}

@Composable
fun RecognizeScreen(photo: File, progress: Progress?, overlay: Overlay?, error: String?, onBack: () -> Unit, onRetry: () -> Unit, pageLabel: String? = null) {
    val ink = LocalInk.current
    // Während der Erkennung soll sich das Display nicht abschalten
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    // Die Erkennung schreibt das Foto zu Beginn aufrecht neu – danach noch einmal laden, sonst sieht man
    // womöglich eine halb geschriebene Datei (grauer Rest)
    val prepared = progress != null && progress.phase != Progress.Phase.PREPARE
    val raw by produceState<android.graphics.Bitmap?>(null, photo, prepared) {
        val fresh = withContext(Dispatchers.IO) { runCatching { Library.decodeUpright(photo, 1400) }.getOrNull() }
        if (fresh != null) value = fresh
    }
    val bmp = remember(raw) { raw?.asImageBitmap() }
    // Kanten, Seitenrand, Zeilenwerte für den Scanner-Look (aus dem Foto, nicht ausgedacht)
    val fx by produceState<ScanFx?>(null, raw) {
        val r = raw ?: return@produceState
        value = withContext(Dispatchers.Default) { runCatching { ScanFx.analyze(r) }.getOrNull() }
    }
    // Bildtakt für Scanlinie, Blinken und durchlaufende Zahlen: 30 Bilder je Sekunde. Dieser Bildschirm und die Erkennung
    // teilen sich die schnellen Kerne – jedes gesparte Bild macht die Erkennung schneller
    val now by produceState(0L) { while (true) { androidx.compose.runtime.withFrameMillis { value = it }; kotlinx.coroutines.delay(24) } }
    val fxStart = remember(fx) { mutableLongStateOf(0L) }
    LaunchedEffect(fx) { if (fx != null) androidx.compose.runtime.withFrameMillis { fxStart.longValue = it } }
    val mono = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.MONOSPACE }
    }
    // Größe der Datei, auf die sich die Erkennungskoordinaten beziehen (vorbereitetes, aufrechtes Foto)
    val sourceWidth by produceState(0, overlay) {
        value = if (overlay == null) 0 else withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photo.absolutePath, o)
            o.outWidth
        }
    }
    val marks = remember { MarkCache() }
    // Funde bauen sich Zeile für Zeile auf
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(overlay) { if (overlay != null) { reveal.snapTo(0f); reveal.animateTo(1f, tween(1800, easing = LinearEasing)) } }
    val reading = if (progress?.phase == Progress.Phase.READ) progress.done - 1 else if (progress?.phase == Progress.Phase.WRITE) Int.MAX_VALUE else -1

    Column(Modifier.fillMaxSize().background(ink.bg).clearSides().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack)
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(18.dp)).background(ink.surface),
            contentAlignment = Alignment.Center,
        ) {
            val b = bmp
            b?.let { Image(it, stringResource(R.string.photographed_sheet), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            if (error == null && b != null) Canvas(Modifier.fillMaxSize()) {
                val scale = minOf(size.width / b.width, size.height / b.height)
                val dx = (size.width - b.width * scale) / 2
                val dy = (size.height - b.height * scale) / 2
                val ov = overlay
                val W = b.width * scale; val H = b.height * scale
                fun np(x: Float, y: Float) = Offset(dx + x * W, dy + y * H)
                val f = fx
                val frame = now
                val nc = drawContext.canvas.nativeCanvas
                // Scanlinie läuft gleichmäßig hin und her (2,6 s je Weg), Leuchten atmet (0,7 s)
                val t = ((frame % 5200L) / 2600f).let { if (it > 1f) 2f - it else it }
                val pulse = 0.775f - 0.225f * kotlin.math.cos(frame % 1400L / 1400.0 * 2 * Math.PI).toFloat()
                // Leicht bläulich abgedunkelt, damit das Leuchten trägt – kein Schwarz
                drawRect(SCAN_TINT.copy(alpha = if (ink.dark) 0.38f else 0.24f), Offset(dx, dy), Size(W, H))

                // Seitenrand einmal leuchtend abfahren, danach Eckwinkel wie im Sucher
                f?.page?.let { q ->
                    val corners = (0 until 4).map { np(q[2 * it], q[2 * it + 1]) }
                    val segs = (0 until 4).map { corners[it] to corners[(it + 1) % 4] }
                    val lens = segs.map { (a, c) -> (c - a).getDistance() }
                    val perim = lens.sum().coerceAtLeast(1f)
                    val prog = ((frame - fxStart.longValue) / 1700f).coerceIn(0f, 1f)
                    var left = perim * prog
                    var head: Offset? = null
                    for ((i, sg) in segs.withIndex()) {
                        if (left <= 0f) break
                        val part = (left / lens[i]).coerceAtMost(1f)
                        val end = sg.first + (sg.second - sg.first) * part
                        drawLine(SCAN_CYAN.copy(alpha = 0.22f), sg.first, end, 7.dp.toPx())
                        drawLine(SCAN_CYAN.copy(alpha = if (prog < 1f) 0.95f else 0.45f), sg.first, end, 1.6.dp.toPx())
                        head = end
                        left -= lens[i]
                    }
                    if (prog < 1f) head?.let {
                        drawCircle(SCAN_CYAN.copy(alpha = 0.25f), 12.dp.toPx(), it)
                        drawCircle(androidx.compose.ui.graphics.Color.White, 3.dp.toPx(), it)
                    } else {
                        val arm = 22.dp.toPx()
                        val glowA = 0.6f + 0.4f * pulse
                        corners.forEachIndexed { i, c ->
                            val toNext = corners[(i + 1) % 4] - c; val toPrev = corners[(i + 3) % 4] - c
                            for (d in listOf(toNext, toPrev)) {
                                val e = c + d / d.getDistance().coerceAtLeast(1f) * arm
                                drawLine(SCAN_CYAN.copy(alpha = 0.3f * glowA), c, e, 7.dp.toPx())
                                drawLine(SCAN_CYAN.copy(alpha = glowA), c, e, 2.4.dp.toPx())
                            }
                        }
                    }
                }

                if (ov == null || sourceWidth == 0) {
                    // Scanlinie: Kanten in ihrer Nähe leuchten auf und klingen nach
                    val yN = t
                    val y = dy + H * yN
                    drawRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(SCAN_CYAN.copy(alpha = 0f), SCAN_CYAN.copy(alpha = 0.18f), SCAN_CYAN.copy(alpha = 0f)),
                            startY = y - 70.dp.toPx(), endY = y + 70.dp.toPx(),
                        ),
                        Offset(dx, maxOf(dy, y - 70.dp.toPx())),
                        Size(W, (minOf(dy + H, y + 70.dp.toPx()) - maxOf(dy, y - 70.dp.toPx())).coerceAtLeast(0f)),
                    )
                    f?.let { fe ->
                        val band = 0.07f
                        val e = fe.edges
                        // Anfang per Binärsuche (nach y sortiert)
                        var lo = 0; var hi = e.size / 2
                        while (lo < hi) { val mid = (lo + hi) / 2; if (e[2 * mid + 1] < yN - band) lo = mid + 1 else hi = mid }
                        var i = lo
                        val buckets = marks.buckets(e.size); val n = IntArray(4)
                        while (i < e.size / 2 && e[2 * i + 1] <= yN + band) {
                            val b4 = (abs(e[2 * i + 1] - yN) / band * 4).toInt().coerceIn(0, 3)
                            buckets[b4][n[b4]++] = dx + e[2 * i] * W; buckets[b4][n[b4]++] = dy + e[2 * i + 1] * H
                            i++
                        }
                        for (k in 0..3) if (n[k] > 0) {
                            val a = 1f - k / 4f
                            nc.drawPoints(buckets[k], 0, n[k], marks.dot(SCAN_CYAN, 0.22f * a, 6.dp.toPx(), true))
                            nc.drawPoints(buckets[k], 0, n[k], marks.dot(SCAN_GLOW, a, 1.8.dp.toPx(), true))
                        }
                    }
                    drawLine(SCAN_CYAN.copy(alpha = 0.35f), Offset(dx, y), Offset(dx + W, y), 6.dp.toPx())
                    drawLine(SCAN_GLOW, Offset(dx, y), Offset(dx + W, y), 1.6.dp.toPx())
                }
                // Zahlenkolonnen am Bildrand: Grauwerte der Zeilen um die Scanlinie, laufen durch
                f?.let { fe ->
                    mono.textSize = 9.dp.toPx()
                    val lineH = 11.dp.toPx()
                    val rowsN = (H / lineH).toInt().coerceAtMost(60)
                    val scroll = (frame / 70L).toInt()
                    val center = ((if (ov == null) t else ((reading.coerceAtLeast(0) + 0.5f) / ov.staffBoxes.size.coerceAtLeast(1))) * fe.rows.size).toInt()
                    for (side in 0..1) {
                        for (r in 0 until rowsN) {
                            val idx = Math.floorMod(center + r - rowsN / 2 + scroll * (if (side == 0) 1 else -1), fe.rows.size)
                            val bytes = fe.rows[idx]
                            val txt = HEX[bytes[(side * 2 + r) % 16].toInt() and 255] + HEX[bytes[(5 + side * 2 + r) % 16].toInt() and 255] + HEX[bytes[(10 + side * 2 + r) % 16].toInt() and 255]
                            val yy = dy + r * lineH + lineH
                            val dist = abs(r - rowsN / 2f) / (rowsN / 2f)
                            val flick = if ((idx * 7 + scroll) % 13 == 0) 1f else 0.55f
                            mono.color = android.graphics.Color.argb(((1f - dist) * 200 * flick).toInt().coerceIn(0, 255), 120, 230, 255)
                            val x = if (side == 0) dx + 4.dp.toPx() else dx + W - mono.measureText(txt) - 4.dp.toPx()
                            nc.drawText(txt, x, yy, mono)
                        }
                    }
                    // Telemetrie-Zeile unten im Bild
                    val stripH = 18.dp.toPx()
                    drawRect(SCAN_TINT.copy(alpha = 0.62f), Offset(dx, dy + H - stripH), Size(W, stripH))
                    val rowIdx = (t * (fe.rows.size - 1)).toInt()
                    val info = if (ov == null) {
                        "SCAN Y %.3f   EDGES %04d / %05d   %s".format(java.util.Locale.ROOT, t, fe.edgeCount[rowIdx], fe.edgeTotal, if (fe.page != null) "PAGE LOCKED" else "PAGE …")
                    } else {
                        val cur = reading.coerceIn(-1, ov.staffBoxes.size - 1) + 1
                        "STAFF %d/%d   NOTEHEADS %04d   LINES %02d   %s".format(java.util.Locale.ROOT, cur, ov.staffBoxes.size, ov.noteCount,
                            ov.staffLines.sumOf { it.size }, "▮".repeat(1 + (frame / 250L % 4).toInt()))
                    }
                    mono.textSize = 9.5f.dp.toPx()
                    mono.color = android.graphics.Color.argb(235, 150, 238, 255)
                    (mono.measureText(info) / (W - 16.dp.toPx()).coerceAtLeast(1f)).let { if (it > 1f) mono.textSize /= it }
                    nc.drawText(info, dx + 8.dp.toPx(), dy + H - 5.dp.toPx(), mono)
                }
                if (ov == null || sourceWidth == 0) return@Canvas
                val k = b.width.toFloat() / sourceWidth * scale
                fun pt(x: Float, y: Float) = Offset(dx + x * k, dy + y * k)
                val r4 = 4.dp.toPx()
                val m = marks.of(ov, dx, dy, k, r4)
                val n = ov.staffLines.size
                ov.staffLines.forEachIndexed { i, lines ->
                    val shown = ((reveal.value * n) - i).coerceIn(0f, 1f)
                    if (shown <= 0f) return@forEachIndexed
                    val box = ov.staffBoxes[i]
                    val done = i < reading
                    val current = i == reading
                    if (current) {
                        val tl = pt(box.left, box.top); val br = pt(box.right, box.bottom)
                        val pad = 6.dp.toPx()
                        drawRoundRect(SCAN_CYAN.copy(alpha = 0.14f * pulse), Offset(tl.x - pad, tl.y - pad), Size(br.x - tl.x + 2 * pad, br.y - tl.y + 2 * pad), CornerRadius(8.dp.toPx()))
                        drawRoundRect(SCAN_GLOW.copy(alpha = pulse), Offset(tl.x - pad, tl.y - pad), Size(br.x - tl.x + 2 * pad, br.y - tl.y + 2 * pad), CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
                        // Lesekopf fährt die Zeile entlang
                        val sx = tl.x + (br.x - tl.x) * ((frame % 1400L) / 1400f)
                        drawLine(SCAN_CYAN.copy(alpha = 0.35f), Offset(sx, tl.y - pad), Offset(sx, br.y + pad), 8.dp.toPx())
                        drawLine(SCAN_GLOW, Offset(sx, tl.y - pad), Offset(sx, br.y + pad), 1.6.dp.toPx())
                    }
                    val col = if (done) SCAN_GLOW.copy(alpha = 0.30f * shown) else SCAN_CYAN.copy(alpha = 0.9f * shown)
                    if (shown >= 1f) { drawPath(m.lines[i], col, style = Stroke(1.6.dp.toPx())); return@forEachIndexed }
                    for (line in lines) {
                        val path = Path()
                        var j = 0
                        val visible = (line.size / 2 * shown).toInt().coerceAtLeast(1)
                        while (j < visible * 2 && j + 1 < line.size) {
                            val p = pt(line[j], line[j + 1])
                            if (j == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                            j += 2
                        }
                        drawPath(path, col, style = Stroke(1.6.dp.toPx()))
                    }
                }
                // Notenköpfe: Messpunkt wie beim Abgleich – Kästchen, in der aktuellen Zeile blinkend und mit Kennung
                val total = ov.noteCount
                val upTo = (reveal.value * total * 1.1f).toInt()
                m.heads.forEachIndexed { row, h ->
                    var c = h.index.size
                    while (c > 0 && h.index[c - 1] >= upTo) c--
                    if (c == 0) return@forEachIndexed
                    if (row != reading) {
                        val done = row < reading && row < n
                        nc.drawPoints(h.at, 0, 2 * c, marks.dot(SCAN_CYAN, 0.25f, 2 * r4, false))
                        nc.drawLines(h.frame, 0, 16 * c, marks.dot(SCAN_GLOW, if (done) 0.35f else 1f, 1.3.dp.toPx(), false))
                    } else for (q in 0 until c) {
                        val i = h.index[q]; val x = h.at[2 * q]; val y = h.at[2 * q + 1]
                        val blink = 0.55f + 0.45f * kotlin.math.sin(frame / 110.0 + i * 0.9).toFloat()
                        nc.drawPoint(x, y, marks.dot(SCAN_CYAN, 0.25f * blink, 2 * r4, false))
                        nc.drawLines(h.frame, 16 * q, 16, marks.dot(SCAN_GLOW, blink, 1.3.dp.toPx(), false))
                        if (i % 3 == 0) {
                            mono.textSize = 8.dp.toPx()
                            mono.color = android.graphics.Color.argb((220 * blink).toInt().coerceIn(0, 255), 160, 240, 255)
                            nc.drawText(h.label[q], x + r4 + 2.dp.toPx(), y - r4, mono)
                        }
                    }
                }
            }
        }
        // Kleiner Bildschirm oder große Schrift: nur der laufende Schritt, damit das Blatt zu sehen bleibt
        val cfg = androidx.compose.ui.platform.LocalConfiguration.current
        val low = cfg.screenHeightDp < 620 * cfg.fontScale.coerceAtLeast(1f)
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (low) 12.dp else 24.dp)) {
            if (error != null) {
                Text(stringResource(R.string.rec_failed), style = Type.title, color = ink.ink)
                Spacer(Modifier.height(8.dp))
                Text(error, style = Type.body, color = ink.ink2)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(stringResource(R.string.try_again), null, onRetry, Modifier.weight(1f))
                    SecondaryButton(stringResource(R.string.cancel), null, onBack)
                }
            } else {
                Text(pageLabel?.let { stringResource(R.string.reading_notes_page, it) } ?: stringResource(R.string.reading_notes), style = Type.title, color = ink.ink)
                if (overlay != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        pluralStringResource(R.plurals.heads_found, overlay.staffBoxes.size, overlay.noteCount, overlay.staffBoxes.size),
                        style = Type.label, color = ink.accent,
                    )
                }
                Spacer(Modifier.height(if (low) 4.dp else 14.dp))
                for (ph in Progress.Phase.entries) {
                    val cur = progress?.phase
                    if (low && ph != (cur ?: Progress.Phase.entries.first())) continue
                    val state = when {
                        cur == null -> 0
                        ph.ordinal < cur.ordinal -> 2
                        ph == cur -> 1
                        else -> 0
                    }
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(10.dp).clip(CircleShape).background(
                                when (state) { 2 -> ink.ink; 1 -> ink.accent; else -> ink.line }
                            )
                        )
                        Spacer(Modifier.width(12.dp))
                        val extra = if (state == 1 && progress != null && progress.total > 0) "  " + stringResource(R.string.progress_of, progress.done, progress.total) else ""
                        Text(stringResource(ph.label) + extra, style = Type.body, color = if (state == 0) ink.ink3 else ink.ink)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (cfg.screenHeightDp >= 420) Text(if (pageLabel != null) stringResource(R.string.rec_hint_pages) else stringResource(R.string.rec_hint), style = Type.label, color = ink.ink2)
            }
        }
    }
}
