package com.nicedevelopments.vomblatt.model

import kotlin.math.abs

/**
 * Transponierendes Instrument: So viel höher klingt es, als es notiert ist (B-Trompete −2 Halbtöne, −1 Stammton).
 * Im Modell stehen immer klingende Töne und klingende Tonarten; nur Notenbild, Korrektur und MusicXML rechnen um.
 */
data class Shift(val chromatic: Int, val diatonic: Int) {
    /** So viele Quinten liegt die notierte Tonart über der klingenden (B-Trompete +2). */
    val fifths: Int get() = 12 * diatonic - 7 * chromatic

    /** Notierte Tonart zur klingenden; mehr als sieben Vorzeichen schreibt man gleichnamig anders (8 ♯ → 4 ♭). */
    fun key(concert: Int): Int = fold(concert + fifths)

    fun concertKey(written: Int): Int = fold(written - fifths)

    fun written(p: Pitch, concert: Int): Pitch = move(p, -diatonic + enharmonic(concert), p.midi - chromatic)

    fun sounding(p: Pitch, concert: Int): Pitch = move(p, diatonic - enharmonic(concert), p.midi + chromatic)

    private fun fold(f: Int) = if (f > 7) f - 12 else if (f < -7) f + 12 else f
    private fun enharmonic(concert: Int) = (concert + fifths).let { if (it > 7) 1 else if (it < -7) -1 else 0 }
    private fun move(p: Pitch, steps: Int, midi: Int): Pitch = p.shiftDiatonic(steps).let { it.copy(alter = midi - it.copy(alter = 0).midi) }
}

/** Eine Notenzeile der Partitur, [staff] wie bei [Chord.staff]. Klavierzeilen: 0 und 1, der Name steht bei 0. */
data class PartLine(val staff: Int, val name: String = "", val shift: Shift? = null)

/** Klammer vor den Zeilen [first]..[last] (Stelle in [Ensemble.lines]). [bars]: Die Taktstriche laufen durch alle Zeilen. */
data class PartGroup(val first: Int, val last: Int, val brace: Boolean, val bars: Boolean, /** Klammer gezeichnet (sonst nur gemeinsame Taktstriche). */ val sign: Boolean = true)

/**
 * Mehrstimmiger Satz (Gideon 27.12.2026: „die App sollte das durchaus auch dann unterstützen können“): drei und mehr eigenständige
 * Stimmen oder ein Satz ohne Klavier. [lines] von oben nach unten. Ein Klavier darin behält die Systeme 0 und 1; ohne Klavier ist
 * die oberste Stimme System 0 und System 1 bleibt frei.
 */
data class Ensemble(val lines: List<PartLine>, val groups: List<PartGroup> = emptyList()) {
    fun line(staff: Int): PartLine? = lines.firstOrNull { it.staff == staff }

    /** Zeilen, die sich einzeln schalten lassen; die beiden Klavierzeilen haben ihre Handknöpfe. */
    val voices: List<PartLine> get() = if (lines.any { it.staff == 1 }) lines.filter { it.staff > 1 } else lines
}

/** Was der gedruckte Name über eine Stimme sagt: passender Klang und Transposition. */
object PartNames {
    /** [fromPhoto]: Dort stehen notierte Töne; Kontrabass und Gitarre klingen eine Oktave tiefer. */
    data class Known(val sound: Instrument, val shift: Shift? = null)

    private val B_FLAT = Shift(-2, -1)
    /** Ces-Flöte der Spielmannszüge: einen Halbton tiefer, als sie notiert ist */
    private val C_FLAT = Shift(-1, 0)
    private val TENOR = Shift(-14, -8)
    private val E_FLAT = Shift(-9, -5)
    private val BARITONE = Shift(-21, -12)
    private val IN_F = Shift(-7, -4)
    private val OCTAVE = Shift(-12, -7)

    private fun r(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    private val TABLE: List<Pair<Regex, Known>> = listOf(
        r("bar(i|\\.|y|í)\\w*[ .-]*sa[xk]|sa[xk]\\w* bar[iíy]") to Known(Instrument.ALTOSAX, BARITONE),
        r("ten\\w*[ .-]*sa[xk]|sa[xk]\\w*[ .-]*t[eé]n") to Known(Instrument.ALTOSAX, TENOR),
        r("sopr\\w*[ .-]*sa[xk]|sa[xk]\\w*[ .-]*sopr") to Known(Instrument.ALTOSAX, B_FLAT),
        r("sa[xk]") to Known(Instrument.ALTOSAX, E_FLAT),
        r("ba(ss|s|ß)[ -]*(k|c)larin|clarin\\w* ba[sj]") to Known(Instrument.CLARINET, TENOR),
        r("(k|c)larin.*\\b(in )?A$") to Known(Instrument.CLARINET, Shift(-3, -2)),
        r("(k|c)larin") to Known(Instrument.CLARINET, B_FLAT),
        r("tr[oôó]mb[oô]n|posaun|тромбон") to Known(Instrument.TROMBONE),
        r("trumpet|trompet|tromba|fanfaren?\\b|cornet|kornett|fl[uü]gelhorn|bugle|труб") to Known(Instrument.TRUMPET, B_FLAT),
        r("engl\\w* ?horn|english horn|cor anglais|corno inglese") to Known(Instrument.OBOE, IN_F),
        r("\\btuba|sousaphon|euphoni|bariton ?horn|tenorhorn|туба|тенорхорн") to Known(Instrument.TUBA),
        r("\\bhorn|\\bcorn[oi]|\\bcor\\b|waldhorn|trompa|валторн") to Known(Instrument.HORN, IN_F),
        r("contra ?bb?(ass|aj|as)|kontraba(ss|ß)|double ?bass|string bass|контрабас") to Known(Instrument.DOUBLEBASS, OCTAVE),
        r("e-?bass|bass ?guit|bassgit|electric bass") to Known(Instrument.BASS, OCTAVE),
        r("[vw]iolon ?cell|cello|vlc|виолончел") to Known(Instrument.CELLO),
        r("viol[ae]\\b|bratsche|\\bvla\\b|\\balto\\b(?=.*violon)|альт") to Known(Instrument.CELLO),
        r("viol[io]n|geige|fiddle|\\bvl\\b|\\bvln|скрипк") to Known(Instrument.VIOLIN),
        r("string|streicher|archi|cordes|cuerdas") to Known(Instrument.STRINGS),
        r("recorder|blockfl[oö]te|flauto dolce|fl[uû]te [aà] bec|flauta dulce") to Known(Instrument.RECORDER),
        r("pic+olo") to Known(Instrument.FLUTE, Shift(12, 7)),
        r("fl[uûöo]t|flaut|флейт") to Known(Instrument.FLUTE),
        r("obo[ea]|hautbois|гобо") to Known(Instrument.OBOE),
        r("fagott|bassoon|basson|fagot|фагот") to Known(Instrument.CELLO),
        r("git|guitar|chitarr|гитар") to Known(Instrument.STEEL, OCTAVE),
        r("ukulele|mandolin|banjo") to Known(Instrument.STEEL),
        r("harpsichord|cembalo|clave[cç]in|clavec[ií]n") to Known(Instrument.HARPSICHORD),
        r("\\bharp|\\bharfe|\\barpa") to Known(Instrument.HARP),
        r("[oó]rg[aeu]|orgue|орган") to Known(Instrument.ORGAN),
        r("piano|klavier|fl[uü]gel|keyboard|фортепиано") to Known(Instrument.PIANO),
        r("akk?ordeon|a[ck]+ordion|fisarmonica|acorde[oó]n") to Known(Instrument.ACCORDION),
        r("vibra") to Known(Instrument.VIBRAPHONE),
        r("marimba|xylo") to Known(Instrument.MARIMBA),
        r("glockenspiel|\\bbells") to Known(Instrument.GLOCKENSPIEL),
        r("mundharmonika|harmonica|armonica") to Known(Instrument.HARMONICA),
        r("sopran|soprano|mezzo|\\balto?\\b|\\btenore?\\b|bariton|\\bbass[oe]?\\b|chor|choir|gesang|vocal|\\bsatb\\b|coro|сопрано|тенор") to Known(Instrument.CHOIR),
    )

    fun known(name: String): Known? = name.trim().takeIf { it.length in 2..40 }?.let { n -> TABLE.firstOrNull { it.first.containsMatchIn(n) }?.second }?.let { k ->
        // „Trumpet in C“, „Horn in C“: nicht transponierend
        if (Regex("\\bin C\\b(?![♭b])|\\(C\\)").containsMatchIn(name)) return@let k.copy(shift = null)
        val key = tuning(name) ?: return@let k
        family(name)?.let { k.copy(shift = shift(key, it)) } ?: k
    }

    /** Stimmung: Halbtöne über C und Stammton. „B“ ist auf Instrumenten immer das tiefe H, auch wenn die Texterkennung das ♭ verliert. */
    private class Tuning(val semitones: Int, val step: Int)

    private const val LETTERS = "(Ces|Des|Es|As|Ges|[A-H])"
    private const val FLAT = "(♭|b|[>»°])?"
    /** „B-Trompete“, „E♭ Horn“, „Ces-Flöte“ */
    private val KEY_BEFORE = Regex("^\\W*(?:\\d+\\.? *)?$LETTERS$FLAT(?: ?- ?| +)(?=\\p{L}{3})")
    /** „Horn in Es“, „Trompete (B)“, „Clarinet in B♭“, „Clarinette en Si♭“ */
    private val KEY_AFTER = Regex("(?:\\bin +|\\()$LETTERS$FLAT(?![\\p{L}])")
    private val KEY_LATIN = Regex("\\b(?:in|en|em) +(do|ut|r[eé]|mi|fa|sol|la|si) ?(♭|b|bemoll?e?|b[eé]mol)?(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val NATURAL = mapOf('C' to (0 to 0), 'D' to (2 to 1), 'E' to (4 to 2), 'F' to (5 to 3), 'G' to (7 to 4), 'A' to (9 to 5), 'B' to (10 to 6), 'H' to (11 to 6))

    private fun tuning(name: String): Tuning? {
        KEY_LATIN.find(name)?.let { m ->
            val step = listOf("do", "re", "mi", "fa", "sol", "la", "si").indexOf(m.groupValues[1].lowercase().replace('é', 'e').replace("ut", "do"))
            return Tuning(Pitch.STEP_SEMITONES[step] - if (m.groupValues[2].isEmpty()) 0 else 1, step)
        }
        val before = KEY_BEFORE.find(name)
        val (word, sign) = (before ?: KEY_AFTER.find(name) ?: return null).destructured
        val (semis, step) = NATURAL.getValue(word[0])
        val flat = word.length > 1 || sign.isNotEmpty()
        // „E Horn“: Das ♭ ist verloren gegangen; echte E-Stimmungen heißen „Horn in E“
        return Tuning(semis - if (word[0] != 'B' && (flat || word == "E" && before != null)) 1 else 0, step)
    }

    /** In welche Richtung ein Instrument transponiert: Halbtöne von [from] bis eine Oktave darüber. */
    private enum class Family(val from: Int) { HIGH(-6), HORN(-12), TENOR(-23), TUBA(-26) }

    private fun family(name: String): Family? = when {
        Regex("sa[xk]|engl|anglais|ba(ss|s|ß)[ -]*(k|c)larin|pic+olo", RegexOption.IGNORE_CASE).containsMatchIn(name) -> null      // Die Bauart legt die Stimmung schon fest
        Regex("tenor ?horn|bariton|euphon|posaun|tr[oó]mb[oô]n", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Family.TENOR
        Regex("tuba|sousaph", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Family.TUBA
        Regex("tr[ou]mp|tromb|tromp|cornet|kornett|fl[uü]gelhorn|bugle|fanfar|(k|c)larin|fl[uûöo]t|flaut", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Family.HIGH
        Regex("horn|\\bcorn[oi]|\\bcor\\b|trompa", RegexOption.IGNORE_CASE).containsMatchIn(name) -> Family.HORN
        else -> null
    }

    private fun shift(k: Tuning, f: Family): Shift? {
        val octaves = Math.floorDiv(f.from + 11 - k.semitones, 12)
        val c = k.semitones + 12 * octaves
        return Shift(c, k.step + 7 * octaves).takeIf { c != 0 }
    }

    /** Tiefe Blechbläser transponieren nur im Violinschlüssel; im Bassschlüssel stehen sie, wie sie klingen. */
    private fun shiftFor(name: String, clef: Clef?): Shift? = known(name)?.shift?.takeIf { clef != Clef.BASS || family(name).let { f -> f != Family.TENOR && f != Family.TUBA } }

    /** Übliche Schreibweisen im Druck, an denen verlesene Namen gemessen werden („Altax“, „Tenor Sar“). */
    private val SPELLINGS = listOf(
        "Altsax", "Altsaxophon", "Altsaxofon", "Alto Sax", "Alto Saxophone", "Tenorsax", "Tenorsaxophon", "Tenor Sax", "Tenor Saxophone", "Baritonsax", "Baritonsaxophon",
        "Baritone Sax", "Baritone Saxophone", "Sopransax", "Sopransaxophon", "Soprano Sax", "Soprano Saxophone", "Saxophon", "Saxophone", "Trompete", "Trompeten", "Trumpet",
        "Trumpets", "Fanfare", "Horn", "Althorn", "Es-Horn", "Tuba", "Tuben", "Tromba", "Trombe", "Trompette", "Trompeta", "Cornet", "Kornett", "Flügelhorn", "Flugelhorn", "Posaune", "Posaunen", "Trombone", "Trombones", "Tromboni",
        "Bassposaune", "Bass Trombone", "Waldhorn", "Hörner", "Horns", "French Horn", "Corni", "Tenorhorn", "Bariton", "Baritone", "Euphonium", "Klarinette", "Klarinetten",
        "Clarinet", "Clarinets", "Clarinetto", "Clarinetti", "Clarinette", "Clarinete", "Bassklarinette", "Bass Clarinet", "Flöte", "Flöten", "Flute", "Flutes", "Flûte", "Flauto",
        "Flauti", "Flauta", "Piccolo", "Blockflöte", "Recorder", "Oboen", "Oboes", "Hautbois", "Englischhorn", "English Horn", "Fagott", "Fagotte", "Fagotti", "Fagotto",
        "Bassoon", "Bassoons", "Basson", "Violine", "Violinen", "Violin", "Violins", "Violino", "Violini", "Violino principale", "Violon", "Violons", "Violín", "Geige", "Geigen",
        "Viola", "Violas", "Viole", "Bratsche", "Bratschen", "Violoncello", "Violoncelli", "Violoncelle", "Violoncelles", "Violonchelo", "Cello", "Cellos", "Celli", "Kontrabass",
        "Kontrabaß", "Kontrabässe", "Contrabass", "Contrabasso", "Contrabbasso", "Contrabbassi", "Contrebasse", "Contrabajo", "Double Bass", "Bassi", "Basso", "Gitarre", "Gitarren",
        "Guitar", "Guitare", "Guitarra", "Chitarra", "Cembalo", "Harpsichord", "Clavecin", "Klavier", "Piano", "Orgel", "Organ", "Organo", "Akkordeon", "Accordion", "Sopran",
        "Soprano", "Soprani", "Tenor", "Tenöre", "Tenore", "Tenori", "Mezzosopran", "Altos", "Glockenspiel", "Xylophon", "Xylophone", "Marimba", "Vibraphon", "Vibraphone",
    )
    private val TAIL = Regex("[ .,]+(in [A-H][A-Za-z♭b]{0,2}|([IVl1-9]+[. ]*((e|u|und|and|et|y|o|&|-|,|/)[. ]*)?)+)[. ]*$")

    /** „I. e II.“, als Buchstaben gelesen („Le li“, „l.e ll“). */
    private val FIRST_SECOND = Regex("(.{5,}?)[ .,]+[LlI1|][. ]*e[. ]*[LlI1i|]{2}[. ]*")

    /** Ein bis zwei verlesene Buchstaben berichtigen, wenn genau eine Schreibweise so nah liegt; Stimmnummern und „in B“ bleiben. */
    fun spelled(name: String): String {
        val tail = TAIL.find(name)?.value.orEmpty()
        FIRST_SECOND.matchEntire(name)?.let { return spelled(it.groupValues[1]) + " I e II" }
        val word = name.removeSuffix(tail)
        if (word.length < 5 || SPELLINGS.any { it.equals(word, true) }) return name
        val near = SPELLINGS.map { it to distance(it.lowercase(), word.lowercase()) }.filter { it.second <= if (word.length >= 7) 2 else 1 }
        val best = near.minOfOrNull { it.second } ?: return name
        return near.filter { it.second == best }.singleOrNull()?.let { it.first + tail } ?: name
    }

    /** Wie sicher ein gelesener Name ist: Abstand zur nächsten üblichen Schreibweise je Buchstabe (0 = genau so gedruckt). */
    fun doubt(name: String): Float {
        val word = (FIRST_SECOND.matchEntire(name)?.groupValues?.get(1) ?: name.removeSuffix(TAIL.find(name)?.value.orEmpty())).lowercase()
        if (word.count(Char::isLetter) < 3) return 1f
        return minOf(1f, SPELLINGS.minOf { distance(it.lowercase(), word) } / word.length.toFloat())
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1); next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    /** Gewöhnliches Instrument zu einem Unterschied der Vorzeichen (B, Es, F, Ces). */
    fun usual(fifths: Int): Shift? = when (fifths) { 2 -> B_FLAT; 3 -> E_FLAT; 1 -> IN_F; 7 -> C_FLAT; else -> null }

    /** Passende Klänge für die Stimmen ohne eigene Handknöpfe. */
    fun sounds(e: Ensemble): Map<Int, Instrument> = e.voices.associate { it.staff to (known(it.name)?.sound ?: Instrument.PIANO) }

    /** Klänge nach den gedruckten Namen, solange im Stück nichts gewählt ist – auch für die beiden Klavierzeilen („Cembalo“, „Orgel“). */
    fun preset(e: Ensemble, chosen: Sounds): Sounds {
        val keys = e.line(0)?.takeIf { chosen.parts.isEmpty() && e.line(1) != null }?.let { known(it.name)?.sound }
        return chosen.copy(right = keys ?: chosen.right, left = keys ?: chosen.left, parts = sounds(e) + chosen.parts)
    }

    /** Umfang einer notierten Stimme neu deuten: [shifts] je System; die notierten Noten bleiben, die klingenden ändern sich. */
    fun reshift(score: Score, shifts: Map<Int, Shift?>): Score {
        val e = score.ensemble ?: return score
        if (e.lines.all { it.shift == shifts[it.staff] }) return score
        // klingende Tonart aus einer Stimme, deren notierte Vorzeichen feststehen
        val ref = e.lines.first()
        fun concert(m: Measure): Int = (ref.shift?.key(m.fifths) ?: m.fifths).let { shifts[ref.staff]?.concertKey(it) ?: it }
        return score.copy(
            ensemble = e.copy(lines = e.lines.map { it.copy(shift = shifts[it.staff]) }),
            measures = score.measures.map { m ->
                val key = concert(m)
                fun move(p: Pitch, staff: Int): Pitch {
                    val w = e.line(staff)?.shift?.written(p, m.fifths) ?: p
                    return shifts[staff]?.sounding(w, key) ?: w
                }
                m.copy(fifths = key, chords = m.chords.map { c ->
                    c.copy(notes = c.notes.map { it.copy(pitch = move(it.pitch, c.staff)) }, graces = c.graces.map { g -> g.map { move(it, c.staff) } })
                })
            },
        )
    }

    /**
     * Namen links neben den Systemen der ersten Zeile lesen; sagt ein Name, dass das Instrument transponiert, und passen die
     * Vorzeichen dazu, klingt die Stimme entsprechend.
     */
    fun place(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score {
        val e = score.ensemble ?: return single(score, texts, systems)
        if (e.lines.any { it.name.isNotEmpty() }) return score
        val heads = e.lines.filter { it.staff != 1 }
        val first = systems.sortedBy { it.top0 }.take(heads.size)
        if (first.size < heads.size) return score
        val used = HashSet<OcrText>()
        val names = heads.zip(first).associate { (line, g) ->
            val mid = (g.top0 + g.bot1) / 2
            val words = texts.flatMap { t -> if (t.words.isEmpty() || t.r <= g.left + 1.5f * g.ls) listOf(t) else t.words }.filter { t ->
                t !in used && !t.checked && t.r <= g.left + 1.5f * g.ls && t.r > g.left - 25 * g.ls &&
                    abs(t.cy - mid) < (g.bot1 - g.top0) / 2 + 0.8f * g.ls && t.text.count(Char::isLetter) >= 2
            }.distinctBy { (it.cx / g.ls).toInt() to (it.cy / g.ls).toInt() }
            used.addAll(words)
            // untereinander stehende Zeilen eines Namens von oben nach unten, in einer Zeile von links nach rechts
            line.staff to words.sortedWith(compareBy({ (it.cy / (1.2f * g.ls)).toInt() }, { it.l })).joinToString(" ") { it.text.trim() }.trim().let(::spelled)
        }
        val known = names.mapValues { known(it.value) }
        // Unbekanntes neben dem Notensystem kann alles Mögliche sein: nur zeigen, wenn die Seite wirklich Stimmen benennt
        if (known.values.count { it != null } * 2 < heads.size) return score
        var out = score.copy(ensemble = e.copy(lines = e.lines.map { it.copy(name = names[it.staff].orEmpty().take(28)) }))
        // Schlagzeug steht immer ohne Vorzeichen da und sagt nichts über die Tonart
        val tuned = heads.filter { !score.drumStaff(it.staff) && score.measures.first().clefs.getOrNull(it.staff) != Clef.PERCUSSION }
        if (tuned.isEmpty()) return out
        val written = tuned.associate { it.staff to (it.shift?.key(score.measures.first().fifths) ?: score.measures.first().fifths) }
        val wanted = tuned.associate { it.staff to (names[it.staff]?.let { n -> shiftFor(n, score.measures.first().clefs.getOrNull(it.staff)) } ?: if (known[it.staff] == null) it.shift else null) }
        // Alle Stimmen müssen auf dieselbe klingende Tonart kommen – sonst ist das Blatt klingend notiert
        val concert = tuned.map { h -> wanted[h.staff]?.concertKey(written.getValue(h.staff)) ?: written.getValue(h.staff) }.distinct()
        val shifts = if (concert.size == 1) wanted
            // klingend notierte Partitur: nur die Oktave von Kontrabass und Gitarre
            else if (written.values.distinct().size == 1) wanted.mapValues { (_, s) -> s?.takeIf { it.fifths == 0 } }
            else return out
        out = reshift(out, shifts + e.lines.filter { it.staff == 1 }.associate { it.staff to it.shift })
        return out
    }

    private val NUMBERING = Regex("\\b([1-4]|I{1,3}|IV)\\b\\.?|\\b(Stimme|part|voice|in|en|em|solo|u|und|and|et|e|y|&)\\b\\.?|[+&/.,()\\-–]", RegexOption.IGNORE_CASE)

    /** Ist die Zeile genau eine Stimmbezeichnung („B♭ Trompete 1+2“, „Horn in Es“)? „Trumpet Voluntary“ oder „für Flöte und Klavier“ sind keine. */
    internal fun isPart(text: String): Boolean {
        val t = text.trim()
        val k = known(t) ?: return false
        if (k.sound == Instrument.PIANO || t.length > 36) return false
        val bare = t.replace(KEY_LATIN, " ").replace(KEY_AFTER, " ").replace(KEY_BEFORE, "").replace(NUMBERING, " ").replace(Regex(" +"), " ").trim()
        return SPELLINGS.any { it.equals(bare, true) || it.equals(spelled(bare), true) }
    }

    /**
     * Einzelstimme (Rückmeldung 31.12.2026): Oben auf dem Blatt steht „B-Trompete 1“ oder „E♭ Horn“ – dann klingt es auch so. Stehen
     * Akkordsymbole darüber, bleibt alles, wie es gedruckt ist: Sie gelten für das, was dasteht.
     */
    private fun single(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score {
        if (score.staves != listOf(0) || score.drumStaff(0) || score.chordSymbols.isNotEmpty() || score.grand) return score
        val g = systems.minByOrNull { it.top0 } ?: return score
        val name = texts.filter { !it.checked && it.cy < g.top0 - g.ls && isPart(it.text) }
            .sortedWith(compareBy({ it.l > g.left + 12 * g.ls }, { it.cy })).firstOrNull()?.text?.trim() ?: return score
        // „B> Trompete“: So liest die Texterkennung das ♭
        val shown = KEY_BEFORE.find(name)?.takeIf { it.groupValues[2].isNotEmpty() }?.let { it.groupValues[1] + "♭ " + name.substring(it.range.last + 1).trim() } ?: name
        val named = score.copy(ensemble = Ensemble(listOf(PartLine(0, spelled(shown).take(28)))))
        return shiftFor(name, score.measures.first().clefs.firstOrNull())?.let { reshift(named, mapOf(0 to it)) } ?: named
    }
}
