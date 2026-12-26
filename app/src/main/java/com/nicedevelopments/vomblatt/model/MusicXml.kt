package com.nicedevelopments.vomblatt.model

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Liest MusicXML (partwise) in das App-Modell: Klavier mit ein oder zwei Systemen, dazu weitere Stimmen (Gesang …)
 * als eigene Systeme darüber. Versteht auch die `imgpos`-Kommentare von homr.
 */
object MusicXml {

    fun parse(input: InputStream, fallbackTitle: String = "Ohne Titel"): Score {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        // Externe DTDs nicht laden (MusicXML-Dateien verweisen oft darauf); Android kennt die Option nicht immer.
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        val doc = f.newDocumentBuilder().parse(input)
        val root = doc.documentElement
        val title = root.child("work")?.child("work-title")?.text()?.takeIf { it.isNotBlank() }
            ?: root.child("movement-title")?.text()?.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val parts = root.children("part")
        if (parts.isEmpty()) return Score(title, 100, emptyList())
        val pianoParts = pianoParts(root)
        // Blatt aus mehreren Fotos: jede Seite für sich zuordnen (die Erkennung gruppiert die Systeme je Seite neu)
        val pages = parts.first().children("measure").map { it.getAttribute(PAGE) }
        val layouts = pages.distinct().associateWith { page -> arrange(parts, page, pianoParts) }
        val staffCount = layouts.values.maxOf { it.count }

        var nextId = 1L
        val perPart = parts.mapIndexed { pi, part ->
            readPart(part, title, nextId, staffCount) { page, local -> layouts[page]?.map?.get(pi to local) }.also { r ->
                nextId = (r.measures.flatMap { it.chords }.maxOfOrNull { it.id } ?: (nextId - 1)) + 1
            }
        }
        if (perPart.size == 1) return Upbeat.mark(perPart[0], implicitMeasures(parts[0]))
        return Upbeat.mark(join(perPart, layouts.values.first(), staffCount), implicitMeasures(parts[0]))
    }

    /** Attribut an Takten zusammengeführter Seiten ([com.nicedevelopments.vomblatt.data.PageMerge]). */
    const val PAGE = "notescan-page"

    private fun implicitMeasures(part: Element): Set<Int> =
        part.children("measure").mapIndexedNotNull { i, m -> i.takeIf { m.getAttribute("implicit") == "yes" } }.toSet()

    /** Nummern der Parts, die laut Stimmenliste ein Tasteninstrument sind. */
    private fun pianoParts(root: Element): Set<Int> {
        val ids = root.child("part-list")?.children("score-part")?.filter { sp ->
            val text = (sp.child("part-name")?.text() ?: "") + " " + (sp.descendant("instrument-sound")?.text() ?: "")
            Regex("piano|klavier|keyboard|flügel|pianoforte|фортепиано|ピアノ|피아노|钢琴", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }?.map { it.getAttribute("id") }?.toSet() ?: emptySet()
        return root.children("part").mapIndexedNotNull { i, p -> i.takeIf { p.getAttribute("id") in ids } }.toSet()
    }

    /** Zuordnung (Part, System darin) → System der App. */
    private class Arrangement(val map: Map<Pair<Int, Int>, Int>, val count: Int)

    /**
     * Welche Systeme sind das Klavier? Ein Part mit zwei Systemen, deren unteres Bassschlüssel hat (bei mehreren der als
     * Klavier benannte); sonst die letzten beiden Systeme, wenn das letzte Bassschlüssel hat – die Erkennung fasst
     * Gesang und rechte Hand gern zu einem Part zusammen. Alles Übrige sind weitere Stimmen darüber.
     */
    private fun arrange(parts: List<Element>, page: String, piano: Set<Int>): Arrangement {
        class St(val part: Int, val local: Int, val bass: Boolean)
        val all = ArrayList<St>()
        parts.forEachIndexed { pi, p ->
            val ms = p.children("measure").filter { it.getAttribute(PAGE) == page }
            val attrs = ms.flatMap { it.children("attributes") }
            val notes = ms.flatMap { m -> m.children("note") }
            if (notes.isEmpty()) return@forEachIndexed
            val n = maxOf(
                attrs.mapNotNull { it.child("staves")?.text()?.trim()?.toIntOrNull() }.maxOrNull() ?: 1,
                notes.mapNotNull { it.child("staff")?.text()?.trim()?.toIntOrNull() }.maxOrNull() ?: 1,
            ).coerceIn(1, 4)
            for (k in 0 until n) {
                val clef = attrs.flatMap { it.children("clef") }.firstOrNull { (it.getAttribute("number").toIntOrNull() ?: 1) - 1 == k }
                all.add(St(pi, k, clef?.child("sign")?.text()?.trim() == "F"))
            }
        }
        if (all.isEmpty()) return Arrangement(mapOf((0 to 0) to 0, (0 to 1) to 1), 2)
        fun pair(i: Int) = i + 1 < all.size && all[i].part == all[i + 1].part
        val idx = all.indices
        val right = idx.firstOrNull { pair(it) && all[it + 1].bass && all[it].part in piano }
            ?: idx.firstOrNull { pair(it) && all[it + 1].bass }
            ?: (all.size - 2).takeIf { it >= 0 && all[it + 1].bass && !all[it].bass }
            ?: idx.firstOrNull { pair(it) && all[it].part in piano }
            ?: idx.firstOrNull { pair(it) }
        val map = HashMap<Pair<Int, Int>, Int>()
        val main = right ?: idx.firstOrNull { all[it].part in piano } ?: (all.size - 1)
        map[all[main].part to all[main].local] = 0
        if (right != null) map[all[right + 1].part to all[right + 1].local] = 1
        var extra = 2
        for (st in all) if ((st.part to st.local) !in map) { if (extra < MAX_STAVES) map[st.part to st.local] = extra; extra++ }
        return Arrangement(map, minOf(extra, MAX_STAVES))
    }

    private const val MAX_STAVES = 8

    /** Parts taktweise zusammenlegen; Anweisungen stehen oft in mehreren Stimmen und zählen nur einmal. */
    private fun join(all: List<Score>, arr: Arrangement, staffCount: Int): Score {
        val lead = all[arr.map.entries.first { it.value == 0 }.key.first]
        val n = all.maxOf { it.measures.size }
        val ms = (0 until n).map { i ->
            val here = all.mapNotNull { it.measures.getOrNull(i) }
            val base = lead.measures.getOrNull(i)?.takeIf { it.chords.isNotEmpty() } ?: here.firstOrNull { it.chords.isNotEmpty() } ?: here.first()
            base.copy(
                clefs = (0 until staffCount).map { st -> here.firstOrNull { m -> m.chords.any { it.staff == st } }?.clefs?.get(st) ?: if (st == 1) Clef.BASS else Clef.TREBLE },
                chords = here.flatMap { it.chords }.sortedWith(compareBy({ it.staff }, { it.voice }, { it.start })),
                clefChanges = here.flatMap { it.clefChanges },
                repeatStart = here.any { it.repeatStart }, repeatEnd = here.any { it.repeatEnd }, finalBar = here.any { it.finalBar },
                volta = here.maxOf { it.volta }, voltaClosed = here.any { it.voltaClosed },
            )
        }
        val order = listOf(lead) + all.filter { it !== lead }
        return lead.copy(
            tempo = order.firstOrNull { it.tempo != 100 }?.tempo ?: 100, measures = ms,
            pedals = order.firstOrNull { it.pedals.isNotEmpty() }?.pedals ?: emptyList(),
            dynamics = order.firstOrNull { it.dynamics.isNotEmpty() }?.dynamics ?: emptyList(),
            hairpins = order.firstOrNull { it.hairpins.isNotEmpty() }?.hairpins ?: emptyList(),
            slurs = all.flatMap { it.slurs },
            // der Text steht bei der Gesangsstimme, nicht beim Klavier; im Chorsatz oft bei jeder Stimme
            lyrics = order.maxBy { it.lyrics.size }.lyrics,
            words = order.flatMap { it.words }.distinctBy { Triple(it.measure, it.tick, it.kind) }.map { if (it.staff > 1) it.copy(staff = 0) else it },
            chordSymbols = order.flatMap { it.chordSymbols }.distinctBy { it.measure to it.tick },
        )
    }

    private fun readPart(part: Element, title: String, firstId: Long, staffCount: Int, staffOf: (String, Int) -> Int?): Score {

        var divisions = 1
        var beats = 4
        var beatType = 4
        var fifths = 0
        val clefs = Array(maxOf(2, staffCount)) { if (it == 1) Clef.BASS else Clef.TREBLE }
        var tempo = 0
        var nextId = firstId

        val measures = mutableListOf<Measure>()
        val pedals = mutableListOf<PedalMark>()
        val dynamics = mutableListOf<DynamicMark>()
        val slurs = mutableListOf<Slur>()
        val openSlurs = HashMap<String, Long>()
        val pendingGraces = HashMap<Int, MutableList<Pitch>>()
        val ottava = IntArray(maxOf(2, staffCount))
        var volta = 0
        val words = mutableListOf<WordMark>()
        val chordSymbols = mutableListOf<ChordSymbol>()
        val hairpins = mutableListOf<Hairpin>()
        val lyrics = mutableListOf<Lyric>()
        val openWedges = HashMap<String, Triple<Int, Int, Boolean>>()
        for (mEl in part.children("measure")) {
            val page = mEl.getAttribute(PAGE)
            fun staffAt(text: String?): Int? = staffOf(page, (text?.trim()?.toIntOrNull() ?: 1) - 1)
            var cursor = 0
            var lastStart = 0
            var repeatStart = false
            var repeatEnd = false
            var finalBar = false
            var clefsAtStart: List<Clef>? = null
            val clefChanges = ArrayList<ClefChange>()
            var measureVolta = volta
            var voltaClosed = false
            // Zwischenspeicher: (staff, voice, start) -> Akkord im Aufbau
            data class Building(
                val staff: Int, val voice: Int, val start: Int, val type: NoteType, val dots: Int,
                val duration: Int, val notes: MutableList<Note>, var accent: Boolean, var staccato: Boolean,
                val beam: Beam, val rest: Boolean, val measureRest: Boolean,
                val id: Long, val orn: MutableSet<Orn>, val tuplet: Int, val graces: List<Pitch>, val ottava: Int,
            )
            val built = mutableListOf<Building>()
            var current: Building? = null

            for (n in mEl.childNodesList()) {
                if (n !is Element) continue
                when (n.tagName) {
                    "attributes" -> {
                        n.child("divisions")?.text()?.toIntOrNull()?.let { divisions = it }
                        n.child("key")?.child("fifths")?.text()?.toIntOrNull()?.let { fifths = it }
                        n.child("time")?.let { t ->
                            t.child("beats")?.text()?.trim()?.toIntOrNull()?.let { beats = it }
                            t.child("beat-type")?.text()?.trim()?.toIntOrNull()?.let { beatType = it }
                        }
                        for (c in n.children("clef")) {
                            val num = staffAt(c.getAttribute("number")) ?: continue
                            val clef = if (c.child("sign")?.text() == "F") Clef.BASS else Clef.TREBLE
                            if (cursor == 0) clefs[num] = clef
                            else {
                                // Schlüsselwechsel mitten im Takt: ab hier im Takt, danach als Schlüssel der Folgetakte
                                clefsAtStart = clefsAtStart ?: clefs.toList()
                                clefs[num] = clef
                                clefChanges.add(ClefChange(cursor, num, clef))
                            }
                        }
                    }
                    "direction" -> {
                        n.descendant("pedal")?.let { pd ->
                            val off = ticks(n.child("offset")?.text(), divisions)
                            val type = when (pd.getAttribute("type")) {
                                "start" -> PedalType.DOWN; "change" -> PedalType.CHANGE
                                "stop" -> PedalType.UP; else -> null
                            }
                            if (type != null) pedals.add(PedalMark(measures.size, (cursor + off).coerceAtLeast(0), type))
                        }
                        val dirStaff = staffAt(n.child("staff")?.text()) ?: 0
                        val dirTick = (cursor + ticks(n.child("offset")?.text(), divisions)).coerceAtLeast(0)
                        for (dt in n.children("direction-type")) {
                            dt.child("dynamics")?.let { dyn ->
                                for (d in dyn.childNodesList().filterIsInstance<Element>()) {
                                    val text = if (d.tagName == "other-dynamics") d.text().trim() else d.tagName
                                    if (text.isNotEmpty()) dynamics.add(DynamicMark(measures.size, dirTick, dirStaff, text))
                                }
                            }
                            for (wEl in dt.children("words")) {
                                val text = wEl.text().trim()
                                WordKind.of(text)?.let { words.add(WordMark(measures.size, dirTick, dirStaff, text, it)) }
                            }
                            dt.child("rehearsal")?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                words.add(WordMark(measures.size, dirTick, 0, it, WordKind.REHEARSAL))
                            }
                            if (dt.child("segno") != null) words.add(WordMark(measures.size, dirTick, 0, "Segno", WordKind.SEGNO))
                            if (dt.child("coda") != null) words.add(WordMark(measures.size, dirTick, 0, "Coda", WordKind.CODA))
                            dt.child("wedge")?.let { wd ->
                                val key = wd.getAttribute("number").ifEmpty { "1" }
                                when (wd.getAttribute("type")) {
                                    "crescendo" -> openWedges[key] = Triple(measures.size, dirTick, true)
                                    "diminuendo" -> openWedges[key] = Triple(measures.size, dirTick, false)
                                    "stop" -> openWedges.remove(key)?.let { (m0, t0, cr) -> hairpins.add(Hairpin(m0, t0, measures.size, dirTick, cr)) }
                                }
                            }
                            dt.child("octave-shift")?.let { os ->
                                val st = staffAt(n.child("staff")?.text() ?: os.getAttribute("number")) ?: 0
                                val size = os.getAttribute("size").toIntOrNull() ?: 8
                                // MusicXML nennt die Richtung, in die notiert wird: „down“ = 8va
                                ottava[st] = when (os.getAttribute("type")) { "down" -> size / 7; "up" -> -(size / 7); else -> 0 }
                            }
                        }
                        n.descendant("sound")?.getAttribute("tempo")?.toDoubleOrNull()?.let { tempo = it.toInt() }
                        n.descendant("per-minute")?.text()?.toDoubleOrNull()?.let { if (tempo == 0) tempo = it.toInt() }
                    }
                    "harmony" -> {
                        val root = n.child("root")
                        val step = root?.child("root-step")?.text()?.trim()
                        if (step != null) {
                            val alter = root.child("root-alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                            val kindEl = n.child("kind")
                            val suffix = kindEl?.getAttribute("text")?.takeIf { kindEl.hasAttribute("text") } ?: when (kindEl?.text()?.trim()) {
                                "minor" -> "m"; "dominant" -> "7"; "major-seventh" -> "maj7"; "minor-seventh" -> "m7"
                                "diminished" -> "dim"; "augmented" -> "+"; "suspended-fourth" -> "sus4"; else -> ""
                            }
                            val bass = n.child("bass")?.let { b ->
                                val bs = b.child("bass-step")?.text()?.trim() ?: return@let ""
                                val ba = b.child("bass-alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                                "/" + bs + accName(ba)
                            } ?: ""
                            val off = ticks(n.child("offset")?.text(), divisions)
                            chordSymbols.add(ChordSymbol(measures.size, (cursor + off).coerceAtLeast(0), step + accName(alter) + suffix + bass))
                        }
                    }
                    "sound" -> n.getAttribute("tempo").toDoubleOrNull()?.let { tempo = it.toInt() }
                    "backup" -> cursor -= ticks(n.child("duration")?.text(), divisions)
                    "forward" -> cursor += ticks(n.child("duration")?.text(), divisions)
                    "barline" -> {
                        val rep = n.child("repeat")?.getAttribute("direction")
                        if (rep == "forward") repeatStart = true
                        if (rep == "backward") repeatEnd = true
                        n.child("ending")?.let { e ->
                            val num = Regex("\\d+").find(e.getAttribute("number"))?.value?.toIntOrNull() ?: 1
                            when (e.getAttribute("type")) {
                                "start" -> { volta = num; measureVolta = num }
                                "stop" -> { volta = 0; voltaClosed = true }
                                "discontinue" -> volta = 0
                            }
                        }
                        val style = n.child("bar-style")?.text()
                        if (style == "light-heavy" || style == "heavy-heavy") finalBar = true
                    }
                    "note" -> {
                        if (n.child("cue") != null) continue
                        if (n.child("grace") != null) {
                            // Vorschlag: merken und dem nächsten Akkord derselben Hand mitgeben
                            val p = n.child("pitch") ?: continue
                            if (n.child("chord") != null) continue // nur der Hauptton eines Vorschlag-Akkords
                            val st = staffAt(n.child("staff")?.text()) ?: continue
                            val step = Pitch.STEP_LETTERS.indexOf(p.child("step")?.text()?.trim()?.uppercase() ?: "C").coerceAtLeast(0)
                            val oct = p.child("octave")?.text()?.trim()?.toIntOrNull() ?: 4
                            val alter = p.child("alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                            pendingGraces.getOrPut(st) { mutableListOf() }.add(Pitch(step, oct, alter))
                            continue
                        }
                        val isChord = n.child("chord") != null
                        val dur = ticks(n.child("duration")?.text(), divisions)
                        val voice = n.child("voice")?.text()?.toIntOrNull() ?: 1
                        val start = if (isChord) lastStart else cursor
                        if (!isChord) { lastStart = cursor; cursor += dur }
                        val staff = staffAt(n.child("staff")?.text()) ?: continue

                        for (ly in n.children("lyric")) {
                            // mehrere <text> (Elision „la‿alma“) gehören zu einer Silbe
                            val text = ly.children("text").joinToString(" ") { it.text().trim() }.trim()
                            val verse = Regex("\\d+").find(ly.getAttribute("number"))?.value?.toIntOrNull() ?: 1
                            if (text.isNotEmpty()) lyrics.add(Lyric(measures.size, start.coerceAtLeast(0), verse, text, ly.children("syllabic").lastOrNull()?.text()?.trim() in setOf("begin", "middle")))
                        }

                        val restEl = n.child("rest")
                        val dots = n.children("dot").size
                        val timeMod = n.child("time-modification")
                        val type = NoteType.fromXml(n.child("type")?.text()) ?: run {
                            // Ohne <type>: aus der Dauer schließen (bei Triolen auf den Notenwert hochrechnen)
                            val actual = timeMod?.child("actual-notes")?.text()?.toIntOrNull() ?: 1
                            val normal = timeMod?.child("normal-notes")?.text()?.toIntOrNull() ?: 1
                            NoteType.forTicks(dur * actual / normal).first
                        }
                        val notations = n.child("notations")
                        val art = notations?.child("articulations")
                        val accent = art?.child("accent") != null || art?.child("strong-accent") != null
                        val staccato = art?.child("staccato") != null || art?.child("staccatissimo") != null
                        val orn = mutableSetOf<Orn>()
                        val ornEl = notations?.child("ornaments")
                        if (art?.child("tenuto") != null) orn.add(Orn.TENUTO)
                        if (art?.child("staccatissimo") != null) orn.add(Orn.STACCATISSIMO)
                        if (art?.child("strong-accent") != null) orn.add(Orn.MARCATO)
                        if (art?.child("breath-mark") != null || art?.child("caesura") != null) orn.add(Orn.BREATH)
                        if (notations?.child("fermata") != null) orn.add(Orn.FERMATA)
                        if (notations?.child("arpeggiate") != null) orn.add(Orn.ARPEGGIO)
                        if (ornEl?.child("trill-mark") != null) orn.add(Orn.TRILL)
                        // homr legt „mordent“ unter articulations ab – beide Orte gelten lassen
                        if (ornEl?.child("mordent") != null || art?.child("mordent") != null) orn.add(Orn.MORDENT)
                        if (ornEl?.child("inverted-mordent") != null) orn.add(Orn.PRALL)
                        if (ornEl?.child("turn") != null) orn.add(Orn.TURN)
                        if (ornEl?.child("inverted-turn") != null) orn.add(Orn.TURN_INV)
                        if (ornEl?.child("tremolo") != null) orn.add(Orn.TREMOLO)
                        val actualNotes = timeMod?.child("actual-notes")?.text()?.trim()?.toIntOrNull()
                        val normalNotes = timeMod?.child("normal-notes")?.text()?.trim()?.toIntOrNull()
                        val tuplet = if (actualNotes != null && actualNotes != normalNotes) actualNotes else 0
                        val beam = when (n.children("beam").firstOrNull { it.getAttribute("number").let { a -> a.isEmpty() || a == "1" } }?.text()) {
                            "begin" -> Beam.BEGIN; "continue" -> Beam.CONTINUE; "end" -> Beam.END; else -> Beam.NONE
                        }

                        var note: Note? = null
                        if (restEl == null) {
                            val p = n.child("pitch")
                            if (p != null) {
                                val step = Pitch.STEP_LETTERS.indexOf(p.child("step")?.text()?.trim()?.uppercase() ?: "C").coerceAtLeast(0)
                                val oct = p.child("octave")?.text()?.trim()?.toIntOrNull() ?: 4
                                val alter = p.child("alter")?.text()?.trim()?.toDoubleOrNull()?.toInt() ?: 0
                                val ties = n.children("tie").map { it.getAttribute("type") } +
                                    (notations?.children("tied")?.map { it.getAttribute("type") } ?: emptyList())
                                val pos = imgPos(n)
                                note = Note(
                                    Pitch(step, oct, alter),
                                    tieStart = "start" in ties, tieStop = "stop" in ties,
                                    imgX = pos?.first, imgY = pos?.second,
                                    finger = notations?.child("technical")?.child("fingering")?.text()?.trim()?.toIntOrNull()?.takeIf { it in 0..5 },
                                )
                            }
                        }

                        val cur = current
                        val target: Building
                        if (isChord && cur != null && cur.staff == staff) {
                            note?.let { cur.notes.add(it) }
                            cur.accent = cur.accent || accent
                            cur.staccato = cur.staccato || staccato
                            cur.orn.addAll(orn)
                            target = cur
                        } else {
                            val b = Building(
                                staff, voice, start, type, dots, dur, mutableListOf<Note>().also { l -> note?.let { l.add(it) } },
                                accent, staccato, beam, rest = restEl != null,
                                measureRest = restEl?.getAttribute("measure") == "yes",
                                id = nextId++, orn = orn, tuplet = tuplet,
                                graces = if (restEl == null) pendingGraces.remove(staff)?.toList() ?: emptyList() else emptyList(),
                                ottava = ottava[staff],
                            )
                            built.add(b); current = b; target = b
                        }
                        // Bindebögen: Anfang merken, beim Ende verbinden (Schlüssel: Hand + Bogennummer)
                        for (sl in notations?.children("slur") ?: emptyList()) {
                            val key = "$staff/" + sl.getAttribute("number").ifEmpty { "1" }
                            when (sl.getAttribute("type")) {
                                "start" -> openSlurs[key] = target.id
                                "stop" -> openSlurs.remove(key)?.let { from -> if (from != target.id) slurs.add(Slur(from, target.id)) }
                            }
                        }
                    }
                }
            }

            val m = Measure(
                beats = beats, beatType = beatType, fifths = fifths,
                clefs = clefsAtStart ?: clefs.toList(),
                clefChanges = clefChanges.filter { ch -> ch.tick > 0 }.groupBy { it.staff to it.tick }.map { it.value.last() },
                chords = emptyList(), repeatStart = repeatStart, repeatEnd = repeatEnd, finalBar = finalBar,
                volta = measureVolta, voltaClosed = voltaClosed && measureVolta != 0,
            )
            val chords = built.map { b ->
                val wholeRest = b.rest && (b.measureRest || (b.type == NoteType.WHOLE && b.duration >= m.length) || b.duration == m.length && built.count { it.staff == b.staff } == 1)
                Chord(
                    id = b.id, staff = b.staff, voice = b.voice, start = b.start, type = b.type, dots = b.dots,
                    notes = b.notes.sortedBy { it.pitch.diatonic }, accent = b.accent, staccato = b.staccato,
                    beam = b.beam, duration = if (wholeRest) m.length else b.duration, wholeMeasureRest = wholeRest,
                    orn = b.orn.toSet(), tuplet = b.tuplet, graces = b.graces, ottava = b.ottava,
                )
            }.sortedWith(compareBy({ it.staff }, { it.voice }, { it.start }))
            measures.add(m.copy(chords = normalizeVoices(chords)))
        }
        // Ohne Metronomzahl: Tempowort („Andante“) als Anhalt nehmen
        if (tempo !in 20..300) words.firstOrNull { it.kind == WordKind.TEMPO }?.let { w -> WordKind.tempoOf(w.text)?.let { tempo = it } }
        return Score(
            title.trim(), if (tempo in 20..300) tempo else 100, measures, pedals, dynamics, slurs,
            words = words, chordSymbols = chordSymbols, hairpins = hairpins, lyrics = lyrics.distinctBy { Triple(it.measure, it.tick, it.verse) },
        )
    }

    /** Stimmen je System durchnummerieren (1, 2 …), damit Darstellung und Bearbeitung nicht von XML-Stimmnummern abhängen. */
    private fun normalizeVoices(chords: List<Chord>): List<Chord> {
        val result = mutableListOf<Chord>()
        for (staff in chords.map { it.staff }.distinct()) {
            val voices = chords.filter { it.staff == staff }.map { it.voice }.distinct().sorted()
            for (c in chords.filter { it.staff == staff }) result.add(c.copy(voice = voices.indexOf(c.voice) + 1))
        }
        return result
    }

    private fun accName(alter: Int) = when (alter) { -1 -> "b"; 1 -> "#"; -2 -> "bb"; 2 -> "##"; else -> "" }

    private fun ticks(text: String?, divisions: Int): Int {
        val d = text?.trim()?.toDoubleOrNull() ?: return 0
        return Math.round(d * TPQ / divisions).toInt()
    }

    private val IMGPOS = Regex("""imgpos:\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)""")

    private fun imgPos(n: Element): Pair<Float, Float>? {
        for (c in n.childNodesList()) {
            if (c.nodeType == Node.COMMENT_NODE) {
                IMGPOS.find(c.nodeValue)?.let { return it.groupValues[1].toFloat() to it.groupValues[2].toFloat() }
            }
        }
        return null
    }

    private fun Node.childNodesList(): List<Node> = (0 until childNodes.length).map { childNodes.item(it) }
    private fun Element.children(tag: String): List<Element> = childNodesList().filterIsInstance<Element>().filter { it.tagName == tag }
    private fun Element.child(tag: String): Element? = childNodesList().firstOrNull { it is Element && it.tagName == tag } as Element?
    private fun Element.descendant(tag: String): Element? = getElementsByTagName(tag).item(0) as Element?
    private fun Element.text(): String = textContent ?: ""
}
