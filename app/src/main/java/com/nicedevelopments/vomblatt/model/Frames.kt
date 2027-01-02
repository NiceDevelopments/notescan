package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Formteile stehen im Kästchen: „A“, „B“, „C“ … Der Rahmen unterscheidet sie sicher von Akkordsymbolen und von Handschrift
 * (02.01.2027, „Wald-Polka“: Ein mit Bleistift geschriebenes „D“ brachte die Reihe A–E durcheinander, alle wurden zu Akkorden).
 */
object Frames {
    private val LETTER = Regex("""^[\[(|]?([A-Z])[])|]?$""")

    /** Grauwerte des Blatts, [region] liefert einen Ausschnitt (x, y, Breite, Höhe). */
    class Gray(val width: Int, val height: Int, val region: (Int, Int, Int, Int) -> IntArray)

    private fun words(lines: List<OcrText>) = lines.filter { !it.checked }.flatMap { it.words.ifEmpty { listOf(it) } }

    /**
     * Setzt [OcrText.boxed] bei eingerahmten Buchstaben. Stehen mindestens drei davon in der Reihe, kommt ein übersehener dazwischen
     * anhand seines Rahmens dazu, und vereinzelte Buchstaben ohne Rahmen fallen weg: Das ist Handschrift, kein Akkord.
     */
    fun mark(lines: List<OcrText>, systems: List<SystemGeom>, img: Gray): List<OcrText> {
        val found = java.util.IdentityHashMap<OcrText, FloatArray>()
        for (w in words(lines)) {
            if (!LETTER.matches(w.text.trim()) || over(w, systems) == null) continue
            around(w, img)?.let { found[w] = it }
        }
        if (found.isEmpty()) return lines
        fun map(f: (OcrText) -> OcrText?): List<OcrText> = lines.mapNotNull { l ->
            if (l.words.isEmpty()) return@mapNotNull f(l)
            val ws = l.words.mapNotNull(f)
            when {
                ws.size == l.words.size && ws.indices.all { ws[it] === l.words[it] } -> l
                ws.isEmpty() -> null
                else -> l.copy(text = ws.joinToString(" ") { it.text }, l = ws.minOf { it.l }, t = ws.minOf { it.t }, r = ws.maxOf { it.r }, b = ws.maxOf { it.b }, words = ws)
            }
        }
        fun letter(w: OcrText) = LETTER.matchEntire(w.text.trim())!!.groupValues[1][0]
        // dieselbe Stelle ist oft mehrfach gelesen
        val order = compareBy<OcrText>({ over(it, systems) }, { it.cx })
        val row = ArrayList<OcrText>()
        for (w in found.keys.sortedWith(order)) if (row.none { abs(it.cx - w.cx) < w.b - w.t && abs(it.cy - w.cy) < w.b - w.t }) row.add(w)
        val rising = row.size >= 2 && row.zipWithNext().all { (a, b) -> letter(b) > letter(a) }
        val added = if (rising) missing(row.map { found[it]!! to letter(it) }, systems, img) else emptyList()
        val sure = rising && row.size + added.size >= 3
        // „Am7“, „C/G“ irgendwo: ein Blatt mit Akkorden. Was nur das Bild für einen Akkord hält („Ha-“ in Handschrift), zählt dafür nicht.
        val bare = words(lines).filter { it !in found && over(it, systems) != null && PhotoMarks.chordOf(it) != null }
        val (single, more) = bare.partition { LETTER.matches(it.text.trim()) }
        val stray = if (sure && more.none { PhotoMarks.chordOf(it.text.trim('[', ']', '|', '(', ')', ' ')) != null } && places(bare) <= row.size) single else emptyList()
        return map { w -> if (w in found) w.copy(text = letter(w).toString(), look = null, boxed = true) else w.takeIf { stray.none { s -> s === w } } } + added
    }

    private fun places(l: List<OcrText>): Int {
        val out = ArrayList<OcrText>()
        for (w in l) if (out.none { abs(it.cx - w.cx) < w.b - w.t && abs(it.cy - w.cy) < w.b - w.t }) out.add(w)
        return out.size
    }

    /** System, über dem [w] steht. */
    private fun over(w: OcrText, systems: List<SystemGeom>): Int? = systems.indices.sortedBy { systems[it].top0 }.firstOrNull { i ->
        val s = systems[i]; val d = s.top0 + s.shiftAt(w.cx) - w.cy
        d > 0 && d < 9 * s.ls
    }

    private class Ink(val x0: Int, val y0: Int, val w: Int, val h: Int, g: IntArray) {
        private val dark: BooleanArray
        init {
            val sorted = g.sortedArray(); val paper = sorted[sorted.size * 3 / 4]; val ink = sorted[sorted.size / 500]
            val limit = paper - (paper - ink) * 0.4f
            dark = BooleanArray(g.size) { paper - ink > 30 && g[it] < limit }
        }
        private fun at(x: Int, y: Int) = x in 0 until w && y in 0 until h && dark[y * w + x]
        /** Anteil der waagrechten Strecke [a]..[b], der auf Höhe [y] (±1, schräge Fotos) gedruckt ist. */
        fun across(a: Int, b: Int, y: Int) = (a..b).count { x -> at(x, y) || at(x, y - 1) || at(x, y + 1) } / (b - a + 1f)
        /** Steht im Kasten überhaupt etwas? */
        fun any(l: Int, t: Int, r: Int, b: Int) = (t..b).any { y -> (l..r).any { at(it, y) } }
        fun down(a: Int, b: Int, x: Int) = (a..b).count { y -> at(x, y) || at(x - 1, y) || at(x + 1, y) } / (b - a + 1f)
    }

    private fun ink(img: Gray, l: Float, t: Float, r: Float, b: Float): Ink? {
        val x0 = l.toInt().coerceIn(0, img.width); val y0 = t.toInt().coerceIn(0, img.height)
        val w = r.toInt().coerceAtMost(img.width) - x0; val h = b.toInt().coerceAtMost(img.height) - y0
        return if (w < 12 || h < 12) null else Ink(x0, y0, w, h, img.region(x0, y0, w, h))
    }

    /** Rahmen [l, t, r, b] um den Buchstaben [w] oder null: vier gerade Striche, die bis in die Ecken reichen. */
    internal fun around(w: OcrText, img: Gray): FloatArray? =
        // steht der Buchstabe in einer schrägen Zeile Handschrift, ist sein Lesekasten viel zu hoch
        listOf(1f, 0.6f, 0.42f).firstNotNullOfOrNull { f -> around(w.cx, w.cy, (w.b - w.t) * f, img) }

    private fun around(x: Float, y: Float, h: Float, img: Gray): FloatArray? {
        if (h < 8) return null
        val k = ink(img, x - 2.2f * h, y - 2.2f * h, x + 2.2f * h, y + 2.2f * h) ?: return null
        val cx = (x - k.x0).toInt(); val cy = (y - k.y0).toInt(); val a = (0.5f * h).toInt()
        /** Striche in einer Richtung, der nächste zuerst – der erste ist manchmal ein Strich des Buchstabens („D“, „E“). */
        fun lines(hit: (Int) -> Boolean): List<Int> {
            val out = ArrayList<Int>(); var on = false
            for (d in (0.35f * h).toInt()..(1.9f * h).toInt()) { val now = hit(d); if (now && !on) out.add(d); on = now }
            return out.take(3)
        }
        val tops = lines { k.across(cx - a, cx + a, cy - it) >= 0.9f }; val bottoms = lines { k.across(cx - a, cx + a, cy + it) >= 0.9f }
        val lefts = lines { k.down(cy - a, cy + a, cx - it) >= 0.9f }; val rights = lines { k.down(cy - a, cy + a, cx + it) >= 0.9f }
        for (t in tops) for (b in bottoms) for (l in lefts) for (r in rights)
            if (minOf(t + b, l + r) >= 1.35f * h && closed(k, cx - l, cy - t, cx + r, cy + b)) return floatArrayOf(x - l, y - t, x + r, y + b)
        return null
    }

    /** Läuft ein waagrechter Strich des Rechtecks seitlich darüber hinaus weiter (Notenlinie, Balken, Klammer)? */
    private fun passes(k: Ink, q: IntArray): Boolean {
        val gap = 4; val more = maxOf(6, (q[2] - q[0]) / 4)
        return listOf(q[1], q[3]).any { y -> (-2..2).any { k.across(q[0] - gap - more, q[0] - gap, y + it) >= 0.9f || k.across(q[2] + gap, q[2] + gap + more, y + it) >= 0.9f } }
    }

    private fun closed(k: Ink, l: Int, t: Int, r: Int, b: Int): Boolean {
        val w = r - l; val h = b - t
        if (w < 10 || h < 10 || w > 2.5f * h || h > 1.8f * w) return false
        // schräg fotografiert: je halbe Seite für sich suchen
        val lean = maxOf(1, minOf(w, h) / 14)
        fun h1(y: Int) = listOf(l to l + w / 2, l + w / 2 to r).all { (a, e) -> (-lean..lean).any { k.across(a, e, y + it) >= 0.88f } }
        fun v1(x: Int) = listOf(t to t + h / 2, t + h / 2 to b).all { (a, e) -> (-lean..lean).any { k.down(a, e, x + it) >= 0.88f } }
        return h1(t) && h1(b) && v1(l) && v1(r)
    }

    /**
     * Rahmen gleicher Größe, deren Buchstaben die Texterkennung übersehen hat. [known] steht in Leserichtung; dazwischen kommen nur so viele dazu,
     * wie im Alphabet fehlen, davor nur bis zum „A“, dahinter geht es der Reihe nach weiter.
     */
    private fun missing(known: List<Pair<FloatArray, Char>>, systems: List<SystemGeom>, img: Gray): List<OcrText> {
        fun mid(f: (FloatArray) -> Float) = known.map { f(it.first) }.sorted()[known.size / 2]
        val w = mid { it[2] - it[0] }; val h = mid { it[3] - it[1] }
        val wi = w.toInt(); val hi = h.toInt(); val slack = maxOf(2, hi / 10)
        val all = ArrayList<Pair<FloatArray, Char?>>()
        fun same(p: FloatArray, q: FloatArray) = abs(p[0] - q[0]) < w / 2 && abs(p[1] - q[1]) < h / 2
        for (s in systems.sortedBy { it.top0 }) {
            val rise = listOf(s.shiftAt(s.left), s.shiftAt(s.right))
            val k = ink(img, s.left - 3 * s.ls, s.top0 + rise.min() - 7 * s.ls, s.right + 3 * s.ls, s.top0 + rise.max() + 0.5f * s.ls) ?: continue
            val line = ArrayList<FloatArray>()
            for (y in 0 until k.h - hi) {
                var x = 0
                while (x < k.w - wi) {
                    // billigste Prüfung zuerst: linker Strich
                    if (k.down(y + hi / 2, y + hi / 2, x) > 0f && k.down(y + hi / 4, y + hi / 4, x) > 0f && k.down(y, y + hi, x) >= 0.85f) {
                        val hit = (-slack..slack).firstNotNullOfOrNull { dw -> (-slack..slack).firstOrNull { dh -> closed(k, x, y, x + wi + dw, y + hi + dh) }?.let { dh -> intArrayOf(x, y, x + wi + dw, y + hi + dh) } }
                        if (hit != null) {
                            val q = floatArrayOf(hit[0] + k.x0.toFloat(), hit[1] + k.y0.toFloat(), hit[2] + k.x0.toFloat(), hit[3] + k.y0.toFloat())
                            // Hälse, Balken und oberste Notenlinie bilden auch ein Rechteck: Ein Kasten steht frei darüber, seine Striche enden an den Ecken
                            val free = q[3] < s.top0 + s.shiftAt((q[0] + q[2]) / 2) - 0.35f * s.ls && !passes(k, hit)
                            if (free && k.any(x + wi / 4, y + hi / 4, x + wi * 3 / 4, y + hi * 3 / 4) && line.none { same(it, q) }) line.add(q)
                            x += wi
                        }
                    }
                    x++
                }
            }
            // Kästchen ragen manchmal in den Streifen der nächsten Zeile
            line.filter { q -> all.none { same(it.first, q) } }.sortedBy { it[0] }.forEach { q -> all.add(q to known.firstOrNull { same(it.first, q) }?.second) }
        }
        val at = all.indices.filter { all[it].second != null }
        if (at.map { all[it].second } != known.map { it.second }) return emptyList()
        val out = ArrayList<OcrText>()
        fun add(i: Int, c: Char) { val q = all[i].first; out.add(OcrText(c.toString(), q[0] + 0.27f * w, q[1] + 0.25f * h, q[2] - 0.27f * w, q[3] - 0.25f * h, boxed = true)) }
        for ((i, j) in at.zipWithNext()) if (j - i == all[j].second!! - all[i].second!!) for (k in i + 1 until j) add(k, all[i].second!! + (k - i))
        if (at.first() == all[at.first()].second!! - 'A') for (k in 0 until at.first()) add(k, 'A' + k)
        for (k in at.last() + 1 until all.size) if (all[at.last()].second!! + (k - at.last()) <= 'Z') add(k, all[at.last()].second!! + (k - at.last()))
        return out
    }
}
