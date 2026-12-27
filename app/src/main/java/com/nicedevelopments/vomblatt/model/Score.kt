package com.nicedevelopments.vomblatt.model

/** Zeiteinheit im ganzen Modell: Ticks pro Viertelnote. Teilbar durch 2, 3, 4, 8 – reicht für Triolen. */
const val TPQ = 24

/** Notenschlüssel; [bottom]: Stammtonnummer der untersten Notenlinie. TREBLE_8 = Violinschlüssel mit 8 darunter (Tenor im Chor). */
enum class Clef(val bottom: Int, val sign: String, val line: Int) {
    TREBLE(30, "G", 2), BASS(18, "F", 4), ALTO(24, "C", 3), TENOR(22, "C", 4), TREBLE_8(23, "G", 2);

    /** Versatz der Vorzeichen gegenüber dem Violinschlüssel, in Stammtönen. */
    val keyShift: Int get() = when (this) { TREBLE -> 0; BASS -> -14; ALTO, TENOR, TREBLE_8 -> -7 }

    companion object {
        fun of(sign: String?, line: Int?, octave: Int): Clef = when (sign?.trim()?.uppercase()) {
            "F" -> BASS
            "C" -> if (line == 4) TENOR else ALTO
            else -> if (octave < 0) TREBLE_8 else TREBLE
        }
    }
}

enum class NoteType(val ticks: Int, val xml: String, val label: String) {
    WHOLE(96, "whole", "Ganze"),
    HALF(48, "half", "Halbe"),
    QUARTER(24, "quarter", "Viertel"),
    EIGHTH(12, "eighth", "Achtel"),
    SIXTEENTH(6, "16th", "Sechzehntel"),
    THIRTY_SECOND(3, "32nd", "Zweiunddreißigstel");

    val beams: Int get() = when (this) { EIGHTH -> 1; SIXTEENTH -> 2; THIRTY_SECOND -> 3; else -> 0 }

    companion object {
        fun fromXml(s: String?): NoteType? = entries.firstOrNull { it.xml == s }
        /** Passender Notenwert für eine Dauer in Ticks (ohne Punkt), z. B. für Notenwerte ohne <type>. */
        fun forTicks(t: Int): Pair<NoteType, Int> {
            for (n in entries) {
                if (t == n.ticks) return n to 0
                if (t == n.ticks * 3 / 2) return n to 1
                if (t == n.ticks * 7 / 4) return n to 2
            }
            return (entries.firstOrNull { it.ticks <= t } ?: THIRTY_SECOND) to 0
        }
    }
}

fun dotted(base: Int, dots: Int): Int {
    var t = base; var add = base
    repeat(dots) { add /= 2; t += add }
    return t
}

/** Klingende Tonhöhe: Stammton (0 = C … 6 = H), Oktave (wissenschaftlich, C4 = eingestrichenes c), Vorzeichen in Halbtönen. */
data class Pitch(val step: Int, val octave: Int, val alter: Int) {
    val midi: Int get() = (octave + 1) * 12 + STEP_SEMITONES[step] + alter
    /** Fortlaufende Stammtonnummer – Grundlage für die Position auf dem Notensystem. */
    val diatonic: Int get() = octave * 7 + step

    fun name(): String {
        val base = STEP_NAMES_DE[step]
        val acc = when (alter) { -2 -> "eses"; -1 -> if (step == 6) "" else if (step == 2 || step == 5) "s" else "es"; 1 -> "is"; 2 -> "isis"; else -> "" }
        val letter = if (step == 6 && alter == -1) "B" else base
        return "$letter$acc$octave"
    }

    fun shiftDiatonic(steps: Int): Pitch {
        val d = diatonic + steps
        return Pitch(Math.floorMod(d, 7), Math.floorDiv(d, 7), alter)
    }

    companion object {
        val STEP_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val STEP_NAMES_DE = arrayOf("C", "D", "E", "F", "G", "A", "H")
        val STEP_LETTERS = "CDEFGAB"
        fun fromMidi(midi: Int, preferFlat: Boolean): Pitch {
            val pc = Math.floorMod(midi, 12)
            val oct = midi / 12 - 1
            val sharp = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)
            val flat = intArrayOf(0, 1, 1, 2, 2, 3, 4, 4, 5, 5, 6, 6)
            val step = if (preferFlat) flat[pc] else sharp[pc]
            return Pitch(step, oct, pc - STEP_SEMITONES[step])
        }
    }
}

data class Note(
    val pitch: Pitch,
    val tieStart: Boolean = false,
    val tieStop: Boolean = false,
    /** Ungefähre Position im Originalfoto (Pixel), falls aus der Erkennung bekannt. */
    val imgX: Float? = null,
    val imgY: Float? = null,
    /** Fingersatz (1 = Daumen … 5 = kleiner Finger), falls auf dem Blatt angegeben. */
    val finger: Int? = null,
    /** Lage des gedruckten Fingersatzes auf dem Foto: Mitte der Ziffer relativ zur Kopfmitte in Linienabständen
     *  (im Original-Layout steht er dann genau dort, z. B. in einem Bleistiftkreis). */
    val fingerDx: Float? = null,
    val fingerDy: Float? = null,
)

enum class Beam { NONE, BEGIN, CONTINUE, END }

/**
 * Zeichen an einem Akkord, die über Akzent und Staccato hinausgehen.
 * MORDENT = Pralltriller nach unten (MusicXML „mordent“), PRALL = nach oben („inverted-mordent“).
 */
enum class Orn { TENUTO, STACCATISSIMO, MARCATO, FERMATA, TRILL, MORDENT, PRALL, TURN, TURN_INV, ARPEGGIO, TREMOLO, BREATH }

/** Ein Ereignis einer Stimme: Einzelton, Akkord oder (ohne Noten) Pause. */
data class Chord(
    val id: Long,
    val staff: Int,          // 0 = oberes System (rechte Hand), 1 = unteres (linke Hand), ab 2 weitere Stimmen (Gesang …)
    val voice: Int,
    val start: Int,          // Ticks ab Taktbeginn
    val type: NoteType,
    val dots: Int,
    val notes: List<Note>,   // leer = Pause
    val accent: Boolean = false,
    val staccato: Boolean = false,
    val beam: Beam = Beam.NONE,
    /** Tatsächliche Dauer in Ticks – weicht bei Triolen vom Notenwert ab. */
    val duration: Int = dotted(type.ticks, dots),
    val wholeMeasureRest: Boolean = false,
    val orn: Set<Orn> = emptySet(),
    /** Triole, Quintole …: Zahl der „tatsächlichen“ Noten (3 bei einer Triole), 0 = keine. */
    val tuplet: Int = 0,
    /** Vorschläge (kurz, vor dem Schlag) direkt vor diesem Akkord. */
    val graces: List<Pitch> = emptyList(),
    /** Oktavierung: +1 = 8va (klingt eine Oktave höher als notiert), −1 = 8vb. Tonhöhen sind klingend. */
    val ottava: Int = 0,
) {
    val isRest: Boolean get() = notes.isEmpty()
    val end: Int get() = start + duration
}

/** Schlüsselwechsel mitten im Takt. */
data class ClefChange(val tick: Int, val staff: Int, val clef: Clef)

data class Measure(
    val beats: Int,
    val beatType: Int,
    val fifths: Int,
    val clefs: List<Clef>,   // Schlüssel je System zu Taktbeginn
    val chords: List<Chord>,
    val repeatStart: Boolean = false,
    val repeatEnd: Boolean = false,
    val finalBar: Boolean = false,
    /** Volta-Klammer: Nummer des Schlusses (1., 2. …), zu dem dieser Takt gehört, 0 = keiner. */
    val volta: Int = 0,
    /** Klammer endet in diesem Takt mit Abschlussstrich (sonst offen). */
    val voltaClosed: Boolean = false,
    /** Schlüsselwechsel mitten im Takt (gilt ab dem Notenanfang [ClefChange.tick] bis Taktende). */
    val clefChanges: List<ClefChange> = emptyList(),
    /** Wirkliche Länge in Ticks bei unvollständigen Takten (Auftakt, geteilter Takt – siehe [Upbeat]), 0 = voller Takt. */
    val actual: Int = 0,
) {
    /** Länge nach der Taktart. */
    val full: Int get() = beats * TPQ * 4 / beatType

    /** Klingende Länge. */
    val length: Int get() = if (actual > 0) minOf(actual, full) else full

    /** Schlüssel des Systems [staff] für einen Notenanfang bei [tick]. */
    fun clefAt(staff: Int, tick: Int): Clef =
        clefChanges.filter { it.staff == staff && it.tick <= tick }.maxByOrNull { it.tick }?.clef ?: clefs[staff]

    /**
     * Was im System [staff] nicht aufgeht, in Ticks: positiv = fehlt, negativ = zu viel, 0 = geht auf. Alle Stimmen
     * zählen gemeinsam: Eine zweite Stimme steht oft nur an einer Stelle im Takt (Liederbuch: Rhythmus der 2. Strophe),
     * den Rest füllt die andere. Lücken zählen nur, wenn eine Stimme vor dem Taktende aufhört.
     */
    fun imbalance(staff: Int): Int {
        val here = chords.filter { it.staff == staff && !it.wholeMeasureRest }
        if (here.isEmpty()) return 0
        val over = here.maxOf { it.end } - length
        if (over > 0) return -over
        if (chords.any { it.staff == staff && it.wholeMeasureRest }) return 0
        if (here.groupBy { it.voice }.values.all { v -> v.maxOf { it.end } == length }) return 0
        var at = 0
        var gap = 0
        for (c in here.sortedBy { it.start }) {
            gap += (c.start - at).coerceAtLeast(0)
            at = maxOf(at, c.end)
        }
        return gap + (length - at)
    }

    /** Die Notenwerte eines Systems füllen den Takt nicht oder sind zu lang – Hinweis auf Erkennungsfehler. */
    fun suspicious(): Boolean = chords.map { it.staff }.distinct().any { imbalance(it) != 0 }
}

enum class PedalType { DOWN, CHANGE, UP }

/** Haltepedal an einer Stelle: Takt (Index) und Ticks ab Taktbeginn. */
data class PedalMark(val measure: Int, val tick: Int, val type: PedalType)

/** Lautstärkezeichen („p“, „mf“, „sfz“ …) oder Zusatz („dolce“, „più“) an einer Taktstelle. */
data class DynamicMark(val measure: Int, val tick: Int, val staff: Int, val text: String) {
    /** Grundlautstärke (Anschlagstärke), die ab hier gilt – null bei reinen Akzenten und Zusätzen. */
    val level: Int? get() = LEVELS[text] ?: when (text) { "fp" -> LEVELS["p"]; "sfp" -> LEVELS["p"]; else -> null }
    /** Einmaliger Nachdruck auf dem Ton an dieser Stelle (sf, sfz, fz, fp …). */
    val punch: Int get() = when (text) { "sf", "sfz", "fz", "rf", "rfz" -> 24; "sffz" -> 32; "fp" -> 32; "sfp" -> 38; else -> 0 }
    val isLetters: Boolean get() = text.all { it in "pmfrszn" }

    companion object {
        val LEVELS = mapOf("pppp" to 26, "ppp" to 33, "pp" to 42, "p" to 52, "mp" to 62, "mf" to 72, "f" to 84, "ff" to 96, "fff" to 106, "ffff" to 114)
    }
}

/** Bindebogen (Legato) vom einen zum anderen Akkord derselben Hand. */
data class Slur(val from: Long, val to: Long)

/** Bedeutung einer Spielanweisung in Worten. */
enum class WordKind {
    TEMPO, RIT, ACCEL, A_TEMPO, CRESC, DIM, SIM, UNA_CORDA, TRE_CORDE,
    FINE, DC, DC_AL_CODA, DS, DS_AL_CODA, TO_CODA, CODA, SEGNO, REHEARSAL;

    /** Steht über dem System (sonst zwischen bzw. unter den Systemen). */
    val above: Boolean get() = this !in setOf(CRESC, DIM, SIM, UNA_CORDA, TRE_CORDE)

    companion object {
        private fun norm(s: String) = s.lowercase().replace(Regex("[\\s.]+"), " ").trim()

        /** Tempowörter mit ungefährer Metronomzahl (Mitte des üblichen Bereichs). */
        val TEMPO_BPM = linkedMapOf(
            "prestissimo" to 200, "presto" to 176, "vivacissimo" to 172, "vivace" to 156, "vivo" to 156,
            "allegro molto" to 152, "allegro moderato" to 118, "allegretto" to 112, "allegro" to 132,
            "moderato" to 108, "andantino" to 92, "andante" to 80, "adagietto" to 72, "adagio" to 66,
            "larghetto" to 60, "lento" to 56, "largo" to 50, "grave" to 40,
            "sehr schnell" to 176, "schnell" to 144, "lebhaft" to 138, "frisch" to 126, "bewegt" to 112,
            "mäßig" to 100, "gemächlich" to 88, "ruhig" to 76, "langsam" to 60, "sehr langsam" to 48,
        )

        /** Tempowörter ohne eigene Zahl; sie stehen nur im Notenbild. */
        private val FEEL = setOf("slower", "faster", "slowly", "langsamer", "schneller", "ruhiger", "swing", "shuffle", "rubato", "freely", "frei", "ballad", "meno mosso", "più mosso", "piu mosso")

        /** Formteile, auch mit Nummer („Verse 2“). */
        private val SECTION = Regex("(intro|verse|vers|strophe|chorus|refrain|pre-?chorus|bridge|interlude|outro|ending|solo|vorspiel|zwischenspiel|nachspiel|schluss|couplet|estribillo|estrofa|ritornello|strofa)( ?\\d)?:?")

        /** Erkennt eine Anweisung (Groß-/Kleinschreibung und Punkte egal); null = keine bekannte. */
        fun of(text: String): WordKind? {
            val t = norm(text)
            if (t.isEmpty()) return null
            fun has(vararg w: String) = w.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") || t.contains(" $it ") }
            return when {
                t.startsWith("d c") || t.startsWith("dc ") || t == "dc" || t.startsWith("da capo") ->
                    if (t.contains("coda")) DC_AL_CODA else DC
                t.startsWith("d s") || t.startsWith("ds ") || t == "ds" || t.startsWith("dal segno") ->
                    if (t.contains("coda")) DS_AL_CODA else DS
                t == "fine" -> FINE
                has("to coda", "al coda") && !t.startsWith("d") -> TO_CODA
                t == "coda" -> CODA
                t == "segno" -> SEGNO
                has("a tempo", "tempo i", "tempo primo", "tempo 1") -> A_TEMPO
                has("rit", "ritard", "ritardando", "rall", "rallentando", "riten", "ritenuto", "allarg", "allargando", "rallent") -> RIT
                has("accel", "accelerando", "string", "stringendo") -> ACCEL
                has("cresc", "crescendo") -> CRESC
                has("dim", "decresc", "diminuendo", "decrescendo", "morendo", "smorz", "smorzando") -> DIM
                has("sim", "simile") -> SIM
                has("una corda", "u c") -> UNA_CORDA
                has("tre corde", "tutte le corde", "t c") -> TRE_CORDE
                t in FEEL -> TEMPO
                SECTION.matches(t) -> REHEARSAL
                TEMPO_BPM.keys.any { t == it || t.startsWith("$it ") } -> TEMPO
                else -> null
            }
        }

        fun tempoOf(text: String): Int? {
            val t = norm(text)
            return TEMPO_BPM.entries.firstOrNull { t == it.key || t.startsWith(it.key + " ") }?.value
        }
    }
}

/** Spielanweisung in Worten an einer Taktstelle (Text wie auf dem Blatt). */
data class WordMark(val measure: Int, val tick: Int, val staff: Int, val text: String, val kind: WordKind)

/** Akkordsymbol über dem System („C“, „Am“, „F/G“, „B♭“). */
data class ChordSymbol(val measure: Int, val tick: Int, val text: String)

/** Silbe oder Wort des Liedtexts unter der Note an dieser Stelle; [verse] ab 1, [hyphen]: das Wort geht in der nächsten Silbe weiter. */
data class Lyric(val measure: Int, val tick: Int, val verse: Int, val text: String, val hyphen: Boolean = false)

/** Gabel: lauter (cresc.) oder leiser werden, von einer Stelle bis zu einer anderen. */
data class Hairpin(val measure: Int, val tick: Int, val endMeasure: Int, val endTick: Int, val cresc: Boolean)

/** [staff]: Nummer des Systems unter dem Klavier. [pedal]: Orgelpedal, sonst eine Bassstimme. */
data class Below(val staff: Int, val pedal: Boolean)

/** Was die Stimme neben den beiden Händen ist – so heißt ihr Knopf. */
enum class Third { SONG, MELODY, PEDAL, BASS }

data class Score(
    val title: String,
    val tempo: Int,
    val measures: List<Measure>,
    val pedals: List<PedalMark> = emptyList(),
    val dynamics: List<DynamicMark> = emptyList(),
    val slurs: List<Slur> = emptyList(),
    val words: List<WordMark> = emptyList(),
    val chordSymbols: List<ChordSymbol> = emptyList(),
    val hairpins: List<Hairpin> = emptyList(),
    val lyrics: List<Lyric> = emptyList(),
    /** System unter dem Klavier (Orgelpedal, Bass); alle anderen weiteren Stimmen stehen darüber. */
    val below: Below? = null,
    /** Mehrstimmiger Satz mit eigenen Namen, Klammern und transponierenden Instrumenten – null: Klavier, höchstens mit einer weiteren Stimme. */
    val ensemble: Ensemble? = null,
) {
    /** Notenzeilen von oben nach unten, wie sie auf dem Blatt stehen. */
    val rows: List<Int> by lazy {
        ensemble?.lines?.map { it.staff }?.filter { it in staves }?.let { r -> r + (staves - r.toSet()) }
            ?: (staves.filter { it >= 2 && it != below?.staff } + staves.filter { it < 2 } + listOfNotNull(below?.staff?.takeIf { it in staves }))
    }

    /** Systeme, deren tiefster Ton als Bass zählt (Akkorde, Tonart). */
    val bassStaves: Set<Int> by lazy {
        if (ensemble == null) setOfNotNull(1, below?.staff)
        else if (1 in rows) rows.drop(rows.indexOf(1)).toSet() else setOfNotNull(rows.lastOrNull())
    }

    /** Notierte Vorzeichen im System [staff] (transponierende Instrumente haben eigene). */
    fun key(staff: Int, m: Measure): Int = ensemble?.line(staff)?.shift?.key(m.fifths) ?: m.fifths

    /** Klingender Ton zur notierten Stammtonnummer [diatonic] im System [staff], Vorzeichen nach der Tonart. */
    fun sounding(diatonic: Int, staff: Int, m: Measure): Pitch {
        val p = Pitch(Math.floorMod(diatonic, 7), Math.floorDiv(diatonic, 7), 0).let { it.copy(alter = keyAlter(key(staff, m), it.step)) }
        return ensemble?.line(staff)?.shift?.sounding(p, m.fifths) ?: p
    }

    /** Dasselbe Stück mit notierten statt klingenden Tonhöhen – so steht es im Notenbild. */
    val written: Score by lazy {
        val shifts = ensemble?.lines?.mapNotNull { l -> l.shift?.let { l.staff to it } }?.toMap().orEmpty()
        if (shifts.isEmpty()) this else copy(measures = measures.map { m ->
            m.copy(chords = m.chords.map { c ->
                val s = shifts[c.staff] ?: return@map c
                c.copy(notes = c.notes.map { it.copy(pitch = s.written(it.pitch, m.fifths)) }, graces = c.graces.map { s.written(it, m.fifths) })
            })
        })
    }

    /** Fortlaufende notierte Position (Ticks ab Stückbeginn, ohne Wiederholungen). */
    fun abs(measure: Int, tick: Int): Int = (measureStarts.getOrElse(measure.coerceIn(0, measures.size)) { 0 }) + tick

    /** Ist das Haltepedal unmittelbar vor dieser Stelle getreten? */
    fun pedalDownBefore(measure: Int, tick: Int): Boolean {
        val before = pedals.filter { it.measure < measure || (it.measure == measure && it.tick < tick) }
            .maxWithOrNull(compareBy({ it.measure }, { it.tick }))
        return before != null && before.type != PedalType.UP
    }

    /** Startzeit jedes Takts in Ticks (ohne Wiederholungen). */
    val measureStarts: IntArray by lazy {
        val a = IntArray(measures.size + 1)
        for (i in measures.indices) a[i + 1] = a[i] + measures[i].length
        a
    }

    /** Vorhandene Systeme: 0 rechte Hand, 1 linke Hand (fehlt bei einstimmigen Noten), ab 2 weitere Stimmen: von oben nach unten über dem Klavier, nur [below] darunter. */
    val staves: List<Int> by lazy {
        val used = measures.flatMap { m -> m.chords.map { it.staff } }.toSet()
        val count = measures.maxOfOrNull { it.clefs.size } ?: 2
        (0 until count).filter { it != 1 || it in used }
    }

    /** Als was der dritte Knopf gilt (null: nur Klavier). Stehen Stimmen über einer Orgel, gehört deren Pedal zur linken Hand. */
    val third: Third? by lazy {
        when {
            ensemble != null -> null
            staves.any { it >= 2 && it != below?.staff } -> if (lyrics.isNotEmpty()) Third.SONG else Third.MELODY
            below == null -> null
            else -> if (below.pedal) Third.PEDAL else Third.BASS
        }
    }

    /** Taktzahl je Takt, wie auf dem Blatt gezählt (Auftakt = 0). */
    val numbers: IntArray by lazy { Upbeat.numbers(measures) }

    fun chordById(id: Long): Pair<Int, Chord>? {
        measures.forEachIndexed { mi, m -> m.chords.firstOrNull { it.id == id }?.let { return mi to it } }
        return null
    }

    fun replaceChord(id: Long, transform: (Chord) -> Chord?): Score = copy(
        measures = measures.map { m ->
            if (m.chords.none { it.id == id }) m
            else m.copy(chords = m.chords.mapNotNull { if (it.id == id) transform(it) else it })
        }
    )

    /** Aus den Noten bestimmte Akkorde – siehe [ChordFinder]. */
    val foundChords: List<ChordSymbol> by lazy { ChordFinder.find(this) }

    /** Moll statt Dur (parallele Tonart mit gleichen Vorzeichen), aus den Noten geschätzt – siehe [KeyMode]. */
    val minor: Boolean by lazy { KeyMode.isMinor(this) }

    /** Tonart deutsch, so in meta.json gespeichert: „Fis-Dur“ bzw. „fis-Moll“. */
    val keyName: String get() = keyName(measures.firstOrNull()?.fifths ?: 0, minor)

    companion object {
        private val MAJOR = arrayOf("Ces", "Ges", "Des", "As", "Es", "B", "F", "C", "G", "D", "A", "E", "H", "Fis", "Cis")
        private val MINOR = arrayOf("as", "es", "b", "f", "c", "g", "d", "a", "e", "h", "fis", "cis", "gis", "dis", "ais")
        fun keyName(fifths: Int, minor: Boolean = false): String =
            if (minor) MINOR.getOrElse(fifths + 7) { "?" } + "-Moll" else MAJOR.getOrElse(fifths + 7) { "?" } + "-Dur"
    }
}

/** Vorzeichen, das die Tonart für einen Stammton vorgibt. */
fun keyAlter(fifths: Int, step: Int): Int {
    // Reihenfolge der Kreuze: F C G D A E H, der Bs: H E A D G C F
    val sharps = intArrayOf(3, 0, 4, 1, 5, 2, 6)
    val flats = intArrayOf(6, 2, 5, 1, 4, 0, 3)
    return when {
        fifths > 0 -> if (sharps.take(fifths).contains(step)) 1 else 0
        fifths < 0 -> if (flats.take(-fifths).contains(step)) -1 else 0
        else -> 0
    }
}
