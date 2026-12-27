package com.nicedevelopments.vomblatt.model

/**
 * Schreibt das App-Modell als MusicXML 4.0 – mit allen Korrekturen, zum Weiterarbeiten in MuseScore & Co.
 * Weitere Stimmen (Gesang) werden eigene Parts über dem Klavier.
 */
object MusicXmlWriter {
    private class Out { val sb = StringBuilder(); fun line(s: String) { sb.append(s).append('\n') } }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it >= ' ' || it == '\t' }

    fun write(score: Score, tempo: Int = score.tempo): String {
        val o = Out()
        val voices = score.staves.filter { it >= 2 && it != score.below?.staff }
        val piano = score.staves.filter { it < 2 }
        o.line("""<?xml version="1.0" encoding="UTF-8" standalone="no"?>""")
        o.line("""<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">""")
        o.line("""<score-partwise version="4.0">""")
        o.line("<work><work-title>${esc(score.title)}</work-title></work>")
        o.line("<identification><encoding><software>NoteScan</software></encoding></identification>")
        o.line("<part-list>")
        score.ensemble?.let { e ->
            // Parts von oben nach unten; die beiden Klavierzeilen sind einer
            val parts = score.rows.filter { it != 1 }.map { if (it == 0 && 1 in score.rows) listOf(0, 1) else listOf(it) }
            fun partOf(line: Int) = e.lines.getOrNull(line)?.let { l -> parts.indexOfFirst { l.staff in it } } ?: -1
            val groups = e.groups.map { Triple(partOf(it.first), partOf(it.last), it) }.filter { it.first >= 0 && it.second > it.first }
            parts.forEachIndexed { i, sts ->
                groups.forEachIndexed { k, (from, _, g) -> if (from == i) o.line("<part-group type=\"start\" number=\"${k + 1}\">" +
                    (if (g.sign) "<group-symbol>${if (g.brace) "brace" else "bracket"}</group-symbol>" else "") + "<group-barline>${if (g.bars) "yes" else "no"}</group-barline></part-group>") }
                val name = e.line(sts[0])?.name?.ifEmpty { null } ?: if (sts.size > 1) "Piano" else "Voice ${i + 1}"
                o.line("<score-part id=\"P${i + 1}\"><part-name>${esc(name)}</part-name></score-part>")
                groups.forEachIndexed { k, (_, to, _) -> if (to == i) o.line("<part-group type=\"stop\" number=\"${k + 1}\"/>") }
            }
            o.line("</part-list>")
            val main = parts.indexOfFirst { 0 in it }
            parts.forEachIndexed { i, sts -> part(o, score, "P${i + 1}", sts, tempo, first = i == 0, directions = i == main) }
            o.line("</score-partwise>")
            return o.sb.toString()
        }
        voices.forEachIndexed { i, _ -> o.line("""<score-part id="P${i + 1}"><part-name>Voice${if (voices.size > 1) " ${i + 1}" else ""}</part-name></score-part>""") }
        o.line("""<score-part id="P${voices.size + 1}"><part-name>${if (score.below?.pedal == true) "Organ" else "Piano"}</part-name></score-part>""")
        score.below?.let { o.line("""<score-part id="P${voices.size + 2}"><part-name>${if (it.pedal) "Pedals" else "Bass"}</part-name></score-part>""") }
        o.line("</part-list>")
        voices.forEachIndexed { i, st -> part(o, score, "P${i + 1}", listOf(st), tempo, first = i == 0, directions = false) }
        part(o, score, "P${voices.size + 1}", piano, tempo, first = voices.isEmpty(), directions = true)
        score.below?.let { part(o, score, "P${voices.size + 2}", listOf(it.staff), tempo, first = false, directions = false) }
        o.line("</score-partwise>")
        return o.sb.toString()
    }

    /** Ein Ereignis an einer Taktstelle, das vor den Noten steht. */
    private class At(val tick: Int, val xml: String)

    private fun part(o: Out, score: Score, id: String, staves: List<Int>, tempo: Int, first: Boolean, directions: Boolean) {
        o.line("""<part id="$id">""")
        val two = staves.size > 1
        val shift = score.ensemble?.line(staves[0])?.shift
        fun local(staff: Int) = staves.indexOf(staff) + 1
        fun staffTag(staff: Int) = if (two) "<staff>${local(staff)}</staff>" else ""
        val slurFrom = score.slurs.withIndex().groupBy { it.value.from }
        val slurTo = score.slurs.withIndex().groupBy { it.value.to }
        val pins = score.hairpins.withIndex().toList()
        val ott = HashMap<Int, Int>()
        // Liedtext gehört zur obersten Stimme; je Taktstelle nur einmal schreiben
        val sungStaff = if (first) staves.first() else -1
        val lyrics = score.lyrics.groupBy { it.measure to it.tick }.toMutableMap()
        val joined = score.lyrics.groupBy { it.verse }.values.flatMap { v ->
            v.sortedWith(compareBy({ it.measure }, { it.tick })).zipWithNext().filter { it.first.hyphen }.map { it.second }
        }.toSet()
        val syllabic = { l: Lyric -> if (l in joined) (if (l.hyphen) "middle" else "end") else if (l.hyphen) "begin" else "single" }
        score.written.measures.forEachIndexed { mi, m ->
            val prev = score.measures.getOrNull(mi - 1)
            val number = score.numbers[mi]
            val implicit = if (m.actual > 0) """ implicit="yes"""" else ""
            o.line("""<measure number="$number"$implicit>""")
            if (m.repeatStart || (m.volta != 0 && (prev?.volta != m.volta || prev.voltaClosed))) {
                o.line("""<barline location="left">""" + (if (m.repeatStart) "<bar-style>heavy-light</bar-style>" else "") +
                    (if (m.volta != 0 && (prev?.volta != m.volta || prev.voltaClosed)) """<ending number="${m.volta}" type="start"/>""" else "") +
                    (if (m.repeatStart) """<repeat direction="forward"/>""" else "") + "</barline>")
            }
            val clefs = staves.filter { prev == null || prevClef(prev, it) != m.clefs[it] }
            if (prev == null || prev.fifths != m.fifths || prev.beats != m.beats || prev.beatType != m.beatType || clefs.isNotEmpty()) {
                o.line("<attributes>" + (if (prev == null) "<divisions>$TPQ</divisions>" else "") +
                    (if (prev == null || prev.fifths != m.fifths) "<key><fifths>${score.key(staves[0], m)}</fifths></key>" else "") +
                    (if (prev == null || prev.beats != m.beats || prev.beatType != m.beatType) "<time><beats>${m.beats}</beats><beat-type>${m.beatType}</beat-type></time>" else "") +
                    (if (prev == null && two) "<staves>${staves.size}</staves>" else "") +
                    clefs.joinToString("") { clef(m.clefs[it], if (two) local(it) else 0) } +
                    (if (prev == null && shift != null) transpose(shift) else "") + "</attributes>")
            }
            val marks = ArrayList<At>()
            fun dir(tick: Int, inner: String, placement: String = "above", staff: Int = 0, sound: String = "") =
                marks.add(At(tick, """<direction placement="$placement"><direction-type>$inner</direction-type>${staffTag(staff)}$sound</direction>"""))
            if (mi == 0 && first) dir(0, "<metronome><beat-unit>quarter</beat-unit><per-minute>$tempo</per-minute></metronome>", sound = """<sound tempo="$tempo"/>""")
            if (directions) {
                for (w in score.words.filter { it.measure == mi }) when (w.kind) {
                    WordKind.SEGNO -> dir(w.tick, "<segno/>")
                    WordKind.CODA -> dir(w.tick, "<coda/>")
                    WordKind.REHEARSAL -> dir(w.tick, "<rehearsal>${esc(w.text)}</rehearsal>")
                    else -> dir(w.tick, "<words>${esc(w.text)}</words>", if (w.kind.above) "above" else "below", w.staff.coerceAtMost(staves.max()))
                }
                for (c in score.chordSymbols.filter { it.measure == mi }) harmony(c.text)?.let { marks.add(At(c.tick, it)) }
                for (d in score.dynamics.filter { it.measure == mi }) dir(d.tick,
                    "<dynamics>" + (if (d.text in KNOWN) "<${d.text}/>" else "<other-dynamics>${esc(d.text)}</other-dynamics>") + "</dynamics>", "below", d.staff.coerceAtMost(staves.max()))
                for ((k, h) in pins) {
                    if (h.endMeasure == mi) dir(h.endTick, """<wedge type="stop" number="${k % 6 + 1}"/>""", "below")
                    if (h.measure == mi) dir(h.tick, """<wedge type="${if (h.cresc) "crescendo" else "diminuendo"}" number="${k % 6 + 1}"/>""", "below")
                }
                for (p in score.pedals.filter { it.measure == mi }) dir(p.tick,
                    """<pedal type="${when (p.type) { PedalType.DOWN -> "start"; PedalType.CHANGE -> "change"; PedalType.UP -> "stop" }}" line="yes"/>""", "below", staves.max())
            }
            marks.sortBy { it.tick }
            var cursor = 0
            fun move(to: Int) {
                if (to > cursor) o.line("<forward><duration>${to - cursor}</duration></forward>")
                if (to < cursor) o.line("<backup><duration>${cursor - to}</duration></backup>")
                cursor = to
            }
            // Anweisungen zuerst (mit forward an ihre Stelle), danach die Stimmen
            for (a in marks) { move(a.tick.coerceIn(0, m.length)); o.line(a.xml) }
            for (staff in staves) {
                val inStaff = m.chords.filter { it.staff == staff }
                val changes = m.clefChanges.filter { it.staff == staff }.sortedBy { it.tick }.toMutableList()
                val byVoice = inStaff.groupBy { it.voice }.toSortedMap()
                if (byVoice.isEmpty()) continue
                for ((voice, cs) in byVoice) {
                    val v = local(staff) * 4 - 4 + voice
                    for (c in cs.sortedBy { it.start }) {
                        while (changes.isNotEmpty() && changes.first().tick <= c.start) {
                            val ch = changes.removeAt(0)
                            move(ch.tick); o.line("<attributes>${clef(ch.clef, if (two) local(staff) else 0)}</attributes>")
                        }
                        move(c.start)
                        val was = ott[staff] ?: 0
                        if (c.ottava != was) {
                            val num = local(staff)
                            if (was != 0) o.line("""<direction><direction-type><octave-shift type="stop" size="${kotlin.math.abs(was) * 7 + 1}" number="$num"/></direction-type>${staffTag(staff)}</direction>""")
                            if (c.ottava != 0) o.line("""<direction><direction-type><octave-shift type="${if (c.ottava > 0) "down" else "up"}" size="${kotlin.math.abs(c.ottava) * 7 + 1}" number="$num"/></direction-type>${staffTag(staff)}</direction>""")
                            ott[staff] = c.ottava
                        }
                        chord(o, c, m, v, staffTag(staff), slurFrom[c.id]?.map { it.index } ?: emptyList(), slurTo[c.id]?.map { it.index } ?: emptyList(),
                            if (staff == sungStaff && !c.isRest) lyrics.remove(mi to c.start) ?: emptyList() else emptyList(), syllabic)
                        cursor = c.start + c.duration
                    }
                }
            }
            move(m.length)
            val next = score.measures.getOrNull(mi + 1)
            val lastBar = m.finalBar || next == null
            val endVolta = m.volta != 0 && (m.voltaClosed || next?.volta != m.volta)
            if (m.repeatEnd || lastBar || endVolta) o.line("""<barline location="right">""" +
                (if (m.repeatEnd || lastBar) "<bar-style>light-heavy</bar-style>" else "") +
                (if (endVolta) """<ending number="${m.volta}" type="${if (m.voltaClosed) "stop" else "discontinue"}"/>""" else "") +
                (if (m.repeatEnd) """<repeat direction="backward"/>""" else "") + "</barline>")
            o.line("</measure>")
        }
        o.line("</part>")
    }

    /** Schlüssel, der am Ende von [m] gilt. */
    private fun prevClef(m: Measure, staff: Int): Clef = m.clefAt(staff, Int.MAX_VALUE)

    private fun clef(c: Clef, number: Int) =
        "<clef${if (number > 0) " number=\"$number\"" else ""}><sign>${c.sign}</sign><line>${c.line}</line>${if (c == Clef.TREBLE_8) "<clef-octave-change>-1</clef-octave-change>" else ""}</clef>"

    /** Ganze Oktaven stehen im MusicXML für sich (Tenorsaxophon: −2 Halbtöne und eine Oktave). */
    private fun transpose(s: Shift): String {
        val octaves = s.chromatic / 12
        return "<transpose><diatonic>${s.diatonic - 7 * octaves}</diatonic><chromatic>${s.chromatic - 12 * octaves}</chromatic>" +
            (if (octaves != 0) "<octave-change>$octaves</octave-change>" else "") + "</transpose>"
    }

    private val KNOWN = setOf("p", "pp", "ppp", "pppp", "f", "ff", "fff", "ffff", "mp", "mf", "sf", "sfp", "fp", "rf", "rfz", "sfz", "sffz", "fz")

    private fun typeName(t: NoteType) = when (t) {
        NoteType.WHOLE -> "whole"; NoteType.HALF -> "half"; NoteType.QUARTER -> "quarter"
        NoteType.EIGHTH -> "eighth"; NoteType.SIXTEENTH -> "16th"; else -> "32nd"
    }

    private fun pitch(p: Pitch) = "<pitch><step>${"CDEFGAB"[p.step]}</step>${if (p.alter != 0) "<alter>${p.alter}</alter>" else ""}<octave>${p.octave}</octave></pitch>"

    private fun chord(o: Out, c: Chord, m: Measure, voice: Int, staff: String, starts: List<Int>, stops: List<Int>, lyrics: List<Lyric>, syllabic: (Lyric) -> String) {
        // Liedtext an der ersten Note des Akkords
        val sung = lyrics.sortedBy { it.verse }.joinToString("") { l ->
            """<lyric number="${l.verse}"><syllabic>${syllabic(l)}</syllabic><text>${esc(l.text)}</text></lyric>"""
        }
        for (g in c.graces) o.line("""<note><grace slash="yes"/>${pitch(g)}<voice>$voice</voice><type>eighth</type>$staff</note>""")
        val mod = if (c.tuplet == 0) "" else {
            // Verhältnis aus notiertem und wirklichem Wert: Triole 3:2, Quintole 5:4 …
            val written = dotted(c.type.ticks, c.dots)
            val normal = Math.round(c.tuplet.toDouble() * c.duration / written).toInt().coerceAtLeast(1)
            "<time-modification><actual-notes>${c.tuplet}</actual-notes><normal-notes>$normal</normal-notes></time-modification>"
        }
        val dots = "<dot/>".repeat(c.dots)
        val beam = when (c.beam) { Beam.BEGIN -> "begin"; Beam.CONTINUE -> "continue"; Beam.END -> "end"; Beam.NONE -> null }?.let { "<beam number=\"1\">$it</beam>" } ?: ""
        if (c.isRest) {
            val whole = c.wholeMeasureRest
            o.line("<note>" + (if (whole) """<rest measure="yes"/>""" else "<rest/>") + "<duration>${if (whole) m.length else c.duration}</duration><voice>$voice</voice>" +
                (if (whole) "" else "<type>${typeName(c.type)}</type>$dots$mod") + staff + (if (Orn.FERMATA in c.orn) "<notations><fermata/></notations>" else "") + "</note>")
            return
        }
        c.notes.forEachIndexed { i, n ->
            val not = StringBuilder()
            if (n.tieStop) not.append("""<tied type="stop"/>""")
            if (n.tieStart) not.append("""<tied type="start"/>""")
            if (i == 0) {
                for (k in stops) not.append("""<slur type="stop" number="${k % 6 + 1}"/>""")
                for (k in starts) not.append("""<slur type="start" number="${k % 6 + 1}"/>""")
                if (Orn.FERMATA in c.orn) not.append("<fermata/>")
                val orn = buildString {
                    if (Orn.TRILL in c.orn) append("<trill-mark/>"); if (Orn.MORDENT in c.orn) append("<mordent/>")
                    if (Orn.PRALL in c.orn) append("<inverted-mordent/>"); if (Orn.TURN in c.orn) append("<turn/>")
                    if (Orn.TURN_INV in c.orn) append("<inverted-turn/>"); if (Orn.TREMOLO in c.orn) append("<tremolo>3</tremolo>")
                }
                if (orn.isNotEmpty()) not.append("<ornaments>$orn</ornaments>")
                val art = buildString {
                    if (Orn.MARCATO in c.orn) append("<strong-accent/>") else if (c.accent) append("<accent/>")
                    if (Orn.STACCATISSIMO in c.orn) append("<staccatissimo/>") else if (c.staccato) append("<staccato/>")
                    if (Orn.TENUTO in c.orn) append("<tenuto/>"); if (Orn.BREATH in c.orn) append("<breath-mark/>")
                }
                if (art.isNotEmpty()) not.append("<articulations>$art</articulations>")
            }
            n.finger?.let { not.append("<technical><fingering>$it</fingering></technical>") }
            if (Orn.ARPEGGIO in c.orn) not.append("<arpeggiate/>")
            o.line("<note>" + (if (i > 0) "<chord/>" else "") + pitch(n.pitch) + "<duration>${c.duration}</duration>" +
                (if (n.tieStop) """<tie type="stop"/>""" else "") + (if (n.tieStart) """<tie type="start"/>""" else "") +
                "<voice>$voice</voice><type>${typeName(c.type)}</type>$dots$mod$staff" + (if (i == 0) beam else "") +
                (if (not.isNotEmpty()) "<notations>$not</notations>" else "") + (if (i == 0) sung else "") + "</note>")
        }
    }

    /** „F#m7/C#“ → harmony; unbekannte Endungen bleiben als Text erhalten. */
    private fun harmony(text: String): String? {
        val r = Regex("^([A-H])(b|#)?([^/]*)(?:/([A-H])(b|#)?)?$").find(text) ?: return null
        val (root, acc, suffix, bass, bassAcc) = r.destructured
        fun step(s: String) = if (s == "H") "B" else s
        fun alter(tag: String, a: String) = when (a) { "b" -> "<$tag>-1</$tag>"; "#" -> "<$tag>1</$tag>"; else -> "" }
        val kind = when (suffix) {
            "" -> "major"; "m", "min" -> "minor"; "7" -> "dominant"; "maj7" -> "major-seventh"; "m7" -> "minor-seventh"
            "dim" -> "diminished"; "+", "aug" -> "augmented"; "sus4" -> "suspended-fourth"; "sus2" -> "suspended-second"; "mmaj7" -> "major-minor"; else -> "other"
        }
        return "<harmony><root><root-step>${step(root)}</root-step>${alter("root-alter", acc)}</root><kind text=\"${esc(suffix)}\">$kind</kind>" +
            (if (bass.isEmpty()) "" else "<bass><bass-step>${step(bass)}</bass-step>${alter("bass-alter", bassAcc)}</bass>") + "</harmony>"
    }
}
