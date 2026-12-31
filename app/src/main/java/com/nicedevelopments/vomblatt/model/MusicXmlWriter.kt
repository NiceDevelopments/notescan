package com.nicedevelopments.vomblatt.model

/**
 * Schreibt das App-Modell als MusicXML 4.0 – mit allen Korrekturen, zum Weiterarbeiten in MuseScore & Co.
 * Weitere Stimmen (Gesang) werden eigene Parts über dem Klavier.
 */
object MusicXmlWriter {
    /** „♫ = ♩³♪“ */
    private const val SWING_SIGN = "<metronome><metronome-note><metronome-type>eighth</metronome-type><metronome-beam number=\"1\">begin</metronome-beam></metronome-note>" +
        "<metronome-note><metronome-type>eighth</metronome-type><metronome-beam number=\"1\">end</metronome-beam></metronome-note><metronome-relation>equals</metronome-relation>" +
        "<metronome-note><metronome-type>quarter</metronome-type><metronome-tuplet type=\"start\"><actual-notes>3</actual-notes><normal-notes>2</normal-notes></metronome-tuplet></metronome-note>" +
        "<metronome-note><metronome-type>eighth</metronome-type><metronome-tuplet type=\"stop\"><actual-notes>3</actual-notes><normal-notes>2</normal-notes></metronome-tuplet></metronome-note></metronome>"

    private class Out { val sb = StringBuilder(); fun line(s: String) { sb.append(s).append('\n') } }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it >= ' ' || it == '\t' }

    /** [everyoneSings]: Der Liedtext steht bei jeder Stimme, nicht nur bei der obersten. */
    fun write(score: Score, tempo: Int = score.tempo, everyoneSings: Boolean = false): String {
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
                o.line("<score-part id=\"P${i + 1}\"><part-name>${esc(name)}</part-name>${kit(score, "P${i + 1}", sts)}</score-part>")
                groups.forEachIndexed { k, (_, to, _) -> if (to == i) o.line("<part-group type=\"stop\" number=\"${k + 1}\"/>") }
            }
            o.line("</part-list>")
            val main = parts.indexOfFirst { 0 in it }
            parts.forEachIndexed { i, sts -> part(o, score, "P${i + 1}", sts, tempo, first = i == 0, directions = i == main, sings = i == 0 || everyoneSings && 1 !in sts) }
            o.line("</score-partwise>")
            return o.sb.toString()
        }
        voices.forEachIndexed { i, _ -> o.line("""<score-part id="P${i + 1}"><part-name>Voice${if (voices.size > 1) " ${i + 1}" else ""}</part-name></score-part>""") }
        o.line("""<score-part id="P${voices.size + 1}"><part-name>${if (score.below?.pedal == true) "Organ" else if (score.drumStaff(piano.firstOrNull() ?: 0)) "Drums" else "Piano"}</part-name>${kit(score, "P${voices.size + 1}", piano)}</score-part>""")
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

    private fun number(f: Float): String = Math.round(f * 100).let { if (it % 100 == 0) "${it / 100}" else "${it / 100f}" }

    private fun part(o: Out, score: Score, id: String, staves: List<Int>, tempo: Int, first: Boolean, directions: Boolean, sings: Boolean = first) {
        o.line("""<part id="$id">""")
        val two = staves.size > 1
        val shift = score.ensemble?.line(staves[0])?.shift
        fun local(staff: Int) = staves.indexOf(staff) + 1
        fun staffTag(staff: Int) = if (two) "<staff>${local(staff)}</staff>" else ""
        val slurFrom = score.slurs.withIndex().groupBy { it.value.from }
        val slurTo = score.slurs.withIndex().groupBy { it.value.to }
        val spanFrom = score.spans.withIndex().groupBy { it.value.from }
        val spanTo = score.spans.withIndex().groupBy { it.value.to }
        val pins = score.hairpins.withIndex().toList()
        val ott = HashMap<Int, Int>()
        // Liedtext gehört zur obersten Stimme; je Taktstelle nur einmal schreiben
        val sungStaff = if (sings) staves.first() else -1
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
            val newVolta = m.volta != 0 && (prev?.volta != m.volta || prev.voltaMore != m.voltaMore || prev.voltaClosed)
            val nums = m.voltas.sorted().joinToString(", ")
            if (m.repeatStart || newVolta) {
                o.line("""<barline location="left">""" + (if (m.repeatStart) "<bar-style>heavy-light</bar-style>" else "") +
                    (if (newVolta) """<ending number="$nums" type="start">${m.voltaLabel}</ending>""" else "") +
                    (if (m.repeatStart) """<repeat direction="forward"/>""" else "") + "</barline>")
            }
            val clefs = staves.filter { prev == null || prevClef(prev, it) != m.clefs[it] }
            val newTime = prev == null || !prev.sameTime(m) || prev.timeSign != m.timeSign
            if (prev == null || prev.fifths != m.fifths || newTime || clefs.isNotEmpty()) {
                o.line("<attributes>" + (if (prev == null) "<divisions>$TPQ</divisions>" else "") +
                    (if (prev == null || prev.fifths != m.fifths) "<key><fifths>${score.key(staves[0], m)}</fifths></key>" else "") +
                    (if (newTime) "<time${when (m.timeSign) { 1 -> " symbol=\"common\""; 2 -> " symbol=\"cut\""; else -> "" }}><beats>${m.timeTop}</beats><beat-type>${m.beatType}</beat-type></time>" else "") +
                    (if (prev == null && two) "<staves>${staves.size}</staves>" else "") +
                    clefs.joinToString("") { clef(m.clefs[it], if (two) local(it) else 0) } +
                    (if (prev == null) staves.filter { it in score.oneLine }.joinToString("") { "<staff-details${if (two) " number=\"${local(it)}\"" else ""}><staff-lines>1</staff-lines></staff-details>" } else "") +
                    (if (prev == null && shift != null) transpose(shift) else "") + "</attributes>")
            }
            for (st in staves) if (prev?.same?.get(st) != m.same[st]) {
                val number = if (two) " number=\"${local(st)}\"" else ""
                o.line("<attributes><measure-style$number><measure-repeat type=\"${if (m.same[st] != null) "start" else "stop"}\">${m.same[st] ?: ""}</measure-repeat></measure-style></attributes>")
            }
            val marks = ArrayList<At>()
            fun dir(tick: Int, inner: String, placement: String = "above", staff: Int = 0, sound: String = "") =
                marks.add(At(tick, """<direction placement="$placement"><direction-type>$inner</direction-type>${staffTag(staff)}$sound</direction>"""))
            fun unit(beat: BeatUnit) = "<beat-unit>${beat.xml}</beat-unit>${if (beat.dot) "<beat-unit-dot/>" else ""}"
            fun metronome(bpm: Float, beat: BeatUnit, printed: Boolean = true) = "<metronome${if (printed) "" else " print-object=\"no\""}>${unit(beat)}<per-minute>${number(bpm / beat.quarters)}</per-minute></metronome>"
            val opening = score.words.firstOrNull { it.kind == WordKind.TEMPO && it.bpm != null && it.measure == 0 && it.tick == 0 }
            if (mi == 0 && first) dir(0, metronome(tempo.toFloat(), opening?.beat ?: BeatUnit.QUARTER, printed = opening?.beat != null), sound = """<sound tempo="$tempo"/>""")
            // Spielweisen einzelner Stimmen („pizz.“) stehen bei ihrer Stimme, alles Übrige bei der ersten
            fun own(w: WordMark) = score.ensemble != null && w.kind == WordKind.TECHNIQUE && w.staff in score.staves
            for (w in score.words.filter { it.measure == mi && own(it) && it.staff in staves }) dir(w.tick, "<words>${esc(w.text)}</words>", if (w.above) "above" else "below", w.staff)
            if (directions) {
                for (w in score.words.filter { it.measure == mi && !own(it) }) when (w.kind) {
                    WordKind.SEGNO -> dir(w.tick, "<segno/>")
                    WordKind.CODA -> dir(w.tick, "<coda/>")
                    WordKind.REHEARSAL -> dir(w.tick, "<rehearsal>${esc(w.text)}</rehearsal>")
                    else -> {
                        val bpm = w.bpm?.takeIf { w !== opening }?.let { it * tempo / score.tempo.coerceAtLeast(1) }
                        val inner = listOfNotNull(w.text.takeIf { it.isNotEmpty() }?.let { "<words>${esc(it)}</words>" }, when {
                            w.beat != null && w.beatTo != null -> "<metronome>${unit(w.beat)}${unit(w.beatTo)}</metronome>"
                            w.swingSign -> SWING_SIGN
                            bpm != null && w.beat != null -> metronome(bpm, w.beat)
                            else -> null
                        })
                        if (inner.isNotEmpty() || bpm != null) dir(w.tick, inner.ifEmpty { listOf("<words/>") }.joinToString("</direction-type><direction-type>"), if (w.above) "above" else "below",
                            (if (w.belowBass) staves.max() else w.staff).coerceAtMost(staves.max()), bpm?.let { """<sound tempo="${number(it)}"/>""" } ?: when (w.kind) {
                                WordKind.SWING -> "<sound><swing><first>2</first><second>1</second><swing-type>${if (WordKind.swings16(w.text)) "16th" else "eighth"}</swing-type></swing></sound>"
                                WordKind.STRAIGHT -> "<sound><swing><straight/></swing></sound>"
                                else -> ""
                            })
                        if (w.untilMeasure >= 0) dir(w.tick, """<dashes type="start" number="1"/>""", if (w.above) "above" else "below", w.staff.coerceAtMost(staves.max()))
                    }
                }
                for (w in score.words.filter { it.untilMeasure == mi }) dir(w.untilTick, """<dashes type="stop" number="1"/>""", if (w.above) "above" else "below", w.staff.coerceAtMost(staves.max()))
                for (c in score.written.chordSymbols.filter { it.measure == mi }) harmony(c.text)?.let { marks.add(At(c.tick, it)) }
                for (f in score.figures.filter { it.measure == mi }) marks.add(At(f.tick, "<figured-bass>" + f.rows.joinToString("") { FiguredBass.xml(it) } + "</figured-bass>"))
                for (d in score.dynamics.filter { it.measure == mi }) dir(d.tick,
                    "<dynamics>" + (if (d.text in KNOWN) "<${d.text}/>" else "<other-dynamics>${esc(d.text)}</other-dynamics>") + "</dynamics>", "below", d.staff.coerceAtMost(staves.max()))
                for ((k, h) in pins) {
                    if (h.endMeasure == mi) dir(h.endTick, """<wedge type="stop" number="${k % 6 + 1}"/>""", "below")
                    if (h.measure == mi) dir(h.tick, """<wedge type="${if (h.cresc) "crescendo" else "diminuendo"}" number="${k % 6 + 1}"/>""", "below")
                }
                for (p in score.pedals.filter { it.measure == mi }) dir(p.tick,
                    """<pedal type="${when (p.type) { PedalType.DOWN -> "start"; PedalType.CHANGE -> "change"; PedalType.UP -> "stop" }}" line="${if (p.sign) "no" else "yes"}" sign="${if (p.sign) "yes" else "no"}"/>""", "below", staves.max())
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
                        chord(o, if (c.staff in score.oneLine) c.copy(notes = c.notes.map { n -> if (n.drum > 0) n.copy(pitch = n.pitch.shiftDiatonic(-4)) else n }) else c, m, v, staffTag(staff), slurFrom[c.id]?.map { it.index } ?: emptyList(), slurTo[c.id]?.map { it.index } ?: emptyList(),
                            if (staff == sungStaff && !c.isRest) lyrics.remove(mi to c.start) ?: emptyList() else emptyList(), syllabic,
                            (spanTo[c.id]?.map { Triple(it.value.kind, it.index % 6 + 1, "stop") } ?: emptyList()) + (spanFrom[c.id]?.map { Triple(it.value.kind, it.index % 6 + 1, "start") } ?: emptyList()), id)
                        cursor = c.start + c.duration
                    }
                }
            }
            move(m.length)
            val next = score.measures.getOrNull(mi + 1)
            val lastBar = m.finalBar || next == null
            val endVolta = m.volta != 0 && (m.voltaClosed || next?.volta != m.volta || next.voltaMore != m.voltaMore)
            if (m.repeatEnd || lastBar || endVolta || m.bar != BarStyle.NORMAL || m.barFermata) o.line("""<barline location="right">""" +
                (if (m.repeatEnd || lastBar) "<bar-style>light-heavy</bar-style>" else if (m.bar != BarStyle.NORMAL) "<bar-style>${m.bar.xml}</bar-style>" else "") +
                (if (m.barFermata) "<fermata/>" else "") +
                (if (endVolta) """<ending number="$nums" type="${if (m.voltaClosed) "stop" else "discontinue"}"/>""" else "") +
                (if (m.repeatEnd) """<repeat direction="backward"${if (m.times > 2) " times=\"${m.times}\"" else ""}/>""" else "") + "</barline>")
            o.line("</measure>")
        }
        o.line("</part>")
    }

    /** Schlüssel, der am Ende von [m] gilt. */
    private fun prevClef(m: Measure, staff: Int): Clef = m.clefAt(staff, Int.MAX_VALUE)

    private fun clef(c: Clef, number: Int) =
        "<clef${if (number > 0) " number=\"$number\"" else ""}><sign>${c.sign}</sign><line>${c.line}</line>${if (c.octave != 0) "<clef-octave-change>${c.octave}</clef-octave-change>" else ""}</clef>"

    /** Ganze Oktaven stehen im MusicXML für sich (Tenorsaxophon: −2 Halbtöne und eine Oktave). */
    private fun transpose(s: Shift): String {
        val octaves = s.chromatic / 12
        return "<transpose><diatonic>${s.diatonic - 7 * octaves}</diatonic><chromatic>${s.chromatic - 12 * octaves}</chromatic>" +
            (if (octaves != 0) "<octave-change>$octaves</octave-change>" else "") + "</transpose>"
    }

    private val KNOWN = setOf("p", "pp", "ppp", "pppp", "f", "ff", "fff", "ffff", "mp", "mf", "sf", "sfp", "fp", "rf", "rfz", "sfz", "sffz", "fz")

    /** Schlagzeugzeile: jedes benutzte Instrument mit seiner Taste. */
    private fun kit(score: Score, id: String, staves: List<Int>): String {
        val used = score.measures.flatMap { m -> m.chords.filter { it.staff in staves }.flatMap { c -> c.notes.map { it.drum } } }.filter { it > 0 }.toSortedSet()
        return used.joinToString("") { "<score-instrument id=\"$id-I$it\"><instrument-name>Drum $it</instrument-name></score-instrument>" } +
            used.joinToString("") { "<midi-instrument id=\"$id-I$it\"><midi-channel>10</midi-channel><midi-unpitched>${it + 1}</midi-unpitched></midi-instrument>" }
    }

    private fun tone(n: Note) = if (n.drum > 0) "<unpitched><display-step>${"CDEFGAB"[n.pitch.step]}</display-step><display-octave>${n.pitch.octave}</display-octave></unpitched>"
        else if (n.micro == 0) pitch(n.pitch) else pitch(n.pitch, "${n.quarters / 2f}")

    private fun pitch(p: Pitch, alter: String) = "<pitch><step>${"CDEFGAB"[p.step]}</step><alter>$alter</alter><octave>${p.octave}</octave></pitch>"

    private fun pitch(p: Pitch) = "<pitch><step>${"CDEFGAB"[p.step]}</step>${if (p.alter != 0) "<alter>${p.alter}</alter>" else ""}<octave>${p.octave}</octave></pitch>"

    private fun chord(o: Out, c: Chord, m: Measure, voice: Int, staff: String, starts: List<Int>, stops: List<Int>, lyrics: List<Lyric>, syllabic: (Lyric) -> String,
                      spans: List<Triple<SpanKind, Int, String>> = emptyList(), partId: String = "") {
        // Liedtext an der ersten Note des Akkords
        val sung = lyrics.sortedBy { it.verse }.joinToString("") { l ->
            """<lyric number="${l.verse}"><syllabic>${syllabic(l)}</syllabic><text>${esc(l.text)}</text></lyric>"""
        }
        fun graces(after: Boolean) {
            for (g in c.graces) if (g.after == after) g.notes.forEachIndexed { i, p ->
                o.line("""<note><grace slash="${if (g.slash) "yes" else "no"}"/>${if (i > 0) "<chord/>" else ""}${pitch(p)}<voice>$voice</voice><type>${g.type.xml}</type>$staff</note>""")
            }
        }
        graces(after = false)
        val mod = if (Orn.TREMOLO_TO in c.orn || Orn.TREMOLO_FROM in c.orn) "<time-modification><actual-notes>2</actual-notes><normal-notes>1</normal-notes></time-modification>" else if (c.tuplet == 0) "" else {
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
                (if (whole) "" else "<type>${c.type.xml}</type>$dots$mod") + staff + (if (Orn.FERMATA in c.orn) "<notations>${NoteSigns.fermata(c)}</notations>" else "") + "</note>")
            return
        }
        c.notes.forEachIndexed { i, n ->
            val not = StringBuilder()
            if (n.tieStop) not.append("""<tied type="stop"/>""")
            if (n.tieStart) not.append("""<tied type="start"/>""")
            if (i == 0) {
                for (k in stops) not.append("""<slur type="stop" number="${k % 6 + 1}"/>""")
                for (k in starts) not.append("""<slur type="start" number="${k % 6 + 1}"/>""")
                if (Orn.FERMATA in c.orn) not.append(NoteSigns.fermata(c))
                not.append(NoteSigns.lines(spans))
                val orn = buildString {
                    if (Orn.TRILL in c.orn) append("<trill-mark/>"); if (Orn.MORDENT in c.orn) append("<mordent/>")
                    if (Orn.PRALL in c.orn) append(if (Orn.PRALL_LONG in c.orn) "<inverted-mordent long=\"yes\"/>" else "<inverted-mordent/>"); if (Orn.TURN in c.orn) append("<turn/>")
                    if (Orn.TURN_INV in c.orn) append("<inverted-turn/>"); append(NoteSigns.ornaments(c, spans))
                }
                if (orn.isNotEmpty()) not.append("<ornaments>$orn</ornaments>")
                val art = buildString {
                    if (Orn.MARCATO in c.orn) append("<strong-accent/>") else if (c.accent) append("<accent/>")
                    if (Orn.STACCATISSIMO in c.orn) append("<staccatissimo/>") else if (c.staccato) append("<staccato/>")
                    if (Orn.TENUTO in c.orn) append("<tenuto/>"); if (Orn.BREATH in c.orn) append("<breath-mark/>")
                    append(NoteSigns.articulations(c))
                }
                if (art.isNotEmpty()) not.append("<articulations>$art</articulations>")
            }
            val tech = (if (i == 0) NoteSigns.technical(c) else "") + (n.finger?.let { "<fingering>$it</fingering>" } ?: "") + (n.finger2?.let { "<fingering substitution=\"yes\">$it</fingering>" } ?: "")
            if (tech.isNotEmpty()) not.append("<technical>$tech</technical>")
            if (Orn.ARPEGGIO in c.orn) not.append(if (Orn.ARPEGGIO_DOWN in c.orn) "<arpeggiate direction=\"down\"/>" else "<arpeggiate/>")
            if (Orn.NON_ARPEGGIO in c.orn && c.notes.size > 1 && (i == 0 || i == c.notes.lastIndex)) not.append("<non-arpeggiate type=\"${if (i == 0) "bottom" else "top"}\"/>")
            o.line("<note>" + (if (i > 0) "<chord/>" else "") + tone(n) + "<duration>${c.duration}</duration>" +
                (if (n.tieStop) """<tie type="stop"/>""" else "") + (if (n.tieStart) """<tie type="start"/>""" else "") +
                (if (n.drum > 0) "<instrument id=\"$partId-I${n.drum}\"/>" else "") +
                "<voice>$voice</voice><type>${c.type.xml}</type>$dots$mod${NoteSigns.headXml(n.head)}$staff" + (if (i == 0) beam else "") +
                (if (not.isNotEmpty()) "<notations>$not</notations>" else "") + (if (i == 0) sung else "") + "</note>")
        }
        graces(after = true)
    }

    /** „F#m7/C#“ → harmony; unbekannte Endungen bleiben als Text erhalten. */
    private fun harmony(text: String): String? {
        if (text == ChordText.NO_CHORD) return "<harmony><root><root-step text=\"\">C</root-step></root><kind text=\"N.C.\">none</kind></harmony>"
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
