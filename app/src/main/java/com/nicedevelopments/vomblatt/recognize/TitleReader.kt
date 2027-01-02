package com.nicedevelopments.vomblatt.recognize

import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlin.math.abs

/**
 * Liest den Titel eines Notenblatts: die größte Schrift oberhalb der ersten Notenzeile.
 * Tempoangaben, Datumsnotizen, Seitenzahlen und Übungsnummern werden übergangen.
 * Läuft offline mit dem in die App gebündelten ML-Kit-Modell.
 */
object TitleReader {

    /** Was vom Blattkopf gelesen wurde. */
    /** [size]: Schrifthöhe des Titels, [above]: sein Abstand zur ersten Notenzeile, beides in Linienabständen */
    class Head(val title: String?, val tempo: Int?, val size: Float = 0f, val above: Float = 0f)

    private class Found(val text: String, val box: android.graphics.Rect)

    /** Ein Blatt mit dem Text, den die Texterkennung auf der ganzen Seite findet – Grundlage für [read] und [linesWithBands]. */
    class Sheet(val bmp: android.graphics.Bitmap, internal val text: List<Text.Line>) {
        val lines: List<com.nicedevelopments.vomblatt.model.OcrText> get() = toOcr(text, 1f)
    }

    /** Foto laden und die ganze Seite lesen; das geht schon, bevor die Notenzeilen bekannt sind. */
    fun open(photo: File): Sheet? = BitmapFactory.decodeFile(photo.absolutePath)?.let { bmp ->
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try { Sheet(bmp, Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).textBlocks.flatMap { it.lines }) } finally { client.close() }
    }

    /** Alle Textzeilen eines Bilds mit ihren Wörtern (für Akkordsymbole und Spielanweisungen). */
    fun lines(bmp: android.graphics.Bitmap, scale: Float = 1f): List<com.nicedevelopments.vomblatt.model.OcrText> {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            return toOcr(Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).textBlocks.flatMap { it.lines }, scale)
        } finally { client.close() }
    }

    /**
     * Wie [lines], dazu jeden Streifen ([bands], in Fotokoordinaten nach [scale]) vergrößert noch einmal lesen:
     * einzelne Buchstaben (Akkordsymbole „C“, „G“) übersieht die Texterkennung auf der ganzen Seite oft.
     * [whole]: die ganze Seite, falls schon gelesen.
     */
    fun linesWithBands(
        bmp: android.graphics.Bitmap, scale: Float, bands: List<android.graphics.RectF>, whole: List<com.nicedevelopments.vomblatt.model.OcrText>? = null,
    ): List<com.nicedevelopments.vomblatt.model.OcrText> {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val all = (whole ?: toOcr(Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).textBlocks.flatMap { it.lines }, scale)).toMutableList()
            for (b in bands) {
                val l = (b.left / scale).toInt().coerceIn(0, bmp.width - 1); val r = (b.right / scale).toInt().coerceIn(l + 1, bmp.width)
                val t = (b.top / scale).toInt().coerceIn(0, bmp.height - 1); val bt = (b.bottom / scale).toInt().coerceIn(t + 1, bmp.height)
                if (r - l < 20 || bt - t < 8) continue
                // stark vergrößern: kleine Ziffern (Fingersätze) liest die Texterkennung erst ab ~20 px Höhe
                val zoom = (160f / (bt - t)).coerceIn(2f, 3.5f).let { z -> minOf(z, 4000f / (r - l)) }
                if ((bt - t) * zoom < 33) continue // unter 32 px nimmt ML Kit kein Bild an (Zeile mit nur einem System: „zwischen den Systemen“ ist nichts)
                val crop = android.graphics.Bitmap.createBitmap(bmp, l, t, r - l, bt - t)
                val big = android.graphics.Bitmap.createScaledBitmap(crop, ((r - l) * zoom).toInt(), ((bt - t) * zoom).toInt(), true)
                val found = Tasks.await(client.process(InputImage.fromBitmap(big, 0))).textBlocks.flatMap { it.lines }
                for (o in toOcr(found, 1f / zoom)) {
                    val moved = o.shift(l.toFloat(), t.toFloat(), scale)
                    // schon auf der ganzen Seite gefunden? dann nicht doppelt
                    if (all.none { a -> overlap(a, moved) > 0.4f }) all.add(moved)
                }
            }
            return all
        } finally { client.close() }
    }

    /**
     * Namen der Stimmen links neben den Systemen ([bands], in Fotokoordinaten) einzeln und in mehreren Vergrößerungen lesen; es gilt die
     * Lesung, die einer üblichen Schreibweise am nächsten kommt. Ersetzt, was in [lines] an derselben Stelle steht.
     */
    fun names(bmp: android.graphics.Bitmap, scale: Float, bands: List<android.graphics.RectF>, lines: List<com.nicedevelopments.vomblatt.model.OcrText>): List<com.nicedevelopments.vomblatt.model.OcrText> {
        if (bands.isEmpty()) return lines
        val out = lines.toMutableList()
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            for (b in bands) {
                val l = (b.left / scale).toInt().coerceIn(0, bmp.width - 1); val r = (b.right / scale).toInt().coerceIn(l + 1, bmp.width)
                val t = (b.top / scale).toInt().coerceIn(0, bmp.height - 1); val bt = (b.bottom / scale).toInt().coerceIn(t + 1, bmp.height)
                if (r - l < 32 || bt - t < 32) continue
                val crop = android.graphics.Bitmap.createBitmap(bmp, l, t, r - l, bt - t)
                val old = out.filter { it.cx < b.right + (b.bottom - b.top) && it.l < b.right && it.r > b.left && it.cy in b.top..b.bottom && it.text.count(Char::isLetter) >= 2 }
                fun doubt(x: List<com.nicedevelopments.vomblatt.model.OcrText>) = com.nicedevelopments.vomblatt.model.PartNames.doubt(x.sortedBy { it.cy }.joinToString(" ") { it.text.trim() })
                var best: List<com.nicedevelopments.vomblatt.model.OcrText>? = null
                var least = if (old.any { it.r > b.right + (b.bottom - b.top) * 0.15f }) 0.5f else doubt(old).coerceAtMost(0.5f)
                var empty = 0
                for (zoom in floatArrayOf(1f, 1.5f, 2.2f, 3f)) {
                    if (least == 0f) break
                    val big = android.graphics.Bitmap.createScaledBitmap(crop, ((r - l) * zoom).toInt(), ((bt - t) * zoom).toInt(), true)
                    val found = toOcr(Tasks.await(client.process(InputImage.fromBitmap(big, 0))).textBlocks.flatMap { it.lines }, 1f / zoom)
                        .map { it.shift(l.toFloat(), t.toFloat(), scale) }.filter { it.text.count(Char::isLetter) >= 2 }
                    if (found.isEmpty()) { if (++empty == 2) break else continue }
                    val d = doubt(found)
                    if (d < least) { least = d; best = found }
                }
                best?.let { out.removeAll(old.filter { o -> o.r < b.right + 4 * (b.bottom - b.top) }.toSet()); out.addAll(it) }
            }
        } finally { client.close() }
        return out
    }

    /**
     * Liedtext gründlich nachlesen: jede Textzeile einzeln, gerade gerückt und vergrößert – auf der ganzen Seite fehlen in eng
     * gesetzten Strophen einzelne Silben. Trennstriche übergeht die Texterkennung fast immer, sie werden im Bild gesucht und
     * als eigenes Stück „-“ geliefert. Ergebnis zusätzlich zu [lines], in denselben Koordinaten.
     */
    fun lyrics(bmp: android.graphics.Bitmap, scale: Float, systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>, lines: List<com.nicedevelopments.vomblatt.model.OcrText>): List<com.nicedevelopments.vomblatt.model.OcrText> {
        val found = com.nicedevelopments.vomblatt.model.PhotoLyrics.lines(lines, systems)
        if (found.isEmpty()) return emptyList()
        val out = ArrayList<com.nicedevelopments.vomblatt.model.OcrText>()
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            for ((si, rows) in found) rows.forEachIndexed { k, row ->
                val g = systems[si]
                val tall = row.words.map { it.b - it.t }.sorted().let { it[it.size / 2] }
                val near = listOfNotNull(rows.getOrNull(k - 1), rows.getOrNull(k + 1)).minOfOrNull { kotlin.math.abs(it.y - row.y) } ?: Float.MAX_VALUE
                val half = minOf(0.8f * tall, 0.62f * near)
                val x0 = (g.left - 3 * g.ls).coerceAtLeast(0f); val x1 = minOf(g.right + 2 * g.ls, bmp.width * scale)
                if (x1 - x0 < 4 * g.ls || half < 2) return@forEachIndexed
                val zoom = minOf(44f / (2 * half / scale), 4000f / ((x1 - x0) / scale)).coerceAtLeast(1f) / scale
                val pad = 24f
                val strip = straight(bmp, scale, g, row.y, half, x0, x1, zoom, pad)
                // Taktstriche laufen im Klaviersatz durch die Textzeile – sonst liest die Texterkennung „|Alles“ als „lalles“
                if (g.top1 - g.bot0 > 0.5f * g.ls) for (x in wipeBars(strip, pad.toInt(), (pad + 2 * half * zoom).toInt(), (0.25f * tall * zoom).toInt())) {
                    val at = x0 + x / zoom; val y = row.y + g.shiftAt(at)
                    out.add(com.nicedevelopments.vomblatt.model.OcrText(com.nicedevelopments.vomblatt.model.PhotoLyrics.BAR, at - 1, y - half, at + 1, y + half))
                }
                val read = Tasks.await(client.process(InputImage.fromBitmap(strip, 0))).textBlocks.flatMap { it.lines }.flatMap { l -> l.elements }.mapNotNull { e ->
                    val b = e.boundingBox ?: return@mapNotNull null
                    val l = x0 + b.left / zoom; val r = x0 + b.right / zoom
                    val y = row.y + g.shiftAt((l + r) / 2) - half
                    com.nicedevelopments.vomblatt.model.OcrText(e.text, l, y + (b.top - pad) / zoom, r, y + (b.bottom - pad) / zoom)
                }
                out.addAll(read)
                // Trennstriche in den Lücken zwischen den Wörtern beider Lesungen
                val all = ArrayList<com.nicedevelopments.vomblatt.model.OcrText>()
                for (w in (row.words + read).sortedByDescending { it.r - it.l }) if (all.none { minOf(it.r, w.r) - maxOf(it.l, w.l) > 0.3f * (w.r - w.l) }) all.add(w)
                all.sortBy { it.l }
                val h = tall * zoom
                for ((a, b) in all.zipWithNext()) dash(strip, ((a.r - x0) * zoom).toInt(), ((b.l - x0) * zoom).toInt(), pad + half * zoom, h)?.let { (l, r) ->
                    val y = row.y + g.shiftAt(x0 + l / zoom)
                    out.add(com.nicedevelopments.vomblatt.model.OcrText("-", x0 + l / zoom, y - 1, x0 + r / zoom, y + 1))
                }
                strip.recycle()
            }
        } finally { client.close() }
        android.util.Log.d("VomBlatt", "Liedtext: ${found.sumOf { it.second.size }} Zeilen, ${out.count { it.text != "-" && it.text != com.nicedevelopments.vomblatt.model.PhotoLyrics.BAR }} Wörter nachgelesen, ${out.count { it.text == "-" }} Trennstriche, ${out.count { it.text == com.nicedevelopments.vomblatt.model.PhotoLyrics.BAR }} Taktstriche im Text")
        return out
    }

    /**
     * Durchgehende dünne Senkrechte (Taktstriche) zwischen den Zeilen [top] und [bottom] aus dem Streifen nehmen, höchstens [wide]
     * breit. Kein Buchstabe reicht über die ganze Höhe des Streifens. Die Lücke bekommt je Zeile den Grauwert der Nachbarn, damit
     * Buchstaben, durch die der Strich läuft, ganz bleiben. Ergebnis: ihre Lage.
     */
    private fun wipeBars(strip: android.graphics.Bitmap, top: Int, bottom: Int, wide: Int): List<Float> {
        val w = strip.width; val n = bottom - top
        if (n < 8 || bottom > strip.height || w < 20) return emptyList()
        val px = IntArray(w * n); strip.getPixels(px, 0, w, 0, top, w, n)
        val grey = IntArray(px.size) { val p = px[it]; ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)) / 3 }
        val sorted = grey.sortedArray()
        val paper = sorted[sorted.size * 3 / 4]; val ink = sorted[sorted.size / 500]
        if (paper - ink < 35) return emptyList()
        val limit = paper - (paper - ink) * 0.3f
        // leicht schräge Striche: je Zeile zählt auch der Nachbarpunkt
        val solid = BooleanArray(w) { x ->
            x in 2 until w - 2 && (0 until n).count { y -> grey[y * w + x] < limit || grey[y * w + x - 1] < limit || grey[y * w + x + 1] < limit } >= 0.96f * n
        }
        val found = ArrayList<Float>()
        var x = 0
        while (x < w) {
            if (!solid[x]) { x++; continue }
            val s = x
            while (x < w && solid[x]) x++
            if (x - s > wide.coerceAtLeast(5)) continue
            val l = (s - 2).coerceAtLeast(0); val r = (x + 1).coerceAtMost(w - 1)
            for (y in 0 until n) {
                val a = px[y * w + l]; val b = px[y * w + r]
                for (k in l + 1 until r) {
                    val f = (k - l).toFloat() / (r - l)
                    fun mix(sh: Int) = ((a shr sh and 255) * (1 - f) + (b shr sh and 255) * f).toInt() shl sh
                    px[y * w + k] = (255 shl 24) or mix(16) or mix(8) or mix(0)
                }
            }
            found.add((s + x) / 2f)
        }
        if (found.isNotEmpty()) strip.setPixels(px, 0, w, 0, top, w, n)
        return found
    }

    /** Eine Zeile der Seite waagrecht ausgerichtet (die Seite ist schräg oder gewölbt) und vergrößert, mit weißem Rand [pad]. */
    private fun straight(bmp: android.graphics.Bitmap, scale: Float, g: com.nicedevelopments.vomblatt.model.SystemGeom, mid: Float, half: Float, x0: Float, x1: Float, zoom: Float, pad: Float, rise: (Float) -> Float = { 0f }): android.graphics.Bitmap {
        val strip = android.graphics.Bitmap.createBitmap(((x1 - x0) * zoom).toInt() + 1, (2 * half * zoom + 2 * pad).toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(strip)
        c.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        var x = x0
        while (x < x1) {
            val e = minOf(x + 2 * g.ls, x1)
            val y = mid + rise((x + e) / 2) + g.shiftAt((x + e) / 2)
            c.save()
            c.clipRect((x - x0) * zoom, pad, (e - x0) * zoom, pad + 2 * half * zoom)
            c.translate(-x0 * zoom, pad - (y - half) * zoom); c.scale(zoom * scale, zoom * scale)
            c.drawBitmap(bmp, 0f, 0f, paint)
            c.restore()
            x = e
        }
        return strip
    }

    private val MAYBE_CHORD = Regex("""^[\[(|]?[A-HLR8]\S{0,14}$""")

    /** Bei allem, was ein Akkordsymbol sein kann, im Bild nachsehen, was hinter dem Buchstaben steht – die Texterkennung kennt kein ♭. */
    fun looks(bmp: android.graphics.Bitmap, scale: Float, lines: List<com.nicedevelopments.vomblatt.model.OcrText>, eye: com.nicedevelopments.vomblatt.model.ChordEye): List<com.nicedevelopments.vomblatt.model.OcrText> {
        fun see(w: com.nicedevelopments.vomblatt.model.OcrText): com.nicedevelopments.vomblatt.model.OcrText =
            if (w.words.isNotEmpty()) w.copy(words = com.nicedevelopments.vomblatt.model.PhotoMarks.joined(w.words).flatMap { com.nicedevelopments.vomblatt.model.PhotoMarks.parted(it) }.map { see(it) }) else if (w.checked || !MAYBE_CHORD.matches(w.text.trim())) w else w.copy(look = lookAt(bmp, scale, w, eye))
        return lines.map { see(it) }
    }

    /** Grauwerte des Bilds für [com.nicedevelopments.vomblatt.model.Frames]. */
    fun gray(bmp: android.graphics.Bitmap) = com.nicedevelopments.vomblatt.model.Frames.Gray(bmp.width, bmp.height) { x, y, n, m ->
        val px = IntArray(n * m); bmp.getPixels(px, 0, n, x, y, n, m)
        IntArray(px.size) { val p = px[it]; ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114 + 500) / 1000 }
    }

    private fun lookAt(bmp: android.graphics.Bitmap, scale: Float, w: com.nicedevelopments.vomblatt.model.OcrText, eye: com.nicedevelopments.vomblatt.model.ChordEye): com.nicedevelopments.vomblatt.model.ChordLook? {
        fun look(l: Float, r: Float, slash: Boolean) = eye.look(bmp.width, bmp.height, l / scale, w.t / scale, r / scale, w.b / scale, slash) { x, y, n, m ->
            val px = IntArray(n * m); bmp.getPixels(px, 0, n, x, y, n, m)
            IntArray(px.size) { val p = px[it]; ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114 + 500) / 1000 }
        }
        val root = look(w.l, w.r, false) ?: return null
        return w.bassL?.let { root.copy(bass = look(it, w.r, true)) } ?: root
    }

    /**
     * Akkordzeilen nachlesen: Einzelne Buchstaben mit viel Platz ringsum übersieht die Texterkennung gern. Hat die Seite
     * Akkordsymbole, werden die Zeichen auf ihrer Höhe ausgeschnitten, eng nebeneinander gesetzt und noch einmal gelesen.
     * Ergebnis: nur Akkorde an Stellen, an denen in [lines] noch keiner steht.
     */
    fun chords(bmp: android.graphics.Bitmap, scale: Float, systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>, lines: List<com.nicedevelopments.vomblatt.model.OcrText>, eye: com.nicedevelopments.vomblatt.model.ChordEye? = null): List<com.nicedevelopments.vomblatt.model.OcrText> {
        val words = lines.filter { !it.checked }.flatMap { it.words.ifEmpty { listOf(it) } }
        fun chord(t: com.nicedevelopments.vomblatt.model.OcrText) = com.nicedevelopments.vomblatt.model.PhotoMarks.chordOf(t)
        val sung = com.nicedevelopments.vomblatt.model.PhotoLyrics.lines(lines, systems).flatMap { (_, rows) -> rows.flatMap { it.words } }
        // Höhe der Akkordzeile über dem System in Linienabständen; ohne eigenen Akkord gilt die der übrigen Systeme
        val own = systems.map { g ->
            words.filter { w -> chord(w) != null && sung.none { it === w } && w.cx in g.left - 2 * g.ls..g.right + 2 * g.ls }
                .map { w -> Triple((g.top0 + g.shiftAt(w.cx) - w.cy) / g.ls, w.b - w.t, w.cx) }.filter { it.first in 1f..6.5f }
        }
        val every = own.flatten()
        if (every.size < 2) return emptyList()
        fun middle(l: List<Float>) = l.sorted()[l.size / 2]
        val usual = middle(every.map { it.first }); val tall = middle(every.map { it.second })
        val out = ArrayList<com.nicedevelopments.vomblatt.model.OcrText>()
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            systems.forEachIndexed { i, g ->
                val high0 = if (own[i].isEmpty()) usual else middle(own[i].map { it.first })
                val mid = g.top0 - high0 * g.ls
                // auf gewölbten Seiten läuft die Akkordzeile nicht gleichlaufend mit den Notenlinien
                val line = com.nicedevelopments.vomblatt.model.PhotoMarks.slant(own[i].map { it.third to it.first }, g.ls)
                val x0 = (g.left - g.ls).coerceAtLeast(0f); val x1 = minOf(g.right + g.ls, bmp.width * scale)
                val half = 0.95f * tall
                if (x1 - x0 < 4 * g.ls || half < 2) return@forEachIndexed
                // Ob die Texterkennung einen einzelnen Buchstaben sieht, hängt am Drumherum: einige Versuche mit anderem Abstand bzw. ohne Schräge
                val tries = listOf(0.9f to line, 1.6f to line, 0.5f to line, 0.9f to null).distinct()
                val zoom = minOf(40f / (tall / scale), 4000f / ((x1 - x0) / scale)).coerceAtLeast(1f) / scale
                val h = tall * zoom
                var strip: android.graphics.Bitmap? = null; var grey = IntArray(0); var paper = 0; var limit = 0f; var spans = ArrayList<IntArray>(); var at0: ((Float) -> Float)? = null
                for ((space, along) in tries) {
                    fun rise(x: Float) = if (along == null) 0f else (high0 - along(x)).coerceIn(-2.5f, 2.5f) * g.ls
                    if (strip == null || at0 !== along) {
                        strip?.recycle()
                        strip = straight(bmp, scale, g, mid, half, x0, x1, zoom, 0f, ::rise); at0 = along
                        val px = IntArray(strip.width * strip.height); strip.getPixels(px, 0, strip.width, 0, 0, strip.width, strip.height)
                        grey = IntArray(px.size) { val p = px[it]; ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)) / 3 }
                        val count = IntArray(256); for (v in grey) count[v]++
                        fun rank(k: Int): Int { var left = k; for (v in 0..255) { left -= count[v]; if (left < 0) return v }; return 255 }
                        paper = rank(grey.size * 3 / 4); limit = paper - (paper - rank(grey.size / 500)) * 0.45f
                        // zusammenhängende Zeichen: Spalten mit Tinte, Lücken bis zur halben Schrifthöhe gehören dazu
                        val ink = BooleanArray(strip.width)
                        for (k in grey.indices) if (grey[k] < limit) ink[k % strip.width] = true
                        spans = ArrayList()
                        for (x in ink.indices) if (ink[x]) { if (spans.isNotEmpty() && x - spans.last()[1] <= 0.5f * h) spans.last()[1] = x else spans.add(intArrayOf(x, x)) }
                    }
                    val w = strip.width; val n = strip.height
                    fun box(s: IntArray, text: String): com.nicedevelopments.vomblatt.model.OcrText {
                        val l = x0 + s[0] / zoom; val r = x0 + s[1] / zoom; val y = mid + rise((l + r) / 2) + g.shiftAt((l + r) / 2)
                        return com.nicedevelopments.vomblatt.model.OcrText(text, l, y - tall / 2, r, y + tall / 2)
                    }
                    val fresh = spans.filter { s ->
                        val high = (0 until n).count { y -> (s[0]..s[1]).any { grey[y * w + it] < limit } }
                        val b = box(s, "")
                        high in (0.5f * h).toInt()..(1.5f * h).toInt() && s[1] - s[0] in (0.25f * h).toInt()..(6 * h).toInt() &&
                            (words + out).none { t -> chord(t) != null && t.l < b.r && t.r > b.l && kotlin.math.abs(t.cy - b.cy + g.shiftAt(b.cx) - g.shiftAt(t.cx)) < g.ls }
                    }
                    // weitere Versuche nur, wenn da wirklich ein Akkordbuchstabe zu stehen scheint
                    val worth = along === line && space == 0.9f || eye != null && fresh.any { s -> (lookAt(bmp, scale, box(s, ""), eye)?.sure ?: 0f) > 0.98f }
                    if (paper - limit > 15 && fresh.isNotEmpty() && worth) {
                        // einzelne Zeichen auswerten: „C F C“ liest die Texterkennung gern als ein Wort;
                        // schon gelesene Akkorde kommen als Nachbarn mit in die Reihe – dann erkennt die Texterkennung Schrift
                        val gap = (space * h).toInt(); val rim = 20
                        val row = android.graphics.Bitmap.createBitmap(spans.sumOf { it[1] - it[0] + 1 + gap } + 2 * rim, n + 2 * rim, android.graphics.Bitmap.Config.ARGB_8888)
                        val c = android.graphics.Canvas(row); c.drawColor(android.graphics.Color.rgb(paper, paper, paper))
                        var at = rim
                        val place = spans.map { (a, b) -> c.drawBitmap(strip, android.graphics.Rect(a, 0, b + 1, n), android.graphics.Rect(at, rim, at + b - a + 1, rim + n), null); at.also { at += b - a + 1 + gap } }
                        val read = Tasks.await(client.process(InputImage.fromBitmap(row, 0))).textBlocks.flatMap { it.lines }.flatMap { it.elements }.flatMap { it.symbols }
                        for (s in fresh) {
                            val p = place[spans.indexOf(s)]
                            val signs = read.filter { e -> e.boundingBox?.exactCenterX()?.let { it >= p && it <= p + s[1] - s[0] } == true }.sortedBy { it.boundingBox!!.left }
                            val w1 = box(s, signs.joinToString("") { it.text }).copy(bassL = bassLeft(signs)?.let { x0 + (s[0] + it - p) / zoom })
                            val seen = if (eye == null || w1.text.isEmpty()) w1 else w1.copy(look = lookAt(bmp, scale, w1, eye))
                            if (chord(seen) != null) out.add(seen)
                        }
                        row.recycle()
                    }
                    if (fresh.isEmpty() || !worth) break
                }
                strip?.recycle()
            }
        } finally { client.close() }
        android.util.Log.d("VomBlatt", "Akkorde: ${every.size} gelesen, nachgelesen ${out.map { "${it.text}@${it.cx.toInt()},${it.cy.toInt()}" }}")
        return out
    }

    /** Trennstrich zwischen zwei Wörtern: kurzer, flacher, frei stehender Strich auf halber Schrifthöhe ([mid] ± , [h] = Zeilenhöhe). */
    private fun dash(bmp: android.graphics.Bitmap, from: Int, to: Int, mid: Float, h: Float): Pair<Int, Int>? {
        val l = from.coerceIn(0, bmp.width - 1); val r = to.coerceIn(0, bmp.width)
        val t = (mid - 0.6f * h).toInt().coerceIn(0, bmp.height - 1); val b = (mid + 0.6f * h).toInt().coerceIn(t + 1, bmp.height)
        val w = r - l; val n = b - t
        if (w < 0.25f * h) return null
        val px = IntArray(w * n); bmp.getPixels(px, 0, w, l, t, w, n)
        val grey = IntArray(px.size) { val p = px[it]; ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)) / 3 }
        val sorted = grey.sortedArray()
        val paper = sorted[sorted.size * 3 / 4]
        val ink = sorted[0]
        if (paper - ink < 35) return null
        val limit = paper - (paper - ink) * 0.45f
        var x = 0
        while (x < w) {
            fun rows(cx: Int) = (0 until n).filter { grey[it * w + cx] < limit }
            if (rows(x).isEmpty()) { x++; continue }
            val s = x
            var top = n; var bottom = 0
            while (x < w) { val q = rows(x); if (q.isEmpty()) break; top = minOf(top, q.first()); bottom = maxOf(bottom, q.last()); x++ }
            val wide = x - s; val high = bottom - top + 1
            val at = t + (top + bottom) / 2f - mid
            // Rand des Ausschnitts berührt: Teil eines Buchstabens
            if (wide in (0.16f * h).toInt()..(1.1f * h).toInt() && high <= 0.3f * h && wide >= 1.3f * high && at in -0.25f * h..0.35f * h && s > 0 && x < w) return l + s to l + x
        }
        return null
    }

    /** Nur zur Fehlersuche: hier wird die zusammengesetzte Ziffernreihe abgelegt. */
    var debugDir: java.io.File? = null

    /**
     * Ein Fingersatz-Kandidat aus der Bildanalyse (vomblatt_digits.py), Rahmen im Bild [bmp] von [readDigits]:
     * [digit] sicher gelesene Ziffer oder 0, [best] ähnlichste Ziffer 1–5, [score] Ähnlichkeit, [margin] Vorsprung
     * vor dem besten Nicht-Kandidaten (Buchstabe, Strich, andere Ziffer).
     */
    class DigitCandidate(val box: FloatArray, val digit: Int, val best: Int, val score: Float, val margin: Float, val sizeOk: Boolean = true)

    /**
     * Gedruckte Fingersätze endgültig lesen. Zwei unabhängige Leser: der Vorlagen-Abgleich der Bildanalyse und
     * die Texterkennung (jede Ziffer als Wort „0Z0“ zwischen gezeichneten Nullen, zwei Größen).
     * Eine Ziffer zählt nur, wenn
     *  – beide dasselbe lesen, oder
     *  – die Texterkennung nichts liest und der Vorlagen-Abgleich sehr eindeutig ist („1“ strenger: Striche ähneln ihr).
     * Widersprechen sie sich, bleibt die Stelle „?“ (kein Fingersatz, aber auch keine Zeichnung, keine Verzierung).
     */
    fun readDigits(bmp: android.graphics.Bitmap, cands: List<DigitCandidate>): List<com.nicedevelopments.vomblatt.model.OcrText> {
        if (cands.isEmpty()) return emptyList()
        val boxes = cands.map { it.box }
        val a = readDigitsPass(bmp, boxes, 48)
        val b = readDigitsPass(bmp, boxes, 66)
        val out = ArrayList<com.nicedevelopments.vomblatt.model.OcrText>()
        var agree = 0; var alone = 0; var conflict = 0
        for ((k, c) in cands.withIndex()) {
            val ra = a[k]; val rb = b[k]
            // Texterkennung: null = nichts gelesen, -1 = die beiden Größen widersprechen sich
            val mk: Int? = when {
                ra == null -> rb
                rb == null -> ra
                ra == rb -> ra
                else -> -1
            }
            val strongAlone = c.digit > 0 && c.margin >= (if (c.digit == 1) 0.1f else 0.04f)
            val digit = when {
                // eine „1“ ähnelt jedem Strich: dort muss auch der Vorlagen-Abgleich sie vorn sehen
                mk != null && mk > 0 && mk == c.best && c.sizeOk && c.score >= 0.8f && c.margin > (if (mk == 1) 0f else -0.08f) -> { agree++; mk }
                mk == null && strongAlone -> { alone++; c.digit }
                else -> { if (mk != null) conflict++; 0 }
            }
            val bx = c.box
            if (digit > 0) out.add(com.nicedevelopments.vomblatt.model.OcrText(digit.toString(), bx[0], bx[1], bx[2], bx[3], checked = true))
            else if (c.score >= 0.75f || mk != null) out.add(com.nicedevelopments.vomblatt.model.OcrText("?", bx[0], bx[1], bx[2], bx[3], checked = true))
        }
        android.util.Log.d("VomBlatt", "Fingersätze: ${cands.size} Kandidaten, $agree übereinstimmend, $alone eindeutig, $conflict Widersprüche")
        return out
    }

    /** Texterkennung der Kandidaten: Index → gelesene Ziffer 1–5 (nur, was genau als „0Z0“ gelesen wurde). */
    private fun readDigitsPass(bmp: android.graphics.Bitmap, boxes: List<FloatArray>, h: Int): Map<Int, Int> {
        // Jeder Ausschnitt wird zu einem eigenen „Wort“ 0[Ziffer]0: mit Ziffern-Kontext liest die Texterkennung
        // eine Zahl statt eines einzelnen, unsicheren Zeichens. Gilt nur, wenn genau 0, 1–5, 0 herauskommt.
        val gap = 70; val inner = 5; val rowH = h + 44; val perRow = 12
        val rows = (boxes.size + perRow - 1) / perRow
        val zeroPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            color = android.graphics.Color.BLACK
        }
        run { // Größe der Kontext-Null an die Ziffernhöhe angleichen
            zeroPaint.textSize = 100f
            val r = android.graphics.Rect(); zeroPaint.getTextBounds("0", 0, 1, r)
            zeroPaint.textSize = 100f * (h * 0.72f) / r.height()
        }
        val zr = android.graphics.Rect(); zeroPaint.getTextBounds("0", 0, 1, zr)
        val zw = zr.width()
        class Slot(val x0: Int, val x1: Int, val row: Int)
        val slots = ArrayList<Slot>()
        var maxW = 0
        val crops = boxes.mapIndexed { i, bx ->
            val padY = (bx[3] - bx[1]) * 0.12f; val padX = (bx[2] - bx[0]) * 0.15f + padY
            val l = (bx[0] - padX).toInt().coerceIn(0, bmp.width - 1); val t = (bx[1] - padY).toInt().coerceIn(0, bmp.height - 1)
            val r = (bx[2] + padX).toInt().coerceIn(l + 1, bmp.width); val bt = (bx[3] + padY).toInt().coerceIn(t + 1, bmp.height)
            val w = ((r - l) * h.toFloat() / (bt - t)).toInt().coerceIn(8, 120)
            Triple(i, android.graphics.Rect(l, t, r, bt), w)
        }
        var x = gap; var row = 0
        for ((i, _, w) in crops) {
            if (i > 0 && i % perRow == 0) { maxW = maxOf(maxW, x); x = gap; row++ }
            val wordW = zw + inner + w + inner + zw
            slots.add(Slot(x, x + wordW, row)); x += wordW + gap
        }
        maxW = maxOf(maxW, x)
        val strip = android.graphics.Bitmap.createBitmap(maxW, rows * rowH + 24, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(strip)
        cv.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        for ((k, c) in crops.withIndex()) {
            val sl = slots[k]
            val top = 24 + sl.row * rowH
            // Kontrast je Ausschnitt strecken: Papier weiß, Ziffer schwarz
            val rc = c.second
            val px = IntArray(rc.width() * rc.height())
            bmp.getPixels(px, 0, rc.width(), rc.left, rc.top, rc.width(), rc.height())
            val lum = px.map { ((it shr 16 and 255) * 299 + (it shr 8 and 255) * 587 + (it and 255) * 114) / 1000 }.sorted()
            val lo = lum[(lum.size * 0.03f).toInt()].toFloat(); val hi = lum[(lum.size * 0.7f).toInt()].toFloat()
            val k2 = 255f / (hi - lo).coerceAtLeast(20f)
            paint.colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                0.299f * k2, 0.587f * k2, 0.114f * k2, 0f, -lo * k2,
                0.299f * k2, 0.587f * k2, 0.114f * k2, 0f, -lo * k2,
                0.299f * k2, 0.587f * k2, 0.114f * k2, 0f, -lo * k2,
                0f, 0f, 0f, 1f, 0f,
            ))
            val base = top + h * 0.86f
            cv.drawText("0", sl.x0.toFloat() - zr.left, base, zeroPaint)
            val cx0 = sl.x0 + zw + inner
            cv.drawBitmap(bmp, rc, android.graphics.Rect(cx0, top, cx0 + c.third, top + h), paint)
            cv.drawText("0", (cx0 + c.third + inner).toFloat() - zr.left, base, zeroPaint)
        }
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        if (debugDir != null) runCatching { java.io.File(debugDir, "digits_strip_$h.png").outputStream().use { strip.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        try {
            val res = Tasks.await(client.process(InputImage.fromBitmap(strip, 0)))
            val out = HashMap<Int, Int>()
            val pattern = Regex("""^0([1-5])0$""")
            for (e in res.textBlocks.flatMap { it.lines }.flatMap { it.elements }) {
                val eb = e.boundingBox ?: continue
                val digit = pattern.matchEntire(e.text.replace('O', '0').replace('o', '0'))?.groupValues?.get(1) ?: continue
                val row = ((eb.exactCenterY() - 24) / rowH).toInt()
                val k = slots.indices.firstOrNull { slots[it].row == row && eb.exactCenterX() in slots[it].x0.toFloat()..slots[it].x1.toFloat() } ?: continue
                if (k !in out) out[k] = digit.toInt()
            }
            return out
        } finally { client.close(); strip.recycle() }
    }

    private fun com.nicedevelopments.vomblatt.model.OcrText.shift(dx: Float, dy: Float, scale: Float): com.nicedevelopments.vomblatt.model.OcrText =
        copy(l = (l + dx) * scale, t = (t + dy) * scale, r = (r + dx) * scale, b = (b + dy) * scale, words = words.map { it.shift(dx, dy, scale) }, bassL = bassL?.let { (it + dx) * scale })

    private fun overlap(a: com.nicedevelopments.vomblatt.model.OcrText, b: com.nicedevelopments.vomblatt.model.OcrText): Float {
        val w = minOf(a.r, b.r) - maxOf(a.l, b.l); val h = minOf(a.b, b.b) - maxOf(a.t, b.t)
        if (w <= 0 || h <= 0) return 0f
        return w * h / minOf((a.r - a.l) * (a.b - a.t), (b.r - b.l) * (b.b - b.t)).coerceAtLeast(1f)
    }

    /** Linker Rand des Buchstabens hinter dem Schrägstrich („Gm/B“). */
    private fun bassLeft(symbols: List<Text.Symbol>): Int? =
        symbols.indexOfFirst { it.text == "/" }.takeIf { it > 0 }?.let { symbols.getOrNull(it + 1)?.boundingBox?.left }

    private fun toOcr(lines: List<Text.Line>, scale: Float) = lines.mapNotNull { l ->
        val b = l.boundingBox ?: return@mapNotNull null
        com.nicedevelopments.vomblatt.model.OcrText(
            l.text, b.left * scale, b.top * scale, b.right * scale, b.bottom * scale,
            l.elements.mapNotNull { e ->
                val eb = e.boundingBox ?: return@mapNotNull null
                com.nicedevelopments.vomblatt.model.OcrText(
                    e.text, eb.left * scale, eb.top * scale, eb.right * scale, eb.bottom * scale, bassL = bassLeft(e.symbols)?.let { it * scale },
                )
            },
        )
    }

    /** [firstStaffTop]: Oberkante der ersten Notenzeile in Fotopixeln (aus der Erkennung). */
    /** [ls]: Linienabstand der ersten Notenzeile (Text knapp darüber ist eher Akkord/Notiz als Titel). */
    fun read(sheet: Sheet, firstStaffTop: Float?, ls: Float? = null, pageX: ClosedFloatingPointRange<Float>? = null): Head? = runCatching {
        val bmp = sheet.bmp
        val limit = firstStaffTop ?: (bmp.height * 0.3f)
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val normal = sheet.text
            // Titel stehen oft hell auf dunklem Balken – den Kopfbereich zusätzlich invertiert lesen.
            val head = limit.toInt().coerceIn(1, bmp.height)
            val inverted = android.graphics.Bitmap.createBitmap(bmp.width, head, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(inverted).drawBitmap(bmp, 0f, 0f, android.graphics.Paint().apply {
                colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                ))
            })
            val inv = Tasks.await(client.process(InputImage.fromBitmap(inverted, 0))).textBlocks.flatMap { it.lines }
            val title = pick(normal, inv, limit, bmp.width, ls ?: (bmp.height / 300f), pageX)
            // Tempo steht knapp über der ersten Zeile („♩ = 120“, „M.M. ♩ = 112–160“)
            // Auf der ganzen Seite ist kleine Schrift für ML Kit oft zu klein (Bohemian Rhapsody: „♩ = 72“ fehlte) –
            // den Kopfbereich deshalb zusätzlich für sich lesen
            val headBmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, (limit + bmp.height * 0.02f).toInt().coerceIn(1, bmp.height))
            val headLines = runCatching { Tasks.await(client.process(InputImage.fromBitmap(headBmp, 0))).textBlocks.flatMap { it.lines } }
                .getOrDefault(emptyList())
            headBmp.recycle()
            val above = normal.filter { (it.boundingBox?.bottom ?: Int.MAX_VALUE) < limit + bmp.height * 0.02f } + headLines + inv
            android.util.Log.d("VomBlatt", "Kopftext: " + above.joinToString(" | ") { it.text })
            val tempo = above.firstNotNullOfOrNull { l -> tempoOf(l.text)?.let { l to it } }?.let { (l, n) ->
                // Notenwert vor dem „=“ im Bild ansehen (Halbe, punktiert …) – die App rechnet in Vierteln
                val beat = if (l in inv) null else 0.5f.takeIf { com.nicedevelopments.vomblatt.model.TempoNote.eighthByPair(l.text) } ?: runCatching { noteBeat(bmp, l) }.getOrNull()
                android.util.Log.d("VomBlatt", "Tempo: '${l.text}' → $n je ${beat ?: "?"} Viertel")
                if (beat != null && beat != 1f) Math.round(n * beat).coerceIn(20, 400) else n
            }
            inverted.recycle()
            val unit = ls ?: (bmp.height / 300f)
            Head(title?.text, tempo, (title?.box?.height() ?: 0) / unit, title?.let { (limit - it.box.bottom) / unit } ?: 0f)
        } finally { client.close() }
    }.onFailure { android.util.Log.w("VomBlatt", "Titel", it) }.getOrNull()

    /** Überschrift einer reinen Textseite (Strophen mit Akkorden): die oberste richtige Zeile – größer gesetzt ist sie dort oft nicht. */
    fun heading(sheet: Sheet): Head? {
        val lines = sheet.text.filter { it.boundingBox != null && abs(it.angle) < 45f && it.text.count(Char::isLetter) >= 3 }
        if (lines.size < 3) return null
        val usual = lines.map { it.boundingBox!!.height() }.sorted()[lines.size / 2]
        val top = lines.filter { l ->
            l.boundingBox!!.height() >= 0.8f * usual && l.boundingBox!!.bottom < 0.3f * sheet.bmp.height && plausible(l.text) &&
                l.text.trim().split(Regex("""\s+""")).any { it.count(Char::isLetter) >= 3 && com.nicedevelopments.vomblatt.model.PhotoMarks.chordOf(it) == null }
        }.minByOrNull { it.boundingBox!!.top } ?: return null
        return Head(top.text.trim(), null)
    }

    /** Notenwert des Symbols vor dem „=“ einer Tempozeile in Vierteln (null = nicht erkennbar). */
    private fun noteBeat(bmp: android.graphics.Bitmap, l: Text.Line): Float? = l.boundingBox?.let { noteBeat(bmp, l.text, it) }

    /** Tempoangaben auf der ganzen Seite: der Notenwert vor dem „=“ steht nur im Bild. */
    fun beats(bmp: android.graphics.Bitmap, lines: List<com.nicedevelopments.vomblatt.model.OcrText>): List<com.nicedevelopments.vomblatt.model.OcrText> = lines.map { l ->
        if (l.beat != null || com.nicedevelopments.vomblatt.model.PhotoMarks.metronome(l.text) == null) l
        else l.copy(beat = 0.5f.takeIf { com.nicedevelopments.vomblatt.model.TempoNote.eighthByPair(l.text) }
            ?: runCatching { noteBeat(bmp, l.text, android.graphics.Rect(l.l.toInt(), l.t.toInt(), l.r.toInt(), l.b.toInt())) }.getOrNull())
    }

    /** Notenwert (in Vierteln) des Zeichens in diesem Rahmen, null = kein Notenzeichen. */
    fun valueAt(bmp: android.graphics.Bitmap, l: Float, t: Float, r: Float, b: Float): Float? = runCatching {
        val h0 = b - t
        val x0 = (l - 0.15f * h0).toInt().coerceIn(0, bmp.width - 1); val x1 = (r + 0.45f * h0).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (t - 0.15f * h0).toInt().coerceIn(0, bmp.height - 1); val y1 = (b + 0.15f * h0).toInt().coerceIn(y0 + 1, bmp.height)
        val w = x1 - x0; val h = y1 - y0
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x0, y0, w, h)
        com.nicedevelopments.vomblatt.model.TempoNote.beatOf(IntArray(w * h) { i -> val c = px[i]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }, w, h, 0.55f * h0)
    }.getOrNull()

    private fun noteBeat(bmp: android.graphics.Bitmap, text: String, b: android.graphics.Rect): Float? {
        val eq = text.indexOf('=').takeIf { it >= 0 } ?: return null
        val bh = b.height().toFloat().coerceAtLeast(4f)
        val xEq = b.left + b.width() * eq / text.length.coerceAtLeast(1).toFloat()
        val x0 = (xEq - 2.2f * bh).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (xEq + 0.1f * bh).toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = (b.top - 0.6f * bh).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (b.bottom + 0.4f * bh).toInt().coerceIn(y0 + 1, bmp.height)
        val w = x1 - x0; val h = y1 - y0
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x0, y0, w, h)
        val gray = IntArray(w * h) { i -> val c = px[i]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        return com.nicedevelopments.vomblatt.model.TempoNote.beatOf(gray, w, h, 0.8f * bh)
    }

    private fun pick(normal: List<Text.Line>, inv: List<Text.Line>, limit: Float, width: Int, ls: Float, pageX: ClosedFloatingPointRange<Float>?): Found? {
        val all = normal + inv
        val lines = all.filter { l ->
            val b = l.boundingBox ?: return@filter false
            // nur über der Seite mit den Noten (nicht der Titel einer Nachbarseite)
            // und nie eine kopfstehend gelesene Zeile („Amazing Grace“ kam sonst als „ƏNIesuzeuy“)
            b.bottom < limit && abs(l.angle) < 45f && plausible(l.text) && (pageX == null || b.exactCenterX() in pageX)
        }
        for (l in all) android.util.Log.d(
            "VomBlatt", "Titel-Kandidat '${l.text}' h=${l.boundingBox?.height()} y=${l.boundingBox?.top} ${l.angle.toInt()}° " +
                (if (l in lines) "ok" else "verworfen")
        )
        if (lines.isEmpty()) return null
        // Größe zählt, mittig stehende Zeilen werden bevorzugt (Titel sind meist zentriert)
        fun base(l: Text.Line): Float {
            val b = l.boundingBox!!
            val mid = pageX?.let { (it.start + it.endInclusive) / 2 } ?: (width / 2f)
            val halfW = pageX?.let { (it.endInclusive - it.start) / 2 } ?: (width / 2f)
            val offCenter = (abs(b.exactCenterX() - mid) / halfW.coerceAtLeast(1f)).coerceAtMost(1.5f)
            return b.height() * (1.15f - 0.5f * offCenter)
        }
        fun score(l: Text.Line): Float {
            val bb = l.boundingBox!!
            // Knapp über der ersten Zeile stehen Akkorde, Tempo, Bleistiftnotizen – kein Titel
            val near = if (bb.bottom > limit - 7 * ls) 0.35f else 1f
            // Titel stehen oft hell auf dunklem Balken
            val banner = if (l in inv && l !in normal) 1.3f else 1f
            // Handschrift erkennt die Texterkennung meist unsicher
            val sure = runCatching { l.confidence }.getOrDefault(1f).let { if (it in 0f..0.55f) 0.5f else 1f }
            return base(l) * near * banner * sure
        }
        val biggest = lines.maxBy { score(it) }
        val h = biggest.boundingBox!!.height()
        // Weitere Teile in derselben Zeile und Größe (z. B. zweisprachige Titel) anhängen
        val row = lines.filter { l ->
            val b = l.boundingBox!!
            abs(b.centerY() - biggest.boundingBox!!.centerY()) < h * 0.6f && b.height() > h * 0.75f
        }.sortedBy { it.boundingBox!!.left }
        // Normaler und invertierter Durchgang finden dieselbe Zeile oft beide – nur einmal nehmen.
        val unique = mutableListOf<Text.Line>()
        for (l in row) {
            val b = l.boundingBox!!
            val dup = unique.any { u ->
                val ub = u.boundingBox!!
                u.text.trim().equals(l.text.trim(), ignoreCase = true) ||
                    android.graphics.Rect(ub).let { it.intersect(b) && it.width() * it.height() > 0.5f * minOf(ub.width() * ub.height(), b.width() * b.height()) }
            }
            if (!dup) unique.add(l)
        }
        val title = unique.joinToString("  ") { l ->
            // knapp über den Noten: Akkordsymbole sind kein Teil des Titels („Jyetey F“)
            val near = l.boundingBox!!.bottom > limit - 7 * ls
            if (!near) l.text.trim()
            else l.text.trim().split(Regex("""\s+""")).filter { com.nicedevelopments.vomblatt.model.PhotoMarks.chordOf(it) == null }.joinToString(" ")
        }
            .replace(Regex("""^\s*\d{1,3}\s*[.)]\s*"""), "") // „9. …“ – Übungsnummer
            .trim()
        return title.takeIf { it.count(Char::isLetter) >= 3 }?.let { Found(it, biggest.boundingBox!!) }
    }

    private val TEMPO = Regex("=\\s*(?:${com.nicedevelopments.vomblatt.model.PhotoMarks.ABOUT})?(\\d{1,3})(?:\\s*[-–—]\\s*(\\d{2,3}))?", RegexOption.IGNORE_CASE)

    /** Metronomzahl aus einer Tempoangabe; bei einer Spanne die untere (Übetempo). */
    fun tempoOf(text: String): Int? {
        val m = TEMPO.find(text) ?: return null
        var a = m.groupValues[1].toInt()
        val b = m.groupValues[2].toIntOrNull()
        // Texterkennung verliert gern die führende 1: „=12-160“ war „112–160“
        if (a < 30 && b != null && "1$a".toInt() in 30..b) a = "1$a".toInt()
        return when {
            a in 30..260 -> a
            b != null && b in 30..260 -> b
            else -> null
        }
    }

    private val DATE = Regex("""\d{1,2}\s*\.\s*\d{1,2}\s*\.\s*\d{0,4}""")

    private fun plausible(s: String): Boolean {
        val t = s.trim()
        if (t.length < 3) return false
        val letters = t.count(Char::isLetter)
        val digits = t.count(Char::isDigit)
        if (letters < 3) return false
        if (digits > letters) return false                   // Seitenzahlen, Datum, „100“
        if ('=' in t || t.contains("M.M", ignoreCase = true)) return false // Tempoangaben
        // Beschriftungen von Klaviaturen und Tonleitern: „G|A H c d e f“, „c'd'e'“
        if ('|' in t || t.count { it == '\'' || it == '’' } >= 2) return false
        if (t.split(' ').any { it.length > 18 }) return false
        if (DATE.containsMatchIn(t) && letters < 6) return false
        return true
    }
}
