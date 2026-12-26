package com.nicedevelopments.vomblatt.model

/** Klang einer Stimme. [low]..[high]: Umfang des Instruments (MIDI); [roots]: aufgenommene Töne im Kleinterz-Abstand. */
enum class Instrument(val folder: String, val low: Int, val high: Int, val roots: IntRange) {
    PIANO("piano", 21, 108, 21..108),
    /** Westerngitarre (Stahlsaiten). Unter dem tiefen E noch vier Halbtöne, wie tiefer gestimmt. */
    STEEL("steel", 36, 86, 40..82),
    BASS("bass", 28, 57, 28..55);

    fun rootFor(midi: Int): Int = roots.first + Math.round((midi.coerceIn(roots) - roots.first) / 3f) * 3
}

/** Wer spielt was: Klang je Hand und Gesang, dazu die Begleitung aus den Akkordsymbolen ([band] = ihre Gitarre, null = aus). */
data class Sounds(
    val right: Instrument = Instrument.PIANO,
    val left: Instrument = Instrument.PIANO,
    val voice: Instrument = Instrument.PIANO,
    val band: Instrument? = null,
) {
    fun of(staff: Int): Instrument = when (staff) {
        1 -> left
        BAND_GUITAR -> band ?: Instrument.STEEL
        BAND_BASS -> Instrument.BASS
        0, -1 -> right
        else -> voice
    }

    /**
     * Klingende Tonhöhe je Ton ([SILENT] = spielt nicht). Was nicht auf das Instrument passt, wandert um Oktaven.
     * Der Bass spielt eine einzelne Linie: von zusammen klingenden Tönen nur den tiefsten, im Ganzen in seine Lage gesetzt.
     */
    fun voicing(notes: List<PlayNote>): IntArray {
        val out = IntArray(notes.size) { SILENT }
        for ((staff, idx) in notes.indices.groupBy { notes[it].staff }) {
            val inst = of(staff)
            if (inst != Instrument.BASS || staff == BAND_BASS) { for (i in idx) out[i] = fit(notes[i].midi, inst); continue }
            val line = ArrayList<Int>()
            for (same in idx.groupBy { notes[it].tick }.toSortedMap().values) {
                val i = same.minBy { notes[it].midi }; val n = notes[i]
                // ein tieferer Ton klingt noch länger weiter: Das ist die Basslinie, dieser Ton gehört zur Begleitung darüber
                val held = line.lastOrNull { notes[it].tick + notes[it].length > n.tick + 2 }
                if (held == null || notes[held].midi >= n.midi) line.add(i)
            }
            val shift = listOf(0, -12, -24, 12).minBy { s -> line.count { notes[it].midi + s !in inst.low..inst.high } }
            for (i in line) out[i] = fit(notes[i].midi + shift, inst)
        }
        return out
    }

    companion object {
        const val SILENT = -1
        /** Systeme der Begleitung – keine Notensysteme des Stücks. */
        const val BAND_GUITAR = 100
        const val BAND_BASS = 101

        fun fit(midi: Int, inst: Instrument): Int {
            var m = midi
            while (m < inst.low) m += 12
            while (m > inst.high) m -= 12
            return m
        }
    }
}
