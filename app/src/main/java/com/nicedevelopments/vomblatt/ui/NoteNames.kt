package com.nicedevelopments.vomblatt.ui

import android.content.Context
import android.graphics.Bitmap
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.engrave.freeSpot
import com.nicedevelopments.vomblatt.engrave.nameable
import com.nicedevelopments.vomblatt.model.Pitch
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.SystemGeom
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Notennamen über den Noten (31.12.2026): gratis, anfangs aus. Es gilt der gedruckte Ton, nicht der klingende. */
object NoteNames {
    private fun prefs(c: Context) = c.getSharedPreferences("app", Context.MODE_PRIVATE)
    private fun lang(c: Context) = c.getString(R.string.ui_language)

    fun on(c: Context): Boolean = prefs(c).getBoolean("noteNames", false)
    fun syllables(c: Context): Boolean = prefs(c).getBoolean("noteSyllables", MusicNames.usesSyllables(lang(c)))
    fun set(c: Context, on: Boolean, syllables: Boolean = syllables(c)) = prefs(c).edit().putBoolean("noteNames", on).putBoolean("noteSyllables", syllables).apply()

    /** Schreibweise der Namen, null = ausgeschaltet. */
    fun of(c: Context): ((Pitch) -> String)? {
        if (!on(c)) return null
        val l = lang(c); val s = syllables(c)
        return { MusicNames.above(it, l, s) }
    }

    /** „C D E“ bzw. „Do Re Mi“ in der Schrift des Landes. */
    fun sample(c: Context, syllables: Boolean): String = (0..2).joinToString(" ") { MusicNames.above(Pitch(it, 4, 0), lang(c), syllables) }
}

/** Ein Name im Foto: Mitte und Grundlinie in Fotokoordinaten, Schriftgröße ebenso. */
class PhotoName(val chordId: Long, val text: String, val x: Float, val y: Float, val size: Float)

/**
 * Notennamen im Foto: je Notenanfang ein Stapel über den Noten, bei der linken Hand darunter – an der nächsten Stelle, an der das
 * Papier frei ist. Ist in der Nähe nichts frei, steht er dort, wo am wenigsten Druck liegt.
 * [k]: Bildpunkte von [photo] je Fotokoordinate; [width]: Breite eines Texts bei Schriftgröße 1.
 */
fun photoNames(score: Score, systems: List<SystemGeom>, photo: Bitmap, k: Float, nameOf: (Pitch) -> String, width: (String) -> Float): List<PhotoName> {
    val out = ArrayList<PhotoName>()
    val low = score.below?.staff
    class Stack(val staff: Int, val x: Float, val top: Float, val bottom: Float, val names: List<Pair<Long, String>>)
    val rows = HashMap<SystemGeom, ArrayList<Stack>>()
    // [Score.written] trägt die gedruckten Tonhöhen, die Lage im Foto bleibt dieselbe
    for (m in score.written.measures) {
        val place = apart(m.chords.filter { !it.isRest }.groupBy { it.staff to it.start }
            .mapNotNull { (at, cs) -> cs.flatMap { it.notes }.mapNotNull { it.imgX }.ifEmpty { null }?.let { at to it.average().toFloat() } }.toMap())
        for ((at, cs) in m.chords.filter { !it.isRest }.groupBy { it.staff to it.start }) {
            val ns = cs.flatMap { c -> c.notes.filter { it.nameable && it.imgX != null && it.imgY != null }.map { c.id to it } }
                .distinctBy { it.second.pitch }.sortedByDescending { it.second.pitch.diatonic * 10 + it.second.pitch.alter }
            if (ns.isEmpty()) continue
            val y = ns.map { it.second.imgY!! }.average().toFloat()
            val g = systems.filter { it.ls > 0f }.minByOrNull { if (y in it.top0..it.bot1) 0f else min(abs(y - it.top0), abs(y - it.bot1)) } ?: continue
            rows.getOrPut(g) { ArrayList() }.add(Stack(at.first, place[at] ?: ns.map { it.second.imgX!! }.average().toFloat(), ns.minOf { it.second.imgY!! }, ns.maxOf { it.second.imgY!! }, ns.map { it.first to nameOf(it.second.pitch) }))
        }
    }
    for ((g, stacks) in rows) {
        val ls = g.ls
        val ink = Ink.of(photo, k, stacks.minOf { it.top } - 9 * ls, stacks.maxOf { it.bottom } + 9 * ls, ls) ?: continue
        val size = ls * 1.5f; val line = size * 0.98f
        val taken = ArrayList<FloatArray>()
        for (s in stacks.sortedBy { it.x }) {
            val under = s.staff == 1 || s.staff == low
            val w = s.names.maxOf { width(it.second) } * size; val h = line * s.names.size
            val l = s.x - w / 2; val r = s.x + w / 2
            // die Notenlinien gehören nie überschrieben: außerhalb des eigenen Systems beginnen
            val edge = when { s.staff == 0 -> g.top0 + g.shiftAt(s.x); under && s.staff == 1 -> g.bot1 + g.shiftAt(s.x); else -> if (under) s.bottom else s.top }
            val from = if (under) max(s.bottom + ls * 0.7f, edge + ls * 0.3f) else min(s.top - ls * 0.7f, edge - ls * 0.3f)
            var best = Float.NaN; var bestInk = Float.MAX_VALUE
            for (i in 0..24) {
                val y = freeSpot(taken, l - ls * 0.12f, r + ls * 0.12f, h, from + (if (under) 1 else -1) * i * ls * 0.25f, under, ls * 0.1f)
                val dark = ink.share(l - ls * 0.1f, y, r + ls * 0.1f, y + h) + i * 0.0015f
                if (dark < bestInk) { bestInk = dark; best = y }
                if (dark - i * 0.0015f < 0.01f) break
            }
            taken.add(floatArrayOf(l, best, r, best + h))
            s.names.forEachIndexed { j, (id, t) -> out.add(PhotoName(id, t, s.x, best + line * j + size * 0.82f, size)) }
        }
    }
    return out
}

/**
 * Fotostellen (x) der Einsätze eines Takts, Schlüssel (System, Beginn). Vor 0.1.10 lagen manchmal zwei Einsätze auf demselben Notenkopf; ihre Namen stünden
 * übereinander und die Nachbarnote hätte keinen. Der falsche von beiden rückt dorthin, wo die andere Hand denselben Einsatz hat, sonst nach der Zeit zwischen seine Nachbarn.
 */
internal fun apart(at: Map<Pair<Int, Int>, Float>): Map<Pair<Int, Int>, Float> {
    val out = HashMap(at)
    for (staff in at.keys.map { it.first }.distinct()) {
        val t = at.keys.filter { it.first == staff }.map { it.second }.sorted()
        fun x(i: Int) = out.getValue(staff to t[i])
        for (i in 0 until t.size - 1) {
            if (abs(x(i + 1) - x(i)) >= 1f) continue
            // wohin jeder der beiden gehörte, wenn er der falsche wäre
            fun want(j: Int): Float? = at.entries.firstOrNull { it.key.first != staff && it.key.second == t[j] }?.value
                ?: if (j - 1 < 0 || j + 1 > t.lastIndex) null else x(j - 1) + (x(j + 1) - x(j - 1)) * (t[j] - t[j - 1]) / (t[j + 1] - t[j - 1])
            val first = want(i); val second = want(i + 1)
            val dFirst = first?.let { x(i) - it } ?: 0f; val dSecond = second?.let { it - x(i + 1) } ?: 0f
            if (dFirst > 1f && dFirst >= dSecond) out[staff to t[i]] = first!! else if (dSecond > 1f) out[staff to t[i + 1]] = second!!
        }
    }
    return out
}

/** Wo im Streifen einer Notenzeile Druck liegt (Summenbild, dunkler als das Papier ringsum). */
private class Ink(private val w: Int, private val h: Int, private val f: Float, private val y0: Float, private val sum: IntArray) {
    /** Anteil dunkler Punkte im Rechteck (Fotokoordinaten); außerhalb des Blatts zählt als voll. */
    fun share(l: Float, t: Float, r: Float, b: Float): Float {
        val x1 = (l * f).toInt(); val x2 = (r * f).toInt() + 1; val a = ((t - y0) * f).toInt(); val c = ((b - y0) * f).toInt() + 1
        if (x1 < 0 || a < 0 || x2 > w || c > h) return 1f
        val n = w + 1
        return (sum[c * n + x2] - sum[a * n + x2] - sum[c * n + x1] + sum[a * n + x1]).toFloat() / ((x2 - x1) * (c - a))
    }

    companion object {
        fun of(photo: Bitmap, k: Float, top: Float, bottom: Float, ls: Float): Ink? {
            val a = (top * k).toInt().coerceIn(0, photo.height - 1); val b = (bottom * k).toInt().coerceIn(a + 1, photo.height)
            // etwa sechs Bildpunkte je Linienabstand genügen
            val z = min(1f, 6f / (ls * k))
            val w = (photo.width * z).toInt().coerceAtLeast(1); val h = ((b - a) * z).toInt().coerceAtLeast(1)
            val strip = Bitmap.createBitmap(photo, 0, a, photo.width, b - a)
            val small = Bitmap.createScaledBitmap(strip, w, h, true)
            val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
            if (small !== strip && small !== photo) small.recycle()
            if (strip !== photo) strip.recycle()
            val n = w + 1
            val light = LongArray(n * (h + 1))
            for (y in 0 until h) { var row = 0L; for (x in 0 until w) {
                val p = px[y * w + x]; val v = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
                px[y * w + x] = v; row += v; light[(y + 1) * n + x + 1] = light[y * n + x + 1] + row
            } }
            val sum = IntArray(n * (h + 1)); val d = 12
            for (y in 0 until h) { var row = 0; for (x in 0 until w) {
                val x1 = max(0, x - d); val x2 = min(w, x + d + 1); val y1 = max(0, y - d); val y2 = min(h, y + d + 1)
                val mean = (light[y2 * n + x2] - light[y1 * n + x2] - light[y2 * n + x1] + light[y1 * n + x1]).toFloat() / ((x2 - x1) * (y2 - y1))
                if (px[y * w + x] < mean * 0.87f) row++
                sum[(y + 1) * n + x + 1] = sum[y * n + x + 1] + row
            } }
            return Ink(w, h, k * z, a / k, sum)
        }
    }
}
