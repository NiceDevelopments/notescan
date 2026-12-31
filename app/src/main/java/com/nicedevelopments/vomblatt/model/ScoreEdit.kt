package com.nicedevelopments.vomblatt.model

/** Korrekturen an einzelnen Noten. Jede Funktion liefert eine neue Partitur. */
object ScoreEdit {

    private fun Score.measureOf(id: Long): Int = measures.indexOfFirst { m -> m.chords.any { it.id == id } }

    /** Balken des Takts zurücksetzen – nach einer Änderung setzt der Notensatz sie neu. */
    private fun Measure.rebeam(): Measure = copy(chords = chords.map { it.copy(beam = Beam.NONE) })

    private fun Score.updateMeasure(index: Int, f: (Measure) -> Measure): Score =
        copy(measures = measures.mapIndexed { i, m -> if (i == index) f(m) else m })

    /** Ton um Stammtonschritte verschieben; das Vorzeichen folgt der Tonart. */
    fun step(score: Score, chordId: Long, noteIndex: Int, steps: Int): Score {
        val mi = score.measureOf(chordId); if (mi < 0) return score
        val fifths = score.measures[mi].fifths
        return score.replaceChord(chordId) { c ->
            c.copy(notes = c.notes.mapIndexed { i, n ->
                if (i != noteIndex) n else {
                    val p = n.pitch.shiftDiatonic(steps)
                    n.moved(p.copy(alter = keyAlter(fifths, p.step)))
                }
            }.sortedBy { it.pitch.diatonic })
        }
    }

    fun setAlter(score: Score, chordId: Long, noteIndex: Int, alter: Int): Score =
        score.replaceChord(chordId) { c ->
            // Vorzeichen, wie es im Notenbild steht – bei transponierenden Stimmen erst auf den notierten Ton umrechnen
            val shift = score.ensemble?.line(c.staff)?.shift
            val key = score.measures[score.measureOf(chordId)].fifths
            fun set(p: Pitch) = if (shift == null) p.copy(alter = alter) else shift.sounding(shift.written(p, key).copy(alter = alter), key)
            c.copy(notes = c.notes.mapIndexed { i, n -> if (i == noteIndex && n.drum == 0) n.copy(pitch = set(n.pitch), micro = 0) else n })
        }

    /**
     * Notenwert ändern. Ging der Takt dieser Stimme auf, bleibt er aufgehend (Fable-Prüfung 19.11.: sonst roter Punkt):
     * Kürzen lässt eine Pause zurück, die folgenden Noten bleiben stehen; Verlängern schiebt die folgenden nach hinten
     * und nimmt dafür Pausen am Taktende weg. Ging er nicht auf (Erkennungsfehler im Rhythmus), rücken die folgenden
     * Ereignisse wie bisher nach.
     */
    fun setDuration(score: Score, chordId: Long, type: NoteType, dots: Int): Score {
        val mi = score.measureOf(chordId); if (mi < 0) return score
        var nextId = score.nextId()
        return score.carryLyrics(mi, chordId) { s -> s.updateMeasure(mi) { m ->
            val c = m.chords.first { it.id == chordId }
            // Triolen, Quintolen … und Tremolopaare klingen kürzer als geschrieben: dieses Verhältnis bleibt
            val written = dotted(c.type.ticks, c.dots)
            val scaled = !c.wholeMeasureRest && written > 0 && (c.tuplet != 0 || Orn.TREMOLO_TO in c.orn || Orn.TREMOLO_FROM in c.orn)
            fun real(ty: NoteType, d: Int) = dotted(ty.ticks, d).let { if (scaled) (it.toLong() * c.duration / written).toInt() else it }
            val newDur = real(type, dots)
            val delta = newDur - c.duration
            val voice = m.chords.filter { it.staff == c.staff && it.voice == c.voice }
            val fitted = !c.wholeMeasureRest && voice.maxOf { it.end } == m.length
            val changed = c.copy(type = type, dots = dots, duration = newDur, wholeMeasureRest = false)
            if (fitted && delta < 0) {
                var at = c.start + newDur
                val rests = if (c.tuplet != 0) pieces(written - dotted(type.ticks, dots)).map { (ty, d) ->
                    Chord(nextId++, c.staff, c.voice, at, ty, d, emptyList(), duration = real(ty, d), tuplet = c.tuplet).also { at += it.duration }
                } else rests(nextId, c.staff, c.voice, at, c.end)
                return@updateMeasure m.copy(chords = m.chords.map { if (it.id == chordId) changed else it } + rests).rebeam()
            }
            var chords = m.chords.map {
                when {
                    it.id == chordId -> changed
                    it.staff == c.staff && it.voice == c.voice && it.start > c.start -> it.copy(start = it.start + delta)
                    else -> it
                }
            }
            if (fitted && delta > 0) {
                // überstehende Pausen am Taktende kürzen bzw. weglassen; Noten bleiben (dann zeigt der Punkt das Zuviel)
                chords = chords.flatMap { ch ->
                    if (ch.staff != c.staff || ch.voice != c.voice || !ch.isRest || ch.end <= m.length) listOf(ch)
                    else if (ch.start >= m.length) emptyList()
                    else {
                        var at = ch.start
                        pieces(m.length - ch.start).map { (ty, d) -> Chord(nextId++, ch.staff, ch.voice, at, ty, d, emptyList()).also { at += dotted(ty.ticks, d) } }
                    }
                }
            }
            // Auftakt: reicht die Note jetzt weiter, wird der unvollständige Takt länger statt „zu voll“
            val grown = if (m.actual > 0) chords.filter { !it.wholeMeasureRest }.maxOf { it.end }.coerceIn(m.actual, m.full) else 0
            val gm = m.copy(actual = if (grown == m.full) 0 else grown)
            gm.copy(chords = chords.filter { !it.isRest || it.start < gm.length }.map { if (it.wholeMeasureRest) it.copy(duration = gm.length) else it }).rebeam()
        } }
    }

    /** Pausen von [from] bis [to]. */
    private fun rests(firstId: Long, staff: Int, voice: Int, from: Int, to: Int): List<Chord> {
        var at = from; var id = firstId
        return pieces(to - from).map { (ty, d) -> Chord(id++, staff, voice, at, ty, d, emptyList()).also { at += dotted(ty.ticks, d) } }
    }

    /** Rücken Noten der gesungenen Stimme in Takt [mi] an eine andere Stelle, gehen ihre Silben mit. */
    private fun Score.carryLyrics(mi: Int, chordId: Long, change: (Score) -> Score): Score {
        val after = change(this)
        val staff = chordById(chordId)?.second?.staff
        if (lyrics.none { it.measure == mi } || staff != sungStaff) return after
        val new = after.measures[mi].chords.associate { it.id to it.start }
        val moved = measures[mi].chords.filter { it.staff == staff && !it.isRest }.mapNotNull { c -> new[c.id]?.takeIf { it != c.start }?.let { c.start to it } }.toMap()
        return if (moved.isEmpty()) after
        else after.copy(lyrics = after.lyrics.map { l -> if (l.measure == mi) moved[l.tick]?.let { l.copy(tick = it) } ?: l else l })
    }

    /** Was im Takt je Hand nicht aufgeht: (System, Ticks) – siehe [Measure.imbalance]. */
    fun balance(m: Measure): List<Pair<Int, Int>> = m.chords.map { it.staff }.distinct().sorted().map { it to m.imbalance(it) }.filter { it.second != 0 }

    /** Was von den Verzierungen auch über einer Pause gilt. */
    private val ON_REST = setOf(Orn.FERMATA, Orn.FERMATA_SHORT, Orn.FERMATA_LONG, Orn.BREATH, Orn.CAESURA)

    /**
     * Einzelnen Ton entfernen; war es der letzte, wird der Akkord zur Pause – ohne Bögen, Vorschläge und Triller. Was davon hinter
     * dem Taktende steht (Takt zu voll), entfällt ganz.
     */
    fun deleteNote(score: Score, chordId: Long, noteIndex: Int): Score {
        val mi = score.measureOf(chordId); if (mi < 0) return score
        val c = score.chordById(chordId)!!.second
        val gone = if (noteIndex < 0 || c.notes.size <= 1) c.notes else listOfNotNull(c.notes.getOrNull(noteIndex))
        var s = score.untie(mi, c, gone)
        if (gone.size < c.notes.size) return s.updateMeasure(mi) { m ->
            m.copy(chords = m.chords.map { if (it.id == chordId) it.copy(notes = it.notes.filterIndexed { i, _ -> i != noteIndex }) else it }).rebeam()
        }
        val length = s.measures[mi].length
        val rest = c.copy(notes = emptyList(), accent = false, staccato = false, orn = c.orn.filter { it in ON_REST }.toSet(), graces = emptyList())
        val left = when {
            c.isRest || c.wholeMeasureRest || c.end <= length -> listOf(rest)
            c.start >= length -> emptyList()
            else -> rests(s.nextId(), c.staff, c.voice, c.start, length).mapIndexed { i, r -> if (i == 0) r.copy(id = c.id) else r }
        }
        s = s.updateMeasure(mi) { m -> m.copy(chords = m.chords.flatMap { if (it.id == chordId) left else listOf(it) }).rebeam() }
        return s.copy(slurs = s.slurs.filter { it.from != chordId && it.to != chordId }, spans = s.spans.filter { it.from != chordId && it.to != chordId })
    }

    /** Haltebögen von und zu den Tönen [gone] des Akkords [c] in Takt [mi] an ihrem anderen Ende lösen. */
    private fun Score.untie(mi: Int, c: Chord, gone: List<Note>): Score {
        val into = gone.filter { it.tieStop }.map { it.pitch.midi }.toSet()
        val out = gone.filter { it.tieStart }.map { it.pitch.midi }.toSet()
        if (into.isEmpty() && out.isEmpty()) return this
        val length = measures[mi].length
        fun Measure.change(on: (Chord) -> Boolean, f: (Note) -> Note) =
            copy(chords = chords.map { x -> if (x.id != c.id && x.staff == c.staff && on(x)) x.copy(notes = x.notes.map(f)) else x })
        val open = { n: Note -> if (n.pitch.midi in into) n.copy(tieStart = false) else n }
        val close = { n: Note -> if (n.pitch.midi in out) n.copy(tieStop = false) else n }
        return copy(measures = measures.mapIndexed { i, m ->
            when {
                i == mi -> m.change({ it.end == c.start }, open).change({ it.start == c.end }, close)
                i == mi - 1 && c.start == 0 -> m.change({ it.end == m.length }, open)
                i == mi + 1 && c.end >= length -> m.change({ it.start == 0 }, close)
                else -> m
            }
        })
    }

    /** Ton zum Akkord hinzufügen (eine Terz über dem obersten) oder aus einer Pause eine Note machen. */
    fun addNote(score: Score, chordId: Long): Score {
        val mi = score.measureOf(chordId); if (mi < 0) return score
        val m = score.measures[mi]
        // Ganztaktige Pause: erst zu einem gewöhnlichen Notenwert machen (Dreivierteltakt: punktierte Halbe), was übrig bleibt, wird Pause
        m.chords.first { it.id == chordId }.takeIf { it.wholeMeasureRest }?.let { c ->
            val (ty, d) = largest(m.length)
            val dur = dotted(ty.ticks, d)
            val more = rests(score.nextId(), c.staff, c.voice, dur, m.length)
            return addNote(score.updateMeasure(mi) { mm ->
                mm.copy(chords = mm.chords.map { if (it.id == chordId) it.copy(start = 0, type = ty, dots = d, duration = dur, wholeMeasureRest = false) else it } + more)
            }, chordId)
        }
        return score.replaceChord(chordId) { c ->
            val base = c.notes.maxByOrNull { it.pitch.diatonic }?.pitch?.shiftDiatonic(2)
                ?: (m.clefAt(c.staff, c.start).bottom + 4).let { score.sounding(it, c.staff, m) }
            val p = base.copy(alter = keyAlter(m.fifths, base.step))
            c.copy(notes = (c.notes + fresh(m, c.staff, c.start, p)).sortedBy { it.pitch.diatonic })
        }
    }

    /** Neuer Ton – auf einer Schlagzeugzeile ein Schlag. */
    private fun fresh(m: Measure, staff: Int, tick: Int, p: Pitch) =
        if (m.clefAt(staff, tick) == Clef.PERCUSSION) Note(p, drum = Drums.at(p.diatonic, Head.NORMAL)) else Note(p)

    /** Pedal an Taktstelle setzen oder – wenn dort schon dieselbe Art steht – entfernen. */
    fun togglePedal(score: Score, measure: Int, tick: Int, press: Boolean): Score {
        val here = score.pedals.firstOrNull { it.measure == measure && it.tick == tick }
        val type = if (!press) PedalType.UP else if (score.pedalDownBefore(measure, tick)) PedalType.CHANGE else PedalType.DOWN
        val rest = score.pedals.filterNot { it.measure == measure && it.tick == tick }
        val result = if (here != null && (here.type == PedalType.UP) == !press) rest else rest + PedalMark(measure, tick, type, sign = score.pedals.isNotEmpty() && score.pedals.count { it.sign } * 2 > score.pedals.size)
        return score.copy(pedals = result.sortedWith(compareBy({ it.measure }, { it.tick })))
    }

    /**
     * Ältere gespeicherte Fassungen kannten Dynamik, Bögen, Verzierungen usw. noch nicht. Diese Zeichen
     * aus dem (neu gelesenen) Erkennungsergebnis übernehmen; Korrekturen des Nutzers bleiben erhalten.
     * Die Akkord-IDs stimmen überein, weil beide Fassungen aus derselben MusicXML-Datei stammen.
     */
    fun upgradeFrom(saved: Score, source: Score): Score {
        val byId = source.measures.flatMap { it.chords }.associateBy { it.id }
        val ids = saved.measures.flatMap { m -> m.chords.map { it.id } }.toSet()
        return saved.copy(
            measures = saved.measures.mapIndexed { mi, m ->
                val sm = source.measures.getOrNull(mi)
                m.copy(
                    volta = sm?.volta ?: 0, voltaClosed = sm?.voltaClosed ?: false, voltaMore = sm?.voltaMore ?: emptyList(), times = sm?.times ?: 0,
                    clefChanges = sm?.clefChanges ?: emptyList(),
                    chords = m.chords.map { c ->
                        val o = byId[c.id] ?: return@map c
                        if (c.isRest != o.isRest) c
                        else c.copy(orn = o.orn, tuplet = o.tuplet, graces = o.graces, ottava = o.ottava, strokes = o.strokes, ornAbove = o.ornAbove, ornBelow = o.ornBelow)
                    },
                )
            },
            dynamics = source.dynamics.filter { it.measure < saved.measures.size },
            slurs = source.slurs.filter { it.from in ids && it.to in ids },
            spans = source.spans.filter { it.from in ids && it.to in ids },
        )
    }

    /** Oktave höher (+1) oder tiefer (−1); das Vorzeichen bleibt. */
    fun octave(score: Score, chordId: Long, noteIndex: Int, dir: Int): Score =
        score.replaceChord(chordId) { c ->
            c.copy(notes = c.notes.mapIndexed { i, n -> if (i == noteIndex) n.pitch.shiftDiatonic(7 * dir).let { if (n.drum > 0) n.moved(it) else n.copy(pitch = it) } else n }
                .sortedBy { it.pitch.diatonic })
        }

    /** Index des Tons [midi] im Akkord – nach einer Änderung folgt die Auswahl dem Ton (die Töne sind nach Höhe sortiert). */
    /** Erster Akkord (nach Takt und Zeit), der in [after] anders ist als in [before] oder neu dazukam. */
    fun changedChord(before: Score, after: Score): Long? {
        val old = before.measures.flatMap { it.chords }.associateBy { it.id }
        for (m in after.measures) for (c in m.chords.sortedBy { it.start }) if (old[c.id] != c) return c.id
        return null
    }

    fun indexOf(score: Score, chordId: Long, midi: Int): Int =
        score.chordById(chordId)?.second?.notes?.indexOfFirst { it.pitch.midi == midi } ?: -1

    /**
     * Zeitlich verschieben: mit dem vorigen (−1) bzw. nächsten (+1) Ereignis derselben Stimme im Takt tauschen.
     * Beide behalten ihre Dauer; der Takt bleibt gleich lang. Am Taktrand passiert nichts.
     */
    fun swapWithNeighbor(score: Score, chordId: Long, dir: Int): Score {
        val mi = score.measureOf(chordId); if (mi < 0) return score
        val m = score.measures[mi]
        val c = m.chords.first { it.id == chordId }
        val voice = m.chords.filter { it.staff == c.staff && it.voice == c.voice }.sortedBy { it.start }
        val k = voice.indexOfFirst { it.id == chordId }
        val o = voice.getOrNull(k + dir) ?: return score
        val (a, b) = if (dir > 0) c to o else o to c // a steht vorn, b dahinter
        val start = a.start
        return score.carryLyrics(mi, chordId) { s -> s.updateMeasure(mi) { mm ->
            mm.copy(chords = mm.chords.map {
                when (it.id) {
                    b.id -> it.copy(start = start)
                    a.id -> it.copy(start = start + b.duration)
                    else -> it
                }
            }).rebeam()
        } }
    }

    /** Dauer in darstellbare Notenwerte zerlegen (größte zuerst, auch punktiert). */
    internal fun pieces(ticks: Int): List<Pair<NoteType, Int>> {
        val cands = NoteType.entries.filter { it != NoteType.BREVE && it != NoteType.HUNDRED_28TH }.flatMap { t -> listOf(t to 1, t to 0) }.sortedByDescending { (t, d) -> dotted(t.ticks, d) }
        val out = ArrayList<Pair<NoteType, Int>>()
        var left = ticks
        while (left > 0) {
            val p = cands.firstOrNull { (t, d) -> dotted(t.ticks, d) <= left } ?: break
            out.add(p); left -= dotted(p.first.ticks, p.second)
        }
        return out
    }

    /** Darstellbar als ein einziger Notenwert? */
    private fun single(ticks: Int): Pair<NoteType, Int>? = pieces(ticks).singleOrNull()?.takeIf { (t, d) -> dotted(t.ticks, d) == ticks }

    /** Der größte Notenwert, der in [ticks] passt. */
    private fun largest(ticks: Int): Pair<NoteType, Int> = pieces(ticks).firstOrNull() ?: (NoteType.SIXTY_FOURTH to 0)

    internal fun Score.nextId(): Long = (measures.flatMap { m -> m.chords.map { it.id } }.maxOrNull() ?: 0L) + 1

    /**
     * Neue Note mit der notierten Stammtonnummer [diatonic] in Takt [measure], System [staff] bei [tick] einsetzen –
     * dort, wo man im Notenbild gedrückt hält. Steht dort schon ein Akkord, kommt der Ton dazu; steht dort eine Pause,
     * wird (ein Teil von) ihr zur Note mit [want] Ticks; mitten in einem Ereignis wird es geteilt. Das Vorzeichen folgt
     * der Tonart. Liefert die neue Partitur und die Auswahl (Akkord, Ton) – oder die alte Partitur und null.
     */
    fun insertAt(score: Score, measure: Int, staff: Int, tick: Int, diatonic: Int, want: Int = TPQ): Pair<Score, Pair<Long, Int>?> {
        val m = score.measures.getOrNull(measure) ?: return score to null
        var t = tick.coerceIn(0, m.length - 1)
        val pitch = score.sounding(diatonic, staff, m)
        val inStaff = m.chords.filter { it.staff == staff }
        fun withNote(c: Chord, p: Pitch): Chord {
            val sounding = Pitch(p.step, p.octave + c.ottava, p.alter) // Tonhöhen sind klingend gespeichert
            if (c.notes.any { it.pitch.midi == sounding.midi }) return c
            return c.copy(notes = (c.notes + fresh(m, staff, t, sounding)).sortedBy { it.pitch.diatonic }, wholeMeasureRest = false)
        }
        fun result(s: Score, id: Long, p: Pitch): Pair<Score, Pair<Long, Int>?> {
            val c = s.chordById(id)?.second ?: return s to null
            val sounding = Pitch(p.step, p.octave + c.ottava, p.alter)
            return s to (id to c.notes.indexOfFirst { it.pitch.midi == sounding.midi })
        }
        // 1. Akkord, der genau hier beginnt: Ton dazu (bzw. Pause wird Note)
        inStaff.firstOrNull { it.start == t && !it.isRest }?.let { c ->
            return result(score.replaceChord(c.id) { withNote(it, pitch) }, c.id, pitch)
        }
        // 2. Ereignis, das hier klingt oder pausiert (eine ganztaktige Pause zählt über den ganzen Takt)
        val cover = inStaff.firstOrNull { (it.start <= t && t < it.end) || it.wholeMeasureRest }
        var nextId = score.nextId()
        if (cover == null) {
            // Leeres System oder Lücke im Takt: Pausen bis zur Stelle, dann die Note, dann Pausen bis zum nächsten Ereignis
            val prev = inStaff.filter { it.end <= t }.maxByOrNull { it.end }
            val from = prev?.end ?: 0
            val to = inStaff.filter { it.start > t }.minOfOrNull { it.start }?.coerceAtMost(m.length) ?: m.length
            val voice = (prev ?: inStaff.minByOrNull { it.start })?.voice ?: if (staff == 0) 1 else 5
            val add = ArrayList(rests(nextId, staff, voice, from, t))
            val (ty, d) = largest(minOf(want, to - t))
            val id = nextId + add.size
            add.add(Chord(id, staff, voice, t, ty, d, listOf(fresh(m, staff, t, pitch))))
            add.addAll(rests(id + 1, staff, voice, t + dotted(ty.ticks, d), to))
            return result(score.updateMeasure(measure) { it.copy(chords = it.chords + add).rebeam() }, id, pitch)
        }
        val cs = if (cover.wholeMeasureRest) 0 else cover.start
        val ce = if (cover.wholeMeasureRest) m.length else cover.end
        // Triolen nicht zerteilen: der Ton kommt an ihren Anfang
        if (cover.tuplet != 0) return result(score.replaceChord(cover.id) { withNote(it, pitch) }, cover.id, pitch)
        // ergibt der Teil davor keinen einzelnen Notenwert, auf die nächste darstellbare Stelle davor rücken
        t = if (t > cs && single(t - cs) == null) cs + (pieces(t - cs).firstOrNull()?.let { (ty, d) -> dotted(ty.ticks, d) } ?: 0) else t
        if (t == cs && !cover.isRest) return result(score.replaceChord(cover.id) { withNote(it, pitch) }, cover.id, pitch)
        val newChords = ArrayList<Chord>()
        var selId: Long
        if (cover.isRest) {
            // Pause: davor Pause, dann die Note (höchstens [want]), danach wieder Pause
            var at = cs
            for ((ty, d) in pieces(t - cs)) { newChords.add(Chord(nextId++, staff, cover.voice, at, ty, d, emptyList())); at += dotted(ty.ticks, d) }
            val (ty, d) = largest(minOf(want, ce - t))
            selId = if (t == cs) cover.id else nextId++
            newChords.add(Chord(selId, staff, cover.voice, t, ty, d, listOf(fresh(m, staff, t, pitch))))
            at = t + dotted(ty.ticks, d)
            for ((ty2, d2) in pieces(ce - at)) { newChords.add(Chord(nextId++, staff, cover.voice, at, ty2, d2, emptyList())); at += dotted(ty2.ticks, d2) }
        } else {
            // klingende Note: sie endet hier; die neue Note bekommt den gewünschten Wert (höchstens bis zum Ende der
            // alten), der Rest wird Pause
            val (ty1, d1) = single(t - cs)!!
            newChords.add(cover.copy(type = ty1, dots = d1, duration = dotted(ty1.ticks, d1), notes = cover.notes.map { it.copy(tieStart = false) }))
            var at = t
            val (tn, dn) = largest(minOf(want, ce - t))
            selId = nextId++
            newChords.add(Chord(selId, staff, cover.voice, at, tn, dn, listOf(fresh(m, staff, t, pitch))))
            at += dotted(tn.ticks, dn)
            for ((ty2, d2) in pieces(ce - at)) { newChords.add(Chord(nextId++, staff, cover.voice, at, ty2, d2, emptyList())); at += dotted(ty2.ticks, d2) }
        }
        val s = score.updateMeasure(measure) { mm ->
            mm.copy(chords = (mm.chords.filter { it.id != cover.id } + newChords).sortedWith(compareBy({ it.staff }, { it.start }))).rebeam()
        }
        return result(s, selId, pitch)
    }

    /**
     * Ton in das andere System verschieben (homr verwechselt gern die Hände): er verlässt seinen Akkord (war es der letzte,
     * bleibt eine Pause) und kommt zur selben Zeit mit demselben Notenwert ins andere System, gleiche Tonhöhe.
     */
    fun moveToStaff(score: Score, chordId: Long, noteIndex: Int): Pair<Score, Pair<Long, Int>?> {
        val (mi, c) = score.chordById(chordId) ?: return score to null
        val n = c.notes.getOrNull(noteIndex) ?: return score to null
        val written = n.pitch.diatonic - 7 * c.ottava
        val s1 = deleteNote(score, chordId, noteIndex)
        val (s2, sel) = insertAt(s1, mi, 1 - c.staff, c.start, written, c.duration)
        if (sel == null) return score to null
        // Vorzeichen des Tons beibehalten (nicht aus der Tonart neu ableiten)
        return setAlter(s2, sel.first, sel.second, n.pitch.alter) to sel
    }

    fun toggleAccent(score: Score, chordId: Long): Score = score.replaceChord(chordId) { it.copy(accent = !it.accent) }

    fun toggleTie(score: Score, chordId: Long, noteIndex: Int): Score {
        // Haltebogen beginnt hier; der nächste gleiche Ton derselben Hand bekommt das Ende.
        val (mi, c) = score.chordById(chordId) ?: return score
        val n = c.notes.getOrNull(noteIndex) ?: return score
        val starting = !n.tieStart
        var s = score.replaceChord(chordId) { ch ->
            ch.copy(notes = ch.notes.mapIndexed { i, x -> if (i == noteIndex) x.copy(tieStart = starting) else x })
        }
        val m = s.measures[mi]
        val target = (m.chords.filter { it.staff == c.staff && it.start >= c.end }.sortedBy { it.start } +
            (s.measures.getOrNull(mi + 1)?.chords?.filter { it.staff == c.staff && it.start == 0 } ?: emptyList()))
            .firstOrNull { t -> t.notes.any { it.pitch.midi == n.pitch.midi } }
        if (target != null) s = s.replaceChord(target.id) { t ->
            t.copy(notes = t.notes.map { if (it.pitch.midi == n.pitch.midi) it.copy(tieStop = starting) else it })
        }
        return s
    }
}
