package com.nicedevelopments.vomblatt.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Klaviersatz über mehr als zwei Systeme, dessen Hälse und Balken quer hindurch laufen (Neue Musik). So ein Blatt lässt sich nicht auf zwei
 * Systeme umschreiben: Der Takt behält seine gedruckten Systeme und die Lage jedes Zeichens, gezeichnet wird er neu ([com.nicedevelopments.vomblatt.engrave.SheetEngraver]).
 * Längen in Linienabständen: x ab Taktanfang, y ab der obersten Linie der Zeile.
 * System-Nummern ([Chord.staff]): gerade = rechte Hand, ungerade = linke; von oben nach unten [ORDER].
 */
data class Sheet(
    val width: Float,
    /** Gedruckte Zeile (über alle Seiten gezählt): Takte derselben Zeile dürfen nebeneinander stehen. */
    val row: Int,
    val staves: List<Line>,
    /** Geschweifte Klammern: von/bis als Stelle in [staves]. */
    val braces: List<Pair<Int, Int>>,
    val clefs: List<ClefAt>,
    val marks: List<Mark>,
    /** Linienabstand im Foto (Pixel) und Foto-x des Taktanfangs. */
    val ls: Float,
) {
    data class Line(val staff: Int, val y: Float)
    data class ClefAt(val staff: Int, val clef: Clef, val x: Float)

    /** Zeichen ohne eigenen Ton. [kind]: „bk“ Balken (x0, y0, x1, y1, Anzahl), „dy“ Lautstärke (x, y), „ar“ Welle (x, y0, y1, Pfeil), „8“ Oktavklammer, „bo“ Bogen, „ga“ Gabel (x0, y0, x1, y1, Öffnung links/rechts; 0/0 = gestrichelte Linie), „zg“ Umrisse eines ungedeuteten Zeichens (x, y der Mitte, Breite, Höhe; Punkte in 1/40) … */
    data class Mark(val kind: String, val v: List<Float>, val text: String = "", val text2: String = "")

    companion object {
        val ORDER = listOf(4, 2, 0, 1, 3)
        const val COUNT = 5
        const val ATTRIBUTE = "notescan-sheet"
        private const val TICKS = TPQ / 16

        private fun JSONArray.floats() = (0 until length()).map { getDouble(it).toFloat() }
        private fun JSONArray.arrays() = (0 until length()).map { getJSONArray(it) }
        private fun clef(s: String) = if (s == "F") Clef.BASS else Clef.TREBLE

        /** Beschreibung eines Takts aus vomblatt_quer.ausgabe; [page] zählt die Zeilen über die Seiten weiter, [id]: erste freie Akkordnummer. */
        fun parse(json: String, page: Int, id: Long): Measure {
            val o = JSONObject(json)
            val st = o.getJSONArray("st").arrays()
            val start = HashMap<Int, Clef>()
            for (a in st) start[a.getInt(0)] = clef(a.getString(2))
            val changes = o.getJSONArray("cl").arrays().map { ClefAt(it.getInt(0), clef(it.getString(1)), it.getDouble(2).toFloat()) }
            var next = id
            val ch = o.getJSONArray("ch")
            val length = o.getInt("len") * TICKS
            val chords = (0 until ch.length()).map { i -> chord(ch.getJSONObject(i), next++, length) }
            // Schlüsselwechsel gilt ab dem ersten Einsatz rechts davon
            val clefChanges = changes.mapNotNull { c -> chords.filter { (it.place?.x ?: 0f) > c.x }.minOfOrNull { it.start }?.let { ClefChange(it, c.staff, c.clef) } }
            return Measure(
                beats = 4, beatType = 4, fifths = 0, clefs = (0 until COUNT).map { start[it] ?: if (it % 2 == 0) Clef.TREBLE else Clef.BASS },
                chords = chords, clefChanges = clefChanges,
                sheet = Sheet(
                    o.getDouble("w").toFloat(), page * 100 + o.getInt("row"), st.map { Line(it.getInt(0), it.getDouble(1).toFloat()) },
                    o.optJSONArray("br")?.arrays()?.map { it.getInt(0) to it.getInt(1) }.orEmpty(), changes,
                    o.getJSONArray("mk").arrays().map(::mark), o.getDouble("ls").toFloat(),
                ),
            )
        }

        /** Pedalzeichen eines Takts: „Ped.“ und „½ Ped.“ treten, der Kreis mit Kreuz löst. Gezeichnet sind sie schon als Umrisse. */
        fun pedals(json: String, measure: Int): List<PedalMark> = JSONObject(json).optJSONArray("pd")?.arrays()?.map {
            PedalMark(measure, it.getInt(0) * TICKS, if (it.getString(1) == "auf") PedalType.UP else PedalType.DOWN, sign = true)
        }.orEmpty()

        private fun mark(a: JSONArray): Mark {
            val v = ArrayList<Float>(); val t = ArrayList<String>()
            for (i in 1 until a.length()) a.get(i).let { if (it is Number) v.add(it.toFloat()) else t.add(it.toString()) }
            return Mark(a.getString(0), v, t.getOrElse(0) { "" }, t.getOrElse(1) { "" })
        }

        private fun note(a: JSONArray) = Note(
            Pitch(a.getInt(0), a.getInt(1), a.getInt(2)), imgX = a.getDouble(5).toFloat(), imgY = a.getDouble(6).toFloat(),
            printed = a.getInt(3) == 1, at = a.getDouble(4).toFloat(), tieStart = a.optInt(7) and 1 != 0, tieStop = a.optInt(7) and 2 != 0,
        )

        private fun place(c: JSONObject, type: NoteType) = Place(
            c.getDouble("x").toFloat(), c.optJSONArray("hs")?.floats(), c.optJSONArray("bl")?.arrays()?.map { it.floats() }.orEmpty(), c.optInt("fl"), type,
            if (c.has("y")) c.getDouble("y").toFloat() else null,
        )

        private fun chord(c: JSONObject, id: Long, length: Int): Chord {
            val type = NoteType.fromXml(c.getString("ty")) ?: NoteType.SIXTEENTH
            val start = c.getInt("t") * TICKS
            val tr = c.optInt("tr"); val ar = c.optInt("ar")
            return Chord(
                id = id, staff = c.getInt("s"), voice = 1, start = start, type = type, dots = c.getInt("do"),
                notes = c.optJSONArray("n")?.arrays()?.map(::note).orEmpty(), duration = minOf(c.getInt("d") * TICKS, length - start),
                orn = buildSet { if (tr > 0) add(Orn.TREMOLO); if (ar != 0) add(Orn.ARPEGGIO); if (ar < 0) add(Orn.ARPEGGIO_DOWN); if (c.optInt("fe") > 0) add(Orn.FERMATA); if (c.optJSONArray("n")?.arrays().orEmpty().any { it.optInt(7) and 4 != 0 }) add(Orn.LET_RING) },
                strokes = if (tr > 0) tr else 3, ottava = c.optInt("ott"), level = c.optInt("lv"), place = place(c, type),
                graces = c.optJSONArray("gr")?.let { g -> (0 until g.length()).map { k ->
                    val o = g.getJSONObject(k); val ns = o.getJSONArray("n").arrays().map(::note)
                    Grace(ns.map { it.pitch }, place = place(o, NoteType.EIGHTH), staves = o.getJSONArray("s").let { a -> (0 until a.length()).map(a::getInt) }, heads = ns)
                } }.orEmpty(),
            )
        }

        // ---- Speichern in score.json

        fun write(s: Sheet): JSONObject = JSONObject().put("w", s.width.toDouble()).put("row", s.row).put("ls", s.ls.toDouble())
            .put("st", JSONArray().apply { for (l in s.staves) put(JSONArray().put(l.staff).put(l.y.toDouble())) })
            .put("br", JSONArray().apply { for ((a, b) in s.braces) put(JSONArray().put(a).put(b)) })
            .put("cl", JSONArray().apply { for (c in s.clefs) put(JSONArray().put(c.staff).put(if (c.clef == Clef.BASS) "F" else "G").put(c.x.toDouble())) })
            .put("mk", JSONArray().apply { for (m in s.marks) put(JSONArray().put(m.kind).apply { m.v.forEach { put(it.toDouble()) }; if (m.text.isNotEmpty() || m.text2.isNotEmpty()) { put(m.text); put(m.text2) } }) })

        fun read(o: JSONObject) = Sheet(
            o.getDouble("w").toFloat(), o.getInt("row"), o.getJSONArray("st").arrays().map { Line(it.getInt(0), it.getDouble(1).toFloat()) },
            o.getJSONArray("br").arrays().map { it.getInt(0) to it.getInt(1) }, o.getJSONArray("cl").arrays().map { ClefAt(it.getInt(0), clef(it.getString(1)), it.getDouble(2).toFloat()) },
            o.getJSONArray("mk").arrays().map(::mark), o.getDouble("ls").toFloat(),
        )

        /** Fotopositionen in der Beschreibung versetzen (mehrere Seiten zu einem langen Blatt). */
        fun move(json: String, s: Float, dy: Float): String {
            val o = JSONObject(json)
            o.put("ls", o.getDouble("ls") * s)
            fun notes(c: JSONObject) { c.optJSONArray("n")?.arrays()?.forEach { it.put(5, it.getDouble(5) * s); it.put(6, it.getDouble(6) * s + dy) } }
            val ch = o.getJSONArray("ch")
            for (i in 0 until ch.length()) ch.getJSONObject(i).let { c -> notes(c); c.optJSONArray("gr")?.let { g -> for (k in 0 until g.length()) notes(g.getJSONObject(k)) } }
            return o.toString()
        }
    }
}

/** Gedruckte Lage eines Akkords oder einer Pause im [Sheet]. */
data class Place(
    val x: Float,
    /** Hals: x, y am fernen Kopf, y am freien Ende. */
    val stem: List<Float>? = null,
    /** Balkenstummel: Seite (−1 links, 1 rechts), y, Länge, Anzahl. */
    val stubs: List<List<Float>> = emptyList(),
    val flags: Int = 0,
    /** Notenwert, zu dem Fähnchen und Balken gehören: Nach einer Korrektur gilt der neue. */
    val type: NoteType = NoteType.QUARTER,
    /** Mitte einer Pause. */
    val rest: Float? = null,
) {
    fun json(): JSONObject = JSONObject().put("x", x.toDouble()).put("ty", type.name).apply {
        stem?.let { put("hs", JSONArray(it.map(Float::toDouble))) }
        if (stubs.isNotEmpty()) put("bl", JSONArray().apply { for (b in stubs) put(JSONArray(b.map(Float::toDouble))) })
        if (flags > 0) put("fl", flags)
        rest?.let { put("y", it.toDouble()) }
    }

    companion object {
        fun read(o: JSONObject): Place {
            fun floats(a: JSONArray) = (0 until a.length()).map { a.getDouble(it).toFloat() }
            return Place(o.getDouble("x").toFloat(), o.optJSONArray("hs")?.let(::floats), o.optJSONArray("bl")?.let { a -> (0 until a.length()).map { floats(a.getJSONArray(it)) } }.orEmpty(),
                o.optInt("fl"), NoteType.valueOf(o.getString("ty")), if (o.has("y")) o.getDouble("y").toFloat() else null)
        }
    }
}
