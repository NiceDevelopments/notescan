package com.nicedevelopments.vomblatt.model

/**
 * Dur oder Moll? Die Vorzeichen sagen das nicht – C-Dur und a-Moll sehen gleich aus (Fable 29.11.: „Für Elise ·
 * C major“, das Stück steht in a-Moll). Entschieden wird wie beim Hören eines Musiklehrers, nach drei Hinweisen:
 *  - **Schlusston im Bass:** Ein Stück endet fast immer auf seinem Grundton (stärkster Hinweis).
 *  - **Leitton:** Moll erhöht die 7. Stufe (in a-Moll gis). Dieser Ton steht nicht in den Vorzeichen; taucht er
 *    regelmäßig auf, spricht das deutlich für Moll. In der parallelen Dur-Tonart wäre es eine erhöhte 5. Stufe – selten.
 *  - **Anfangston im Bass:** schwächer (Auftakte beginnen oft woanders). Endet das Stück offen – Popsongs kreisen (Em C G D) und
 *    blenden aus, ein Foto zeigt oft nur eine Seite –, zählt er so viel wie sonst der Schluss.
 * Im Zweifel Dur (wie bisher).
 */
object KeyMode {
    /** Grundton der Dur-Tonart mit [fifths] Vorzeichen als (Stammton 0–6, Vorzeichen −1…1). */
    fun majorTonic(fifths: Int): Pair<Int, Int> = Math.floorMod(fifths * 4, 7) to Math.floorDiv(fifths + 1, 7)

    /** Grundton der parallelen Moll-Tonart (gleiche Vorzeichen): Dur-Grundton von [fifths] + 3. */
    fun minorTonic(fifths: Int): Pair<Int, Int> = majorTonic(fifths + 3)

    private fun pc(t: Pair<Int, Int>) = Math.floorMod(Pitch.STEP_SEMITONES[t.first] + t.second, 12)

    /** Punkte für Moll (≥ 3 = Moll). Öffentlich für Tests. */
    fun minorScore(all: Score): Int {
        val score = all.pitched
        val first = score.measures.firstOrNull() ?: return 0
        val fifths = first.fifths
        val region = score.measures.takeWhile { it.fifths == fifths } // nur der Abschnitt in der Anfangstonart
        val minorPc = pc(minorTonic(fifths))
        val majorPc = pc(majorTonic(fifths))
        val leadingPc = Math.floorMod(minorPc - 1, 12)
        var points = 0
        var open = true

        fun lowestPc(m: Measure, last: Boolean): Int? {
            val sounding = m.chords.filter { it.notes.isNotEmpty() }
            if (sounding.isEmpty()) return null
            val at = if (last) sounding.maxOf { it.start } else sounding.minOf { it.start }
            // tiefster Ton am letzten bzw. ersten Notenanfang; beim Schluss reicht auch ein noch klingender Basston
            val cand = if (last) sounding.filter { it.start <= at && it.start + it.duration >= at } else sounding.filter { it.start == at }
            // Schluss, bei dem nur noch die Melodie klingt (zerlegte Begleitung): der tiefste Basston des Takts zählt, nicht der Melodieton
            if (last && cand.none { it.staff in score.bassStaves }) sounding.filter { it.staff in score.bassStaves }.flatMap { it.notes }
                .minByOrNull { it.pitch.midi }?.let { return Math.floorMod(it.pitch.midi, 12) }
            return cand.flatMap { it.notes }.minByOrNull { it.pitch.midi }?.let { Math.floorMod(it.pitch.midi, 12) }
        }
        // Schluss: letzter Takt der Anfangstonart mit Noten (bei Tonartwechsel endet das Stück woanders – dann zählt er nicht)
        if (region.size == score.measures.size) {
            score.measures.lastOrNull { m -> m.chords.any { it.notes.isNotEmpty() } }?.let { lowestPc(it, true) }?.let {
                if (it == minorPc) points += 3 else if (it == majorPc) points -= 3
                open = it != minorPc && it != majorPc
            }
        }
        region.firstOrNull { m -> m.chords.any { it.notes.isNotEmpty() } }?.let { m ->
            // erster Takt mit Bass (Auftakt ohne linke Hand überspringen)
            val withBass = region.take(3).firstOrNull { mm -> mm.chords.any { it.staff in score.bassStaves && it.notes.isNotEmpty() } } ?: m
            lowestPc(withBass, false)?.let { (if (open) 3 else 1).let { w -> if (it == minorPc) points += w else if (it == majorPc) points -= w } }
        }
        val all = region.flatMap { m -> m.chords.flatMap { it.notes } }
        if (all.isNotEmpty()) {
            val leading = all.count { Math.floorMod(it.pitch.midi, 12) == leadingPc }
            if (leading >= 2 && leading * 100 >= all.size * 2) points += 2
        }
        return points
    }

    fun isMinor(score: Score): Boolean = minorScore(score) >= 3
}
