package com.nicedevelopments.vomblatt.model

import java.io.ByteArrayOutputStream

/**
 * Standard-MIDI-Datei (.mid, Format 1) aus der Aufführung: Wiederholungen und Sprünge ausgeschrieben, Haltebögen,
 * Verzierungen, Lautstärke und Haltepedal wie bei der Wiedergabe. Spur 0 = Titel, Tempo, Takt- und Tonart, danach eine
 * Spur je Hand (rechts Kanal 1, links Kanal 2).
 *
 * Die Noten stehen im **notierten** Taktraster; rit., accel. und Fermaten sind Tempowechsel. So liegen die Takte in
 * Musikprogrammen genau auf den Taktstrichen, und es klingt trotzdem wie in der App.
 */
object MidiFile {
    /** MIDI-Ticks je Viertel. */
    const val PPQ = 960   // Sextolen gehen genau auf, Quintolen und 64stel ebenso; Septolen auf einen Tick genau

    private fun ppq(ticks: Int): Int = Math.round(ticks.toDouble() * PPQ / TPQ).toInt()

    /** Kanäle, die dauerhaft einen Viertelton höher bzw. tiefer stehen. */
    private const val BENT_UP = 14
    private const val BENT_DOWN = 15

    /** Reihenfolge bei gleicher Zeit: Metadaten, Ton aus, Pedal, Ton an. */
    private class Ev(val tick: Int, val order: Int, val data: ByteArray)

    fun write(score: Score, perf: Performance, tempo: Int): ByteArray {
        val starts = IntArray(perf.timeline.size + 1)
        perf.timeline.forEachIndexed { i, pm -> starts[i + 1] = starts[i] + pm.notatedLength }
        val end = ppq(starts.last())

        /** Gespielte Zeit → MIDI-Zeit im notierten Raster. */
        fun midiTick(t: Int): Int {
            var lo = 0; var hi = perf.timeline.size - 1
            while (lo < hi) { val mid = (lo + hi + 1) / 2; if (perf.timeline[mid].tick <= t) lo = mid else hi = mid - 1 }
            val pm = perf.timeline[lo]
            return ppq(starts[lo] + pm.notatedAt(t - pm.tick)).coerceIn(0, end)
        }

        val tracks = ArrayList<List<Ev>>()
        tracks.add(conductor(score, perf, tempo, starts))
        val staves = perf.notes.map { it.staff }.distinct().sortedBy { score.rows.indexOf(it) }
        for (staff in staves) {
            // Kanal 10 (9) gehört dem Schlagzeug
            val ch = (if (score.ensemble == null) staff else staves.indexOf(staff)).let { if (it >= 9) it + 1 else it }.coerceIn(0, 13)
            val evs = ArrayList<Ev>()
            val e = score.ensemble
            val name = if (staves.size == 1) score.title else if (e != null && (staff > 1 || 1 !in staves)) e.line(staff)?.name?.ifEmpty { null } ?: "Voice ${e.voices.indexOfFirst { it.staff == staff } + 1}"
            else when (staff) { 0 -> "Right hand"; 1 -> "Left hand"; score.below?.staff -> if (score.below.pedal) "Pedals" else "Bass"; else -> "Voice" + if (staves.count { it >= 2 } > 1) " ${staff - 1}" else "" }
            evs.add(Ev(0, 0, meta(3, name.toByteArray())))
            evs.add(Ev(0, 0, byteArrayOf((0xC0 or ch).toByte(), 0))) // Flügel
            val mine = perf.notes.filter { it.staff == staff }
            val bent = listOfNotNull(BENT_UP.takeIf { mine.any { it.cents > 0 } }, BENT_DOWN.takeIf { mine.any { it.cents < 0 } })
            // Tonrad: ±8192 sind zwei Halbtöne, ein Viertelton also 2048
            for (b in bent) { evs.add(Ev(0, 0, byteArrayOf((0xC0 or b).toByte(), 0))); evs.add(Ev(0, 0, (if (b == BENT_UP) 8192 + 2048 else 8192 - 2048).let { v -> byteArrayOf((0xE0 or b).toByte(), (v and 127).toByte(), (v shr 7).toByte()) })) }
            for (p in perf.pedals) {
                val t = midiTick(p.tick)
                fun cc(at: Int, v: Int) { for (k in bent + ch) evs.add(Ev(at, 2, byteArrayOf((0xB0 or k).toByte(), 64, v.toByte()))) }
                when (p.type) {
                    PedalType.DOWN -> cc(t, 127)
                    PedalType.UP -> cc(t, 0)
                    PedalType.CHANGE -> { cc(t, 0); cc(minOf(t + PPQ / 16, end), 127) }
                }
            }
            if (perf.pedals.isNotEmpty()) for (k in bent + ch) evs.add(Ev(end, 2, byteArrayOf((0xB0 or k).toByte(), 64, 0)))
            for ((key, same) in perf.notes.filter { it.staff == staff }.groupBy { it.midi to if (it.drum) null else it.cents }) {
                val (midi, cents) = key
                if (midi !in 0..127) continue
                // Vierteltöne: eigener Kanal, der dauerhaft verstimmt ist
                val on = if (cents == null) Drums.CHANNEL else if (cents == 0) ch else if (cents > 0) BENT_UP else BENT_DOWN
                // Gleicher Ton im selben Kanal darf sich nicht überlappen – sonst schaltet das „aus“ des ersten den zweiten ab
                val spans = same.map { Triple(midiTick(it.tick), midiTick(it.tick + it.length), it.velocity) }
                    .groupBy { it.first }.map { (_, g) -> g.maxBy { it.second } }.sortedBy { it.first }
                spans.forEachIndexed { i, (s, e, v) ->
                    val stop = minOf(maxOf(e, s + PPQ / 24), spans.getOrNull(i + 1)?.first ?: Int.MAX_VALUE)
                    evs.add(Ev(s, 3, byteArrayOf((0x90 or on).toByte(), midi.toByte(), v.coerceIn(1, 127).toByte())))
                    evs.add(Ev(stop, 1, byteArrayOf((0x80 or on).toByte(), midi.toByte(), 64)))
                }
            }
            tracks.add(evs)
        }

        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray()); int32(out, 6); int16(out, 1); int16(out, tracks.size); int16(out, PPQ)
        for (evs in tracks) {
            val body = ByteArrayOutputStream()
            var last = 0
            for (e in evs.sortedWith(compareBy({ it.tick }, { it.order }))) {
                varLen(body, e.tick - last); body.write(e.data); last = e.tick
            }
            varLen(body, maxOf(0, end - last)); body.write(meta(0x2F, ByteArray(0)))
            out.write("MTrk".toByteArray()); int32(out, body.size()); body.writeTo(out)
        }
        return out.toByteArray()
    }

    private fun conductor(score: Score, perf: Performance, tempo: Int, starts: IntArray): List<Ev> {
        val evs = ArrayList<Ev>()
        evs.add(Ev(0, 0, meta(3, score.title.toByteArray())))
        var time: Pair<Int, Int>? = null
        var key: Int? = null
        var us = -1
        perf.timeline.forEachIndexed { i, pm ->
            val m = score.measures[pm.measureIndex]
            // Auftakt und geteilte Takte: eigene kurze Taktart, damit die folgenden Takte auf den Taktstrichen liegen
            var beats = m.beats; var type = m.beatType
            if (m.length < m.full) {
                while (type < 32 && m.length % (TPQ * 4 / type) != 0) type *= 2
                beats = (m.length * type / (TPQ * 4)).coerceAtLeast(1)
            }
            if (time != beats to type) {
                time = beats to type
                val pow = Integer.numberOfTrailingZeros(type)
                evs.add(Ev(ppq(starts[i]), 0, meta(0x58, byteArrayOf(beats.toByte(), pow.toByte(), (96 / type).coerceAtLeast(1).toByte(), 8))))
            }
            if (key != m.fifths) {
                key = m.fifths
                val minor = score.minor && m.fifths == score.measures.first().fifths
                evs.add(Ev(ppq(starts[i]), 0, meta(0x59, byteArrayOf(m.fifths.toByte(), if (minor) 1 else 0))))
            }
            for ((at, stretch) in pm.stretches()) {
                val u = Math.round(60_000_000.0 / tempo.coerceAtLeast(1) * stretch).toInt().coerceIn(1, 0xFFFFFF)
                if (u != us) {
                    us = u
                    evs.add(Ev(ppq(starts[i] + at), 0, meta(0x51, byteArrayOf((u shr 16).toByte(), (u shr 8).toByte(), u.toByte()))))
                }
            }
        }
        return evs
    }

    private fun meta(type: Int, data: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(0xFF); o.write(type); varLen(o, data.size); o.write(data)
        return o.toByteArray()
    }

    private fun varLen(o: ByteArrayOutputStream, v: Int) {
        var shift = 21
        while (shift > 0 && (v shr shift) == 0) shift -= 7
        while (shift > 0) { o.write(((v shr shift) and 0x7F) or 0x80); shift -= 7 }
        o.write(v and 0x7F)
    }

    private fun int16(o: ByteArrayOutputStream, v: Int) { o.write(v shr 8); o.write(v) }
    private fun int32(o: ByteArrayOutputStream, v: Int) { int16(o, v ushr 16); int16(o, v and 0xFFFF) }

    /** Dateiname aus dem Titel (ohne in Dateinamen verbotene Zeichen). */
    fun fileName(title: String): String =
        title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").replace(Regex(" +"), " ").trim().trim('.').take(80).trim().ifEmpty { "NoteScan" } + ".mid"
}
