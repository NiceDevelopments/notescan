package com.nicedevelopments.vomblatt.model

import org.json.JSONArray
import org.json.JSONObject

/** Speicherformat für bearbeitete Stücke. Bewusst schlicht und verlustfrei für das App-Modell. */
object ScoreJson {
    /** 2 = mit Dynamik, Bögen, Verzierungen, Triolen, Vorschlägen, Volta, 8va; 3 = Schlüsselwechsel im Takt; 4 = Auftakte; 5 = Liedtext; 6 = System unter dem Klavier; 7 = mehrstimmige Sätze; 8 = feineres Zeitraster („tpq“), weitere Notationszeichen. */
    const val VERSION = 9

    fun version(text: String): Int = runCatching { JSONObject(text).optInt("v", 1) }.getOrDefault(1)

    fun write(s: Score): String = JSONObject().apply {
        put("v", VERSION)
        put("tpq", TPQ)
        put("title", s.title)
        put("tempo", s.tempo)
        put("pedals", JSONArray().apply {
            for (p in s.pedals) put(JSONObject().put("m", p.measure).put("t", p.tick).put("k", p.type.name).apply { if (p.sign) put("s", true) })
        })
        if (s.dynamics.isNotEmpty()) put("dyn", JSONArray().apply {
            for (d in s.dynamics) put(JSONObject().put("m", d.measure).put("t", d.tick).put("st", d.staff).put("x", d.text))
        })
        if (s.words.isNotEmpty()) put("words", JSONArray().apply {
            for (w in s.words) put(JSONObject().put("m", w.measure).put("t", w.tick).put("st", w.staff).put("x", w.text).put("k", w.kind.name).apply {
                w.bpm?.let { put("bpm", it.toDouble()) }; w.beat?.let { put("beat", it.name) }; if (w.place >= 0) put("pl", w.place)
                if (w.untilMeasure >= 0) { put("um", w.untilMeasure); put("ut", w.untilTick) }
                w.beatTo?.let { put("beat2", it.name) }
            })
        })
        if (s.chordSymbols.isNotEmpty()) put("harm", JSONArray().apply {
            for (c in s.chordSymbols) put(JSONObject().put("m", c.measure).put("t", c.tick).put("x", c.text))
        })
        if (s.figures.isNotEmpty()) put("fig", JSONArray().apply { for (f in s.figures) put(JSONArray().put(f.measure).put(f.tick).put(f.rows.joinToString("/"))) })
        if (s.oneLine.isNotEmpty()) put("one", JSONArray(s.oneLine.sorted()))
        if (s.hairpins.isNotEmpty()) put("pins", JSONArray().apply {
            for (h in s.hairpins) put(JSONArray().put(h.measure).put(h.tick).put(h.endMeasure).put(h.endTick).put(h.cresc))
        })
        if (s.lyrics.isNotEmpty()) put("lyr", JSONArray().apply {
            for (l in s.lyrics) put(JSONArray().put(l.measure).put(l.tick).put(l.verse).put(l.text).put(l.hyphen))
        })
        s.below?.let { put("below", JSONObject().put("st", it.staff).put("ped", it.pedal)) }
        s.ensemble?.let { e ->
            put("ens", JSONObject()
                .put("lines", JSONArray().apply { for (l in e.lines) put(JSONArray().put(l.staff).put(l.name).put(l.shift?.chromatic ?: 0).put(l.shift?.diatonic ?: 0)) })
                .put("groups", JSONArray().apply { for (g in e.groups) put(JSONArray().put(g.first).put(g.last).put(g.brace).put(g.bars).put(g.sign)) }))
        }
        if (s.slurs.isNotEmpty()) put("slurs", JSONArray().apply {
            for (sl in s.slurs) put(JSONArray().put(sl.from).put(sl.to))
        })
        if (s.spans.isNotEmpty()) put("spans", JSONArray().apply {
            for (sp in s.spans) put(JSONArray().put(sp.from).put(sp.to).put(sp.kind.name))
        })
        put("measures", JSONArray().apply {
            for (m in s.measures) put(JSONObject().apply {
                put("beats", m.beats); put("beatType", m.beatType); if (m.groups.isNotEmpty()) put("grp", JSONArray(m.groups)); put("fifths", m.fifths)
                put("clefs", JSONArray(m.clefs.map { it.name }))
                if (m.repeatStart) put("repStart", true)
                if (m.repeatEnd) put("repEnd", true)
                if (m.finalBar) put("final", true)
                if (m.volta != 0) put("volta", m.volta)
                if (m.voltaClosed) put("voltaEnd", true)
                if (m.voltaMore.isNotEmpty()) put("voltas", JSONArray(m.voltaMore))
                if (m.times > 0) put("times", m.times)
                if (m.same.isNotEmpty()) put("same", JSONObject().apply { for ((st, back) in m.same) put(st.toString(), back) })
                if (m.actual > 0) put("len", m.actual)
                if (m.bar != BarStyle.NORMAL) put("bar", m.bar.name)
                if (m.timeSign > 0) put("tsign", m.timeSign)
                if (m.barFermata) put("bferm", true)
                m.sheet?.let { put("sheet", Sheet.write(it)) }
                if (m.clefChanges.isNotEmpty()) put("clefChanges", JSONArray().apply {
                    for (ch in m.clefChanges) put(JSONArray().put(ch.tick).put(ch.staff).put(ch.clef.name))
                })
                put("chords", JSONArray().apply {
                    for (c in m.chords) put(JSONObject().apply {
                        put("id", c.id); put("staff", c.staff); put("voice", c.voice); put("start", c.start)
                        put("type", c.type.name); put("dots", c.dots); put("dur", c.duration)
                        if (c.accent) put("acc", true)
                        if (c.staccato) put("stac", true)
                        if (c.beam != Beam.NONE) put("beam", c.beam.name)
                        if (c.wholeMeasureRest) put("mrest", true)
                        if (c.orn.isNotEmpty()) put("orn", JSONArray(c.orn.map { it.name }))
                        if (c.tuplet != 0) put("tup", c.tuplet)
                        if (c.ottava != 0) put("ott", c.ottava)
                        if (c.graces.isNotEmpty()) put("gr", JSONArray().apply {
                            // [Notenwert, durchgestrichen, Nachschlag, Stufe, Oktave, Vorzeichen, …]
                            for (g in c.graces) put(JSONArray().put(g.type.name).put(g.slash).put(g.after).apply { for (p in g.notes) put(p.step).put(p.octave).put(p.alter) })
                        })
                        if (c.strokes != 3) put("str", c.strokes)
                        if (c.level > 0) put("lv", c.level)
                        c.place?.let { put("pl", it.json()) }
                        if (c.graces.any { it.place != null }) put("grp", JSONArray().apply { for (g in c.graces) put(JSONObject().put("p", g.place?.json()).put("s", JSONArray(g.staves)).put("n", JSONArray().apply { for (n in g.heads) put(note(n)) })) })
                        c.ornAbove?.let { put("oa", it) }; c.ornBelow?.let { put("ob", it) }
                        put("notes", JSONArray().apply {
                            for (n in c.notes) put(note(n))
                        })
                    })
                })
            })
        })
    }.toString()

    private fun note(n: Note): JSONObject = JSONObject().apply {
        put("s", n.pitch.step); put("o", n.pitch.octave); put("a", n.pitch.alter)
        if (n.tieStart) put("ts", true)
        if (n.tieStop) put("te", true)
        n.finger?.let { put("f", it) }
        n.finger2?.let { put("f2", it) }
        if (n.head != Head.NORMAL) put("h", n.head.name)
        n.fingerDx?.let { put("fx", it.toDouble()) }
        n.fingerDy?.let { put("fy", it.toDouble()) }
        n.imgX?.let { put("x", it.toDouble()) }
        n.imgY?.let { put("y", it.toDouble()) }
        if (n.printed) put("pr", true)
        if (n.micro != 0) put("mi", n.micro)
        if (n.drum > 0) put("dr", n.drum)
        n.at?.let { put("at", it.toDouble()) }
    }

    private fun note(n: JSONObject): Note = Note(
        Pitch(n.getInt("s"), n.getInt("o"), n.getInt("a")),
        tieStart = n.optBoolean("ts"), tieStop = n.optBoolean("te"),
        finger = if (n.has("f")) n.getInt("f") else null,
        finger2 = if (n.has("f2")) n.getInt("f2") else null,
        head = Head.entries.firstOrNull { it.name == n.optString("h") } ?: Head.NORMAL,
        fingerDx = if (n.has("fx")) n.getDouble("fx").toFloat() else null,
        fingerDy = if (n.has("fy")) n.getDouble("fy").toFloat() else null,
        imgX = if (n.has("x")) n.getDouble("x").toFloat() else null,
        imgY = if (n.has("y")) n.getDouble("y").toFloat() else null,
        printed = n.optBoolean("pr"), micro = n.optInt("mi"), drum = n.optInt("dr"), at = if (n.has("at")) n.getDouble("at").toFloat() else null,
    )

    fun read(text: String): Score {
        val o = JSONObject(text)
        val tk = TPQ / o.optInt("tpq", 24)   // vor Version 8 hatte ein Viertel 24 Ticks
        val ms = o.getJSONArray("measures")
        val measures = (0 until ms.length()).map { i ->
            val m = ms.getJSONObject(i)
            val cs = m.getJSONArray("chords")
            val clefs = m.getJSONArray("clefs")
            Measure(
                beats = m.getInt("beats"), beatType = m.getInt("beatType"), fifths = m.getInt("fifths"),
                clefs = (0 until clefs.length()).map { Clef.valueOf(clefs.getString(it)) },
                repeatStart = m.optBoolean("repStart"), repeatEnd = m.optBoolean("repEnd"), finalBar = m.optBoolean("final"),
                groups = m.optJSONArray("grp")?.let { a -> (0 until a.length()).map(a::getInt) } ?: emptyList(),
                volta = m.optInt("volta"), voltaClosed = m.optBoolean("voltaEnd"), actual = m.optInt("len") * tk,
                voltaMore = m.optJSONArray("voltas")?.let { a -> (0 until a.length()).map(a::getInt) } ?: emptyList(), times = m.optInt("times"),
                bar = BarStyle.entries.firstOrNull { it.name == m.optString("bar") } ?: BarStyle.NORMAL, timeSign = m.optInt("tsign"), barFermata = m.optBoolean("bferm"), sheet = m.optJSONObject("sheet")?.let(Sheet::read),
                same = m.optJSONObject("same")?.let { o2 -> o2.keys().asSequence().associate { it.toInt() to o2.getInt(it) } } ?: emptyMap(),
                clefChanges = m.optJSONArray("clefChanges")?.let { a ->
                    (0 until a.length()).map { k -> a.getJSONArray(k).let { e -> ClefChange(e.getInt(0) * tk, e.getInt(1), Clef.valueOf(e.getString(2))) } }
                } ?: emptyList(),
                chords = (0 until cs.length()).map { j ->
                    val c = cs.getJSONObject(j)
                    val ns = c.getJSONArray("notes")
                    Chord(
                        id = c.getLong("id"), staff = c.getInt("staff"), voice = c.getInt("voice"), start = c.getInt("start") * tk,
                        type = NoteType.valueOf(c.getString("type")), dots = c.getInt("dots"), duration = c.getInt("dur") * tk,
                        accent = c.optBoolean("acc"), staccato = c.optBoolean("stac"),
                        beam = Beam.valueOf(c.optString("beam", "NONE")), wholeMeasureRest = c.optBoolean("mrest"),
                        orn = c.optJSONArray("orn")?.let { a -> (0 until a.length()).mapNotNull { k -> runCatching { Orn.valueOf(a.getString(k)) }.getOrNull() }.toSet() } ?: emptySet(),
                        tuplet = c.optInt("tup"), ottava = c.optInt("ott"),
                        graces = c.optJSONArray("gr")?.let { a -> (0 until a.length()).map { k ->
                            val g = grace(a.getJSONArray(k))
                            c.optJSONArray("grp")?.optJSONObject(k)?.let { o2 -> g.copy(place = o2.optJSONObject("p")?.let(Place::read), staves = o2.getJSONArray("s").let { q -> (0 until q.length()).map(q::getInt) },
                                heads = o2.getJSONArray("n").let { q -> (0 until q.length()).map { note(q.getJSONObject(it)) } }) } ?: g
                        } } ?: emptyList(),
                        strokes = c.optInt("str", 3), ornAbove = if (c.has("oa")) c.getInt("oa") else null, ornBelow = if (c.has("ob")) c.getInt("ob") else null,
                        notes = (0 until ns.length()).map { k -> note(ns.getJSONObject(k)) },
                        level = c.optInt("lv"), place = c.optJSONObject("pl")?.let(Place::read),
                    )
                },
            )
        }
        val ps = o.optJSONArray("pedals")
        val pedals = if (ps == null) emptyList() else (0 until ps.length()).map { i ->
            val p = ps.getJSONObject(i)
            PedalMark(p.getInt("m"), p.getInt("t") * tk, PedalType.valueOf(p.getString("k")), p.optBoolean("s"))
        }
        val ds = o.optJSONArray("dyn")
        val dynamics = if (ds == null) emptyList() else (0 until ds.length()).map { i ->
            val d = ds.getJSONObject(i)
            DynamicMark(d.getInt("m"), d.getInt("t") * tk, d.optInt("st"), d.getString("x"))
        }
        val ss = o.optJSONArray("slurs")
        val slurs = if (ss == null) emptyList() else (0 until ss.length()).map { i -> ss.getJSONArray(i).let { Slur(it.getLong(0), it.getLong(1)) } }
        val sps = o.optJSONArray("spans")
        val spans = if (sps == null) emptyList() else (0 until sps.length()).mapNotNull { i ->
            sps.getJSONArray(i).let { a -> SpanKind.entries.firstOrNull { it.name == a.getString(2) }?.let { Span(a.getLong(0), a.getLong(1), it) } }
        }
        val ws = o.optJSONArray("words")
        val words = if (ws == null) emptyList() else (0 until ws.length()).mapNotNull { i ->
            val w = ws.getJSONObject(i)
            val kind = runCatching { WordKind.valueOf(w.getString("k")) }.getOrNull() ?: return@mapNotNull null
            WordMark(w.getInt("m"), w.getInt("t") * tk, w.optInt("st"), w.getString("x"), kind,
                bpm = if (w.has("bpm")) w.getDouble("bpm").toFloat() else null, beat = w.optString("beat").takeIf { it.isNotEmpty() }?.let { b -> BeatUnit.entries.firstOrNull { it.name == b } },
                place = w.optInt("pl", -1), untilMeasure = w.optInt("um", -1), untilTick = w.optInt("ut") * tk,
                beatTo = w.optString("beat2").takeIf { it.isNotEmpty() }?.let { b -> BeatUnit.entries.firstOrNull { it.name == b } })
        }
        val hs = o.optJSONArray("harm")
        val harm = if (hs == null) emptyList() else (0 until hs.length()).map { i ->
            hs.getJSONObject(i).let { ChordSymbol(it.getInt("m"), it.getInt("t") * tk, it.getString("x")) }
        }
        val figures = o.optJSONArray("fig")?.let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { FiguredBass(it.getInt(0), it.getInt(1) * tk, it.getString(2).split("/")) } } }.orEmpty()
        val oneLine = o.optJSONArray("one")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }.orEmpty()
        val ps2 = o.optJSONArray("pins")
        val pins = if (ps2 == null) emptyList() else (0 until ps2.length()).map { i ->
            ps2.getJSONArray(i).let { Hairpin(it.getInt(0), it.getInt(1) * tk, it.getInt(2), it.getInt(3) * tk, it.getBoolean(4)) }
        }
        val ls = o.optJSONArray("lyr")
        val lyrics = if (ls == null) emptyList() else (0 until ls.length()).map { i ->
            ls.getJSONArray(i).let { Lyric(it.getInt(0), it.getInt(1) * tk, it.getInt(2), it.getString(3), it.getBoolean(4)) }
        }
        val score = Score(o.getString("title"), o.getInt("tempo"), measures, pedals, dynamics, slurs, words, harm, pins, lyrics,
            o.optJSONObject("below")?.let { Below(it.getInt("st"), it.getBoolean("ped")) },
            o.optJSONObject("ens")?.let { e ->
                val lines = e.getJSONArray("lines"); val groups = e.getJSONArray("groups")
                Ensemble(
                    (0 until lines.length()).map { i -> lines.getJSONArray(i).let { l ->
                        PartLine(l.getInt(0), l.getString(1), Shift(l.getInt(2), l.getInt(3)).takeIf { it.chromatic != 0 || it.diatonic != 0 })
                    } },
                    (0 until groups.length()).map { i -> groups.getJSONArray(i).let { PartGroup(it.getInt(0), it.getInt(1), it.getBoolean(2), it.getBoolean(3), it.getBoolean(4)) } },
                )
            }, spans, figures = figures, oneLine = oneLine)
        // Bis Version 8 standen die Akkordsymbole einer transponierenden Einzelstimme notiert statt klingend in der Datei
        val alone = score.ensemble?.lines?.singleOrNull()?.shift
        return if (o.optInt("v", 1) < 9 && alone != null) score.copy(chordSymbols = Transpose.chords(harm, measures, alone, sounding = true)) else score
    }

    /** Vor den Nachschlägen und Vorschlag-Akkorden stand hier nur [Stufe, Oktave, Vorzeichen]. */
    private fun grace(a: JSONArray): Grace =
        if (a.length() == 3) Grace(listOf(Pitch(a.getInt(0), a.getInt(1), a.getInt(2))))
        else Grace((3 until a.length() step 3).map { Pitch(a.getInt(it), a.getInt(it + 1), a.getInt(it + 2)) }, a.getBoolean(1), NoteType.valueOf(a.getString(0)), a.getBoolean(2))
}
