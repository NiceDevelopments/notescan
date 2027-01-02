package com.nicedevelopments.vomblatt.engrave

import android.graphics.RectF
import com.nicedevelopments.vomblatt.model.BarStyle
import com.nicedevelopments.vomblatt.model.Beam
import com.nicedevelopments.vomblatt.model.Chord
import com.nicedevelopments.vomblatt.model.Clef
import com.nicedevelopments.vomblatt.model.Head
import com.nicedevelopments.vomblatt.model.Measure
import com.nicedevelopments.vomblatt.model.NoteType
import com.nicedevelopments.vomblatt.model.Orn
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.SpanKind
import com.nicedevelopments.vomblatt.model.TPQ
import com.nicedevelopments.vomblatt.model.keyAlter
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** SMuFL-Codepunkte (Bravura). */
object G {
    const val BRACE = ""
    const val G_CLEF = ""
    const val F_CLEF = ""
    const val HEAD_WHOLE = ""
    const val HEAD_HALF = ""
    const val HEAD_BLACK = ""
    const val REST_WHOLE = ""
    const val REST_HALF = ""
    const val REST_QUARTER = ""
    const val REST_8 = ""
    const val REST_16 = ""
    const val REST_32 = ""
    const val FLAG_8_UP = ""
    const val FLAG_8_DOWN = ""
    const val FLAG_16_UP = ""
    const val FLAG_16_DOWN = ""
    const val HEAD_BREVE = "\uE0A0"
    const val REST_BREVE = "\uE4E2"
    const val REST_64 = "\uE4E9"
    const val REST_128 = "\uE4EA"
    const val FLAG_64_UP = "\uE246"
    const val FLAG_64_DOWN = "\uE247"
    const val FLAG_128_UP = "\uE248"
    const val FLAG_128_DOWN = "\uE249"
    const val FLAG_32_UP = ""
    const val FLAG_32_DOWN = ""
    const val FLAT = ""
    const val NATURAL = ""
    const val SHARP = ""
    const val DOUBLE_SHARP = ""
    const val DOUBLE_FLAT = ""
    const val DOT = ""
    const val ACCENT_ABOVE = ""
    const val ACCENT_BELOW = ""
    const val STACCATO_ABOVE = ""
    const val STACCATO_BELOW = ""
    const val REPEAT_DOTS = ""
    const val TENUTO_ABOVE = "\uE4A4"
    const val TENUTO_BELOW = "\uE4A5"
    const val STACCATISSIMO_ABOVE = "\uE4A8"
    const val STACCATISSIMO_BELOW = "\uE4A9"
    const val MARCATO_ABOVE = "\uE4AC"
    const val MARCATO_BELOW = "\uE4AD"
    const val SEGNO = "\uE047"
    const val CODA = "\uE048"
    const val SEGNO_SNAKE = "\uE04A"
    const val PED = "\uE650"
    const val PED_UP = "\uE655"
    const val FERMATA_ABOVE = "\uE4C0"
    const val FERMATA_BELOW = "\uE4C1"
    const val BREATH = "\uE4CE"
    const val TRILL = "\uE566"
    const val TURN = "\uE567"
    const val TURN_INV = "\uE568"
    const val PRALL = "\uE56C"
    const val MORDENT = "\uE56D"
    const val FERMATA_SHORT_ABOVE = "\uE4C4"
    const val FERMATA_SHORT_BELOW = "\uE4C5"
    const val FERMATA_LONG_ABOVE = "\uE4C6"
    const val FERMATA_LONG_BELOW = "\uE4C7"
    const val CAESURA = "\uE4D1"
    const val TRILL_LINE = "\uEAA4"
    const val PRALL_LONG = "\uE56E"
    const val SCHLEIFER = "\uE587"
    const val PAREN_LEFT = "\uE0F5"
    const val PAREN_RIGHT = "\uE0F6"
    const val SCOOP = "\uE5D0"
    const val DOIT = "\uE5D4"
    const val FALL = "\uE5D7"
    const val PLOP = "\uE5E0"
    /** Spielanweisungen über der Note, von innen nach außen, mit ihrer Höhe in Linienabständen. */
    val TECHNIQUE = listOf(
        Orn.HARMONIC to ("\uE614" to 0.8f), Orn.OPEN to ("\uE614" to 0.8f), Orn.STOPPED to ("\uE5E5" to 1.1f), Orn.LH_PIZZ to ("\uE633" to 1.1f),
        Orn.SNAP_PIZZ to ("\uE631" to 1.2f), Orn.THUMB to ("\uE624" to 1.2f), Orn.DOUBLE_TONGUE to ("\uE5F0" to 1f), Orn.TRIPLE_TONGUE to ("\uE5F2" to 1f),
        Orn.DOWN_BOW to ("\uE610" to 1.3f), Orn.UP_BOW to ("\uE612" to 2f), Orn.TOE to ("\uE664" to 2.1f), Orn.HEEL to ("\uE661" to 2.1f),
    )
    /** Kopfform für volle, halbe und ganze Noten. */
    fun head(h: Head, t: NoteType): String? {
        val k = if (t.stemless) 2 else if (t == NoteType.HALF) 1 else 0
        return when (h) {
            Head.NORMAL, Head.PAREN -> null
            Head.CROSS -> listOf("\uE0A9", "\uE0A8", "\uE0A7")[k]
            Head.CIRCLE_X -> "\uE0B3"
            Head.DIAMOND -> listOf("\uE0DB", "\uE0D9", "\uE0D8")[k]
            Head.TRIANGLE -> listOf("\uE0BE", "\uE0BC", "\uE0BB")[k]
            Head.CLUSTER -> null
            Head.SLASH -> listOf("\uE101", "\uE103", "\uE102")[k]
            Head.SQUARE -> listOf("\uE0B9", "\uE0B8", "\uE0B8")[k]
        }
    }
    /** Vorzeichen in Vierteltönen ([com.nicedevelopments.vomblatt.model.Note.quarters]). */
    fun quarterTone(q: Int) = when (q) { -3 -> "\uE281"; -1 -> "\uE280"; 1 -> "\uE282"; 3 -> "\uE283"; else -> accidental(q / 2) }
    fun accidental(alter: Int) = when (alter) { -2 -> DOUBLE_FLAT; -1 -> FLAT; 1 -> SHARP; 2 -> DOUBLE_SHARP; else -> NATURAL }
    const val OTTAVA_ALTA = "\uE511"
    const val OTTAVA_BASSA = "\uE51C"
    const val QUINDICESIMA_ALTA = "\uE515"
    const val QUINDICESIMA_BASSA = "\uE51D"
    /** Faulenzer über einen, zwei bzw. vier Takte. */
    const val SAME_1 = "\uE500"
    const val SAME_2 = "\uE501"
    const val SAME_4 = "\uE502"
    /** Bratschen- bzw. Tenorschlüssel, Violinschlüssel mit 8 darunter, Enden der eckigen Klammer. */
    const val C_CLEF = "\uE05C"
    const val G_CLEF_8 = "\uE052"
    const val G_CLEF_UP = "\uE053"
    const val F_CLEF_8 = "\uE064"
    const val F_CLEF_UP = "\uE065"
    const val PERC_CLEF = "\uE069"
    const val TIME_PLUS = "\uE08D"
    const val TIME_COMMON = "\uE08A"
    const val TIME_CUT = "\uE08B"
    const val BRACKET_TOP = "\uE003"
    const val BRACKET_BOTTOM = "\uE004"
    fun timeDigit(d: Int) = (0xE080 + d).toChar().toString()
    fun tupletDigit(d: Int) = (0xE880 + d).toChar().toString()
    fun fingerDigit(d: Int) = (0xED10 + d).toChar().toString()
    /** Dynamikbuchstaben p m f r s z n als Bravura-Zeichen. */
    fun dynamic(text: String) = text.map { ch -> (0xE520 + "pmfrszn".indexOf(ch)).toChar() }.joinToString("")
}

/** MUTED = graue Beschriftung (Taktzahlen), EXPR = kursive Vortragsangabe, PLAIN = Akkordsymbol, BOLD = Tempo/Formteil. */
/** NAME: Notenname über bzw. unter der Note. */
enum class TextStyle { MUTED, EXPR, PLAIN, BOLD, BOLD_EXPR, NAME }

sealed class Op {
    abstract val chordId: Long
    data class Glyph(val text: String, val x: Float, val y: Float, val scale: Float = 1f, override val chordId: Long = -1, val scaleY: Float = 1f) : Op()
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, override val chordId: Long = -1) : Op()
    data class Poly(val pts: FloatArray, override val chordId: Long = -1) : Op()
    /** Umrisse eines gedruckten Zeichens, das die App nicht deutet; innere Umrisse sind Löcher. [y]: Mitte. */
    data class Shape(val parts: List<FloatArray>, val y: Float, override val chordId: Long = -1) : Op()
    data class Curve(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val up: Boolean, val thickness: Float, override val chordId: Long = -1) : Op()
    /** Text in der Oberflächenschrift; [style] bestimmt Farbe, Schnitt und Lage. */
    data class Label(val text: String, val x: Float, val y: Float, val size: Float, override val chordId: Long = -1, val style: TextStyle = TextStyle.MUTED) : Op()
}

data class HeadHit(val chordId: Long, val noteIndex: Int, val measure: Int, val rect: RectF, val x: Float, val y: Float)
/**
 * Notensatz im Original-Layout (Zeilen, Taktstriche, Notenspalten wie auf dem Foto, gerade gezogen).
 * Je Zeile: Takte [measures], Systemanfang [x0], gewünschte Oberkante des oberen Systems [prefTop0] (Seitenabstände
 * wie auf dem Foto), Abstand obere Linie oben → obere Linie unten [gap01], Taktgrenzen [barX] (Größe = Taktzahl + 1)
 * und je Takt die Kopfmitte je Notenanfang (Tick → x).
 */
class FixedSystem(
    val measures: IntRange, val x0: Float, val prefTop0: Float, val gap01: Float,
    val barX: FloatArray, val slotCenter: Map<Int, Map<Int, Float>>,
)

class FixedLayout(val systems: List<FixedSystem>)

data class MeasureBox(val index: Int, val system: Int, val rect: RectF, val contentX: Float, val contentRight: Float)
data class SystemBox(val top: Float, val bottom: Float, val staffTops: FloatArray, val x0: Float, val x1: Float, /** Höhe der Dynamik in Sätzen ohne Klavier. */ val mid: Float = Float.NaN,
    /** Nur bei [SheetEngraver]: Systeme dieser Zeile; die übrigen Einträge in [staffTops] zählen nicht. */ val rows: List<Int>? = null) {
    /** So hoch reichen Akkordsymbole, Anweisungen und Klammern dieser Zeile – darüber ist Platz für gedruckte Bilder (Griffbilder). */
    var textTop: Float = Float.NaN
}

class Layout(
    val width: Float,
    val height: Float,
    val ops: List<Op>,
    val heads: List<HeadHit>,
    val measures: List<MeasureBox>,
    val systems: List<SystemBox>,
    /** x-Position je Takt und Tick – für den mitlaufenden Cursor. */
    val slotX: Map<Int, List<Pair<Int, Float>>>,
    val sp: Float,
) {
    /** Gesetzt, wenn im Original-Layout des Fotos gesetzt wurde: Umrechnung Foto → Notenbild. */
    var photoFrame: PhotoFrame? = null

    /** Bahn des Zeitbalkens, beim ersten Gebrauch berechnet (ui/TimePath.kt). */
    var path: Any? = null
}

/**
 * Setzt eine Partitur für Klavier (zwei Systeme) auf eine feste Breite.
 * [measureGlyph] liefert die Breite eines Glyphs bei Schriftgröße 4 sp (= 1 em).
 */
/** Platz vor einer Note für einen Schlüsselwechsel mitten im Takt (kleiner Schlüssel, Maßstab 0,62), in Linienabständen. */
const val CLEF_CHANGE_SP = 1.8f

/** Zeilenkopf in Linienabständen: Klammer → Schlüssel, Schlüssel, Abstand nach der Tonart, Taktart. */
const val HEAD_LEAD_SP = 1.0f
/** Zusätze, die vor dem Lautstärkezeichen stehen. */
private val BEFORE_DYNAMIC = setOf("subito", "sub.", "sempre", "più", "piu", "poco", "meno", "molto")
/** Zeilenabstand der Strophen im Liedtext. */
const val LYRIC_LINE_SP = 2.05f
/** Zeilenabstand der Generalbass-Ziffern. */
private const val FIGURE_LINE_SP = 1.75f
const val HEAD_CLEF_SP = 3.1f
/** Luft zwischen dem äußersten Zeichen einer Zeile und ihrem Rand; zwischen zwei Zeilen also das Doppelte. */
private const val ROW_AIR_SP = 1.2f
/** So weit stehen die Zeilen auseinander, solange gesetzt wird. */
private const val APART_SP = 40f
const val HEAD_KEY_PAD_SP = 0.5f
const val HEAD_TIME_SP = 2.3f
/** Taktanfang (Taktstrich bzw. Ende des Zeilenkopfs) → linke Kante des ersten Notenkopfs. */
const val NOTE_LEAD_SP = 1.1f

/** Breite des Zeilenkopfs (ohne Klammer davor) in Linienabständen. */
fun headSp(fifths: Int, time: Boolean): Float =
    HEAD_LEAD_SP + HEAD_CLEF_SP + abs(fifths) * 1.05f + HEAD_KEY_PAD_SP + if (time) HEAD_TIME_SP else 0f

/** Mehrbreite der Taktart gegenüber einer einzelnen Ziffer („12/8“, „3+2/8“), in Linienabständen. */
fun wideTime(m: Measure): Float = if (m.timeSign > 0) 0f else
    max(m.timeTop.sumOf { (if (it == '+') 1.02f else if (it == '1') 1.25f else 1.78f).toDouble() }, "${m.beatType}".sumOf { (if (it == '1') 1.25f else 1.78f).toDouble() }).toFloat().let { max(0f, it - 1.8f) }

/** Platz für Wechsel am Taktanfang in Linienabständen – gemeinsam für freien Satz und Original-Layout. */
fun changeSp(clef: Boolean, key: Boolean, time: Boolean, fifths: Int): Float =
    (if (clef) 2.4f else 0f) + (if (key) abs(fifths).coerceAtLeast(1) * 1.05f + 0.6f else 0f) + (if (time) 2.4f else 0f)

/** Vorzeichen, die bei Takt [m] stehen: seine Tonart – oder beim Wechsel nach C-Dur/a-Moll die aufzulösenden der vorigen. */
fun shownKey(prev: Measure?, m: Measure): Int = if (m.fifths == 0 && prev != null) prev.fifths else m.fifths

/** Wechsel am Anfang von Takt [m] gegenüber [prev] in Linienabständen. */
fun changeSp(prev: Measure?, m: Measure): Float = if (prev == null) 0f else changeSp(
    prev.clefs != m.clefs, prev.fifths != m.fifths,
    !prev.sameTime(m), shownKey(prev, m),
) + if (prev.sameTime(m)) 0f else wideTime(m)


class Engraver(
    private val sp: Float,
    private val measureGlyph: (String) -> Float,
    /** Breite eines Texts in der Oberflächenschrift (Größe in Pixeln). */
    private val measureText: (String, Float, TextStyle) -> Float = { t, size, _ -> t.length * size * 0.55f },
    /** Umriss eines Glyphs bei 4 sp (links, oben, rechts, unten ab Grundlinie) – Notennamen weichen ihm aus. */
    private val glyphBox: (String) -> FloatArray = { floatArrayOf(0f, -sp * 1.1f, measureGlyph(it), sp * 0.5f) },
    /** Notennamen einblenden: Schreibweise der gedruckten Note, null = keine. */
    private val nameOf: ((com.nicedevelopments.vomblatt.model.Pitch) -> String)? = null,
    /** Zeilen nach dem gezeichneten Platz zusammenrücken ([closeUp]); false nur zum Vergleichen in Tests. */
    private val pack: Boolean = true,
) {

    private companion object {
        /** Zeichen, die über dem oberen System Platz brauchen. */
        val SIGNED = setOf(Orn.TRILL, Orn.PRALL, Orn.MORDENT, Orn.TURN, Orn.TURN_INV)
        val ABOVE_STAFF = setOf(Orn.TRILL, Orn.PRALL, Orn.MORDENT, Orn.TURN, Orn.TURN_INV, Orn.FERMATA, Orn.SCHLEIFER) + G.TECHNIQUE.map { it.first }

        /** Breite der Vorschläge vor einem Akkord in Linienabständen (Nachschläge stehen dahinter). */
        fun graceSp(c: Chord): Float = c.graces.filter { !it.after }.let { g -> if (g.isEmpty()) 0f else 0.6f + g.sumOf { graceW(c, it).toDouble() }.toFloat() }
        fun graceAfterSp(c: Chord): Float = c.graces.filter { it.after }.let { g -> if (g.isEmpty()) 0f else 0.6f + 1.5f * g.size }
        private fun graceW(c: Chord, g: com.nicedevelopments.vomblatt.model.Grace) = 1.5f
    }

    private val headW by lazy { measureGlyph(G.HEAD_BLACK) }
    /** Breite eines schwarzen Notenkopfs. */
    val headWidth: Float get() = headW
    private val wholeW by lazy { measureGlyph(G.HEAD_WHOLE) }

    private fun half(p: Int) = p * sp / 2f

    private fun pos(diatonic: Int, clef: Clef) = diatonic - clef.bottom

    /** Notierte Stammtonnummer: unter 8va eine Oktave tiefer geschrieben als sie klingt. */
    private fun written(c: Chord, diatonic: Int) = diatonic - 7 * c.ottava

    /** Halsrichtung und Ausdehnung je Akkord – für Bögen und Oktavklammern. */
    private class ChordInfo(val measure: Int, val staff: Int, val x: Float, val top: Float, val bottom: Float, val up: Boolean, val stemEnd: Float, val hasStem: Boolean, val voice: Int = 0) {
        /** Rand der Notennamen, wenn welche dastehen; sie liegen außerhalb von Fingersätzen und Zeichen. */
        var nameTop = Float.MAX_VALUE
        var nameBottom = -Float.MAX_VALUE
        val named: Boolean get() = nameTop != Float.MAX_VALUE
        /** Äußerster Punkt oben bzw. unten (Hals und Notenname eingeschlossen). */
        val outerTop: Float get() = min(nameTop, if (hasStem && up) min(top, stemEnd) else top)
        val outerBottom: Float get() = max(nameBottom, if (hasStem && !up) max(bottom, stemEnd) else bottom)
    }
    private val info = HashMap<Long, ChordInfo>()
    /** Gesetzte Systeme: 0 = rechte Hand, 1 = linke (fehlt bei einstimmigen Noten), ab 2 weitere Stimmen über dem Klavier. */
    private var staves: List<Int> = listOf(0, 1)
    /** Notierte Vorzeichen je System (transponierende Instrumente). */
    private var keyOf: (Int, Measure) -> Int = { _, m -> m.fifths }
    /** Über diesem System stehen Akkorde, Tempo und Volta-Klammern: rechte Hand, in mehrstimmigen Sätzen die oberste Zeile. */
    private var textStaff = 0
    /** Original-Layout: gedruckte Fingersätze an ihrer Fotostelle relativ zum Kopf (sonst gestapelt). */
    private var photoFingers = false

    private fun xAt(slotMap: Map<Int, List<Pair<Int, Float>>>, m: Int, t: Int): Float? {
        val slots = slotMap[m] ?: return null
        var prev = slots.first()
        for (s in slots) {
            if (s.first >= t) {
                if (s.first == prev.first) return s.second
                val f = (t - prev.first).toFloat() / (s.first - prev.first)
                return prev.second + (s.second - prev.second) * f
            }
            prev = s
        }
        return slots.last().second
    }

    /** Höhe für Lautstärke und Gabeln: zwischen den Systemen, bei nur einem System darunter. */
    private fun midOf(sys: SystemBox) = if (!sys.mid.isNaN()) sys.mid else if (1 in staves) (sys.staffTops[0] + sp * 4 + sys.staffTops[1]) / 2 else min(sys.staffTops[0] + sp * 7.4f, sys.bottom - sp * 1.6f)

    /**
     * Dasselbe für ein Zeichen, das von [xa] bis [xb] reicht und je [half] nach oben und unten braucht: Stehen dort Noten im
     * Zwischenraum (tiefe rechte, hohe linke Hand), weicht es ihnen aus, wie im Druck.
     */
    private fun midOf(sys: SystemBox, measures: IntRange, xa: Float, xb: Float, half: Float): Float {
        val mid = midOf(sys)
        if (1 !in staves || !sys.mid.isNaN()) return mid
        val near = info.values.filter { it.measure in measures && it.x + headW > xa - sp * 0.3f && it.x < xb + sp * 0.3f }
        val top = max(sys.staffTops[0] + sp * 4, near.filter { it.staff == 0 }.maxOfOrNull { it.outerBottom + sp * 0.5f } ?: -Float.MAX_VALUE)
        val bottom = min(sys.staffTops[1], near.filter { it.staff == 1 }.minOfOrNull { it.outerTop - sp * (if (it.up && it.hasStem) 0f else 0.5f) } ?: Float.MAX_VALUE)
        return clearMid(mid, top, bottom, half + sp * 0.25f)
    }

    /**
     * Wie weit zwei Stimmen eines Systems mit ihren Hälsen über den Rand der Notenlinien ragen: nach oben ([up]) die obere,
     * nach unten die untere. Null, wenn dort nur eine Stimme steht.
     */
    private fun stemReach(m: Measure, staff: Int, up: Boolean): Float? {
        val all = m.chords.filter { it.staff == staff }
        if (all.map { it.voice }.distinct().size < 2) return null
        val cross = crossGroups(m).flatten().toSet()
        var far = 0f
        for (c in all) {
            if (c.isRest || c.id in cross) continue
            val ps = c.notes.map { pos(written(c, it.pitch.diatonic), m.clefAt(staff, c.start)) }
            val stem = if (!c.type.stemless && (c.voice % 2 == 1) == up) 7 else 1
            far = max(far, (if (up) ps.max() + stem - 8 else stem - ps.min()) * sp / 2f)
        }
        return far
    }

    private fun yOf(staffTop: Float, p: Int) = staffTop + (8 - p) * sp / 2f

    /**
     * Zeitproportionaler Notensatz: Abstand wächst linear mit der Dauer (Viertel = 5,6 Linienabstände), damit der
     * Zeitbalken gleichmäßig läuft und trotzdem auf jeder klingenden Note sitzt. Sehr kurze Werte bekommen eine
     * Mindestbreite, damit die Köpfe nicht zusammenstoßen.
     */
    private fun spacing(dur: Int): Float = max(sp * 1.7f, sp * 5.6f * dur / TPQ)

    private class Slot(val tick: Int, var w: Float, var accW: Float = 0f, var x: Float = 0f)

    /** Platz für die Wechsel am Taktanfang (Schlüssel, Tonart, Taktart) in Linienabständen. */
    private fun changeWidth(pl: MeasurePlan): Float = sp * changeSp(
        pl.showClef.any { it }, pl.showKey, pl.showTime, pl.keyShown,
    ) + if (pl.showTime) sp * wideTime(pl.m) else 0f

    private class MeasurePlan(
        val index: Int, val m: Measure, val slots: List<Slot>,
        val pre: Float, val post: Float, val showClef: BooleanArray, val showKey: Boolean, val showTime: Boolean,
        /** Zu zeichnende Vorzeichen ([shownKey]); [key]: Vorzeichen je System und ob sie aufgelöst werden. */
        val keyShown: Int = 0,
        val key: (Int) -> Pair<Int, Boolean> = { keyShown to (m.fifths == 0 && keyShown != 0) },
    ) {
        val natural: Float get() = pre + post + slots.sumOf { (it.w + it.accW).toDouble() }.toFloat()
    }

    /**
     * [keep]: Taktgrenzen k, an denen nicht umbrochen werden darf (zwischen Takt k und k+1 liegt eine Foto-Notiz).
     * [room]: Takt → Höhe gedruckter Bilder (Griffbilder), die über allen Texten Platz brauchen, in Linienabständen.
     * [reach]: Takt → wie weit Zeichnungen aus dem Foto über das oberste und unter das unterste System ragen, in Linienabständen.
     */
    fun layout(sounding: Score, width: Float, marginX: Float, topPad: Float, keep: Set<Int> = emptySet(), fixed: FixedLayout? = null, room: Map<Int, Float> = emptyMap(),
               reach: Map<Int, Pair<Float, Float>> = emptyMap()): Layout {
        nameRoom.clear()
        val plain = set(sounding, width, marginX, topPad, keep, fixed, room, reach)
        if (nameOf == null) return plain
        // Erst jetzt steht fest, wie hoch die Notennamen reichen: noch einmal mit dem Platz dafür (waagrecht ändert sich nichts)
        nameRoom.putAll(nameWant)
        return if (nameRoom.isEmpty()) plain else set(sounding, width, marginX, topPad, keep, fixed, room, reach)
    }

    /** Zusätzlicher Platz für Notennamen je (Zeile, System), außen am System; [nameWant] = was der laufende Satz gebraucht hätte. */
    private val nameRoom = HashMap<Pair<Int, Int>, Float>()
    private val nameWant = HashMap<Pair<Int, Int>, Float>()
    /** Alles Gezeichnete je Takt und System – dem weichen die Notennamen aus. */
    private class Inked(val measure: Int, val staff: Int, val ops: List<Op>)
    private val inked = ArrayList<Inked>()

    private fun set(sounding: Score, width: Float, marginX: Float, topPad: Float, keep: Set<Int>, fixed: FixedLayout?, room: Map<Int, Float>, reach: Map<Int, Pair<Float, Float>>): Layout {
        val score = sounding.written
        val ops = mutableListOf<Op>()
        val heads = mutableListOf<HeadHit>()
        val mboxes = mutableListOf<MeasureBox>()
        val sboxes = mutableListOf<SystemBox>()
        val slotMap = HashMap<Int, List<Pair<Int, Float>>>()
        if (score.measures.isEmpty()) return Layout(width, topPad * 2, ops, heads, mboxes, sboxes, slotMap, sp)
        info.clear(); brokenPairs.clear(); inked.clear(); nameWant.clear()
        photoFingers = fixed != null
        staves = score.staves
        keyOf = { st, m -> score.key(st, m) }
        val ens = score.ensemble
        val single = 1 !in staves
        val low = score.below?.staff?.takeIf { it in staves }
        val extras = staves.filter { it >= 2 && it != low }
        // Akkorde und Anweisungen stehen über der obersten Stimme, bei Gesang mit Klavier also über dem Gesang
        textStaff = if (ens != null) score.rows.first() else extras.firstOrNull() ?: 0

        // --- 1. Takte vorplanen
        val plans = score.measures.mapIndexed { i, m ->
            val prev = score.measures.getOrNull(i - 1)
            val onsets = m.chords.filter { !it.wholeMeasureRest }.map { it.start }.toSortedSet().toMutableList()
            if (onsets.isEmpty()) onsets.add(0)
            val slots = onsets.mapIndexed { k, t ->
                val next = onsets.getOrNull(k + 1) ?: m.length
                val shortest = m.chords.filter { it.start == t }.minOfOrNull { it.duration } ?: (next - t)
                val d = max(min(next - t, shortest.coerceAtLeast(next - t)), 3)
                Slot(t, spacing(if (m.chords.any { it.wholeMeasureRest } && onsets.size == 1) m.length else d))
            }
            // Platz für Vorzeichen und Punkte
            val acc = accidentals(m)
            for (s in slots) {
                if (m.chords.any { c -> c.start == s.tick && c.notes.indices.any { acc[c.id to it] != null } }) s.accW = sp * 1.2f
                s.accW += sp * (m.chords.filter { it.start == s.tick }.maxOfOrNull { graceSp(it) } ?: 0f)
                // Nachschläge stehen vor der nächsten Note
                s.accW += sp * (m.chords.filter { it.end == s.tick }.maxOfOrNull { graceAfterSp(it) } ?: 0f)
                if (m.chords.any { it.start == s.tick && Orn.ARPEGGIO in it.orn }) s.accW += sp * 1.1f
                if (m.clefChanges.any { it.tick == s.tick }) s.accW += sp * CLEF_CHANGE_SP
            }
            val clefChange = BooleanArray(m.clefs.size) { st -> prev != null && st in staves && prev.clefs.getOrNull(st) != m.clefs[st] }
            val keyChange = prev != null && prev.fifths != m.fifths
            val timeChange = prev == null || !prev.sameTime(m) || prev.timeSign != m.timeSign
            fun shown(st: Int): Pair<Int, Boolean> {
                val k = score.key(st, m)
                val was = prev?.let { score.key(st, it) } ?: 0
                return if (k == 0) was to (was != 0) else k to false
            }
            val shown = if (ens != null) ::shown else { _: Int -> shownKey(prev, m).let { it to (m.fifths == 0 && it != 0) } }
            // am breitesten Vorzeichen richten sich alle Systeme aus
            val widest = staves.map { shown(it).first }.maxByOrNull { abs(it) } ?: 0
            var pre = sp * NOTE_LEAD_SP
            if (clefChange.any { it }) pre += sp * 2.4f
            if (keyChange) pre += sp * (abs(widest).coerceAtLeast(1) * 1.05f + 0.6f)
            if (timeChange && prev != null) pre += sp * (2.4f + wideTime(m))
            if (m.repeatStart) pre += sp * 1.4f
            MeasurePlan(i, m, slots, pre, sp * 0.5f + if (m.repeatEnd) sp * 1.4f else if (m.bar == BarStyle.DOUBLE) sp * 0.6f else 0f, clefChange, keyChange, timeChange && prev != null, widest, shown)
        }

        val sung = if (score.lyrics.isEmpty()) -1 else score.sungStaff
        // Im Klaviersatz laufen die Taktstriche durch die Textzeile: Silben bleiben in ihrem Takt
        if (sung >= 0 && fixed == null) lyricRoom(score, plans, ens == null && sung == 0 && 1 in staves)

        // --- 2. Auf Systeme verteilen
        fun headerWidth(p: MeasurePlan, first: Boolean): Float {
            return sp * (0.4f + headSp(p.keyShown, first) + if (first) wideTime(p.m) else 0f)
        }
        // Namen der Stimmen links neben der ersten Zeile, sie rückt dafür ein
        val nameSize = sp * 1.4f
        val names = if (fixed != null) emptyMap() else ens?.lines.orEmpty().filter { it.staff in staves && it.name.isNotEmpty() }.associate { it.staff to nameLines(it.name, nameSize, sp * 9f) }
        val indent = names.values.flatten().maxOfOrNull { measureText(it, nameSize, TextStyle.PLAIN) }?.let { it + sp * 1.6f } ?: 0f
        // verschachtelte Klammern (Klavier in einer Gruppe) brauchen außen Platz
        val signs = ens?.groups.orEmpty().filter { it.sign }
        fun depth(g: com.nicedevelopments.vomblatt.model.PartGroup) = signs.count { it !== g && it.first >= g.first && it.last <= g.last && (it.first != g.first || it.last != g.last) }
        val signLead = sp * 1.5f * (signs.maxOfOrNull { depth(it) } ?: 0)
        val avail = width - 2 * marginX - signLead
        val systems = mutableListOf<List<MeasurePlan>>()
        var cur = mutableListOf<MeasurePlan>()
        var curW = 0f
        for (p in plans) {
            if (cur.isNotEmpty() && curW + p.natural > avail) {
                if ((p.index - 1) !in keep) {
                    systems.add(cur); cur = mutableListOf(); curW = headerWidth(p, p.showTime)
                } else {
                    // Eine Notiz überspannt diese Taktgrenze: früher umbrechen, wo es erlaubt ist – sonst die Zeile enger setzen
                    val j = (cur.size - 1 downTo 1).firstOrNull { (cur[it].index - 1) !in keep }
                    if (j != null) {
                        systems.add(cur.subList(0, j).toList())
                        cur = cur.subList(j, cur.size).toMutableList()
                        curW = headerWidth(cur.first(), cur.first().showTime) + cur.sumOf { it.natural.toDouble() }.toFloat()
                    }
                }
            } else if (cur.isEmpty()) curW = headerWidth(p, systems.isEmpty() || p.showTime) + if (systems.isEmpty()) indent else 0f
            cur.add(p); curW += p.natural
        }
        if (cur.isNotEmpty()) systems.add(cur)
        if (fixed != null) {
            // Original-Layout: Zeilen wie auf dem Foto
            systems.clear()
            for (fs in fixed.systems) systems.add(plans.filter { it.index in fs.measures })
        }

        // --- 3. Systeme setzen
        var y = topPad
        val rows = ArrayList<Row>()
        val accRecalc = HashMap<Int, Map<Pair<Long, Int>, String>>()
        systems.forEachIndexed { si, sys ->
            val firstM = sys.first().m
            // Taktart im Zeilenkopf: in der ersten Zeile und wenn sie sich am Zeilenanfang ändert
            val headTime = si == 0 || sys.first().showTime
            val header = headerWidth(sys.first(), headTime)
            val natural = sys.sumOf { it.natural.toDouble() }.toFloat()
            val stretchable = sys.sumOf { pl -> pl.slots.sumOf { it.w.toDouble() } }.toFloat()
            val isLast = si == systems.size - 1
            val target = avail - header - if (si == 0) indent else 0f
            var factor = if (stretchable > 0) (target - (natural - stretchable)) / stretchable else 1f
            if (isLast && factor > 1.5f) factor = 1f.coerceAtLeast(min(factor, 1.25f))

            // Vertikale Ausdehnung (Hilfslinien) bestimmen
            val exTop = IntArray(firstM.clefs.size) { 8 }; val exBottom = IntArray(firstM.clefs.size)
            var upTop = 8; var upBottom = 0; var loTop = 8; var loBottom = 0
            for (pl in sys) for (c in pl.m.chords) for (n in c.notes) {
                val p = pos(written(c, n.pitch.diatonic), pl.m.clefAt(c.staff, c.start))
                if (c.staff >= 2 || ens != null) { exTop[c.staff] = max(exTop[c.staff], p); exBottom[c.staff] = min(exBottom[c.staff], p) }
                else if (c.staff == 0) { upTop = max(upTop, p); upBottom = min(upBottom, p) }
                else { loTop = max(loTop, p); loBottom = min(loBottom, p) }
            }
            val hasVolta = sys.any { it.m.volta != 0 }
            val alta = sys.any { pl -> pl.m.chords.any { it.staff == textStaff && it.ottava > 0 } }
            val bassa = sys.any { pl -> pl.m.chords.any { it.staff == 1 && it.ottava < 0 } }
            val hasOrn = sys.any { pl -> pl.m.chords.any { c -> c.staff == textStaff && c.orn.any { it in ABOVE_STAFF } } }
            val firstIdx = sys.first().index; val lastIdx = sys.last().index
            val hasChords = score.chordSymbols.any { it.measure in firstIdx..lastIdx }
            val hasWordsAbove = score.words.any { it.measure in firstIdx..lastIdx && it.above && !it.hidden } || sys.any { it.m.repeatEnd && it.m.times > 2 }
            val hasWordsBelow = score.words.any { it.measure in firstIdx..lastIdx && it.belowBass }
            // Generalbass: so viele Ziffern stehen untereinander
            val figured = (score.figures.filter { it.measure in firstIdx..lastIdx }.maxOfOrNull { it.rows.size } ?: 0) * sp * FIGURE_LINE_SP
            val pictures = (firstIdx..lastIdx).maxOf { room[it] ?: 0f }.let { if (it > 0f) sp * (it + 0.8f) else 0f }
            // Platz für Notennamen: über dem System, bei der linken Hand und dem Orgelpedal darunter
            fun nameUp(st: Int) = if (st == 1 || st == low) 0f else nameRoom[si to st] ?: 0f
            fun nameDown(st: Int?) = if (st != null && (st == 1 || st == low)) nameRoom[si to st] ?: 0f else 0f
            val above = nameUp(textStaff) + max(sp * 3.2f, half((if (ens != null || extras.isNotEmpty()) exTop[textStaff] else upTop) - 8) + sp * 4.2f) + pictures + (if (hasVolta) sp * 3.0f else 0f) +
                (if (hasChords) sp * 2.3f else 0f) + (if (hasWordsAbove) sp * 2.1f else 0f) +
                sp * 1.05f * (sys.flatMap { pl -> pl.m.chords.filter { it.staff == textStaff } }.maxOfOrNull { c -> c.notes.count { it.finger != null } } ?: 0) +
                (if (alta) sp * 1.6f else 0f) + (if (hasOrn) sp * 1.2f else 0f)
            // Liedtext unter dem gesungenen System, eine Zeile je Strophe
            val verses = if (sung < 0) emptyList() else score.lyrics.filter { it.measure in firstIdx..lastIdx }.map { it.verse }.distinct().sorted()
            val textRoom = if (verses.isEmpty()) 0f else sp * (0.6f + LYRIC_LINE_SP * verses.size)
            val sungLow = if (sung >= 2 || ens != null) exBottom.getOrElse(max(sung, 0)) { 0 } else upBottom
            // Zwei Stimmen in einem System: Die Hälse der unteren ragen nach unten, die der oberen des nächsten Systems ihnen entgegen
            fun crowd(a: Int, b: Int) = sys.maxOf { pl ->
                val lo = stemReach(pl.m, a, false); val hi = stemReach(pl.m, b, true)
                if (lo == null && hi == null) 0f else sp * 1.4f + (lo ?: 0f) + (hi ?: 0f)
            }
            val crowded = if (single || ens != null) 0f else crowd(0, 1) + (if (sung == 0) textRoom else 0f)
            val gap = maxOf(sp * 6.5f + (if (sung == 0) textRoom else 0f), half(-upBottom) + half(loTop - 8) + sp * 4.5f + (if (sung == 0) textRoom else 0f), crowded)
            val ornLow = sys.any { pl -> pl.m.chords.any { c -> c.staff == 1 && c.orn.any { it in ABOVE_STAFF } } }
            // einstimmig: Lautstärke, Gabeln und Pedal stehen unter dem einzigen System
            val marksBelow = single && (score.dynamics.any { it.measure in firstIdx..lastIdx } || score.hairpins.any { it.measure in firstIdx..lastIdx || it.endMeasure in firstIdx..lastIdx })
            val below = nameDown(if (single) null else 1) + max(sp * 3.2f, half(-(if (single) upBottom else loBottom)) + sp * 4.2f) + (if (marksBelow) sp * 2.4f else 0f) + (if (single && sung == 0) textRoom else 0f) + (if (bassa) sp * 1.6f else 0f) + (if (ornLow) sp * 1.4f else 0f) +
                sp * 1.05f * (sys.flatMap { pl -> pl.m.chords.filter { it.staff == 1 } }.maxOfOrNull { c -> c.notes.count { it.finger != null } } ?: 0) +
                (if (hasWordsBelow) sp * 2.2f else 0f) + figured
            val fs = fixed?.systems?.getOrNull(si)
            // Gesang und andere Stimmen über dem Klavier
            val staffTop = FloatArray(max(2, firstM.clefs.size))
            var yy = y
            if (ens == null) for (e in extras) {
                yy += if (e == textStaff) above else nameUp(e) + max(sp * 3.2f, half(exTop[e] - 8) + sp * 4.2f)
                staffTop[e] = yy
                yy += sp * 4 + max(sp * 1.6f, half(-exBottom[e]) + sp * 2.4f) + if (e == sung) textRoom else 0f
            }
            // über dem Klavier selbst nur, was zu seinen Noten gehört
            val upper = if (extras.isEmpty() || ens != null) above else nameUp(0) + max(sp * 3.2f, half(upTop - 8) + sp * 4.2f) +
                sp * 1.05f * (sys.flatMap { pl -> pl.m.chords.filter { it.staff == 0 } }.maxOfOrNull { c -> c.notes.count { it.finger != null } } ?: 0) +
                (if (sys.any { pl -> pl.m.chords.any { it.staff == 0 && it.ottava > 0 } }) sp * 1.6f else 0f) +
                (if (sys.any { pl -> pl.m.chords.any { c -> c.staff == 0 && c.orn.any { it in ABOVE_STAFF } } }) sp * 1.2f else 0f)
            val top0 = if (fs != null) maxOf(fs.prefTop0, yy + upper) else yy + upper
            var topAll = extras.firstOrNull()?.let { staffTop[it] } ?: top0
            val top1 = if (single) top0 else if (fs != null) top0 + fs.gap01.coerceAtLeast(if (sung == 0 && textRoom > 0f) sp * 4 + gap else max(sp * 7f, sp * 4 + crowded)) else top0 + sp * 4 + gap
            staffTop[0] = top0; staffTop[1] = top1
            // Orgelpedal bzw. Bass unter dem Klavier
            if (low != null) staffTop[low] = top1 + sp * 4 + max(sp * 6.5f, below - sp * 4.2f + max(0f, half(exTop[low] - 8)) + sp * 4.5f)
            var endAll = (if (low != null) staffTop[low] else top1) + 4 * sp
            var bottom = if (low != null) endAll + nameDown(low) + max(sp * 3.2f, half(-exBottom[low]) + sp * 4.2f) else endAll + below
            // Mehrstimmiger Satz: Zeilen in der Reihenfolge des Blatts, Abstand nach dem Umfang der Nachbarn
            val textBase = if (textRoom == 0f) 0f else sp * 4 + maxOf(sp * 2.9f, half(-sungLow) + sp * 2.6f, if (sung < 0) 0f else (sys.maxOf { stemReach(it.m, sung, false) ?: 0f } + sp * 1.7f))
            var mid = if (sung != 0 || textRoom == 0f) Float.NaN else (top0 + textBase + sp * (LYRIC_LINE_SP * (verses.size - 1) + 0.4f)).let { end ->
                if (single) end + sp * 1.7f else (end + top1 - half(loTop - 8)) / 2
            }
            if (ens != null) {
                val marks = score.dynamics.any { it.measure in firstIdx..lastIdx } || score.hairpins.any { it.measure in firstIdx..lastIdx || it.endMeasure in firstIdx..lastIdx }
                var end = 0f; var tail = 0f
                score.rows.forEachIndexed { i, st ->
                    val before = score.rows.getOrNull(i - 1)
                    val piano = before == 0 && st == 1
                    staffTop[st] = if (before == null) y + above
                        else end + tail + nameDown(before) + nameUp(st) + maxOf(sp * if (piano) 6.5f else 5.2f, half(-exBottom[before]) + half(exTop[st] - 8) + sp * if (piano) 4.5f else 3.4f, crowd(before, st)) + (if (before == 0 && !piano && marks) sp * 2.2f else 0f) +
                            // „Holzblock (hoch und tief)“ über dieser Stimme
                            (if (score.words.any { it.measure in firstIdx..lastIdx && it.staff == st && it.kind == com.nicedevelopments.vomblatt.model.WordKind.TECHNIQUE }) sp * 2.2f else 0f)
                    end = staffTop[st] + 4 * sp; tail = if (st == sung) textRoom else 0f
                    if (st == 0 && 1 !in staves) mid = end + tail + max(sp * 3.0f, half(-exBottom[0]) + sp * 2.4f)
                }
                topAll = staffTop[score.rows.first()]; endAll = end
                bottom = end + tail + nameDown(score.rows.last()) + max(sp * 3.2f, half(-exBottom[score.rows.last()]) + sp * 4.2f) + (if (hasWordsBelow) sp * 2.2f else 0f) + figured + if (score.rows.last() == 0 && marks) sp * 2.4f else 0f
            }
            val x0 = fs?.x0 ?: (marginX + signLead + if (si == 0) indent else 0f)
            val systemOpsStart = ops.size

            // Taktstriche: durch beide Klaviersysteme, für jede weitere Stimme eigens (dazwischen steht im Druck Luft bzw. der Liedtext).
            // Alle Systeme zusammen verbindet nur der Strich am Zeilenanfang.
            val barSpans = if (ens != null) {
                // durch jede Gruppe mit gemeinsamen Taktstrichen, sonst je System
                val runs = ens.groups.filter { it.bars }.map { it.first..it.last }
                val out = ArrayList<Pair<Float, Float>>()
                ens.lines.forEachIndexed { i, l ->
                    if (l.staff !in staves) return@forEachIndexed
                    val joined = i > 0 && ens.lines[i - 1].staff in staves && runs.any { i in it && i - 1 in it }
                    if (joined && out.isNotEmpty()) out[out.size - 1] = out.last().first to staffTop[l.staff] + 4 * sp else out.add(staffTop[l.staff] to staffTop[l.staff] + 4 * sp)
                }
                out
            } else (extras + listOfNotNull(low)).map { staffTop[it] to staffTop[it] + 4 * sp } + (top0 to top1 + 4 * sp)
            fun bar(x: Float, w: Float) { for ((from, to) in barSpans) ops.add(Op.Line(x, from, x, to, w)) }

            // Systemklammer
            if (staves.size > 1) ops.add(Op.Line(x0, topAll, x0, endAll, sp * 0.16f))
            val braceH = top1 + 4 * sp - top0
            // gleichmäßig vergrößert wie im Druck – nur in der Höhe gestreckt wirkt sie platt
            val braceK = braceH / (4 * sp)
            if (!single && ens == null) ops.add(Op.Glyph(G.BRACE, x0 - sp * 0.3f - measureGlyph(G.BRACE) * braceK, top1 + 4 * sp, braceK))
            for (g in signs) {
                val sts = (g.first..g.last).mapNotNull { ens!!.lines.getOrNull(it)?.staff?.takeIf { s -> s in staves } }
                if (sts.size < 2) continue
                val from = staffTop[sts.first()]; val to = staffTop[sts.last()] + 4 * sp
                val gx = x0 - sp * (0.3f + 1.5f * depth(g))
                if (g.brace) {
                    val k = (to - from) / (4 * sp)
                    // über mehr als zwei Systeme nur in der Höhe weiter gestreckt, sonst wird sie zu breit
                    val kx = min(k, 4.2f)
                    ops.add(Op.Glyph(G.BRACE, gx - measureGlyph(G.BRACE) * kx, to, kx, scaleY = k / kx))
                } else {
                    val w = sp * 0.5f
                    ops.add(Op.Line(gx - w / 2 - sp * 0.1f, from - sp * 0.25f, gx - w / 2 - sp * 0.1f, to + sp * 0.25f, w))
                    ops.add(Op.Glyph(G.BRACKET_TOP, gx - w - sp * 0.1f, from - sp * 0.25f))
                    ops.add(Op.Glyph(G.BRACKET_BOTTOM, gx - w - sp * 0.1f, to + sp * 0.25f))
                }
            }
            if (si == 0) for ((st, lines) in names) {
                // Klavier: Name in der Mitte zwischen beiden Systemen
                val cy = if (st == 0 && 1 in staves) (staffTop[0] + staffTop[1]) / 2 + 2 * sp else staffTop[st] + 2 * sp
                lines.forEachIndexed { k, t ->
                    ops.add(Op.Label(t, marginX - sp * 0.6f, cy + nameSize * (0.35f + 1.12f * (k - (lines.size - 1) / 2f)), nameSize, style = TextStyle.PLAIN))
                }
            }
            // ein Auftakt (Takt 0) bekommt wie im Druck keine Zahl
            score.numbers.getOrElse(sys.first().index) { sys.first().index + 1 }.takeIf { it > 0 }?.let { ops.add(Op.Label("$it", x0, topAll - sp * 1.6f, sp * 1.25f)) }

            var x = x0 + sp * HEAD_LEAD_SP
            for (st in staves) clefGlyph(ops, firstM.clefs[st], x, staffTop[st], 1f)
            x += sp * HEAD_CLEF_SP
            for (st in staves) sys.first().key(st).let { (k, cancel) -> keySig(ops, k, firstM.clefs[st], x, staffTop[st], cancel) }
            x += abs(sys.first().keyShown) * sp * 1.05f + sp * HEAD_KEY_PAD_SP
            if (headTime) {
                for (st in staves) timeSig(ops, firstM, x, staffTop[st])
                x += sp * (HEAD_TIME_SP + wideTime(firstM))
            }
            // Platzverteilung auf die Takte
            sys.forEachIndexed { mi, pl ->
                val mStart = if (fs != null) (if (mi == 0) maxOf(x, fs.barX[0]) else fs.barX[mi]) else x
                val m = pl.m
                var cx = mStart
                // Taktanfang: Wiederholung, Schlüssel-, Tonart-, Taktartwechsel
                if (m.repeatStart) {
                    bar(cx + sp * 0.25f, sp * 0.5f)
                    bar(cx + sp * 0.85f, sp * 0.16f)
                    for (st in staves) ops.add(Op.Glyph(G.REPEAT_DOTS, cx + sp * 1.15f, staffTop[st] + 4 * sp))
                    cx += sp * 1.4f
                }
                if (pl.showClef.any { it } && mi > 0) {
                    for (st in staves) if (pl.showClef[st]) clefGlyph(ops, m.clefs[st], cx + sp * 0.3f, staffTop[st], 0.78f)
                    cx += sp * 2.4f
                } else if (pl.showClef.any { it }) {
                    // Wechsel fällt auf Systemanfang: Kopf zeigt bereits den neuen Schlüssel
                }
                if (pl.showKey && mi > 0) {
                    for (st in staves) pl.key(st).let { (k, cancel) -> keySig(ops, k, m.clefs[st], cx + sp * 0.3f, staffTop[st], cancel) }
                    cx += abs(pl.keyShown).coerceAtLeast(1) * sp * 1.05f + sp * 0.6f
                }
                if (pl.showTime && mi > 0) {
                    for (st in staves) timeSig(ops, m, cx + sp * 0.3f, staffTop[st])
                    cx += sp * (2.4f + wideTime(m))
                }
                // Wechsel am Zeilenanfang stehen schon im Kopf – ihr Platz im Takt entfällt
                val headChanges = if (mi == 0) changeWidth(pl) else 0f
                val contentX = mStart + pl.pre - headChanges
                var sx = max(cx, contentX - sp * 0.0f).coerceAtLeast(mStart + sp * NOTE_LEAD_SP)
                val mEnd: Float
                if (fs != null) {
                    // Original-Layout: Köpfe an ihre Stelle auf dem Foto; Notenanfänge ohne Fotoposition (Pausen)
                    // nach der Zeit zwischen ihre Nachbarn
                    val end = fs.barX.getOrElse(mi + 1) { fs.barX.last() }
                    val known = fs.slotCenter[pl.index] ?: emptyMap()
                    val lo = sx; val hi = (end - pl.post - headW).coerceAtLeast(lo)
                    val pts = ArrayList<Pair<Int, Float>>()
                    pts.add(0 to lo - headW / 2)
                    for (sl in pl.slots) known[sl.tick]?.let { pts.add(sl.tick to it - headW / 2) }
                    pts.add(m.length to hi + headW)
                    // Notenanfänge ohne Fotoposition (Pausen, nicht erkannte Köpfe): im selben Zeitabstand wie die übrigen
                    val kn = pl.slots.mapNotNull { sl -> known[sl.tick]?.let { sl.tick to it - headW / 2 } }
                    fun at(t: Int): Float {
                        if (kn.size >= 2 && kn.last().first > kn.first().first) {
                            val r = (kn.last().second - kn.first().second) / (kn.last().first - kn.first().first)
                            return kn.first().second + r * (t - kn.first().first)
                        }
                        var a = pts.first(); var b = pts.last()
                        for (q in pts) { if (q.first <= t) a = q; if (q.first >= t) { b = q; break } }
                        if (a.first == b.first) return a.second
                        return a.second + (b.second - a.second) * (t - a.first) / (b.first - a.first)
                    }
                    var prev = Float.NEGATIVE_INFINITY
                    for (sl in pl.slots) {
                        val px = (known[sl.tick]?.minus(headW / 2) ?: at(sl.tick)).coerceIn(lo, hi)
                        // Vorzeichen, Arpeggio oder Schlüsselwechsel davor brauchen Platz – nur diese Note rückt nach rechts
                        sl.x = maxOf(px, prev + headW * 1.05f + sl.accW)
                        prev = sl.x
                    }
                    sx = maxOf(prev + headW, lo)
                    mEnd = maxOf(end, sx + pl.post)
                } else {
                    for (s in pl.slots) {
                        sx += s.accW
                        s.x = sx
                        sx += s.w * factor
                    }
                    mEnd = sx + pl.post
                }
                slotMap[pl.index] = pl.slots.map { it.tick to it.x } + (m.length to (mEnd - pl.post))
                mboxes.add(MeasureBox(pl.index, si, RectF(mStart, topAll - sp * 2, mEnd, endAll + sp * 2), sx, mEnd))

                // Inhalte
                val acc = accRecalc.getOrPut(pl.index) { accidentals(m) }
                engraveMeasure(ops, heads, pl, staffTop, acc, if (fs != null) 1f else factor)
                if (m.same.isNotEmpty()) sameBars(ops, heads, score, pl.index, staffTop, contentX, mEnd, last = mi == sys.size - 1)

                // Taktstrich
                if (m.repeatEnd) {
                    for (st in staves) ops.add(Op.Glyph(G.REPEAT_DOTS, mEnd - sp * 1.55f, staffTop[st] + 4 * sp))
                    bar(mEnd - sp * 0.85f, sp * 0.16f)
                    bar(mEnd - sp * 0.25f, sp * 0.5f)
                } else if (m.finalBar || pl.index == score.measures.size - 1) {
                    bar(mEnd - sp * 0.85f, sp * 0.16f)
                    bar(mEnd - sp * 0.25f, sp * 0.5f)
                } else when (m.bar) {
                    BarStyle.DOUBLE -> { bar(mEnd - sp * 0.6f, sp * 0.16f); bar(mEnd, sp * 0.16f) }
                    BarStyle.HEAVY -> bar(mEnd - sp * 0.17f, sp * 0.5f)
                    BarStyle.DASHED, BarStyle.DOTTED -> {
                        val on = sp * if (m.bar == BarStyle.DASHED) 0.62f else 0.2f
                        for ((from, to) in barSpans) {
                            // im System ein Strich bzw. Punkt je Zwischenraum, dazwischen gleichmäßig weiter
                            val n = Math.round((to - from) / sp).coerceAtLeast(1); val step = (to - from) / n
                            for (k in 0 until n) { val c = from + (k + 0.5f) * step; ops.add(Op.Line(mEnd, c - on / 2, mEnd, c + on / 2, sp * if (m.bar == BarStyle.DASHED) 0.16f else 0.2f)) }
                        }
                    }
                    BarStyle.TICK -> for (st in staves) ops.add(Op.Line(mEnd, staffTop[st] - sp * 0.6f, mEnd, staffTop[st] + sp * 0.6f, sp * 0.16f))
                    BarStyle.SHORT -> for (st in staves) ops.add(Op.Line(mEnd, staffTop[st] + sp, mEnd, staffTop[st] + 3 * sp, sp * 0.16f))
                    BarStyle.NONE -> {}
                    BarStyle.NORMAL -> bar(mEnd, sp * 0.16f)
                }
                if (m.barFermata) ops.add(Op.Glyph(G.FERMATA_ABOVE, mEnd - measureGlyph(G.FERMATA_ABOVE) / 2, staffTop[textStaff] - sp * 0.8f))
                x = mEnd
            }
            // Notenlinien bis zum tatsächlichen Systemende (zuerst zeichnen, damit sie unter den Noten liegen)
            val lines = mutableListOf<Op>()
            for (st in staves) for (l in if (st in score.oneLine) 2..2 else 0..4) {
                val ly = staffTop[st] + l * sp
                lines.add(Op.Line(x0, ly, x, ly, sp * 0.11f))
            }
            ops.addAll(systemOpsStart, lines)
            sboxes.add(SystemBox(y, bottom, staffTop, x0, x, mid))
            val lowest = if (ens != null) exBottom[score.rows.last()] else if (low != null) exBottom[low] else if (single) upBottom else loBottom
            val drawn = (firstIdx..lastIdx).mapNotNull { reach[it] }
            rows.add(Row(staves.minOf { staffTop[it] }, staves.maxOf { staffTop[it] } + 4 * sp,
                max(sp * 3.2f, half((if (ens != null || extras.isNotEmpty()) exTop[textStaff] else upTop) - 8) + sp * 4.2f),
                max(sp * 3.2f, half(-lowest) + sp * 4.2f), sp * (drawn.maxOfOrNull { it.first } ?: 0f), sp * (drawn.maxOfOrNull { it.second } ?: 0f), pictures > 0f))
            if (textRoom > 0f) lyrics(ops, score, sboxes.last(), verses, staffTop[sung] + textBase, firstIdx..lastIdx, slotMap, width)
            // Beim Setzen stehen die Zeilen weit auseinander, damit jedes Zeichen eindeutig zu seiner gehört; [closeUp] schiebt sie zusammen
            y = bottom + sp * APART_SP
        }

        ties(ops, score, heads, sboxes, mboxes)
        slurs(ops, score, sboxes, mboxes)
        spans(ops, score, sboxes, mboxes)
        nameOf?.let { names(ops, score, sboxes, mboxes, low, it) }
        figures(ops, score, sboxes, mboxes, slotMap)
        pedals(ops, score, sboxes, mboxes, slotMap)
        dynamics(ops, score, sboxes, mboxes, slotMap)
        hairpins(ops, score, sboxes, mboxes, slotMap)
        texts(ops, score, sboxes, mboxes, slotMap)
        voltas(ops, score, sboxes, mboxes)
        ottavas(ops, score, sboxes, mboxes)
        return closeUp(Layout(width, 0f, ops, heads, mboxes, sboxes, slotMap, sp), rows, topPad)
    }

    /**
     * Eine gesetzte Zeile: Rand ihres obersten und untersten Systems, Mindestplatz darüber und darunter allein für die Noten,
     * Zeichnungen aus dem Foto ([drawnUp], [drawnDown]); [fixed]: gedruckte Bilder brauchen ihren Platz, nichts verschieben.
     */
    private class Row(val first: Float, val last: Float, val plainUp: Float, val plainDown: Float, val drawnUp: Float, val drawnDown: Float, val fixed: Boolean)

    /**
     * Zeilen zusammenschieben (Gideon, 01.01.2027: Eine Klammer oder ein Kästchen machte den Abstand unnötig groß). Der Satz hält für
     * Klammern, Akkorde, Anweisungen usw. Pauschalen frei, die sich addieren, obwohl die Zeichen nebeneinander oder in der Luft
     * stehen, die die Noten ohnehin haben. Hier zählt, wie weit wirklich gezeichnet wurde. Jede Zeile wandert als Ganzes und behält ihren
     * eigenen Streifen: Zwei Zeilen können sich nicht ineinanderschieben, und es wird nirgends weiter als vorher.
     */
    private fun closeUp(l: Layout, rows: List<Row>, topPad: Float): Layout {
        fun rowOf(y: Float): Int { var i = 0; while (i < rows.lastIndex && y > (l.systems[i].bottom + l.systems[i + 1].top) / 2) i++; return i }
        fun yOf(op: Op) = when (op) {
            is Op.Glyph -> op.y; is Op.Label -> op.y; is Op.Shape -> op.y
            is Op.Line -> (op.y1 + op.y2) / 2; is Op.Curve -> (op.y1 + op.y2) / 2; is Op.Poly -> op.pts[1]
        }
        val line = IntArray(l.ops.size) { rowOf(yOf(l.ops[it])) }
        val up = FloatArray(rows.size) { rows[it].first }; val down = FloatArray(rows.size) { rows[it].last }
        val bx = ArrayList<FloatArray>()
        l.ops.forEachIndexed { i, op ->
            bx.clear(); boxes(op, bx)
            for (b in bx) { up[line[i]] = min(up[line[i]], b[1]); down[line[i]] = max(down[line[i]], b[3]) }
        }
        val shift = FloatArray(rows.size)
        var y = topPad
        val systems = rows.mapIndexed { i, r ->
            val s = l.systems[i]
            var above = r.first - s.top; var below = s.bottom - r.last
            if (pack && !r.fixed) {
                above = min(above, max(r.plainUp, max(r.first - up[i], r.drawnUp) + sp * ROW_AIR_SP))
                below = min(below, max(r.plainDown, max(down[i] - r.last, r.drawnDown) + sp * ROW_AIR_SP))
            }
            val d = y + above - r.first
            shift[i] = d
            val top = y
            y = r.last + d + below
            SystemBox(top, y, FloatArray(s.staffTops.size) { s.staffTops[it] + d }, s.x0, s.x1, s.mid + d, s.rows).also { it.textTop = s.textTop + d }
        }
        val ops = l.ops.mapIndexed { i, op ->
            val d = shift[line[i]]
            when (op) {
                is Op.Glyph -> op.copy(y = op.y + d); is Op.Label -> op.copy(y = op.y + d)
                is Op.Line -> op.copy(y1 = op.y1 + d, y2 = op.y2 + d); is Op.Curve -> op.copy(y1 = op.y1 + d, y2 = op.y2 + d)
                is Op.Poly -> op.copy(pts = FloatArray(op.pts.size) { if (it % 2 == 1) op.pts[it] + d else op.pts[it] })
                is Op.Shape -> op
            }
        }
        fun moved(r: RectF, d: Float) = RectF(r.left, r.top + d, r.right, r.bottom + d)
        val of = l.measures.associate { it.index to it.system }
        return Layout(l.width, y + topPad, ops, l.heads.map { h -> shift[of[h.measure] ?: 0].let { h.copy(rect = moved(h.rect, it), y = h.y + it) } },
            l.measures.map { it.copy(rect = moved(it.rect, shift[it.system])) }, systems, l.slotX, l.sp)
    }

    /**
     * Notennamen (Gideon, 31.12.2026): je Notenanfang und System ein Stapel, höchster Ton oben – über dem System, bei der linken Hand
     * und dem Orgelpedal darunter, damit zwischen den Klaviersystemen Platz für Lautstärke und Gabeln bleibt. Was schon dasteht
     * (Balken, Bögen, Fingersätze, der Name nebenan), bleibt frei: Der Stapel rückt weiter nach außen.
     */
    private fun names(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>, low: Int?, nameOf: (com.nicedevelopments.vomblatt.model.Pitch) -> String) {
        val size = sp * NAME_SP
        val line = size * 0.98f
        val bows = ops.filterIsInstance<Op.Curve>()
        val byMeasure = inked.groupBy { it.measure to it.staff }
        systems.forEachIndexed { si, sys ->
            val here = mboxes.filter { it.system == si }.map { it.index }
            for (staff in staves) {
                if (score.drumStaff(staff)) continue
                val under = staff == 1 || staff == low
                val top = sys.staffTops[staff]
                val boxes = ArrayList<FloatArray>()
                for (mi in here) byMeasure[mi to staff]?.forEach { i -> i.ops.forEach { boxes(it, boxes) } }
                for (b in bows) if (b.y1 > top - sp * 9 && b.y1 < top + sp * 13 && staves.minByOrNull { abs(sys.staffTops[it] - (b.y1 + b.y2) / 2 + 2 * sp) } == staff) boxes(b, boxes)
                var reach = 0f; var notes = 0f
                for (mi in here) for ((_, cs) in score.measures[mi].chords.filter { it.staff == staff && !it.isRest && info[it.id] != null }.groupBy { it.start }.toSortedMap()) {
                    val ns = cs.flatMap { c -> c.notes.filter { it.nameable }.map { c to it.pitch } }.distinctBy { it.second }.sortedByDescending { it.second.diatonic * 10 + it.second.alter }
                    if (ns.isEmpty()) continue
                    val cis = cs.map { info.getValue(it.id) }
                    val cx = cis[0].x + (if (cs[0].type.stemless) wholeW else headW) / 2
                    val texts = ns.map { (c, p) -> Triple(c.id, nameOf(p), 0f) }.map { it.copy(third = measureText(it.second, size, TextStyle.NAME)) }
                    val w = texts.maxOf { it.third }
                    val h = line * texts.size
                    val from = if (under) max(top + sp * 4.6f, cis.maxOf { it.outerBottom } + sp * 0.3f) else min(top - sp * 0.6f, cis.minOf { it.outerTop } - sp * 0.3f)
                    val y = freeSpot(boxes, cx - w / 2 - sp * 0.12f, cx + w / 2 + sp * 0.12f, h, from, under, sp * 0.18f)
                    boxes.add(floatArrayOf(cx - w / 2, y, cx + w / 2, y + h))
                    texts.forEachIndexed { k, t -> ops.add(Op.Label(t.second, cx - t.third / 2, y + line * k + size * 0.82f, size, t.first, TextStyle.NAME)) }
                    for (ci in cis) { ci.nameTop = y; ci.nameBottom = y + h }
                    reach = max(reach, if (under) y + h - top - 4 * sp else top - y)
                    notes = max(notes, if (under) cis.maxOf { it.bottom } - top - 4 * sp else top - cis.minOf { it.top })
                }
                // Der Satz lässt über den Köpfen ohnehin Luft (zwischen den Stimmen einer Partitur weniger), nur was fehlt, kommt dazu
                val spare = if (score.ensemble != null && staff != textStaff) sp * 2.4f else sp * 4.2f
                (reach - notes - spare + sp * 1.4f).takeIf { reach > 0f && it > 0f }?.let { nameWant[si to staff] = it }
            }
        }
    }

    /** Umrisse eines Zeichens (Bögen in Stücken, sonst nähmen sie den ganzen Raum darunter weg). */
    private fun boxes(op: Op, out: MutableList<FloatArray>) {
        when (op) {
            is Op.Glyph -> glyphBox(op.text).let { b -> val k = op.scale; out.add(floatArrayOf(op.x + b[0] * k, op.y + b[1] * k * op.scaleY, op.x + b[2] * k, op.y + b[3] * k * op.scaleY)) }
            is Op.Line -> { val w = op.width / 2; out.add(floatArrayOf(min(op.x1, op.x2) - w, min(op.y1, op.y2) - w, max(op.x1, op.x2) + w, max(op.y1, op.y2) + w)) }
            is Op.Poly -> { val xs = op.pts.filterIndexed { i, _ -> i % 2 == 0 }; val ys = op.pts.filterIndexed { i, _ -> i % 2 == 1 }; out.add(floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())) }
            is Op.Label -> out.add(floatArrayOf(op.x, op.y - op.size * 0.8f, op.x + measureText(op.text, op.size, op.style), op.y + op.size * 0.2f))
            is Op.Curve -> {
                val dx = op.x2 - op.x1
                val h = min(sp * 1.3f, dx * 0.16f + sp * 0.35f) * if (op.up) -1 else 1
                fun at(t: Float) = op.y1 + (op.y2 - op.y1) * t + 3 * t * (1 - t) * h
                for (k in 0 until 8) { val a = at(k / 8f); val b = at((k + 1) / 8f); out.add(floatArrayOf(op.x1 + dx * k / 8, min(a, b) - sp * 0.1f, op.x1 + dx * (k + 1) / 8, max(a, b) + sp * 0.1f)) }
            }
            is Op.Shape -> {}
        }
    }

    /** Bezifferter Bass: Ziffern unter dem tiefsten System, jede Zeile des Notenbilds auf einer gemeinsamen Höhe. */
    private fun figures(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>, slotMap: Map<Int, List<Pair<Int, Float>>>) {
        if (score.figures.isEmpty()) return
        val staff = score.rows.lastOrNull { !score.drumStaff(it) } ?: return
        systems.forEachIndexed { si, sys ->
            val here = mboxes.filter { it.system == si }.map { it.index }.toSet()
            val row = score.figures.filter { it.measure in here }
            if (row.isEmpty()) return@forEachIndexed
            val low = info.values.filter { it.measure in here && it.staff == staff }.maxOfOrNull { it.outerBottom } ?: 0f
            val top = max(sys.staffTops[staff] + sp * 4, low) + sp * 0.9f
            for (f in row) {
                val x = (xAt(slotMap, f.measure, f.tick) ?: continue) + headW / 2
                f.rows.forEachIndexed { i, r ->
                    val g = com.nicedevelopments.vomblatt.model.FiguredBass.glyphs(r)
                    // die Ziffer steht mittig unter dem Ton, ein Vorzeichen davor zählt dabei nicht mit
                    if (g.isNotEmpty()) ops.add(Op.Glyph(g, x - measureGlyph(g.takeLast(1)) / 2 - (measureGlyph(g) - measureGlyph(g.takeLast(1))), top + sp * FIGURE_LINE_SP * (i + 0.85f)))
                }
            }
        }
    }

    // ---------------------------------------------------------------- Liedtext

    private val lyricSize get() = sp * 1.7f
    /** Mindestabstand hinter einer Silbe: ein Leerzeichen, innerhalb eines Worts Platz für den Trennstrich. */
    private fun lyricGap(l: com.nicedevelopments.vomblatt.model.Lyric, size: Float) = size * if (l.hyphen) 0.55f else 0.32f

    /** Freier Satz: Noten so weit auseinander, dass die Silben darunter passen. */
    private fun lyricRoom(score: Score, plans: List<MeasurePlan>, bars: Boolean) {
        val at = score.lyrics.groupBy { it.measure }
        class Last(val lyric: com.nicedevelopments.vomblatt.model.Lyric, val slot: Slot, val order: Int, var way: Float)
        var n = 0
        val last = HashMap<Int, Last>()
        for (p in plans) {
            val here = at[p.index].orEmpty().groupBy { it.tick }
            var before = p.pre
            last.values.forEach { l ->
                if (bars) { val more = measureText(l.lyric.text, lyricSize, TextStyle.PLAIN) / 2 + sp * 0.3f - l.way; if (more > 0) { l.slot.w += more; last.values.forEach { if (it.order <= l.order) it.way += more } } }
            }
            last.values.forEach { it.way += p.pre }
            for (s in p.slots) {
                if (bars) {
                    before += s.accW + headW / 2
                    val more = (here[s.tick].orEmpty().maxOfOrNull { measureText(it.text, lyricSize, TextStyle.PLAIN) / 2 + sp * 0.3f } ?: 0f) - before
                    if (more > 0) { s.accW += more; before += more }
                    before += s.w - headW / 2
                }
                last.values.forEach { it.way += s.accW }
                for (l in here[s.tick].orEmpty()) {
                    last[l.verse]?.let { b ->
                        val need = (measureText(b.lyric.text, lyricSize, TextStyle.PLAIN) + measureText(l.text, lyricSize, TextStyle.PLAIN)) / 2 + lyricGap(b.lyric, lyricSize)
                        if (need > b.way) { val more = need - b.way; b.slot.w += more; last.values.forEach { if (it.order <= b.order) it.way += more } }
                    }
                }
                for (l in here[s.tick].orEmpty()) last[l.verse] = Last(l, s, n, 0f)
                n++
                last.values.forEach { it.way += s.w }
            }
            last.values.forEach { it.way += p.post }
        }
    }

    /**
     * Silben mittig unter ihre Köpfe, wie im Druck. Stoßen sie zusammen, rücken sie so wenig wie möglich auseinander; reicht das
     * nicht, wird der Text der Zeile kleiner. Innerhalb eines Worts steht der Trennstrich in der Mitte dazwischen.
     */
    private fun lyrics(ops: MutableList<Op>, score: Score, sys: SystemBox, verses: List<Int>, base: Float, range: IntRange, slotMap: Map<Int, List<Pair<Int, Float>>>, width: Float) {
        val rows = verses.map { v ->
            score.lyrics.filter { it.verse == v && it.measure in range }.sortedWith(compareBy({ it.measure }, { it.tick }))
                .mapNotNull { l -> xAt(slotMap, l.measure, l.tick)?.let { l to it + headW / 2 } }
        }
        var size = lyricSize
        var placed: List<FloatArray>
        while (true) {
            placed = rows.map { row ->
                val w = FloatArray(row.size) { measureText(row[it].first.text, size, TextStyle.PLAIN) }
                spread(FloatArray(row.size) { row[it].second }, w, FloatArray(row.size) { lyricGap(row[it].first, size) }, sys.x0, width - sp * 0.3f)
            }
            val off = placed.indices.maxOfOrNull { r -> placed[r].indices.maxOfOrNull { abs(placed[r][it] - rows[r][it].second) } ?: 0f } ?: 0f
            if (off <= sp * 1.1f || size <= lyricSize * 0.72f) break
            size *= 0.94f
        }
        rows.forEachIndexed { r, row ->
            val y = base + r * sp * LYRIC_LINE_SP
            row.forEachIndexed { i, (l, _) ->
                val w = measureText(l.text, size, TextStyle.PLAIN)
                val x = placed[r][i] - w / 2
                ops.add(Op.Label(l.text, x, y, size, style = TextStyle.PLAIN))
                if (l.hyphen) {
                    val next = row.getOrNull(i + 1)
                    val a = x + w; val b = if (next != null) placed[r][i + 1] - measureText(next.first.text, size, TextStyle.PLAIN) / 2 else a + size * 0.9f
                    val n = (1 + ((b - a) / (sp * 14f)).toInt()); val hw = min(size * 0.3f, (b - a) * 0.6f)
                    for (k in 0 until n) { val c = a + (b - a) * (k + 0.5f) / n; ops.add(Op.Line(c - hw / 2, y - size * 0.24f, c + hw / 2, y - size * 0.24f, size * 0.075f)) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- Kopfteile

    private fun clefGlyph(ops: MutableList<Op>, clef: Clef, x: Float, staffTop: Float, scale: Float) {
        val glyph = when (clef) {
            Clef.TREBLE, Clef.FRENCH -> G.G_CLEF; Clef.TREBLE_8 -> G.G_CLEF_8; Clef.TREBLE_UP -> G.G_CLEF_UP
            Clef.BASS, Clef.BARITONE, Clef.SUBBASS -> G.F_CLEF; Clef.BASS_8 -> G.F_CLEF_8; Clef.BASS_UP -> G.F_CLEF_UP
            Clef.SOPRANO, Clef.MEZZO, Clef.ALTO, Clef.TENOR -> G.C_CLEF; Clef.PERCUSSION -> G.PERC_CLEF
        }
        ops.add(Op.Glyph(glyph, x, yOf(staffTop, clef.line * 2 - 2), scale))
    }

    /** Name einer Stimme in höchstens zwei Zeilen, nötigenfalls gekürzt. */
    private fun nameLines(name: String, size: Float, room: Float): List<String> {
        fun w(t: String) = measureText(t, size, TextStyle.PLAIN)
        val words = name.split(' ')
        val parts = if (w(name) <= room || words.size < 2) listOf(name)
            else (1 until words.size).map { listOf(words.take(it).joinToString(" "), words.drop(it).joinToString(" ")) }.minBy { p -> p.maxOf { w(it) } }
        return parts.map { t -> if (w(t) <= room * 1.25f) t else t.indices.reversed().map { t.take(it) + "." }.first { w(it) <= room * 1.25f || it.length <= 4 } }
    }

    private fun keySig(ops: MutableList<Op>, fifths: Int, clef: Clef, x: Float, staffTop: Float, cancel: Boolean = false) {
        if (clef == Clef.PERCUSSION) return
        // Positionen im Violinschlüssel (Stammtonnummern), Bass zwei Oktaven tiefer
        val sharps = intArrayOf(38, 35, 39, 36, 33, 37, 34) // F5 C5 G5 D5 A4 E5 H4
        val flats = intArrayOf(34, 37, 33, 36, 32, 35, 31)  // B4 Es5 As4 Des5 Ges4 Ces5 Fes4
        val tenor = intArrayOf(24, 28, 25, 29, 26, 30, 27) // Kreuze im Tenorschlüssel beginnen unten
        val shift = if (clef == Clef.TENOR && fifths > 0) 0 else clef.keyShift
        val list = if (fifths > 0) (if (clef == Clef.TENOR) tenor else sharps).take(fifths) else flats.take(-fifths)
        list.forEachIndexed { i, d ->
            val p = d + shift - clef.bottom
            ops.add(Op.Glyph(if (cancel) G.NATURAL else if (fifths > 0) G.SHARP else G.FLAT, x + i * sp * 1.05f, yOf(staffTop, p)))
        }
    }

    private fun timeSig(ops: MutableList<Op>, m: Measure, x: Float, staffTop: Float) {
        fun glyphs(n: String) = n.map { if (it == '+') G.TIME_PLUS else G.timeDigit(it - '0') }.joinToString("")
        // Zähler und Nenner mittig übereinander
        val over = glyphs(m.timeTop); val under = glyphs("${m.beatType}")
        val wide = max(measureGlyph(over), measureGlyph(under))
        fun num(s: String, yy: Float) { ops.add(Op.Glyph(s, x + (wide - measureGlyph(s)) / 2, yy)) }
        if (m.timeSign > 0) { ops.add(Op.Glyph(if (m.timeSign == 1) G.TIME_COMMON else G.TIME_CUT, x, yOf(staffTop, 4))); return }
        num(over, yOf(staffTop, 6))
        num(under, yOf(staffTop, 2))
    }

    // ---------------------------------------------------------------- Vorzeichen

    /**
     * Welche Noten ein sichtbares Vorzeichen brauchen: (chordId, noteIndex) -> Glyph.
     * Ein Vorzeichen, das nur ein Haltebogen über den Taktstrich trägt, gilt allein für den gehaltenen Ton: Wird der
     * Ton im selben Takt neu angeschlagen, steht es wieder da – und ebenso das Auflösungszeichen, wenn er wechselt.
     * Genauso nach einem Vorschlag: Auf ein kleines ♭ folgt vor der Hauptnote derselben Höhe ein ♮.
     */
    fun accidentals(m: Measure): Map<Pair<Long, Int>, String> {
        val res = HashMap<Pair<Long, Int>, String>()
        for (staff in m.chords.map { it.staff }.distinct()) {
            val shown = HashMap<Int, Int>()
            val held = HashMap<Int, Int>()
            fun small(c: Chord, after: Boolean) = c.graces.filter { it.after == after }.flatMap { it.notes }.forEach { p ->
                if (2 * p.alter != (shown[p.diatonic] ?: (2 * keyAlter(keyOf(staff, m), p.step)))) held[p.diatonic] = 2 * p.alter
            }
            for (c in m.chords.filter { it.staff == staff }.sortedBy { it.start }) {
                small(c, after = false)
                c.notes.forEachIndexed { i, n ->
                    if (n.drum > 0) return@forEachIndexed
                    val d = n.pitch.diatonic
                    val q = n.quarters   // in Vierteltönen
                    val current = shown[d] ?: (2 * keyAlter(keyOf(staff, m), n.pitch.step))
                    if (n.tieStop) { if (q != current) held[d] = q; return@forEachIndexed }
                    val before = held.remove(d)
                    if (q != current || before != null && before != q) {
                        res[c.id to i] = G.quarterTone(q)
                        shown[d] = q
                    }
                }
                small(c, after = true)
            }
        }
        return res
    }

    /**
     * Platzbedarf je Notenanfang: wie weit Zeichen links bzw. rechts über die linke Kante des Notenkopfs hinausragen
     * (Vorzeichen, versetzte Köpfe bei Sekunden, Fähnchen, Punkte, Hilfslinien, Pausen) – nach denselben Regeln für
     * Halsrichtung und Balken wie beim Zeichnen. Für die Platzverteilung im Original-Layout.
     * Je Notenanfang: [0] links (Kopfform, Hilfslinien), [1] rechts, [2] links zusätzlich (Vorzeichen, Arpeggio,
     * Vorschläge, Schlüsselwechsel – nur dieser Abstand wird größer, nicht alle gleich langen).
     */
    fun slotExtents(m: Measure): Map<Int, FloatArray> {
        val res = HashMap<Int, FloatArray>()
        val acc = accidentals(m)
        fun at(t: Int) = res.getOrPut(t) { floatArrayOf(0f, headW, 0f) }
        for (staff in m.chords.map { it.staff }.distinct()) {
            val chords = m.chords.filter { it.staff == staff && !it.wholeMeasureRest }
            val multiVoice = chords.map { it.voice }.distinct().size > 1
            val placed = mutableListOf<Placed>()
            for (c in chords) {
                val e = at(c.start)
                if (c.isRest) {
                    val g = when (c.type) {
                        NoteType.WHOLE -> G.REST_WHOLE; NoteType.HALF -> G.REST_HALF; NoteType.QUARTER -> G.REST_QUARTER
                        NoteType.EIGHTH -> G.REST_8; NoteType.SIXTEENTH -> G.REST_16; NoteType.THIRTY_SECOND -> G.REST_32; NoteType.SIXTY_FOURTH -> G.REST_64; NoteType.HUNDRED_28TH -> G.REST_128; NoteType.BREVE -> G.REST_BREVE
                    }
                    e[1] = max(e[1], measureGlyph(g) + if (c.dots > 0) sp * (0.4f + 0.5f * c.dots) else 0f)
                    continue
                }
                val ps = c.notes.map { pos(written(c, it.pitch.diatonic), m.clefAt(staff, c.start)) }
                val up = if (multiVoice) c.voice % 2 == 1 else drumUp(c) || (ps.max() - 4) <= (4 - ps.min())
                placed.add(Placed(c, 0f, ps, emptyList(), up))
            }
            val groups = beamGroups(placed, m)
            for (g in groups) if (!multiVoice) {
                val up = drumUp(g.first().chord) || (g.maxOf { it.ps.max() } - 4) <= (4 - g.minOf { it.ps.min() })
                g.forEach { it.up = up }
            }
            for (p in placed) {
                val c = p.chord
                val w = if (c.type.stemless) wholeW else headW
                val sorted = p.ps.sorted()
                val second = sorted.zipWithNext().any { (a, b) -> b - a == 1 }
                var l = 0f
                var r = w
                if (second) { if (p.up) r += w - sp * 0.08f else l += w - sp * 0.08f }
                if (sorted.first() < -1 || sorted.last() > 9) { l += sp * 0.4f; r += sp * 0.4f }
                var x = 0f
                val accs = c.notes.indices.mapNotNull { acc[c.id to it] }
                if (accs.isNotEmpty()) x += sp * 0.25f + accs.maxOf { measureGlyph(it) } + (if (accs.size > 1) sp * 1.0f else 0f)
                if (!c.type.stemless && c.type.beams > 0 && groups.none { p in it }) {
                    val f = if (c.type == NoteType.EIGHTH) G.FLAG_8_UP else G.FLAG_16_UP
                    r = max(r, (if (p.up) headW else sp * 0.1f) + measureGlyph(f))
                }
                if (c.dots > 0) r = max(r, (if (second && p.up) 2 * w else w) + sp * (0.35f + 0.5f * c.dots))
                if (Orn.ARPEGGIO in c.orn) x += sp * 1.1f
                x += sp * graceSp(c)
                if (c.graces.any { it.after }) r = max(r, w + sp * graceAfterSp(c))
                if (c.orn.any { it == Orn.CAESURA || it == Orn.FALL || it == Orn.DOIT }) r = max(r, w + sp * 1.5f)
                if (Orn.SCOOP in c.orn || Orn.PLOP in c.orn) x += sp * 1.3f
                if (Orn.NON_ARPEGGIO in c.orn) x += sp * 0.9f
                val e = at(c.start)
                e[0] = max(e[0], l); e[1] = max(e[1], r); e[2] = max(e[2], x)
            }
        }
        for (ch in m.clefChanges) {
            val t = res.keys.filter { it >= ch.tick }.minOrNull() ?: continue
            res[t]!![2] += sp * (CLEF_CHANGE_SP + 0.1f)
        }
        return res
    }

    /** Einstimmiges Schlagzeug steht mit allen Hälsen nach oben. */
    private fun drumUp(c: Chord) = c.notes.isNotEmpty() && c.notes.all { it.drum > 0 }

    // ---------------------------------------------------------------- Takt-Inhalt

    private class Placed(val chord: Chord, val x: Float, val ps: List<Int>, val ys: List<Float>, var up: Boolean, var stemX: Float = 0f, var stemEnd: Float = 0f) {
        /** Beginn der nächsten Note im Takt (für Nachschläge). */
        var nextX: Float? = null
    }

    private fun engraveMeasure(
        ops: MutableList<Op>, heads: MutableList<HeadHit>, pl: MeasurePlan,
        staffTop: FloatArray, acc: Map<Pair<Long, Int>, String>, factor: Float,
    ) {
        val m = pl.m
        val slotX = pl.slots.associate { it.tick to it.x }
        // Schlüsselwechsel mitten im Takt: kleiner Schlüssel vor dem Notenanfang (und vor dessen Vorzeichen)
        for (ch in m.clefChanges) {
            val slot = pl.slots.firstOrNull { it.tick >= ch.tick } ?: continue
            val hasAcc = m.chords.any { c -> c.start == slot.tick && c.staff == ch.staff && c.notes.indices.any { acc[c.id to it] != null } }
            clefGlyph(ops, ch.clef, slot.x - sp * (CLEF_CHANGE_SP + 0.1f + if (hasAcc) 1.1f else 0f), staffTop[ch.staff], 0.62f)
        }
        // Balken, die zwischen den beiden Klaviersystemen wechseln: Hälse zeigen zueinander, der Balken liegt dazwischen
        val cross = crossGroups(m); val crossIds = cross.flatten().toSet(); val crossed = HashMap<Long, Placed>()
        for (staff in staves) {
            if (staff in m.same) continue // dort steht nur das Wiederholungszeichen
            val top = staffTop[staff]
            val drawnFrom = ops.size
            val chords = m.chords.filter { it.staff == staff }
            val multiVoice = chords.map { it.voice }.distinct().size > 1
            val placed = mutableListOf<Placed>()
            for (c in chords) {
                val x = if (c.wholeMeasureRest) {
                    val first = pl.slots.first().x; val last = pl.slots.last().x + pl.slots.last().w * factor
                    (first + last) / 2f - sp
                } else slotX[c.start] ?: pl.slots.first().x
                if (c.isRest) {
                    rest(ops, c, x, top, multiVoice)
                    heads.add(HeadHit(c.id, -1, pl.index, RectF(x - sp * 0.4f, yOf(top, 8), x + sp * 1.6f, yOf(top, 0)), x, yOf(top, 4)))
                    continue
                }
                val ps = c.notes.map { pos(written(c, it.pitch.diatonic), m.clefAt(staff, c.start)) }
                val up = if (multiVoice) c.voice % 2 == 1 else drumUp(c) || (ps.max() - 4) <= (4 - ps.min())
                val pd = Placed(c, x, ps, ps.map { yOf(top, it) }, if (c.id in crossIds) staff == 1 else up)
                if (c.id in crossIds) crossed[c.id] = pd
                placed.add(pd)
            }

            // Balkengruppen und gemeinsame Halsrichtung
            val groups = beamGroups(placed.filter { it.chord.id !in crossIds }, m)
            for (g in groups) if (!multiVoice) {
                val hi = g.maxOf { it.ps.max() }; val lo = g.minOf { it.ps.min() }
                val up = drumUp(g.first().chord) || (hi - 4) <= (4 - lo)
                g.forEach { it.up = up }
            }

            for (p in placed) noteHeads(ops, heads, p, top, acc, pl.index)
            for (p in placed) if (!p.chord.type.stemless) stem(p, top)
            for (g in groups) beam(ops, g)
            for (p in placed) {
                if (p.chord.type.stemless) continue
                if (p.chord.id in crossIds) { articulations(ops, p, top, staff, acc); continue }
                ops.add(Op.Line(p.stemX, stemStart(p), p.stemX, p.stemEnd, sp * 0.12f, p.chord.id))
                if (groups.none { g -> p in g } && p.chord.type.beams > 0) {
                    val f = when (p.chord.type) {
                        NoteType.EIGHTH -> if (p.up) G.FLAG_8_UP else G.FLAG_8_DOWN
                        NoteType.SIXTEENTH -> if (p.up) G.FLAG_16_UP else G.FLAG_16_DOWN
                        NoteType.THIRTY_SECOND -> if (p.up) G.FLAG_32_UP else G.FLAG_32_DOWN
                        NoteType.SIXTY_FOURTH -> if (p.up) G.FLAG_64_UP else G.FLAG_64_DOWN
                        else -> if (p.up) G.FLAG_128_UP else G.FLAG_128_DOWN
                    }
                    ops.add(Op.Glyph(f, p.stemX - sp * 0.06f, p.stemEnd, chordId = p.chord.id))
                }
                articulations(ops, p, top, staff, acc)
            }
            for (p in placed) if (p.chord.type.stemless) articulations(ops, p, top, staff, acc)
            for (p in placed) {
                info[p.chord.id] = ChordInfo(pl.index, staff, p.x, p.ys.min(), p.ys.max(), p.up, p.stemEnd, !p.chord.type.stemless, if (multiVoice) p.chord.voice else 0)
                p.nextX = pl.slots.firstOrNull { it.tick >= p.chord.end }?.x
                if (p.chord.graces.isNotEmpty()) graces(ops, p, m.clefAt(staff, p.chord.start), top, m, acc)
            }
            tuplets(ops, chords, placed, groups, slotX, top, m)
            for (a in placed) if (Orn.TREMOLO_TO in a.chord.orn) placed.firstOrNull { it.chord.voice == a.chord.voice && it.chord.start == a.chord.end && Orn.TREMOLO_FROM in it.chord.orn }?.let { pairTremolo(ops, a, it) }
            for (p in placed) fingerings(ops, p, top, staff)
            if (nameOf != null) inked.add(Inked(pl.index, staff, ops.subList(drawnFrom, ops.size).toList()))
        }
        for (g in cross) crossBeam(ops, g.mapNotNull { crossed[it] })
        for ((id, p) in crossed) info[id] = ChordInfo(pl.index, p.chord.staff, p.x, p.ys.min(), p.ys.max(), p.up, p.stemEnd, true)
    }

    /** Faulenzer in Takt [mi]: 𝄎 in der Taktmitte; 𝄏 für zwei Takte mit einer 2 auf dem Taktstrich dazwischen (am Zeilenende je Takt ein einfacher). */
    private fun sameBars(ops: MutableList<Op>, heads: MutableList<HeadHit>, score: Score, mi: Int, staffTop: FloatArray, x0: Float, x1: Float, last: Boolean) {
        val m = score.measures[mi]
        for ((staff, back) in m.same) {
            if (staff !in staves) continue
            val top = staffTop[staff]
            val first = back != 2 || com.nicedevelopments.vomblatt.model.SameBars.first(score.measures, mi, staff)
            if (back == 2 && !first && mi !in brokenPairs) continue
            val both = back == 2 && first && !last
            if (back == 2 && first && last) brokenPairs.add(mi + 1)
            val g = if (both) G.SAME_2 else if (back == 4) G.SAME_4 else G.SAME_1
            val cx = if (both) x1 else (x0 + x1) / 2
            val gx = cx - measureGlyph(g) / 2
            ops.add(Op.Glyph(g, gx, yOf(top, 4)))
            if (both || back == 4) { val d = G.tupletDigit(back); ops.add(Op.Glyph(d, cx - measureGlyph(d) / 2, top - sp * 0.9f)) }
            m.chords.firstOrNull { it.staff == staff && !it.isRest }?.let { c ->
                heads.add(HeadHit(c.id, 0, mi, RectF(gx - sp * 0.4f, yOf(top, 8), gx + measureGlyph(g) + sp * 0.4f, yOf(top, 0)), cx, yOf(top, 4)))
            }
        }
    }

    /** Zweite Takte eines Zweitakt-Zeichens, die auf der nächsten Zeile stehen. */
    private val brokenPairs = HashSet<Int>()

    /**
     * Fingersätze wie im Heft: rechte Hand über, linke Hand unter dem System, bei Akkorden gestapelt
     * (oben = höchster Ton).
     */
    private fun fingerings(ops: MutableList<Op>, p: Placed, top: Float, staff: Int) {
        val c = p.chord
        val withF = c.notes.withIndex().filter { it.value.finger != null }
        if (withF.isEmpty()) return
        val scale = 0.85f
        val step = sp * 1.05f
        val cx = p.x + headW / 2
        val hasStem = !c.type.stemless
        if (photoFingers && withF.all { it.value.fingerDx != null && it.value.fingerDy != null }) {
            // wie auf dem Blatt: Ziffermitte im selben Abstand zum Kopf (in Linienabständen) – so steht eine eingekreiste
            // Ziffer auch in der App im Bleistiftkreis
            for ((i, n) in withF) {
                val g = G.fingerDigit(n.finger!!)
                val gx = cx + n.fingerDx!! * sp - measureGlyph(g) * scale / 2
                val gy = p.ys[i] + n.fingerDy!! * sp + sp * 0.45f * scale
                ops.add(Op.Glyph(g, gx, gy, scale, c.id))
                fingerSwap(ops, n, gx, gy, scale, c.id)
            }
            return
        }
        if (staff != 1) {
            val outer = if (hasStem && p.up) min(p.stemEnd, p.ys.min()) else p.ys.min()
            var y = min(top - sp * 0.6f, outer - sp * 0.7f)
            // von unten nach oben: tiefster Ton zuerst
            for ((_, n) in withF.sortedBy { it.value.pitch.diatonic }) {
                val g = G.fingerDigit(n.finger!!)
                ops.add(Op.Glyph(g, cx - measureGlyph(g) * scale / 2, y, scale, c.id))
                fingerSwap(ops, n, cx - measureGlyph(g) * scale / 2, y, scale, c.id)
                y -= step
            }
        } else {
            val outer = if (hasStem && !p.up) max(p.stemEnd, p.ys.max()) else p.ys.max()
            var y = max(top + sp * 4 + sp * 1.5f, outer + sp * 1.6f)
            // von oben nach unten: höchster Ton zuerst
            for ((_, n) in withF.sortedByDescending { it.value.pitch.diatonic }) {
                val g = G.fingerDigit(n.finger!!)
                ops.add(Op.Glyph(g, cx - measureGlyph(g) * scale / 2, y, scale, c.id))
                fingerSwap(ops, n, cx - measureGlyph(g) * scale / 2, y, scale, c.id)
                y += step
            }
        }
    }

    /** Stummer Fingerwechsel: kleiner Bogen und der zweite Finger rechts daneben. */
    private fun fingerSwap(ops: MutableList<Op>, n: com.nicedevelopments.vomblatt.model.Note, x: Float, y: Float, scale: Float, id: Long) {
        val g = G.fingerDigit(n.finger2 ?: return)
        val w = measureGlyph(G.fingerDigit(n.finger!!)) * scale
        val x2 = x + w + sp * 0.35f
        ops.add(Op.Glyph(g, x2, y, scale, id))
        ops.add(Op.Curve(x + w / 2, y - sp * 1.0f, x2 + measureGlyph(g) * scale / 2, y - sp * 1.0f, true, sp * 0.1f, id))
    }

    /** Vorschläge links vom Akkord (Nachschläge rechts): kleine Noten, zu mehreren mit gemeinsamem Balken, ein durchgestrichener mit Schrägstrich. */
    private fun graces(ops: MutableList<Op>, p: Placed, clef: Clef, top: Float, m: Measure, acc: Map<Pair<Long, Int>, String>) {
        val c = p.chord
        val scale = 0.62f
        val w = headW * scale
        val hasAcc = c.notes.indices.any { acc[c.id to it] != null }
        val arp = if (Orn.ARPEGGIO in c.orn) sp * 1.1f else 0f
        for (after in listOf(false, true)) {
            val group = c.graces.filter { it.after == after }
            if (group.isEmpty()) continue
            val x0 = if (after) (p.nextX ?: (p.x + headW + sp * (graceAfterSp(c) + 0.4f))) - sp * (0.4f + 1.5f * group.size)
                else p.x - arp - (if (hasAcc) sp * 1.3f else sp * 0.2f) - group.size * sp * 1.5f
            val low = ArrayList<Float>(); val high = ArrayList<Float>(); val sxs = ArrayList<Float>()
            group.forEachIndexed { k, g ->
                val gx = x0 + k * sp * 1.5f
                val ys = g.notes.map { n ->
                    val pp = pos(written(c, n.diatonic), clef)
                    val gy = yOf(top, pp)
                    if (n.alter != keyAlter(keyOf(c.staff, m), n.step)) G.accidental(n.alter).let { a -> ops.add(Op.Glyph(a, gx - measureGlyph(a) * scale - sp * 0.15f, gy, scale, c.id)) }
                    ops.add(Op.Glyph(if (g.type.ticks >= NoteType.HALF.ticks) G.HEAD_HALF else G.HEAD_BLACK, gx, gy, scale, c.id))
                    if (pp < -1) for (l in -2 downTo pp step 2) ops.add(Op.Line(gx - sp * 0.25f, yOf(top, l), gx + w + sp * 0.25f, yOf(top, l), sp * 0.1f))
                    if (pp > 9) for (l in 10..pp step 2) ops.add(Op.Line(gx - sp * 0.25f, yOf(top, l), gx + w + sp * 0.25f, yOf(top, l), sp * 0.1f))
                    gy
                }
                low.add(ys.max()); high.add(ys.min()); sxs.add(gx + w - sp * 0.05f)
            }
            val beams = group.minOf { it.type.beams }
            val joined = group.size > 1 && beams > 0
            val end = high.min() - sp * 2.4f
            for (k in group.indices) {
                val e = if (joined) end else high[k] - sp * 2.4f
                ops.add(Op.Line(sxs[k], low[k] - sp * 0.1f, sxs[k], e, sp * 0.1f, c.id))
                val f = when (group[k].type.beams) { 0 -> null; 1 -> G.FLAG_8_UP; 2 -> G.FLAG_16_UP; else -> G.FLAG_32_UP }
                if (!joined && f != null) ops.add(Op.Glyph(f, sxs[k] - sp * 0.04f, e, scale, c.id))
            }
            if (joined) for (b in 0 until beams) (end + b * sp * 0.5f).let { y ->
                ops.add(Op.Poly(floatArrayOf(sxs.first() - sp * 0.05f, y, sxs.last() + sp * 0.05f, y, sxs.last() + sp * 0.05f, y + sp * 0.3f, sxs.first() - sp * 0.05f, y + sp * 0.3f), c.id))
            }
            // Schrägstrich (Acciaccatura)
            if (group.first().slash) ops.add(Op.Line(sxs[0] - sp * 0.55f, end + sp * 1.5f, sxs[0] + sp * 0.75f, end + sp * 0.55f, sp * 0.1f, c.id))
        }
    }

    /** Sechs gleiche Werte unter einer Klammer sind eine Sextole, auch wenn sie sich wie zwei Triolen rechnet */
    internal fun tupletNumber(group: List<Chord>): Int {
        val n = group.first().tuplet
        return if (n == 3 && group.size == 6 && group.all { it.type == group[0].type && it.dots == 0 }) 6 else n
    }

    /**
     * Triolen usw.: Ziffer über bzw. unter der Gruppe, eckige Klammer nur ohne gemeinsamen Balken.
     * Eine Gruppe endet, sobald ihre Dauer einen ganzen Schlag (oder ein Vielfaches) füllt.
     */
    private fun tuplets(
        ops: MutableList<Op>, chords: List<Chord>, placed: List<Placed>, beams: List<List<Placed>>,
        slotX: Map<Int, Float>, top: Float, m: Measure,
    ) {
        val beat = TPQ * 4 / m.beatType
        for ((_, voice) in chords.filter { !it.wholeMeasureRest }.groupBy { it.voice }) {
            var group = mutableListOf<Chord>()
            var sum = 0
            fun flush() {
                if (group.size < 2) { group = mutableListOf(); sum = 0; return }
                val ps = group.mapNotNull { c -> placed.firstOrNull { it.chord.id == c.id } }
                val x1 = slotX[group.first().start] ?: return
                val x2 = (slotX[group.last().start] ?: return) + headW
                val up = ps.count { it.up } * 2 >= ps.size
                val beamed = ps.size == group.size && beams.any { b -> ps.all { it in b } }
                val y = if (up) min(top - sp * 0.6f, (ps.minOfOrNull { if (!it.chord.type.stemless) min(it.stemEnd, it.ys.min()) else it.ys.min() } ?: top) - sp * 0.9f)
                else max(top + sp * 4.6f, (ps.maxOfOrNull { if (!it.chord.type.stemless) max(it.stemEnd, it.ys.max()) else it.ys.max() } ?: top) + sp * 2.2f)
                val digit = tupletNumber(group).toString().map { G.tupletDigit(it - '0') }.joinToString("")
                val dw = measureGlyph(digit) * 0.8f
                val cx = (x1 + x2) / 2
                ops.add(Op.Glyph(digit, cx - dw / 2, y + sp * 0.55f, 0.8f, group.first().id))
                if (!beamed) {
                    val ly = y - sp * 0.1f
                    val hook = if (up) sp * 0.6f else -sp * 0.6f
                    val lw = sp * 0.1f
                    ops.add(Op.Line(x1, ly + hook, x1, ly, lw)); ops.add(Op.Line(x1, ly, cx - dw / 2 - sp * 0.3f, ly, lw))
                    ops.add(Op.Line(cx + dw / 2 + sp * 0.3f, ly, x2, ly, lw)); ops.add(Op.Line(x2, ly, x2, ly + hook, lw))
                }
                group = mutableListOf(); sum = 0
            }
            for (c in voice.sortedBy { it.start }) {
                if (c.tuplet == 0) { flush(); continue }
                if (group.isNotEmpty() && group.last().tuplet != c.tuplet) flush()
                group.add(c); sum += c.duration
                // vier im Raum von sechs: schon zwei davon füllen Achtel, die Gruppe ist aber erst mit der vierten voll
                if (sum % beat == 0 && sum > 0 && (c.tuplet != 2 && c.tuplet != 4 || group.size >= c.tuplet)) flush()
            }
            flush()
        }
    }

    private fun rest(ops: MutableList<Op>, c: Chord, x: Float, top: Float, multi: Boolean) {
        val shift = if (!multi) 0 else if (c.voice % 2 == 1) 2 else -2
        val (g, p) = when {
            c.type == NoteType.BREVE && !c.wholeMeasureRest -> G.REST_BREVE to 4
            c.wholeMeasureRest || c.type.stemless -> G.REST_WHOLE to 6
            c.type == NoteType.HALF -> G.REST_HALF to 4
            c.type == NoteType.QUARTER -> G.REST_QUARTER to 4
            c.type == NoteType.EIGHTH -> G.REST_8 to 4
            c.type == NoteType.SIXTEENTH -> G.REST_16 to 4
            c.type == NoteType.THIRTY_SECOND -> G.REST_32 to 4
            c.type == NoteType.SIXTY_FOURTH -> G.REST_64 to 4
            else -> G.REST_128 to 4
        }
        ops.add(Op.Glyph(g, x, yOf(top, p + shift), chordId = c.id))
        repeat(c.dots) { k -> ops.add(Op.Glyph(G.DOT, x + measureGlyph(g) + sp * (0.4f + k * 0.5f), yOf(top, 5 + shift), chordId = c.id)) }
    }

    private fun noteHeads(ops: MutableList<Op>, heads: MutableList<HeadHit>, p: Placed, top: Float, acc: Map<Pair<Long, Int>, String>, measure: Int) {
        val c = p.chord
        val glyph = when (c.type) { NoteType.BREVE -> G.HEAD_BREVE; NoteType.WHOLE -> G.HEAD_WHOLE; NoteType.HALF -> G.HEAD_HALF; else -> G.HEAD_BLACK }
        val w = if (c.type.stemless) wholeW else headW
        // Sekunden im Akkord: Köpfe wechselseitig versetzen
        val order = p.ps.indices.sortedBy { p.ps[it] }
        val offset = FloatArray(p.ps.size)
        if (p.up) {
            var prev = Int.MIN_VALUE; var prevShifted = false
            for (i in order) {
                val shifted = p.ps[i] - prev == 1 && !prevShifted
                if (shifted) offset[i] = w - sp * 0.08f
                prevShifted = shifted; prev = p.ps[i]
            }
        } else {
            var prev = Int.MAX_VALUE; var prevShifted = false
            for (i in order.reversed()) {
                val shifted = prev - p.ps[i] == 1 && !prevShifted
                if (shifted) offset[i] = -(w - sp * 0.08f)
                prevShifted = shifted; prev = p.ps[i]
            }
        }
        // Vorzeichen links, bei mehreren gestaffelt
        var accCol = 0
        for (i in order.reversed()) {
            val a = acc[c.id to i] ?: continue
            val ax = p.x - sp * 0.25f - measureGlyph(a) - (accCol % 2) * sp * 1.0f + min(0f, offset[i])
            ops.add(Op.Glyph(a, ax, p.ys[i], chordId = c.id))
            accCol++
        }
        // Cluster: Balken vom untersten zum obersten Ton, bei Halben und Ganzen hohl
        val block = c.notes.indices.filter { c.notes[it].head == Head.CLUSTER }.takeIf { it.size > 1 }
        if (block != null) {
            offset.fill(0f)
            val y1 = block.minOf { p.ys[it] } - sp * 0.5f; val y2 = block.maxOf { p.ys[it] } + sp * 0.5f
            fun box(l: Float, t: Float, r: Float, b: Float) { ops.add(Op.Poly(floatArrayOf(l, t, r, t, r, b, l, b), chordId = c.id)) }
            val e = sp * 0.16f
            if (c.type.stemless || c.type == NoteType.HALF) { box(p.x, y1, p.x + e, y2); box(p.x + w - e, y1, p.x + w, y2); box(p.x, y1, p.x + w, y1 + e); box(p.x, y2 - e, p.x + w, y2) }
            else box(p.x, y1, p.x + w, y2)
        }
        for (i in p.ps.indices) {
            val hx = p.x + offset[i]
            val shape = c.notes[i].head
            val own = G.head(shape, c.type)
            // andere Formen auf die Mitte des gewohnten Kopfs setzen, damit Hals und Hilfslinien passen
            if (block != null && i in block) Unit
            else if (own != null) ops.add(Op.Glyph(own, hx + (w - measureGlyph(own)) / 2, p.ys[i], chordId = c.id)) else ops.add(Op.Glyph(glyph, hx, p.ys[i], chordId = c.id))
            if (shape == Head.PAREN) {
                ops.add(Op.Glyph(G.PAREN_LEFT, hx - measureGlyph(G.PAREN_LEFT) - sp * 0.2f, p.ys[i], chordId = c.id))
                ops.add(Op.Glyph(G.PAREN_RIGHT, hx + w + sp * 0.2f, p.ys[i], chordId = c.id))
            }
            heads.add(HeadHit(c.id, i, measure, RectF(hx - sp * 0.3f, p.ys[i] - sp * 0.8f, hx + w + sp * 0.3f, p.ys[i] + sp * 0.8f), hx + w / 2, p.ys[i]))
            // Hilfslinien
            val pp = p.ps[i]
            if (pp < -1) for (l in -2 downTo pp step 2) ops.add(Op.Line(hx - sp * 0.4f, yOf(top, l), hx + w + sp * 0.4f, yOf(top, l), sp * 0.13f))
            if (pp > 9) for (l in 10..pp step 2) ops.add(Op.Line(hx - sp * 0.4f, yOf(top, l), hx + w + sp * 0.4f, yOf(top, l), sp * 0.13f))
            // Punkte
            if (c.dots > 0) {
                val dy = if (pp % 2 == 0) yOf(top, pp + 1) else p.ys[i]
                val dx = p.x + w + max(0f, offset.max()) + sp * 0.35f
                repeat(c.dots) { k -> ops.add(Op.Glyph(G.DOT, dx + k * sp * 0.5f, dy, chordId = c.id)) }
            }
        }
    }

    private fun stem(p: Placed, top: Float) {
        val mid = yOf(top, 4)
        if (p.up) {
            p.stemX = p.x + headW - sp * 0.06f
            if (slash(p)) p.stemX = p.x + (headW + measureGlyph(G.head(Head.SLASH, p.chord.type)!!)) / 2 - sp * 0.08f
            val tip = p.ys.min() - sp * 3.5f
            p.stemEnd = if (p.ys.min() > mid + sp * 2) min(tip, mid) else tip
        } else {
            p.stemX = p.x + sp * 0.06f
            if (slash(p)) p.stemX = p.x + (headW - measureGlyph(G.head(Head.SLASH, p.chord.type)!!)) / 2 + sp * 0.08f
            val tip = p.ys.max() + sp * 3.5f
            p.stemEnd = if (p.ys.max() < mid - sp * 2) max(tip, mid) else tip
        }
    }

    private fun slash(p: Placed) = p.chord.notes.any { it.head == Head.SLASH }

    /** Wo der Hals am Kopf ansetzt: Schrägköpfe reichen einen Linienabstand weit nach oben und unten. */
    private fun stemStart(p: Placed): Float {
        val r = if (slash(p)) -sp * 0.9f else sp * -0.15f
        return if (p.up) p.ys.max() + r else p.ys.min() - r
    }

    /**
     * Balkengruppen, die in der einen Hand beginnen und in der anderen weitergehen (Akkord-IDs): In jedem System für sich fehlt ihnen
     * Anfang oder Ende, zusammen schließen sie zeitlich aneinander an.
     */
    private fun crossGroups(m: Measure): List<List<Long>> {
        if (1 !in staves || 0 in m.same || 1 in m.same) return emptyList()
        val open = m.chords.filter { it.staff < 2 && !it.isRest && it.type.beams > 0 }.groupBy { it.staff to it.voice }.values.flatMap { v ->
            val out = ArrayList<Chord>(); var run = ArrayList<Chord>()
            for (c in v.sortedBy { it.start }) {
                val follows = run.isNotEmpty() && run.last().end == c.start
                if (c.beam == Beam.NONE) { out += run; run = ArrayList(); continue }
                if (c.beam == Beam.BEGIN || !follows) { out += run; run = ArrayList() }
                run.add(c)
                if (c.beam == Beam.END && run.first().beam == Beam.BEGIN) run = ArrayList()
            }
            out + run
        }.sortedBy { it.start }
        val groups = ArrayList<List<Long>>(); val used = HashSet<Long>()
        for (first in open.filter { it.beam == Beam.BEGIN }) {
            val g = arrayListOf(first)
            while (g.last().beam != Beam.END) g.add(open.firstOrNull { it.start == g.last().end && it.id !in used && it.beam != Beam.BEGIN && it !in g } ?: break)
            if (g.size > 1 && g.last().beam == Beam.END && g.map { it.staff }.distinct().size == 2) { groups.add(g.map { it.id }); used += g.map { it.id } }
        }
        return groups
    }

    private fun crossBeam(ops: MutableList<Op>, g: List<Placed>) {
        if (g.size < 2) return
        val upper = g.filter { !it.up }.maxOfOrNull { it.ys.max() } ?: return
        val lower = g.filter { it.up }.minOfOrNull { it.ys.min() } ?: return
        val levels = g.maxOf { it.chord.type.beams }
        val step = sp * 0.75f; val th = sp * 0.5f
        val y0 = (upper + lower) / 2 - ((levels - 1) * step + th) / 2
        fun bar(a: Float, b: Float, level: Int, id: Long) = (y0 + level * step).let { y -> ops.add(Op.Poly(floatArrayOf(a, y, b, y, b, y + th, a, y + th), id)) }
        bar(g.first().stemX - sp * 0.06f, g.last().stemX + sp * 0.06f, 0, g.first().chord.id)
        for (level in 1 until levels) {
            var i = 0
            while (i < g.size) {
                if (g[i].chord.type.beams <= level) { i++; continue }
                var j = i
                while (j + 1 < g.size && g[j + 1].chord.type.beams > level) j++
                val x = g[i].stemX
                if (j > i) bar(x, g[j].stemX, level, g[i].chord.id) else if (i > 0) bar(x - sp * 1.1f, x, level, g[i].chord.id) else bar(x, x + sp * 1.1f, level, g[i].chord.id)
                i = j + 1
            }
        }
        for (p in g) {
            p.stemEnd = if (p.up) y0 else y0 + (p.chord.type.beams - 1) * step + th
            ops.add(Op.Line(p.stemX, stemStart(p), p.stemX, p.stemEnd, sp * 0.12f, p.chord.id))
        }
    }

    private fun beamGroups(placed: List<Placed>, m: Measure): List<List<Placed>> {
        val groups = mutableListOf<List<Placed>>()
        val byVoice = placed.groupBy { it.chord.voice }
        for ((_, list) in byVoice) {
            val sorted = list.sortedBy { it.chord.start }
            val hasFlags = sorted.any { it.chord.beam != Beam.NONE }
            if (hasFlags) {
                var cur = mutableListOf<Placed>()
                for (p in sorted) {
                    when (p.chord.beam) {
                        Beam.BEGIN -> { if (cur.size >= 2) groups.add(cur); cur = mutableListOf(p) }
                        Beam.CONTINUE -> if (cur.isNotEmpty()) cur.add(p)
                        Beam.END -> { if (cur.isNotEmpty()) { cur.add(p); if (cur.size >= 2) groups.add(cur) }; cur = mutableListOf() }
                        Beam.NONE -> { if (cur.size >= 2) groups.add(cur); cur = mutableListOf() }
                    }
                }
                if (cur.size >= 2) groups.add(cur)
            } else {
                // Automatisch: innerhalb eines Schlags (bei 6/8 usw. drei Achtel) zusammenfassen
                val beat = if (m.beatType == 8 && m.beats % 3 == 0) TPQ * 3 / 2 else if (m.beatType == 4 && m.beats == 4) TPQ * 2 else TPQ * 4 / m.beatType
                // „3+2/8“: ein Balken je Gruppe
                val starts = m.groupStarts.takeIf { m.beatType >= 8 }.orEmpty()
                var cur = mutableListOf<Placed>()
                var curBeat = -1
                // Quartole (vier gleiche Werte über mehrere Schläge): ein gemeinsamer Balken
                val fours = HashMap<Placed, Int>()
                for ((i, p) in sorted.withIndex()) if (p !in fours && p.chord.tuplet == 4) {
                    val run = sorted.subList(i, minOf(i + 4, sorted.size))
                    if (run.size == 4 && run.all { it.chord.tuplet == 4 && it.chord.type == p.chord.type }) run.forEach { fours[it] = -2 - i }
                }
                for (p in sorted) {
                    val b = fours[p] ?: if (starts.isEmpty()) p.chord.start / beat else starts.indexOfLast { it <= p.chord.start }
                    val ok = p.chord.type.beams > 0
                    if (!ok || b != curBeat) { if (cur.size >= 2) groups.add(cur); cur = mutableListOf() }
                    if (ok) { cur.add(p); curBeat = b }
                }
                if (cur.size >= 2) groups.add(cur)
            }
        }
        return groups
    }

    private fun beam(ops: MutableList<Op>, g: List<Placed>) {
        val up = g.first().up
        val first = g.first(); val last = g.last()
        val dx = (last.stemX - first.stemX).coerceAtLeast(1f)
        val e1 = if (up) first.ys.min() - sp * 3.5f else first.ys.max() + sp * 3.5f
        val e2 = if (up) last.ys.min() - sp * 3.5f else last.ys.max() + sp * 3.5f
        var slope = ((e2 - e1) / dx).coerceIn(-0.18f, 0.18f)
        if (abs(e2 - e1) < sp * 0.4f) slope = 0f
        var base = e1
        // Mindestlänge der Hälse sicherstellen
        val minLen = sp * 2.8f + (g.maxOf { it.chord.type.beams } - 1) * sp * 0.75f
        for (p in g) {
            val yb = base + slope * (p.stemX - first.stemX)
            if (up) { val need = p.ys.min() - minLen; if (yb > need) base -= yb - need }
            else { val need = p.ys.max() + minLen; if (yb < need) base += need - yb }
        }
        for (p in g) p.stemEnd = base + slope * (p.stemX - first.stemX)
        val th = sp * 0.5f
        val dir = if (up) 1f else -1f
        fun bar(xa: Float, xb: Float, level: Int, id: Long) {
            val off = level * sp * 0.75f * dir
            val ya = base + slope * (xa - first.stemX) + off
            val yb = base + slope * (xb - first.stemX) + off
            ops.add(Op.Poly(floatArrayOf(xa, ya, xb, yb, xb, yb + th * dir, xa, ya + th * dir), id))
        }
        bar(first.stemX - sp * 0.06f, last.stemX + sp * 0.06f, 0, first.chord.id)
        val maxLevel = g.maxOf { it.chord.type.beams }
        for (level in 1 until maxLevel) {
            var i = 0
            while (i < g.size) {
                if (g[i].chord.type.beams > level) {
                    var j = i
                    while (j + 1 < g.size && g[j + 1].chord.type.beams > level) j++
                    if (j > i) bar(g[i].stemX, g[j].stemX, level, g[i].chord.id)
                    else {
                        val left = i > 0
                        val xa = if (left) g[i].stemX - sp * 1.1f else g[i].stemX
                        val xb = if (left) g[i].stemX else g[i].stemX + sp * 1.1f
                        bar(xa, xb, level, g[i].chord.id)
                    }
                    i = j + 1
                } else i++
            }
        }
    }

    private fun articulations(ops: MutableList<Op>, p: Placed, top: Float, staff: Int, acc: Map<Pair<Long, Int>, String>) {
        val c = p.chord
        val below = p.up || c.type.stemless && p.ps.average() >= 4
        val cx = p.x + headW / 2
        // Am Notenkopf (gegenüber dem Hals), von innen nach außen gestapelt
        var y = if (below) p.ys.max() + sp * 0.85f else p.ys.min() - sp * 0.85f
        fun put(aboveG: String, belowG: String, h: Float) {
            val g = if (below) belowG else aboveG
            ops.add(Op.Glyph(g, cx - measureGlyph(g) / 2, y, chordId = c.id))
            y += if (below) h + sp * 0.3f else -(h + sp * 0.3f)
        }
        if (Orn.STACCATISSIMO in c.orn) put(G.STACCATISSIMO_ABOVE, G.STACCATISSIMO_BELOW, sp * 1.16f)
        else if (c.staccato) put(G.STACCATO_ABOVE, G.STACCATO_BELOW, sp * 0.34f)
        if (Orn.TENUTO in c.orn) put(G.TENUTO_ABOVE, G.TENUTO_BELOW, sp * 0.2f)
        if (Orn.MARCATO in c.orn) put(G.MARCATO_ABOVE, G.MARCATO_BELOW, sp * 1.02f)
        else if (c.accent) put(G.ACCENT_ABOVE, G.ACCENT_BELOW, sp * 0.98f)

        // Verzierungen über der Note bzw. über dem System
        val stemTop = if (p.up && !c.type.stemless) min(p.stemEnd, p.ys.min()) else p.ys.min()
        var oy = min(top - sp * 0.9f, stemTop - sp * 1.0f)
        if (!below) oy = min(oy, y)
        val orns = listOf(
            Orn.SCHLEIFER to (G.SCHLEIFER to 2.6f),
            Orn.TRILL to (G.TRILL to 1.6f), Orn.PRALL to ((if (Orn.PRALL_LONG in c.orn) G.PRALL_LONG else G.PRALL) to 1.0f), Orn.MORDENT to (G.MORDENT to 1.3f),
            Orn.TURN to (G.TURN to 0.9f), Orn.TURN_INV to (G.TURN_INV to 0.9f),
        )
        // Linke Hand: Verzierungen unter das System, damit sie der Dynamik zwischen den Systemen nicht im Weg sind
        val stemBottom = if (!p.up && !c.type.stemless) max(p.stemEnd, p.ys.max()) else p.ys.max()
        var uy = max(top + sp * 4.9f, stemBottom + sp * 1.0f).let { if (below) max(it, y) else it }
        // Vorzeichen für den oberen bzw. unteren Nebenton der Verzierung
        fun small(alter: Int, y: Float) = G.accidental(alter).let { a -> ops.add(Op.Glyph(a, cx - measureGlyph(a) * 0.3f, y, 0.6f, c.id)) }
        for ((o, gh) in orns + G.TECHNIQUE) if (o in c.orn) {
            val (g, h) = gh
            val signed = o in SIGNED
            if (signed) (if (staff != 1) c.ornBelow else c.ornAbove)?.let { a -> if (staff != 1) { small(a, oy - sp * 0.7f); oy -= sp * 1.7f } else { small(a, uy + sp * 0.8f); uy += sp * 1.7f } }
            if (staff != 1) {
                ops.add(Op.Glyph(g, cx - measureGlyph(g) / 2, oy, chordId = c.id))
                oy -= sp * (h + 0.35f)
                if (signed) c.ornAbove?.let { small(it, oy - sp * 0.6f); oy -= sp * 1.7f }
            } else {
                ops.add(Op.Glyph(g, cx - measureGlyph(g) / 2, uy + sp * h, chordId = c.id))
                uy += sp * (h + 0.35f)
                if (signed) c.ornBelow?.let { small(it, uy + sp * 0.8f); uy += sp * 1.7f }
            }
        }
        if (Orn.FERMATA in c.orn) {
            if (staff != 1) {
                val g = if (Orn.FERMATA_SHORT in c.orn) G.FERMATA_SHORT_ABOVE else if (Orn.FERMATA_LONG in c.orn) G.FERMATA_LONG_ABOVE else G.FERMATA_ABOVE
                ops.add(Op.Glyph(g, cx - measureGlyph(g) / 2, oy, chordId = c.id))
            } else {
                val fy = uy
                val g = if (Orn.FERMATA_SHORT in c.orn) G.FERMATA_SHORT_BELOW else if (Orn.FERMATA_LONG in c.orn) G.FERMATA_LONG_BELOW else G.FERMATA_BELOW
                ops.add(Op.Glyph(g, cx - measureGlyph(g) / 2, fy, chordId = c.id))
            }
        }
        if (Orn.BREATH in c.orn) ops.add(Op.Glyph(G.BREATH, p.x + headW + sp * 0.9f, top - sp * 0.3f, chordId = c.id))

        if (Orn.CAESURA in c.orn) ops.add(Op.Glyph(G.CAESURA, p.x + headW + sp * 0.7f, top + sp * 0.9f, chordId = c.id))
        // Blechbläser und Jazz: Ton fällt ab, steigt weg, wird von unten bzw. oben angeschliffen
        val hy = p.ys.min()
        if (Orn.FALL in c.orn) ops.add(Op.Glyph(G.FALL, p.x + headW + sp * 0.25f, hy, chordId = c.id))
        if (Orn.DOIT in c.orn) ops.add(Op.Glyph(G.DOIT, p.x + headW + sp * 0.25f, hy, chordId = c.id))
        if (Orn.SCOOP in c.orn) ops.add(Op.Glyph(G.SCOOP, p.x - measureGlyph(G.SCOOP) - sp * 0.15f, hy, chordId = c.id))
        if (Orn.PLOP in c.orn) ops.add(Op.Glyph(G.PLOP, p.x - measureGlyph(G.PLOP) - sp * 0.15f, hy, chordId = c.id))
        if (Orn.LET_RING in c.orn) p.ys.forEachIndexed { i, ny ->
            val up = if (p.ys.size > 1) p.ps[i] * 2 >= p.ps.min() + p.ps.max() else !p.up
            val dy = if (up) -sp * 0.45f else sp * 0.45f
            ops.add(Op.Curve(p.x + headW + sp * 0.15f, ny + dy, p.x + headW + sp * 2.0f, ny + dy, up, sp * 0.16f, c.id))
        }
        // „nicht brechen“: eckige Klammer vor dem Akkord
        if (Orn.NON_ARPEGGIO in c.orn && c.notes.size > 1) {
            val bx = p.x - sp * 0.7f - if (c.notes.indices.any { acc[c.id to it] != null }) sp * 1.3f else 0f
            val a = p.ys.min() - sp * 0.5f; val b = p.ys.max() + sp * 0.5f
            ops.add(Op.Line(bx, a, bx, b, sp * 0.13f, c.id))
            for (y0 in listOf(a, b)) ops.add(Op.Line(bx, y0, bx + sp * 0.4f, y0, sp * 0.13f, c.id))
        }

        // Arpeggio: Wellenlinie links vom Akkord, abwärts mit Pfeilspitze unten
        if (Orn.ARPEGGIO in c.orn && c.notes.size > 1) {
            val hasAcc = c.notes.indices.any { acc[c.id to it] != null }
            val ax = p.x - sp * 0.8f - if (hasAcc) sp * 1.3f else 0f
            var yy = p.ys.max() + sp * 0.6f
            if (Orn.ARPEGGIO_DOWN in c.orn) ops.add(Op.Poly(floatArrayOf(ax - sp * 0.4f, yy - sp * 0.1f, ax + sp * 0.4f, yy - sp * 0.1f, ax, yy + sp * 0.8f), c.id))
            val stop = p.ys.min() - sp * 0.6f
            var side = 1f
            while (yy > stop) {
                val ny = max(stop, yy - sp * 0.5f)
                ops.add(Op.Line(ax - side * sp * 0.22f, yy, ax + side * sp * 0.22f, ny, sp * 0.13f, c.id))
                side = -side; yy = ny
            }
        }
        // Tremolo: Schrägbalken am Hals (bei Ganzen über dem Kopf)
        if (Orn.TREMOLO in c.orn) {
            val (tx, ty) = if (c.type.stemless) (p.x + wholeW / 2) to (p.ys.min() - sp * 2.0f)
            else p.stemX to (if (p.up) (p.ys.min() + p.stemEnd) / 2 - sp * 0.2f else (p.ys.max() + p.stemEnd) / 2 + sp * 0.2f)
            for (n in 0 until c.strokes) {
                val yc = ty + (n - (c.strokes - 1) / 2f) * sp * 0.65f
                ops.add(Op.Poly(floatArrayOf(
                    tx - sp * 0.6f, yc + sp * 0.25f, tx + sp * 0.6f, yc - sp * 0.25f,
                    tx + sp * 0.6f, yc + sp * 0.07f, tx - sp * 0.6f, yc + sp * 0.57f,
                ), c.id))
            }
        }
    }

    /** Tremolo zwischen zwei Akkorden: freie Balken zwischen den Hälsen (bei Ganzen zwischen den Köpfen). */
    private fun pairTremolo(ops: MutableList<Op>, a: Placed, b: Placed) {
        val stems = !a.chord.type.stemless
        val x1 = (if (stems) a.stemX else a.x + wholeW) + sp * 0.45f
        val x2 = (if (stems) b.stemX else b.x) - sp * 0.45f
        if (x2 - x1 < sp * 0.5f) return
        val up = a.up
        // Köpfe weit auseinander: Balken steigen leicht in Richtung der Noten
        val y1 = if (stems) a.stemEnd + (if (up) sp * 0.5f else -sp * 0.5f) else (a.ys.min() + a.ys.max()) / 2
        val y2 = if (stems) b.stemEnd + (if (b.up) sp * 0.5f else -sp * 0.5f) else (b.ys.min() + b.ys.max()) / 2
        val tilt = (y2 - y1).coerceIn(-sp * 0.9f, sp * 0.9f)
        val mid = if (stems && a.up == b.up) (if (up) min(y1, y2) else max(y1, y2)) + abs(tilt) / 2 * (if (up) 1 else -1) else (y1 + y2) / 2
        val dir = if (stems && !up) -1f else 1f
        for (k in 0 until a.chord.strokes) {
            val y = mid + dir * k * sp * 0.75f - (if (stems) 0f else (a.chord.strokes - 1) * sp * 0.375f)
            val l = y - tilt / 2; val r = y + tilt / 2
            ops.add(Op.Poly(floatArrayOf(x1, l - sp * 0.25f, x2, r - sp * 0.25f, x2, r + sp * 0.25f, x1, l + sp * 0.25f), a.chord.id))
        }
    }

    /** Trillerlinien und Glissandi, über Zeilenumbrüche hinweg. */
    private fun spans(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>) {
        val systemOf = mboxes.associate { it.index to it.system }
        for (s in score.spans) {
            val a = info[s.from] ?: continue
            val b = info[s.to] ?: continue
            val sa = systemOf[a.measure] ?: continue
            val sb = systemOf[b.measure] ?: continue
            if (sb < sa) continue
            for (si in sa..sb) {
                val sys = systems[si]
                val left = mboxes.first { it.system == si }.contentX
                if (s.kind == SpanKind.TRILL) {
                    // bis zum Ende der letzten Note: kurz vor die nächste, sonst bis zum Taktstrich
                    val until = info.values.filter { it.staff == b.staff && systemOf[it.measure] == sb && it.x > b.x + sp }.minOfOrNull { it.x }
                    val barEnd = mboxes.first { it.index == b.measure }.rect.right
                    val x1 = if (si == sa) a.x + headW / 2 + sp * 1.4f else left
                    val x2 = if (si == sb) min(until?.minus(sp * 0.4f) ?: Float.MAX_VALUE, barEnd - sp * 0.5f) else sys.x1 - sp * 0.5f
                    val inside = info.values.filter { it.staff == a.staff && systemOf[it.measure] == si && it.x >= x1 - sp * 2.5f && it.x < x2 }
                    val y = if (a.staff != 1) min(sys.staffTops[a.staff] - sp * 0.9f, (inside.minOfOrNull { it.outerTop } ?: Float.MAX_VALUE) - sp)
                        else max(sys.staffTops[a.staff] + sp * 6.5f, (inside.maxOfOrNull { it.outerBottom } ?: 0f) + sp * 2.6f)
                    val w = measureGlyph(G.TRILL_LINE)
                    val n = ((x2 - x1) / w).toInt()
                    if (n > 0) ops.add(Op.Glyph(G.TRILL_LINE.repeat(n), x1, y, chordId = s.from))
                } else {
                    val y1 = (a.top + a.bottom) / 2; val y2 = (b.top + b.bottom) / 2
                    val x1 = if (si == sa) a.x + headW + sp * 0.3f else left - sp * 0.5f
                    val x2 = if (si == sb) b.x - sp * 0.35f else sys.x1 - sp * 0.4f
                    if (x2 - x1 < sp * 0.6f) continue
                    val ya = if (si == sa) y1 else y2 - (y2 - y1).coerceIn(-sp, sp)
                    val yb = if (si == sb) y2 else y1 + (y2 - y1).coerceIn(-sp, sp)
                    if (s.kind == SpanKind.SLIDE) { ops.add(Op.Line(x1, ya, x2, yb, sp * 0.13f, s.from)); continue }
                    // Glissando als Wellenlinie
                    val len = kotlin.math.hypot(x2 - x1, yb - ya)
                    val n = (len / (sp * 0.45f)).toInt().coerceAtLeast(2)
                    val nx = -(yb - ya) / len * sp * 0.18f; val ny = (x2 - x1) / len * sp * 0.18f
                    fun pt(k: Int) = (if (k % 2 == 0) 1 else -1).let { q -> x1 + (x2 - x1) * k / n + q * nx to ya + (yb - ya) * k / n + q * ny }
                    for (k in 0 until n) { val (xa, y0) = pt(k); val (xb, y3) = pt(k + 1); ops.add(Op.Line(xa, y0, xb, y3, sp * 0.13f, s.from)) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- Bindebögen

    private fun slurs(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>) {
        val systemOf = mboxes.associate { it.index to it.system }
        for (sl in score.slurs) {
            val a = info[sl.from] ?: continue
            val b = info[sl.to] ?: continue
            val sa = systemOf[a.measure] ?: continue
            val sb = systemOf[b.measure] ?: continue
            if (sb < sa) continue
            // Zwei Stimmen im System: die obere bindet oben, die untere unten. Sonst unter den Köpfen nur, wenn beide Hälse nach oben zeigen
            val voice = if (a.voice != 0) a.voice else b.voice
            val above = if (voice != 0) voice % 2 == 1 else !(a.up && b.up)
            fun yOf(ci: ChordInfo) = if (above) (if (ci.up && ci.hasStem) ci.outerTop - sp * 0.5f else ci.top - sp * 0.9f)
                else (if (!ci.up && ci.hasStem) ci.outerBottom + sp * 0.5f else ci.bottom + sp * 0.9f)
            val xa = a.x + headW * 0.6f
            val xb = b.x + headW * 0.4f
            fun arc(x1: Float, y1: Float, x2: Float, y2: Float, between: List<ChordInfo>) {
                // Bogen über bzw. unter dazwischenliegende Noten heben
                val dx = x2 - x1
                val h = min(sp * 1.3f, dx * 0.16f + sp * 0.35f)
                var shift = 0f
                for (ci in between) {
                    val f = ((ci.x - x1) / dx).coerceIn(0f, 1f)
                    val line = y1 + (y2 - y1) * f
                    if (above) { val need = ci.outerTop - sp * 0.6f; val peak = line - h; if (peak > need) shift = min(shift, need - peak) }
                    else { val need = ci.outerBottom + sp * 0.6f; val peak = line + h; if (peak < need) shift = max(shift, need - peak) }
                }
                shift = shift.coerceIn(-sp * 3f, sp * 3f)
                ops.add(Op.Curve(x1, y1 + shift, x2, y2 + shift, above, sp * 0.16f, sl.from))
            }
            val inner = info.values.filter { it.staff == a.staff && (voice == 0 || it.voice == 0 || it.voice % 2 == voice % 2) }
            if (sa == sb) {
                arc(xa, yOf(a), xb, yOf(b), inner.filter { systemOf[it.measure] == sa && it.x > xa && it.x < b.x })
            } else {
                val s1 = systems[sa]; val s2 = systems[sb]
                arc(xa, yOf(a), s1.x1 - sp * 0.3f, yOf(a), inner.filter { systemOf[it.measure] == sa && it.x > xa })
                val startX = mboxes.firstOrNull { it.system == sb }?.rect?.left?.let { min(it + sp * 0.8f, xb - sp * 2f) } ?: (xb - sp * 3f)
                arc(min(startX, xb - sp * 2f), yOf(b), xb, yOf(b), inner.filter { systemOf[it.measure] == sb && it.x < b.x })
            }
        }
    }

    // ---------------------------------------------------------------- Dynamik

    /** Lautstärkezeichen zwischen den Systemen, Zusätze („dolce“, „più“) kursiv daneben. */
    private fun dynamics(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>, slotMap: Map<Int, List<Pair<Int, Float>>>) {
        val systemOf = mboxes.associate { it.index to it.system }
        val seen = HashSet<Triple<Int, Int, String>>()
        val nextX = HashMap<Pair<Int, Int>, Float>()
        for (d in score.dynamics.sortedWith(compareBy({ it.measure }, { it.tick }, { !it.isLetters }))) {
            if (!seen.add(Triple(d.measure, d.tick, d.text))) continue
            val si = systemOf[d.measure] ?: continue
            val sys = systems[si]
            var x = xAt(slotMap, d.measure, d.tick) ?: continue
            val key = d.measure to d.tick
            nextX[key]?.let { x = max(x, it) }
            val range = mboxes.filter { it.system == si }.let { it.first().index..it.last().index }
            if (d.isLetters) {
                val g = G.dynamic(d.text)
                val mid = midOf(sys, range, x, x + measureGlyph(g), sp * 0.8f)
                ops.add(Op.Glyph(g, x - sp * 0.2f, mid + sp * 0.6f))
                nextX[key] = x - sp * 0.2f + measureGlyph(g) + sp * 0.5f
            } else {
                val size = sp * 1.5f
                val mid = midOf(sys, range, x, x + measureText(d.text, size, TextStyle.EXPR), sp * 0.75f)
                ops.add(Op.Label(d.text, x, mid + sp * 0.5f, size, style = TextStyle.EXPR))
                nextX[key] = x + measureText(d.text, size, TextStyle.EXPR) + sp * 0.5f
            }
        }
    }

    // ---------------------------------------------------------------- Gabeln

    /** Gabeln zwischen den Systemen; über einen Zeilenumbruch hinweg in Stücken mit passender Öffnung. */
    private fun hairpins(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>, slotMap: Map<Int, List<Pair<Int, Float>>>) {
        val systemOf = mboxes.associate { it.index to it.system }
        val open = sp * 0.6f
        val w = sp * 0.12f
        for (h in score.hairpins) {
            val s0 = systemOf[h.measure] ?: continue
            val s1 = systemOf[h.endMeasure.coerceAtMost(score.measures.size - 1)] ?: continue
            var xa = xAt(slotMap, h.measure, h.tick) ?: continue
            var xb = xAt(slotMap, h.endMeasure, h.endTick) ?: continue
            // Platz für ein Dynamikzeichen am Anfang bzw. Ende lassen
            if (score.dynamics.any { it.measure == h.measure && it.tick == h.tick }) xa += sp * 2.6f
            if (score.dynamics.any { it.measure == h.endMeasure && it.tick == h.endTick }) xb -= sp * 0.6f else xb += headW
            val total = systems.subList(s0, s1 + 1).foldIndexed(0f) { k, acc, sys ->
                val a = if (k == 0) xa else sys.x0 + sp * 6f
                val b = if (s0 + k == s1) xb else sys.x1 - sp * 0.5f
                acc + max(0f, b - a)
            }.coerceAtLeast(1f)
            var done = 0f
            for (si in s0..s1) {
                val sys = systems[si]
                val a = if (si == s0) xa else (mboxes.firstOrNull { it.system == si }?.rect?.left ?: (sys.x0 + sp * 6f)) + sp * 0.8f
                val b = if (si == s1) xb else sys.x1 - sp * 0.5f
                if (b - a < sp) continue
                val range = mboxes.filter { it.system == si }.let { it.first().index..it.last().index }
                val mid = midOf(sys, range, a, b, open)
                fun gap(f: Float) = open * (if (h.cresc) f else 1f - f)
                val ga = gap(done / total); val gb = gap((done + b - a) / total)
                ops.add(Op.Line(a, mid - ga, b, mid - gb, w))
                ops.add(Op.Line(a, mid + ga, b, mid + gb, w))
                done += b - a
            }
        }
    }

    // ---------------------------------------------------------------- Wörter und Akkordsymbole

    /** Oberkante der obersten Textzeile über jedem System – die Volta-Klammer kommt darüber. */
    private val textTop = HashMap<Int, Float>()

    /**
     * Akkordsymbole und Anweisungen über dem System (Tempo, rit., Fine, D.C., Formteile),
     * cresc./dim./sim. zwischen den Systemen, una corda/tre corde unter dem Bass-System.
     */
    private fun texts(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>, slotMap: Map<Int, List<Pair<Int, Float>>>) {
        textTop.clear()
        val systemOf = mboxes.associate { it.index to it.system }
        // Neben Notennamen kräftiger und größer: Beides sind Buchstaben über den Noten, sonst liest man das Akkordsymbol als Notennamen
        val chordSize = sp * (if (nameOf != null) 2f else 1.75f)
        val wordSize = sp * 1.55f
        systems.forEachIndexed { si, sys ->
            val ms = mboxes.filter { it.system == si }
            if (ms.isEmpty()) return@forEachIndexed
            val range = ms.first().index..ms.last().index
            val st0 = sys.staffTops[textStaff]
            // Höchster Punkt der rechten Hand (mit Verzierungen) in dieser Zeile
            val highest = range.flatMap { mi -> score.measures[mi].chords.filter { it.staff == textStaff }.mapNotNull { c ->
                info[c.id]?.let { ci ->
                    val fingers = c.notes.count { it.finger != null }
                    // Fingersätze stehen über dem System – Text kommt darüber
                    val fingerTop = if (fingers > 0 && !ci.named) min(st0 - sp * 0.6f, ci.outerTop - sp * 0.7f) - fingers * sp * 1.05f else Float.MAX_VALUE
                    min(ci.outerTop - (if (!ci.named && c.orn.any { it in ABOVE_STAFF }) sp * 2.2f else 0f), fingerTop)
                }
            } }.minOrNull() ?: st0
            var base = min(st0 - sp * 1.2f, highest - sp * 1.0f)
            val chords = score.chordSymbols.filter { it.measure in range }
            if (chords.isNotEmpty()) {
                val placed = chords.mapNotNull { c -> xAt(slotMap, c.measure, c.tick)?.let { c.text to it - sp * 0.2f } }.sortedBy { it.second }
                val row = chordRow(placed.map { it.second }, placed.map { chordSymbol(mutableListOf(), it.first, 0f, 0f, chordSize) }, sp * 0.45f, sp * 1.6f)
                placed.zip(row).forEach { (c, at) -> chordSymbol(ops, c.first, at.first, base, chordSize * at.second) }
                base -= chordSize * 1.25f
            }
            // „3×“ über dem Wiederholungsstrich, wenn öfter als zweimal gespielt wird
            val times = range.filter { score.measures[it].let { m -> m.repeatEnd && m.times > 2 } }.map { com.nicedevelopments.vomblatt.model.WordMark(it, score.measures[it].length, 0, "${score.measures[it].times}×", com.nicedevelopments.vomblatt.model.WordKind.TO_CODA) }
            // Spielweisen in Sätzen („pizz.“ im Cello) stehen über ihrer eigenen Stimme
            val own = if (score.ensemble == null) emptyList() else score.words.filter { it.measure in range && it.kind == com.nicedevelopments.vomblatt.model.WordKind.TECHNIQUE && it.staff in staves && it.staff != textStaff }
            for (w in own) {
                // lange Anweisungen („Becken 1. x tacet!“) enden spätestens mit der Zeile und werden zur Not kleiner
                val full = measureText(w.text, wordSize, TextStyle.PLAIN); val room = ms.last().rect.right - sys.x0
                val size = if (full > room) wordSize * room / full else wordSize
                val x = ((xAt(slotMap, w.measure, w.tick) ?: continue) - sp * 0.2f).coerceAtMost(ms.last().rect.right - min(full, room))
                val end = x + min(full, room)
                val under = info.values.filter { it.measure in range && it.staff == w.staff && it.x + headW > x && it.x < end }.minOfOrNull { it.outerTop } ?: Float.MAX_VALUE
                ops.add(Op.Label(w.text, x, min(sys.staffTops[w.staff] - sp * 0.9f, under - sp * 0.7f), size, style = TextStyle.PLAIN))
            }
            val above = (score.words.filter { it.measure in range && it.above && !it.hidden && it !in own } + times).sortedBy { it.measure * 100_000L + it.tick }
            if (above.isNotEmpty()) {
                var free = Float.NEGATIVE_INFINITY // so weit ist die Zeile belegt
                for ((k, w) in above.withIndex()) {
                    val style = when (w.kind) {
                        com.nicedevelopments.vomblatt.model.WordKind.TEMPO, com.nicedevelopments.vomblatt.model.WordKind.SWING, com.nicedevelopments.vomblatt.model.WordKind.STRAIGHT, com.nicedevelopments.vomblatt.model.WordKind.REHEARSAL -> TextStyle.BOLD
                        com.nicedevelopments.vomblatt.model.WordKind.TECHNIQUE -> TextStyle.PLAIN
                        com.nicedevelopments.vomblatt.model.WordKind.FINE, com.nicedevelopments.vomblatt.model.WordKind.CODA -> TextStyle.BOLD_EXPR
                        else -> TextStyle.EXPR
                    }
                    if (w.kind == com.nicedevelopments.vomblatt.model.WordKind.REHEARSAL) {
                        // Formteil-Buchstabe im Kästchen am Zeilen- bzw. Taktanfang
                        // (am Zeilenanfang rechts neben der Taktzahl, nicht darauf)
                        val number = score.numbers.getOrElse(range.first) { range.first + 1 }
                        val x = if (w.measure == range.first) sys.x0 + (if (number > 0) measureText("$number", sp * 1.25f, TextStyle.BOLD) + sp * 0.5f else -sp * 0.4f) else (ms.first { it.index == w.measure }.rect.left)
                        val tw = measureText(w.text, wordSize, TextStyle.BOLD)
                        val pad = sp * 0.35f
                        // am Zeilenanfang über dem Notenschlüssel, der 1,4 Linienabstände über das System ragt
                        val base = if (w.measure == range.first) min(base, st0 - sp * 1.95f) else base
                        ops.add(Op.Label(w.text, x + pad, base, wordSize, style = TextStyle.BOLD))
                        val t = base - wordSize * 0.78f - pad; val b = base + pad; val r = x + tw + 2 * pad
                        val lw = sp * 0.12f
                        ops.add(Op.Line(x, t, r, t, lw)); ops.add(Op.Line(r, t, r, b, lw)); ops.add(Op.Line(r, b, x, b, lw)); ops.add(Op.Line(x, b, x, t, lw))
                        continue
                    }
                    var x = xAt(slotMap, w.measure, w.tick) ?: continue
                    // Segno und Coda als Zeichen (Bravura), nicht als Wort
                    if (w.kind == com.nicedevelopments.vomblatt.model.WordKind.SEGNO || w.kind == com.nicedevelopments.vomblatt.model.WordKind.CODA) {
                        val no = com.nicedevelopments.vomblatt.model.WordKind.jumpNumber(w.text)
                        val g = if (w.kind == com.nicedevelopments.vomblatt.model.WordKind.CODA) G.CODA else if (no == 2) G.SEGNO_SNAKE else G.SEGNO
                        // Absprung zur Coda und Segno am selben Taktstrich: Die Coda gehört davor
                        val follow = above.getOrNull(k + 1)?.takeIf { w.kind == com.nicedevelopments.vomblatt.model.WordKind.CODA && it.kind == com.nicedevelopments.vomblatt.model.WordKind.SEGNO }?.let { xAt(slotMap, it.measure, it.tick) }
                        // am Taktende (Absprung zur Coda): dicht vor dem Taktstrich, wie gedruckt
                        if (w.kind == com.nicedevelopments.vomblatt.model.WordKind.CODA && w.tick >= score.measures[w.measure].length) x = (ms.firstOrNull { it.index == w.measure }?.rect?.right ?: x) - sp * (if (no != null) 5.2f else 3.9f)
                        if (follow != null) x = min(x, follow - sp * (if (no != null) 5.6f else 4.4f))
                        ops.add(Op.Glyph(g, x - sp * 0.2f, base, 1.0f))
                        if (no != null && w.kind == com.nicedevelopments.vomblatt.model.WordKind.CODA) ops.add(Op.Label("$no", x + sp * 3.7f, base, wordSize, style = TextStyle.BOLD))
                        continue
                    }
                    val tw = measureText(w.text, wordSize, style)
                    // Fine, D.C. usw. stehen am Taktende rechtsbündig
                    if (w.kind in setOf(com.nicedevelopments.vomblatt.model.WordKind.FINE, com.nicedevelopments.vomblatt.model.WordKind.DC,
                            com.nicedevelopments.vomblatt.model.WordKind.DC_AL_CODA, com.nicedevelopments.vomblatt.model.WordKind.DS,
                            com.nicedevelopments.vomblatt.model.WordKind.DS_AL_CODA, com.nicedevelopments.vomblatt.model.WordKind.TO_CODA)) {
                        x = (ms.firstOrNull { it.index == w.measure }?.rect?.right ?: x) - tw - sp * 0.3f
                    }
                    x = max(x - sp * 0.2f, free)
                    if (w.text.isNotEmpty()) { ops.add(Op.Label(w.text, x, base, wordSize, style = style)); x += tw }
                    if (w.untilMeasure >= 0 && w.kind != com.nicedevelopments.vomblatt.model.WordKind.TEMPO) dashes(ops, slotMap, w, range, x + sp * 0.5f, ms.last().rect.right, base - sp * 0.3f)?.let { x = it }
                    if (w.swingSign) { if (w.text.isNotEmpty()) x += sp * 0.6f; x = swingSign(ops, x, base, wordSize) }
                    if (w.beat != null && w.beatTo != null) {
                        if (w.text.isNotEmpty()) x += sp * 0.6f
                        x = beatUnit(ops, w.beat, x, base)
                        ops.add(Op.Label(" = ", x, base, wordSize, style = TextStyle.PLAIN)); x += measureText(" = ", wordSize, TextStyle.PLAIN)
                        x = beatUnit(ops, w.beatTo, x, base)
                    } else if (w.beat != null && w.bpm != null) {
                        // „♩ = 120“: Note aus Bravura in Schriftgröße, Zahl in der Schrift der Anweisungen
                        if (w.text.isNotEmpty()) x += sp * 0.6f
                        x = beatUnit(ops, w.beat, x, base)
                        val num = " = ${Math.round(w.bpm / w.beat.quarters)}"
                        ops.add(Op.Label(num, x, base, wordSize, style = TextStyle.PLAIN)); x += measureText(num, wordSize, TextStyle.PLAIN)
                    }
                    free = x + sp * 0.6f
                }
                base -= wordSize * 1.25f
            }
            textTop[si] = base + sp * 0.4f
            sys.textTop = base + sp * 0.4f

            // zwischen den Systemen (neben der Dynamik) und unter dem Bass-System
            for (w in score.words.filter { it.measure in range && !it.above && !it.hidden }) {
                var x = xAt(slotMap, w.measure, w.tick) ?: continue
                // Einzelstimme: unter dem einzigen System steht die Anweisung in einer Reihe mit der Lautstärke, sonst klebte sie an der nächsten Zeile
                val belowBass = w.belowBass && staves.size > 1
                if (!belowBass) score.dynamics.filter { it.measure == w.measure && it.tick == w.tick && it.isLetters }.forEach {
                    // „subito p“, „sempre f“ gehören davor
                    if (w.text.trim().lowercase() in BEFORE_DYNAMIC) x -= measureText(w.text, wordSize, TextStyle.EXPR) + sp * 0.3f
                    else x += measureGlyph(G.dynamic(it.text)) + sp * 0.4f
                }
                val y = if (belowBass) max(sys.staffTops[if (1 in staves) 1 else 0] + sp * 6.4f, sys.bottom - sp * (if (score.pedals.any { it.measure in range }) 3.0f else 1.2f)) else midOf(sys, range, x, x + measureText(w.text, wordSize, TextStyle.EXPR), sp * 0.75f) + sp * 0.5f
                ops.add(Op.Label(w.text, x - sp * 0.2f, y, wordSize, style = TextStyle.EXPR))
                if (w.untilMeasure >= 0) dashes(ops, slotMap, w, range, x + measureText(w.text, wordSize, TextStyle.EXPR) + sp * 0.3f, ms.last().rect.right, y - sp * 0.3f)
            }
            // Strichelungen, die in einer früheren Zeile begonnen haben
            for (w in score.words.filter { it.measure < range.first && (it.untilMeasure > range.first || it.untilMeasure == range.first && it.untilTick > 0) && !it.hidden }) {
                val x = xAt(slotMap, range.first, 0) ?: continue
                val y = when { w.above -> base; w.belowBass -> sys.bottom - sp * 1.2f; else -> midOf(sys) + sp * 0.5f }
                dashes(ops, slotMap, w, range, x - sp, ms.last().rect.right, y - sp * 0.3f)
            }
        }
    }

    /** Strichelung hinter „cresc.“, „rit.“ … bis zu ihrem Ende bzw. zum Zeilenende; gibt zurück, wo sie aufhört. */
    private fun dashes(ops: MutableList<Op>, slotMap: Map<Int, List<Pair<Int, Float>>>, w: com.nicedevelopments.vomblatt.model.WordMark, range: IntRange, from: Float, right: Float, y: Float): Float? {
        val to = if (w.untilMeasure > range.last) right - sp * 0.5f else (xAt(slotMap, w.untilMeasure, w.untilTick) ?: right) + sp * 0.6f
        var x = from
        while (x + sp * 0.4f < to) { ops.add(Op.Line(x, y, min(x + sp * 0.8f, to), y, sp * 0.13f)); x += sp * 1.9f }
        return to.takeIf { it > from }
    }

    /** Notenwert in Schriftgröße („♩.“); gibt zurück, wo er endet. */
    private fun beatUnit(ops: MutableList<Op>, u: com.nicedevelopments.vomblatt.model.BeatUnit, x0: Float, base: Float): Float {
        val k = 0.62f
        var x = x0
        ops.add(Op.Glyph(u.glyph, x, base, k)); x += measureGlyph(u.glyph) * k + sp * 0.15f
        if (u.dot) { ops.add(Op.Glyph("\uECB7", x, base, k)); x += measureGlyph("\uECB7") * k + sp * 0.1f }
        return x
    }

    /** „(♫ = ♩³♪)“: zwei gerade Achtel klingen wie Viertel und Achtel einer Triole. */
    private fun swingSign(ops: MutableList<Op>, x0: Float, base: Float, size: Float): Float {
        val k = 0.62f; val head = "\uE0A4"
        val hw = measureGlyph(head) * k; val h = sp * 2.1f; val lw = sp * 0.1f; val gap = sp * 1.35f
        var x = x0
        fun text(s: String) { ops.add(Op.Label(s, x, base, size, style = TextStyle.PLAIN)); x += measureText(s, size, TextStyle.PLAIN) }
        fun note(at: Float) { ops.add(Op.Glyph(head, at, base - sp * 0.3f, k)); ops.add(Op.Line(at + hw - lw / 2, base - sp * 0.4f, at + hw - lw / 2, base - h, lw)) }
        text("(")
        note(x); note(x + gap)
        ops.add(Op.Line(x + hw - lw, base - h + sp * 0.12f, x + gap + hw, base - h + sp * 0.12f, sp * 0.3f))
        x += gap + hw + sp * 0.1f
        text(" = ")
        val a = x
        note(x); x += gap
        ops.add(Op.Glyph(com.nicedevelopments.vomblatt.model.BeatUnit.EIGHTH.glyph, x, base, k)); x += measureGlyph(com.nicedevelopments.vomblatt.model.BeatUnit.EIGHTH.glyph) * k
        // Triolenklammer mit 3
        val y = base - h - sp * 0.55f; val mid = (a + x) / 2
        ops.add(Op.Line(a, y, mid - sp * 0.5f, y, lw)); ops.add(Op.Line(mid + sp * 0.5f, y, x, y, lw))
        ops.add(Op.Line(a, y, a, y + sp * 0.35f, lw)); ops.add(Op.Line(x, y, x, y + sp * 0.35f, lw))
        ops.add(Op.Label("3", mid - measureText("3", size * 0.62f, TextStyle.EXPR) / 2, y + sp * 0.3f, size * 0.62f, style = TextStyle.EXPR))
        text(")")
        return x
    }

    /** Akkordsymbol: Buchstaben in der Oberflächenschrift, ♭/♯ als Bravura-Zeichen. Gibt zurück, wo es endet. */
    private fun chordSymbol(ops: MutableList<Op>, text: String, x0: Float, y: Float, size: Float): Float {
        var x = x0
        var i = 0
        val face = if (nameOf != null) TextStyle.BOLD else TextStyle.PLAIN
        val buf = StringBuilder()
        fun flush() {
            if (buf.isEmpty()) return
            ops.add(Op.Label(buf.toString(), x, y, size, style = face))
            x += measureText(buf.toString(), size, face)
            buf.clear()
        }
        while (i < text.length) {
            val ch = text[i]
            val afterRoot = i > 0 && (text[i - 1] in 'A'..'H')
            if (afterRoot && (ch == 'b' || ch == '#')) {
                flush()
                val g = if (ch == 'b') G.FLAT else G.SHARP
                val scale = 0.62f * size / (sp * 1.75f)
                ops.add(Op.Glyph(g, x + sp * 0.05f, y - size * 0.42f, scale))
                x += measureGlyph(g) * scale + sp * 0.12f
            } else buf.append(ch)
            i++
        }
        flush()
        return x
    }

    // ---------------------------------------------------------------- Volta-Klammern

    private fun voltas(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>) {
        systems.forEachIndexed { si, sys ->
            val ms = mboxes.filter { it.system == si }
            var i = 0
            while (i < ms.size) {
                val v = score.measures[ms[i].index].voltas
                if (v.isEmpty()) { i++; continue }
                var j = i
                while (j + 1 < ms.size && score.measures[ms[j + 1].index].voltas == v && !score.measures[ms[j].index].voltaClosed) j++
                // Knapp über den höchsten Noten der Klammer, mindestens 2,6 Linienabstände über dem System
                val highest = (i..j).flatMap { k -> score.measures[ms[k].index].chords.filter { it.staff == textStaff }.mapNotNull { c -> info[c.id]?.let { ci -> ci.outerTop - (if (!ci.named && c.orn.any { it in ABOVE_STAFF }) sp * 2.2f else 0f) } } }.minOrNull() ?: sys.staffTops[textStaff]
                val y = max(sys.top + sp * 0.4f, min(min(sys.staffTops[textStaff] - sp * 2.6f, highest - sp * 3.4f), (textTop[si] ?: Float.MAX_VALUE) - sp * 2.2f))
                sys.textTop = min(sys.textTop, y - sp * 0.4f)
                val x1 = ms[i].rect.left + sp * 0.2f
                val x2 = ms[j].rect.right - sp * 0.4f
                val w = sp * 0.13f
                val startsHere = i == 0 && ms[i].index > 0 && score.measures[ms[i].index - 1].let { it.voltas == v && !it.voltaClosed }
                if (!startsHere) {
                    ops.add(Op.Line(x1, y + sp * 1.8f, x1, y, w))
                    ops.add(Op.Label(score.measures[ms[i].index].voltaLabel, x1 + sp * 0.5f, y + sp * 1.6f, sp * 1.4f))
                }
                ops.add(Op.Line(x1, y, x2, y, w))
                if (score.measures[ms[j].index].voltaClosed) ops.add(Op.Line(x2, y, x2, y + sp * 1.8f, w))
                i = j + 1
            }
        }
    }

    // ---------------------------------------------------------------- Oktavierung

    /** „8va“ über (bzw. „8vb“ unter) dem System mit gestrichelter Linie bis zur letzten betroffenen Note. */
    private fun ottavas(ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>) {
        val systemOf = mboxes.associate { it.index to it.system }
        for (staff in staves) {
            val runs = mutableListOf<MutableList<Pair<Chord, ChordInfo>>>()
            var cur: MutableList<Pair<Chord, ChordInfo>>? = null
            var curSys = -1
            var curOtt = 0
            score.measures.forEachIndexed { mi, m ->
                for (c in m.chords.filter { it.staff == staff && !it.isRest }.sortedBy { it.start }) {
                    val ci = info[c.id] ?: continue
                    val si = systemOf[mi] ?: continue
                    if (c.ottava == 0) { cur = null; continue }
                    if (cur == null || si != curSys || c.ottava != curOtt) { cur = mutableListOf<Pair<Chord, ChordInfo>>().also { runs.add(it) } }
                    cur!!.add(c to ci); curSys = si; curOtt = c.ottava
                }
            }
            for (run in runs) {
                val ott = run.first().first.ottava
                val sys = systems[systemOf[run.first().second.measure] ?: continue]
                val st = sys.staffTops[staff]
                val g = if (abs(ott) > 1) (if (ott > 0) G.QUINDICESIMA_ALTA else G.QUINDICESIMA_BASSA) else if (ott > 0) G.OTTAVA_ALTA else G.OTTAVA_BASSA
                val gs = 0.75f
                val x1 = run.first().second.x - sp * 0.3f
                val x2 = run.last().second.x + headW + sp * 0.2f
                val y = if (ott > 0) min(st - sp * 1.6f, run.minOf { it.second.outerTop } - sp * 1.2f)
                    else max(st + sp * 6.2f, run.maxOf { it.second.outerBottom } + sp * 2.2f)
                ops.add(Op.Glyph(g, x1, y, gs))
                val lineY = y - sp * 0.8f
                var dx = x1 + measureGlyph(g) * gs + sp * 0.4f
                while (dx < x2) {
                    ops.add(Op.Line(dx, lineY, min(dx + sp * 0.6f, x2), lineY, sp * 0.1f))
                    dx += sp * 1.1f
                }
                val hook = if (ott > 0) sp * 1.0f else -sp * 1.0f
                ops.add(Op.Line(x2, lineY, x2, lineY + hook, sp * 0.1f))
            }
        }
    }

    // ---------------------------------------------------------------- Pedal

    /**
     * Haltepedal wie im Heft: Anfangsstrich ┌, Linie unter dem Bass-System, Zacke ^ beim Wechsel,
     * Endstrich ┘ beim Lösen. Getretenes Pedal läuft über den Zeilenumbruch weiter.
     */
    private fun pedals(
        ops: MutableList<Op>, score: Score, systems: List<SystemBox>, mboxes: List<MeasureBox>,
        slotMap: Map<Int, List<Pair<Int, Float>>>,
    ) {
        if (score.pedals.isEmpty()) return
        val w = sp * 0.13f
        val rise = sp * 1.1f
        val half = sp * 0.5f
        fun xOf(m: Int, t: Int): Float? {
            val slots = slotMap[m] ?: return null
            var prev = slots.first()
            for (s in slots) {
                if (s.first >= t) {
                    if (s.first == prev.first) return s.second + headW / 2
                    val f = (t - prev.first).toFloat() / (s.first - prev.first)
                    return prev.second + (s.second - prev.second) * f + headW / 2
                }
                prev = s
            }
            return slots.last().second
        }
        val sorted = score.pedals.sortedWith(compareBy({ it.measure }, { it.tick }, { it.type != com.nicedevelopments.vomblatt.model.PedalType.UP }))
        val gs = 0.85f
        val pedW = measureGlyph(G.PED) * gs
        val starW = measureGlyph(G.PED_UP) * gs
        /** Nach dieser Stelle läuft eine Linie weiter (sonst steht am Ende ein Zeichen, dazwischen bleibt es frei). */
        fun lined(i: Int): Boolean = sorted.getOrNull(i + 1)?.let { !it.sign } ?: !sorted[i].sign
        systems.forEachIndexed { si, sys ->
            val ms = mboxes.filter { it.system == si }
            if (ms.isEmpty()) return@forEachIndexed
            val first = ms.first().index
            val last = ms.last().index
            val y = sys.bottom - sp * 1.4f
            val upAtStart = sorted.any { it.measure == first && it.tick == 0 && it.type == com.nicedevelopments.vomblatt.model.PedalType.UP }
            val before = sorted.indexOfLast { it.measure < first }
            var line = before >= 0 && lined(before)   // die laufende Stelle wird als Linie gezeichnet
            var free = Float.NEGATIVE_INFINITY        // so weit reicht das vorige Zeichen
            var down = !upAtStart && score.pedalDownBefore(first, 0)
            var startX = ms.first().rect.left + sp * 0.3f
            for (p in sorted.filter { it.measure in first..last }) {
                val x = xOf(p.measure, p.tick) ?: continue
                if (p.sign) {
                    val up = p.type == com.nicedevelopments.vomblatt.model.PedalType.UP
                    // „Ped.“ beginnt am Notenkopf, ✽ steht mittig an der Stelle, an der das Pedal hochgeht; nie übereinander
                    val gx = max(if (up) x - starW / 2 else x - headW / 2, free + sp * 0.15f)
                    if (down && line && gx > startX) ops.add(Op.Line(startX, y, gx - sp * 0.3f, y, w))
                    ops.add(Op.Glyph(if (up) G.PED_UP else G.PED, gx, y + sp * 0.35f, gs))
                    free = gx + if (up) starW else pedW
                    startX = free + sp * 0.3f
                    down = !up
                    line = lined(sorted.indexOf(p))
                    continue
                }
                val lineStart = !down
                when (p.type) {
                    com.nicedevelopments.vomblatt.model.PedalType.UP -> if (down && line) {
                        // gleich nach einer Zacke an derselben Stelle: kein zusätzlicher Endstrich
                        if (!(p.measure == first && p.tick == 0) && x > startX + w) {
                            ops.add(Op.Line(startX, y, x, y, w))
                            ops.add(Op.Line(x, y + w / 2, x, y - rise, w))
                        }
                        down = false
                    }
                    else -> if (down && line) {
                        // Zacke: kurz hoch und wieder runter
                        ops.add(Op.Line(startX, y, x - half, y, w))
                        ops.add(Op.Line(x - half, y, x, y - rise, w))
                        ops.add(Op.Line(x, y - rise, x + half, y, w))
                        startX = x + half
                    } else {
                        ops.add(Op.Line(x, y - rise, x, y + w / 2, w))
                        startX = x
                        down = true
                    }
                }
                if (lineStart || down) line = lined(sorted.indexOf(p))
            }
            if (down && line) {
                ops.add(Op.Line(startX, y, sys.x1, y, w))
                val upNext = sorted.any { it.measure == last + 1 && it.tick == 0 && it.type == com.nicedevelopments.vomblatt.model.PedalType.UP }
                if (upNext) ops.add(Op.Line(sys.x1 - w, y + w / 2, sys.x1 - w, y - rise, w))
            }
        }
    }

    // ---------------------------------------------------------------- Haltebögen

    private fun ties(ops: MutableList<Op>, score: Score, heads: List<HeadHit>, systems: List<SystemBox>, mboxes: List<MeasureBox>) {
        val headByChord = heads.filter { it.noteIndex >= 0 }.groupBy { it.chordId }
        val systemOfMeasure = mboxes.associate { it.index to it.system }
        score.measures.forEachIndexed { mi, m ->
            for (c in m.chords) c.notes.forEachIndexed { ni, n ->
                if (!n.tieStart) return@forEachIndexed
                val from = headByChord[c.id]?.firstOrNull { it.noteIndex == ni } ?: return@forEachIndexed
                // Ziel: nächster Akkord im selben System (Hand) mit gleicher Tonhöhe
                val candidates = (m.chords.filter { it.staff == c.staff && it.start >= c.end } +
                    (score.measures.getOrNull(mi + 1)?.chords?.filter { it.staff == c.staff && it.start == 0 } ?: emptyList()))
                val target = candidates.sortedBy { if (it in m.chords) it.start else 100000 + it.start }
                    .firstOrNull { t -> t.notes.any { it.pitch.midi == n.pitch.midi && it.tieStop } }
                val stemUp = c.notes.size == 1 && from.y > (systems.getOrNull(systemOfMeasure[mi] ?: 0)?.let { s -> s.staffTops[c.staff] + 2 * sp } ?: 0f)
                val up = if (m.chords.filter { it.staff == c.staff }.distinctBy { it.voice }.size > 1) c.voice % 2 == 1 else !stemUp
                val x1 = from.rect.right - sp * 0.2f
                val yOff = if (up) -sp * 0.55f else sp * 0.55f
                if (target == null) {
                    ops.add(Op.Curve(x1, from.y + yOff, x1 + sp * 2.2f, from.y + yOff, up, sp * 0.18f, c.id)); return@forEachIndexed
                }
                val ti = target.notes.indexOfFirst { it.pitch.midi == n.pitch.midi }
                val to = headByChord[target.id]?.firstOrNull { it.noteIndex == ti } ?: return@forEachIndexed
                val sysFrom = systemOfMeasure[mi]
                val sysTo = systemOfMeasure[if (target in m.chords) mi else mi + 1]
                if (sysFrom == sysTo) {
                    ops.add(Op.Curve(x1, from.y + yOff, to.rect.left + sp * 0.2f, to.y + yOff, up, sp * 0.18f, c.id))
                } else {
                    val s = systems[sysFrom ?: 0]
                    ops.add(Op.Curve(x1, from.y + yOff, s.x1 - sp * 0.3f, from.y + yOff, up, sp * 0.18f, c.id))
                    ops.add(Op.Curve(to.rect.left - sp * 2.0f, to.y + yOff, to.rect.left + sp * 0.2f, to.y + yOff, up, sp * 0.18f, target.id))
                }
            }
        }
    }
}

/**
 * Akkordsymbole einer Zeile, die sich sonst überdecken würden: Ist bis zum nächsten zu wenig Platz, rückt das Symbol
 * erst nach links ins Freie (höchstens [shift]), dann wird es kleiner (höchstens auf 60 %). Ergebnis: Lage und Größe je Symbol.
 */
internal fun chordRow(xs: List<Float>, widths: List<Float>, gap: Float, shift: Float): List<Pair<Float, Float>> {
    var free = Float.NEGATIVE_INFINITY // ab hier ist Platz
    return xs.indices.map { i ->
        val w = widths[i]
        val end = if (i + 1 < xs.size) xs[i + 1] - gap else Float.MAX_VALUE
        var x = max(xs[i], free)
        val over = x + w - end
        if (over > 0) x = max(x - min(over, shift), min(x, free))
        val k = if (x + w > end) ((end - x) / w).coerceIn(0.6f, 1f) else 1f
        free = x + w * k + gap
        x to k
    }
}

/** Mitten für Texte der Breiten [w], möglichst bei [want], ohne Überschneidung (Abstand [gap] dahinter) und zwischen [lo] und [hi]. */
internal fun spread(want: FloatArray, w: FloatArray, gap: FloatArray, lo: Float, hi: Float): FloatArray {
    val n = want.size
    if (n == 0) return want
    // Abstände abziehen, dann ist die beste Lage die nächste aufsteigende Folge (benachbarte Verstöße werden gemittelt)
    val off = FloatArray(n)
    for (i in 1 until n) off[i] = off[i - 1] + (w[i - 1] + w[i]) / 2 + gap[i - 1]
    val sum = FloatArray(n); val cnt = IntArray(n); var k = 0
    for (i in 0 until n) {
        sum[k] = want[i] - off[i]; cnt[k] = 1; k++
        while (k > 1 && sum[k - 2] / cnt[k - 2] > sum[k - 1] / cnt[k - 1]) { sum[k - 2] += sum[k - 1]; cnt[k - 2] += cnt[k - 1]; k-- }
    }
    val a = lo + w[0] / 2; val b = hi - w[n - 1] / 2 - off[n - 1]
    val out = FloatArray(n); var i = 0
    for (g in 0 until k) { val v = (sum[g] / cnt[g]).coerceAtMost(max(a, b)).coerceAtLeast(a); repeat(cnt[g]) { out[i] = v + off[i]; i++ } }
    return out
}

private const val NAME_SP = 1.4f

/** Töne mit Namen: keine Trommeln, Geräusche und Cluster. */
internal val com.nicedevelopments.vomblatt.model.Note.nameable: Boolean get() = drum == 0 && head != Head.CROSS && head != Head.CIRCLE_X && head != Head.SLASH && head != Head.CLUSTER

/** Oberkante für etwas der Höhe [h] zwischen [l] und [r], das ab [from] nach oben (bzw. [down] nach unten) rückt, bis es nichts aus [boxes] (links, oben, rechts, unten) berührt. */
internal fun freeSpot(boxes: List<FloatArray>, l: Float, r: Float, h: Float, from: Float, down: Boolean, gap: Float): Float {
    val near = boxes.filter { it[2] > l && it[0] < r }
    var y = if (down) from else from - h
    while (true) {
        val hit = near.filter { it[3] + gap > y && it[1] - gap < y + h }
        if (hit.isEmpty()) return y
        y = if (down) max(y + gap * 0.1f, hit.maxOf { it[3] } + gap * 1.01f) else min(y - gap * 0.1f, hit.minOf { it[1] } - gap * 1.01f - h)
    }
}

/** Mitte eines Zeichens zwischen [top] und [bottom], möglichst bei [mid]; ist es dort zu eng für [half], genau dazwischen. */
internal fun clearMid(mid: Float, top: Float, bottom: Float, half: Float): Float =
    if (bottom - top < 2 * half) (top + bottom) / 2 else mid.coerceIn(top + half, bottom - half)
