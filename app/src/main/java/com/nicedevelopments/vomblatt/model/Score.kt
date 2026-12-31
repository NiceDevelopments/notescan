package com.nicedevelopments.vomblatt.model

/** Zeiteinheit im ganzen Modell: Ticks pro Viertelnote. Teilbar durch 32, 3, 5 und 7 – Triolen, Quintolen, Septolen und 128stel gehen genau auf. */
const val TPQ = 3360

/**
 * Notenschlüssel; [bottom]: Stammtonnummer der untersten Notenlinie, [octave]: kleine 8 darunter (−1) oder darüber (+1).
 * TREBLE_8 = Violinschlüssel mit 8 darunter (Tenor im Chor).
 */
enum class Clef(val bottom: Int, val sign: String, val line: Int, val octave: Int = 0) {
    TREBLE(30, "G", 2), BASS(18, "F", 4), ALTO(24, "C", 3), TENOR(22, "C", 4), TREBLE_8(23, "G", 2, -1),
    TREBLE_UP(37, "G", 2, 1), BASS_8(11, "F", 4, -1), BASS_UP(25, "F", 4, 1), FRENCH(32, "G", 1),
    SOPRANO(28, "C", 1), MEZZO(26, "C", 2), BARITONE(20, "F", 3), SUBBASS(16, "F", 5), PERCUSSION(30, "percussion", 3);

    /** Versatz der Vorzeichen gegenüber dem Violinschlüssel, in Stammtönen (ganze Oktaven, sodass sie im System stehen). */
    val keyShift: Int get() = -7 * Math.floorDiv(30 - bottom - 1 + 6, 7)

    companion object {
        fun of(sign: String?, line: Int?, octave: Int): Clef = when (sign?.trim()?.uppercase()) {
            "F" -> when { line == 3 -> BARITONE; line == 5 -> SUBBASS; octave < 0 -> BASS_8; octave > 0 -> BASS_UP; else -> BASS }
            "C" -> when (line) { 1 -> SOPRANO; 2 -> MEZZO; 4 -> TENOR; 5 -> BARITONE; else -> ALTO }
            "PERCUSSION" -> PERCUSSION
            // Tabulatur ohne Notenzeile: als Noten, wie Gitarre (sechs Saiten) bzw. Bass (vier) sie sonst hätten
            "TAB" -> if (line == 4) BASS_8 else TREBLE_8
            else -> when { octave < 0 -> TREBLE_8; octave > 0 -> TREBLE_UP; line == 1 -> FRENCH; else -> TREBLE }
        }
    }
}

/** Gedruckte Form des Taktstrichs am Ende eines Takts (Wiederholung und Schluss stehen für sich in [Measure]). */
enum class BarStyle(val xml: String) {
    NORMAL("regular"), DOUBLE("light-light"), DASHED("dashed"), DOTTED("dotted"), HEAVY("heavy"), TICK("tick"), SHORT("short"), NONE("none");

    companion object { fun of(s: String?): BarStyle = entries.firstOrNull { it.xml == s?.trim() } ?: NORMAL }
}

enum class NoteType(val ticks: Int, val xml: String, val label: String) {
    BREVE(TPQ * 8, "breve", "Doppelganze"),
    WHOLE(TPQ * 4, "whole", "Ganze"),
    HALF(TPQ * 2, "half", "Halbe"),
    QUARTER(TPQ, "quarter", "Viertel"),
    EIGHTH(TPQ / 2, "eighth", "Achtel"),
    SIXTEENTH(TPQ / 4, "16th", "Sechzehntel"),
    THIRTY_SECOND(TPQ / 8, "32nd", "Zweiunddreißigstel"),
    SIXTY_FOURTH(TPQ / 16, "64th", "Vierundsechzigstel"),
    HUNDRED_28TH(TPQ / 32, "128th", "Hundertachtundzwanzigstel");

    val beams: Int get() = when (this) { EIGHTH -> 1; SIXTEENTH -> 2; THIRTY_SECOND -> 3; SIXTY_FOURTH -> 4; HUNDRED_28TH -> 5; else -> 0 }

    /** Ganze und Doppelganze haben keinen Hals. */
    val stemless: Boolean get() = this == WHOLE || this == BREVE

    companion object {
        fun fromXml(s: String?): NoteType? = entries.firstOrNull { it.xml == s }
        /** Passender Notenwert für eine Dauer in Ticks (ohne Punkt), z. B. für Notenwerte ohne <type>. */
        fun forTicks(t: Int): Pair<NoteType, Int> {
            for (n in entries) {
                if (t == n.ticks) return n to 0
                if (t == n.ticks * 3 / 2) return n to 1
                if (t == n.ticks * 7 / 4) return n to 2
            }
            return (entries.firstOrNull { it.ticks <= t } ?: HUNDRED_28TH) to 0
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
    /** Stummer Fingerwechsel: der Finger, der danach auf der Taste liegt („4–5“). */
    val finger2: Int? = null,
    val head: Head = Head.NORMAL,
    /** Nur auf Blättern mit [Sheet]: Vorzeichen gedruckt, Kopfmitte ab Taktanfang in Linienabständen. */
    val printed: Boolean = false,
    val at: Float? = null,
    /** Viertelton zusätzlich zum Vorzeichen des Tons: +1 = einen Viertelton höher, −1 = tiefer (Kreuz und +1 = Dreiviertelton). */
    val micro: Int = 0,
    /** Schlagzeug: Taste nach General MIDI, 0 = gewöhnlicher Ton ([Drums]). [pitch] ist dann nur die Lage im System. */
    val drum: Int = 0,
) {
    /** Vorzeichen in Vierteltönen. */
    val quarters: Int get() = 2 * pitch.alter + micro
    /** Eine Taste bzw. Trommel – dafür gelten Haltebögen und Wiederanschlag. */
    val sound: Int get() = if (drum > 0) 1000 + drum else 2 * pitch.midi + micro

    /** Was die Wiedergabe anschlägt: MIDI-Ton oder Trommel. */
    val key: Int get() = if (drum > 0) drum else pitch.midi

    /** Anderer Ton an dieser Stelle; auf der Trommelzeile ein anderes Instrument. */
    fun moved(p: Pitch): Note = copy(pitch = p, micro = 0, drum = if (drum > 0) Drums.at(p.diatonic, head) else 0)
}

/** Kopfform: Kreuz (Geräusch, Sprechgesang), Raute (Flageolett), Dreieck, Schrägstrich (Rhythmus), Klammern (Ton nur angedeutet) … */
enum class Head { NORMAL, CROSS, CIRCLE_X, DIAMOND, TRIANGLE, SLASH, SQUARE, PAREN,
    /** Oberster und unterster Ton eines Clusters: Dazwischen klingt jede Taste, gezeichnet wird ein Balken. */
    CLUSTER }

/**
 * Vorschlag vor einem Akkord (oder Nachschlag dahinter, [after]). [slash]: durchgestrichen = ganz kurz vor dem Schlag;
 * ohne Strich nimmt ein einzelner Vorschlag der Hauptnote seinen Wert [type] weg.
 */
data class Grace(val notes: List<Pitch>, val slash: Boolean = true, val type: NoteType = NoteType.EIGHTH, val after: Boolean = false,
    /** Nur auf Blättern mit [Sheet]: Lage, System je Ton, Köpfe. */
    val place: Place? = null, val staves: List<Int> = emptyList(), val heads: List<Note> = emptyList()) {
    fun map(f: (Pitch) -> Pitch) = copy(notes = notes.map(f))
}

/** Zeichen von einem Akkord bis zu einem anderen: Trillerlinie, Glissando (Tastenlauf), Portamento (Schleifer der Stimme), Klang ausklingen lassen. */
enum class SpanKind { TRILL, GLISSANDO, SLIDE }
data class Span(val from: Long, val to: Long, val kind: SpanKind)

enum class Beam { NONE, BEGIN, CONTINUE, END }

/**
 * Zeichen an einem Akkord, die über Akzent und Staccato hinausgehen.
 * MORDENT = Pralltriller nach unten (MusicXML „mordent“), PRALL = nach oben („inverted-mordent“).
 */
enum class Orn {
    TENUTO, STACCATISSIMO, MARCATO, FERMATA, TRILL, MORDENT, PRALL, TURN, TURN_INV, ARPEGGIO, TREMOLO, BREATH,
    /** Zusätze zu FERMATA (eckig = lang, spitz = kurz), ARPEGGIO (von oben nach unten) und PRALL bzw. MORDENT (mehr Wechsel). */
    FERMATA_SHORT, FERMATA_LONG, ARPEGGIO_DOWN, PRALL_LONG,
    /** Eckige Klammer: ausdrücklich nicht brechen. */
    NON_ARPEGGIO,
    CAESURA,
    /** Tremolo zwischen zwei Akkorden: erster und zweiter. */
    TREMOLO_TO, TREMOLO_FROM,
    SCHLEIFER,
    // Spielanweisungen für Streicher, Bläser, Orgel
    DOWN_BOW, UP_BOW, HARMONIC, OPEN, STOPPED, SNAP_PIZZ, LH_PIZZ, THUMB, TOE, HEEL, TOE_LEFT, HEEL_LEFT, DOUBLE_TONGUE, TRIPLE_TONGUE,
    FALL, DOIT, SCOOP, PLOP, LET_RING,
}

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
    /** Vorschläge direkt vor diesem Akkord, Nachschläge direkt dahinter. */
    val graces: List<Grace> = emptyList(),
    /** Oktavierung: +1 = 8va (klingt eine Oktave höher als notiert), −1 = 8vb, ±2 = 15ma/15mb. Tonhöhen sind klingend. */
    val ottava: Int = 0,
    /** Zahl der Schrägbalken beim Tremolo (1 = Achtel, 2 = Sechzehntel, 3 = Zweiunddreißigstel). */
    val strokes: Int = 3,
    /** Vorzeichen über bzw. unter einer Verzierung: Halbtöne für den oberen bzw. unteren Nebenton, null = nach der Tonart. */
    val ornAbove: Int? = null,
    val ornBelow: Int? = null,
    /** Nur auf Blättern mit [Sheet]: Anschlagstärke nach dem Lautstärkezeichen dieser Stimme (0 = keine Angabe) und gedruckte Lage. */
    val level: Int = 0,
    val place: Place? = null,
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
    /** Weitere Nummern derselben Volta-Klammer: „1., 2.“ → [volta] 1, hier 2. */
    val voltaMore: List<Int> = emptyList(),
    /** So oft wird der Abschnitt gespielt, der hier endet („3×“); 0 = wie üblich zweimal. */
    val times: Int = 0,
    /** Faulenzer 𝄎: System → so viele Takte zurück steht das Vorbild. Die Töne stehen als Kopie in [chords] – siehe [SameBars]. */
    val same: Map<Int, Int> = emptyMap(),
    /** Form des Taktstrichs dahinter. */
    val bar: BarStyle = BarStyle.NORMAL,
    /** Taktart als Zeichen gedruckt: 1 = C, 2 = ₵, 0 = Zahlen. */
    val timeSign: Int = 0,
    /** Fermate über dem Taktstrich: kurze Stille nach dem Takt. */
    val barFermata: Boolean = false,
    /** Gedruckte Systeme und Zeichen, wenn sich das Blatt nicht auf zwei Systeme bringen lässt. */
    val sheet: Sheet? = null,
    /** Zusammengesetzte Taktart „3+2/8“: die Gruppen in Zählzeiten ([beats] ist ihre Summe), sonst leer. */
    val groups: List<Int> = emptyList(),
) {
    /** Zähler, wie er gedruckt ist: „5“ oder „3+2“. */
    val timeTop: String get() = if (groups.size > 1) groups.joinToString("+") else "$beats"

    /** Steht hier dieselbe Taktart wie in [o]? */
    fun sameTime(o: Measure): Boolean = beats == o.beats && beatType == o.beatType && groups == o.groups

    /** Anfang jeder Gruppe einer zusammengesetzten Taktart in Ticks ab Taktbeginn. */
    val groupStarts: List<Int> get() = if (groups.size < 2) emptyList() else groups.dropLast(1).runningFold(0) { a, g -> a + g * (TPQ * 4 / beatType) }

    /** Durchgänge, in denen dieser Schluss gespielt wird (leer = keine Klammer). */
    val voltas: List<Int> get() = if (volta == 0) emptyList() else listOf(volta) + voltaMore

    /** Beschriftung der Klammer: „1.“, „1., 2.“, „1.–3.“ */
    val voltaLabel: String get() = voltas.sorted().let { v ->
        if (v.size > 2 && v.last() - v.first() == v.size - 1) "${v.first()}.–${v.last()}." else v.joinToString(", ") { "$it." }
    }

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
        if (sheet != null) return 0      // dort füllen alle Systeme zusammen den Takt
        val here = chords.filter { it.staff == staff && !it.wholeMeasureRest }
        if (here.isEmpty()) return 0
        val over = here.maxOf { it.end } - length
        if (over > 0) return -over
        if (chords.any { it.staff == staff && it.wholeMeasureRest }) return 0
        if (here.groupBy { it.voice }.values.all { v -> v.maxOf { it.end } == length }) return 0
        // Balken wandern zwischen den Händen: Was hier fehlt, steht im anderen System
        if (staff < 2 && here.count { it.beam == Beam.BEGIN } != here.count { it.beam == Beam.END }) return 0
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

/** Haltepedal an einer Stelle: Takt (Index) und Ticks ab Taktbeginn. [sign]: als Zeichen gedruckt („Ped.“ bzw. ✽), sonst als Linie. */
data class PedalMark(val measure: Int, val tick: Int, val type: PedalType, val sign: Boolean = false)

/** Lautstärkezeichen („p“, „mf“, „sfz“ …) oder Zusatz („dolce“, „più“) an einer Taktstelle. */
data class DynamicMark(val measure: Int, val tick: Int, val staff: Int, val text: String) {
    /** Grundlautstärke (Anschlagstärke), die ab hier gilt – null bei reinen Akzenten und Zusätzen. */
    val level: Int? get() = LEVELS[text] ?: when (text) { "fp", "sfp", "ffp" -> LEVELS["p"]; "sfpp", "fpp" -> LEVELS["pp"]; "pf" -> LEVELS["mf"]; "ppppp" -> 22; "fffff" -> 118; else -> null }
    /** Einmaliger Nachdruck auf dem Ton an dieser Stelle (sf, sfz, fz, fp …). */
    val punch: Int get() = when (text) { "sf", "sfz", "fz", "rf", "rfz" -> 24; "sffz" -> 32; "fp", "fpp" -> 32; "sfp", "sfpp", "ffp" -> 38; else -> 0 }
    val isLetters: Boolean get() = text.all { it in "pmfrszn" }

    companion object {
        val LEVELS = mapOf("pppp" to 26, "ppp" to 33, "pp" to 42, "p" to 52, "mp" to 62, "mf" to 72, "f" to 84, "ff" to 96, "fff" to 106, "ffff" to 114)
    }
}

/** Bindebogen (Legato) vom einen zum anderen Akkord derselben Hand. */
data class Slur(val from: Long, val to: Long)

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
    val spans: List<Span> = emptyList(),
    val figures: List<FiguredBass> = emptyList(),
    /** Schlagzeugzeilen auf einer einzigen Linie. Im Modell liegt sie auf der mittleren der fünf. */
    val oneLine: Set<Int> = emptySet(),
) {
    /** Klaviersatz über mehr als zwei Systeme ([Sheet]): gerade Systeme rechte Hand, ungerade linke. */
    val grand: Boolean by lazy { measures.any { it.sheet != null } }

    /** Notenzeilen von oben nach unten, wie sie auf dem Blatt stehen. */
    val rows: List<Int> by lazy {
        if (grand) return@lazy Sheet.ORDER.filter { it in staves }
        ensemble?.lines?.map { it.staff }?.filter { it in staves }?.let { r -> r + (staves - r.toSet()) }
            ?: (staves.filter { it >= 2 && it != below?.staff } + staves.filter { it < 2 } + listOfNotNull(below?.staff?.takeIf { it in staves }))
    }

    /** Ohne Schlagzeug – für alles, was Tonhöhen deutet. */
    val pitched: Score by lazy {
        if (measures.none { m -> m.chords.any { c -> c.notes.any { it.drum > 0 } } }) this
        else copy(measures = measures.map { m -> m.copy(chords = m.chords.map { c -> c.copy(notes = c.notes.filter { it.drum == 0 }) }) })
    }

    /** Zeile nur mit Schlagzeug: keine Tonhöhen, kein eigenes Instrument. */
    fun drumStaff(staff: Int): Boolean = staff in drumStaves
    private val drumStaves: Set<Int> by lazy {
        measures.flatMap { it.chords }.filter { !it.isRest }.groupBy { it.staff }.filter { (_, cs) -> cs.all { c -> c.notes.all { it.drum > 0 } } }.keys
    }

    /** Systeme, deren tiefster Ton als Bass zählt (Akkorde, Tonart). */
    val bassStaves: Set<Int> by lazy {
        if (grand) return@lazy setOf(1, 3)
        if (ensemble == null) setOfNotNull(1, below?.staff)
        else if (1 in rows) rows.drop(rows.indexOf(1)).filter { !drumStaff(it) }.toSet() else setOfNotNull(rows.lastOrNull { !drumStaff(it) })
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
                c.copy(notes = c.notes.map { if (it.drum > 0) it else it.copy(pitch = s.written(it.pitch, m.fifths)) }, graces = c.graces.map { g -> g.map { s.written(it, m.fifths) } })
            })
        }, chordSymbols = if (ensemble!!.lines.size == 1) Transpose.chords(chordSymbols, measures, ensemble.lines[0].shift, sounding = false) else chordSymbols)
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
            ensemble != null || grand -> null
            staves.any { it >= 2 && it != below?.staff } -> if (lyrics.isNotEmpty()) Third.SONG else Third.MELODY
            below == null -> null
            else -> if (below.pedal) Third.PEDAL else Third.BASS
        }
    }

    /** System, unter dem der Liedtext steht: das oberste, in dem zu (fast) jeder Silbe eine Note beginnt; über einem Klavier die Singstimme. */
    val sungStaff: Int by lazy {
        val at = lyrics.map { it.measure to it.tick }.distinct()
        val on = measures.mapIndexed { i, m -> m.chords.filter { !it.isRest }.map { Triple(it.staff, i, it.start) } }.flatten().toSet()
        fun hits(st: Int) = at.count { Triple(st, it.first, it.second) in on }
        val best = rows.maxOfOrNull { hits(it) } ?: 0
        rows.firstOrNull { (it != 1 || ensemble != null) && hits(it) >= 0.9f * best } ?: rows.firstOrNull() ?: 0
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
    /** Leer bei reinem Schlagzeug: Das hat keine Tonart. */
    val keyName: String get() = if (rows.all { drumStaff(it) }) "" else keyName(measures.firstOrNull()?.fifths ?: 0, minor)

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
