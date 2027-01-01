package com.nicedevelopments.vomblatt.model

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * Klang einer Stimme. [low]..[high]: Umfang des Instruments (MIDI); [roots]: aufgenommene Töne im Abstand [step] (kleine Terz).
 * [damp]: Ausklingen nach dem Loslassen (Zeitkonstante in Sekunden, Flügel siehe PianoEngine).
 * [held]: Der Ton klingt, solange er gehalten wird (Aufnahme mit Schleife). [pedal]: Das Haltepedal hält losgelassene Töne –
 * nur wo es eins gibt oder Saiten nachklingen; bei gehaltenen Klängen liefe sonst alles ineinander.
 * [layers]: Anschlagstufen (3 oder nur eine mittlere). [line]: spielt eine einzelne Basslinie, nie Akkorde.
 */
enum class Instrument(
    val folder: String, val low: Int, val high: Int, val roots: IntRange, val damp: Double = 0.13,
    val held: Boolean = false, val pedal: Boolean = !held, val layers: Int = 1, val line: Boolean = false, val step: Int = 3,
) {
    PIANO("piano", 21, 108, 21..108, layers = 3),
    EPIANO("epiano", 28, 99, 29..98, 0.06),
    HARPSICHORD("harpsichord", 29, 88, 30..87, 0.05, pedal = false),
    ORGAN("organ", 36, 95, 37..94, 0.08, held = true),

    /** Westerngitarre (Stahlsaiten). Unter dem tiefen E noch vier Halbtöne, wie tiefer gestimmt. */
    STEEL("steel", 36, 86, 40..82, layers = 3),
    /** E-Gitarre durch Röhrenverstärker und Lautsprecher: sauber bzw. verzerrt mit langem Ton (tools/build_electric_samples.py). */
    ELECTRIC("electric", 36, 86, 40..82, 0.1),
    LEADGUITAR("leadguitar", 36, 86, 40..82, 0.07, pedal = false),
    HARP("harp", 24, 101, 25..100, 0.8),
    BASS("bass", 28, 57, 28..55, 0.07, pedal = false, line = true),
    DOUBLEBASS("doublebass", 28, 57, 29..56, 0.07, pedal = false, line = true),

    VIOLIN("violin", 55, 99, 56..98, 0.06, held = true),
    CELLO("cello", 36, 80, 37..79, 0.07, held = true),
    STRINGS("strings", 28, 99, 29..98, 0.13, held = true),

    FLUTE("flute", 60, 95, 61..94, 0.05, held = true),
    RECORDER("recorder", 60, 95, 61..94, 0.05, held = true),
    CLARINET("clarinet", 50, 91, 51..90, 0.05, held = true),
    OBOE("oboe", 58, 90, 59..89, 0.05, held = true),
    /** Nach unten bis zum Umfang des Tenorsaxophons gedehnt (mehrstimmige Sätze). */
    ALTOSAX("altosax", 44, 81, 50..80, 0.05, held = true),
    TRUMPET("trumpet", 54, 86, 55..85, 0.05, held = true),
    HORN("horn", 41, 76, 42..75, 0.07, held = true),
    TROMBONE("trombone", 34, 75, 35..74, 0.06, held = true),
    /** Nach oben bis zum Umfang von Euphonium und Tenorhorn. */
    TUBA("tuba", 24, 71, 25..70, 0.07, held = true),

    VIBRAPHONE("vibraphone", 53, 88, 54..87, 0.1),
    MARIMBA("marimba", 45, 95, 46..94, 0.5),
    GLOCKENSPIEL("glockenspiel", 72, 107, 73..106, 0.7),

    ACCORDION("accordion", 41, 100, 42..99, 0.05, held = true),
    HARMONICA("harmonica", 55, 96, 56..95, 0.05, held = true),
    CHOIR("choir", 43, 84, 44..83, 0.15, held = true),

    /** Schlagzeug: jede Taste eine eigene Aufnahme (tools/build_drum_samples.py), sie klingt immer aus. Nicht wählbar – es spielt, was als Schlagzeug notiert ist. */
    DRUMS("drums", 35, 81, 35..81, 2.5, pedal = false, step = 1);

    fun rootFor(midi: Int): Int = roots.first + Math.round((midi.coerceIn(roots) - roots.first) / step.toFloat()) * step
}

/** Wer spielt was: Klang je Hand und Gesang, dazu die Begleitung aus den Akkordsymbolen ([band] = ihr Instrument, null = aus). */
data class Sounds(
    val right: Instrument = Instrument.PIANO,
    val left: Instrument = Instrument.PIANO,
    val voice: Instrument = Instrument.PIANO,
    val band: Instrument? = null,
    /** Begleitung in ganzen Akkorden statt zerlegt. */
    val bandFull: Boolean = false,
    /** Mehrstimmiger Satz: eigenes Instrument je Stimme – unter der Nummer des Systems, bei zwei Stimmen auf einer Zeile unter [Divisi.key]. */
    val parts: Map<Int, Instrument> = emptyMap(),
    /**
     * Stimmen, die eine Oktave tiefer klingen, als sie dastehen (Gideon 01.01.2027; die Tuba spielt die Bassstimme eines vierstimmigen Satzes
     * meist so): System, [Divisi.key] oder [THIRD] für die Stimme neben dem Klavier. Noten und Export bleiben.
     */
    val lower: Set<Int> = emptySet(),
) {
    fun of(staff: Int): Instrument = parts[staff] ?: when (staff) {
        1 -> left
        BAND_CHORDS -> band ?: Instrument.STEEL
        BAND_BASS -> if (band in ELECTRIC_BAND) Instrument.BASS else Instrument.DOUBLEBASS
        0, -1 -> right
        else -> voice
    }

    /** Klang der oberen oder unteren Stimme ([part], siehe [PlayNote.part]) einer Notenzeile; singen beide, der der oberen. */
    fun of(staff: Int, part: Int): Instrument =
        if (part == 0) of(staff) else parts[Divisi.key(staff, if (part and Divisi.UPPER != 0) Divisi.UPPER else Divisi.LOWER)] ?: of(staff)

    fun of(g: Divisi.Singer): Instrument = of(g.staff, g.bit)

    /** Klingt diese Stimme eine Oktave tiefer? [part] wie bei [of]. */
    fun low(staff: Int, part: Int = 0): Boolean = lower.isNotEmpty() && staff in 0 until BAND_CHORDS &&
        (staff in lower || staff >= 2 && THIRD in lower || part != 0 && Divisi.key(staff, if (part and Divisi.UPPER != 0) Divisi.UPPER else Divisi.LOWER) in lower)

    fun of(n: PlayNote): Instrument = if (n.drum) Instrument.DRUMS else of(n.staff, n.part)

    /** Hat auf dieser Notenzeile eine der beiden Stimmen ihr eigenes Instrument oder ihre eigene Oktave? */
    private fun split(staff: Int) = listOf(Divisi.key(staff, Divisi.UPPER), Divisi.key(staff, Divisi.LOWER)).any { it in parts || it in lower }

    /** Spielt [inst] auf dieser Notenzeile mit? */
    fun plays(staff: Int, inst: Instrument): Boolean = if (split(staff)) inst == of(staff, Divisi.UPPER) || inst == of(staff, Divisi.LOWER) else inst == of(staff)

    /** Die zu spielenden Töne: Einen gemeinsamen Ton zweier Stimmen mit verschiedenen Instrumenten oder Oktaven spielt jedes für sich. */
    fun spread(notes: List<PlayNote>): List<PlayNote> {
        fun both(n: PlayNote) = n.part == (Divisi.UPPER or Divisi.LOWER) && !n.drum &&
            (of(n.staff, Divisi.UPPER) != of(n.staff, Divisi.LOWER) || low(n.staff, Divisi.UPPER) != low(n.staff, Divisi.LOWER))
        if (parts.isEmpty() && lower.isEmpty() || notes.none(::both)) return notes
        return notes.flatMap { if (both(it)) listOf(it.copy(part = Divisi.UPPER), it.copy(part = Divisi.LOWER)) else listOf(it) }
    }

    /**
     * Lautstärke der Begleitung [notes] (Akkorde, Bass), abgestimmt auf die Melodie dieses Stücks: Aus Anschlag, Dauer und Dichte der Töne
     * lässt sich die Lautheit schätzen (±1 dB gegen die Messung). Ein fester Pegel lag je Stück bis 8 dB daneben – unter einer
     * dünn gesetzten Melodie war dieselbe Begleitung viel zu laut (Gideon 27.12.2026).
     */
    fun bandMix(melody: List<PlayNote>, notes: List<PlayNote>, tempo: Int): Pair<Float, Float> {
        val sec = 60.0 / tempo.coerceIn(20, 400) / TPQ
        fun loud(n: List<PlayNote>) = 10 * log10(n.sumOf { p ->
            val d = p.length * sec
            10.0.pow(p.velocity * DYNAMIC_DB / 10) * (if (of(p).held) d * HELD else RING * (1 - exp(-d / RING)))
        })
        val main = loud(melody.filter { it.staff < BAND_CHORDS })
        fun gain(staff: Int, want: Double, offset: Double): Float {
            val n = notes.filter { it.staff == staff }
            if (n.isEmpty() || !main.isFinite()) return 0.35f
            return 10.0.pow((want + main - loud(n) - offset) / 20).toFloat().coerceIn(0.08f, 1.6f)
        }
        val bass = if (of(BAND_BASS) == Instrument.BASS) E_BASS_DB else DOUBLE_BASS_DB
        return gain(BAND_CHORDS, CHORDS_DB, BAND_DB[band]?.let { if (bandFull) it.second else it.first } ?: 0.0) to gain(BAND_BASS, BASS_DB, bass)
    }

    /**
     * Klingende Tonhöhe je Ton ([SILENT] = spielt nicht). Liegt eine Stimme zu hoch oder zu tief für das Instrument, wandert sie als
     * Ganzes um Oktaven; einzelne Ausreißer wandern allein.
     * Ein Bass spielt eine einzelne Linie: von zusammen klingenden Tönen nur den tiefsten, im Ganzen in seine Lage gesetzt.
     * Haben zwei Stimmen auf einer Zeile eigene Instrumente, gilt das alles je Stimme.
     */
    fun voicing(notes: List<PlayNote>): IntArray {
        val out = IntArray(notes.size) { if (notes[it].drum) notes[it].midi.coerceIn(Drums.KEYS) else SILENT }
        val lines = notes.indices.filter { !notes[it].drum }.groupBy { notes[it].staff }.flatMap { (staff, idx) ->
            if (!split(staff)) listOf(Triple(staff, 0, idx))
            else listOf(Divisi.UPPER, Divisi.LOWER).map { bit -> Triple(staff, bit, idx.filter { notes[it].part.let { p -> p == 0 && bit == Divisi.UPPER || p and bit != 0 } }) }
        }
        for ((staff, bit, idx) in lines) {
            if (idx.isEmpty()) continue
            val inst = of(staff, bit)
            val down = if (low(staff, bit)) 12 else 0
            if (!inst.line || staff == BAND_BASS) {
                // für ein paar Randtöne nicht das ganze Stück verlegen: je Oktave müssen über 5 % der Töne gewinnen
                val shift = listOf(0, 12, -12, 24, -24).minBy { s -> idx.count { notes[it].midi - down + s !in inst.low..inst.high } + kotlin.math.abs(s) / 12 * (idx.size * 0.05 + 0.5) }
                for (i in idx) out[i] = fit(notes[i].midi - down + shift, inst)
                continue
            }
            val line = ArrayList<Int>()
            for (same in idx.groupBy { notes[it].tick }.toSortedMap().values) {
                val i = same.minBy { notes[it].midi }; val n = notes[i]
                // ein tieferer Ton klingt noch länger weiter: Das ist die Basslinie, dieser Ton gehört zur Begleitung darüber
                val held = line.lastOrNull { notes[it].tick + notes[it].length > n.tick + TPQ / 12 }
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
        const val BAND_CHORDS = 100
        const val BAND_BASS = 101
        /** In [lower]: die Stimme neben den beiden Händen (Gesang, Melodie, Orgelpedal). */
        const val THIRD = -2
        /** Für diese Instrumente gibt es die Wahl „Eine Oktave tiefer abspielen“. */
        val DEEP = setOf(Instrument.TROMBONE, Instrument.TUBA)

        /** Feinstimmung höchstens einen Halbton nach oben und unten (100 Cent); ganze Halbtöne macht das Transponieren. */
        const val MAX_TUNING = 100

        /** Um so viel schneller laufen die Aufnahmen bei [cents] Feinstimmung. */
        fun tuningRatio(cents: Int): Double = 2.0.pow(cents / 1200.0)

        /** So viel lauter je Stufe der Anschlagstärke (dB): leise bis laut rund 9 dB, für alle Instrumente gleich. */
        const val DYNAMIC_DB = 0.11

        /** Ziel der Mischung, Mittel aus Kopfhörer und Handy-Lautsprecher: So viel leiser als die Melodie sind Akkorde und Bass.
         * Der Bass trägt das Stück und geht am Handy sonst unter (Gideon 27.12.2026: „Begleitung viel zu laut, Bass zu leise“). */
        private const val CHORDS_DB = -9.0
        private const val BASS_DB = -4.5

        /** Schätzung der Lautheit: angeschlagene Töne verklingen (Sekunden), gehaltene zählen über ihre ganze Dauer, dafür schwächer. */
        private const val RING = 0.4
        private const val HELD = 0.44

        /** Instrumente, die Akkorde gut tragen; Melodieinstrumente (Flöte, Geige …) gehören nicht dazu. Dazu, um wie viel dB sie lauter klingen
         * als geschätzt (zerlegt, ganze Akkorde) – gemessen mit tools/mix_levels.py, ebenso [HELD] und die Bässe. */
        private val BAND_DB = mapOf(
            Instrument.PIANO to (-0.7 to -0.6), Instrument.EPIANO to (0.6 to 0.3), Instrument.HARPSICHORD to (-0.7 to -0.8),
            Instrument.ORGAN to (0.3 to 0.7), Instrument.STEEL to (-0.9 to -0.4), Instrument.ELECTRIC to (-0.2 to 0.1),
            Instrument.HARP to (-1.2 to -0.9), Instrument.STRINGS to (0.8 to 0.4), Instrument.VIBRAPHONE to (-1.8 to -2.0),
            Instrument.MARIMBA to (-1.8 to -1.1), Instrument.ACCORDION to (0.2 to -0.4), Instrument.CHOIR to (-0.2 to 0.3),
        )
        private const val E_BASS_DB = 0.8
        private const val DOUBLE_BASS_DB = -1.0
        val FOR_BAND = BAND_DB.keys

        /** Dazu passt der E-Bass, zu den übrigen der Kontrabass. */
        private val ELECTRIC_BAND = setOf(Instrument.STEEL, Instrument.ELECTRIC, Instrument.EPIANO)

        fun fit(midi: Int, inst: Instrument): Int {
            var m = midi
            while (m < inst.low) m += 12
            while (m > inst.high) m -= 12
            return m
        }
    }
}
