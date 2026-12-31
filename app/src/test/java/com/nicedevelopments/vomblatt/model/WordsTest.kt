package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tempowechsel, Tempo- und Ausdruckswörter in vier Sprachen, Pedalzeichen und „con Ped.“. */
class WordsTest {
    private fun note(dur: Int, type: String) = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>$dur</duration><type>$type</type></note>"
    private fun xml(vararg bars: String) = ("""<?xml version="1.0"?><score-partwise><part-list><score-part id="P1"/></part-list><part id="P1">""" +
        bars.mapIndexed { i, b -> """<measure number="${i + 1}">${if (i == 0) "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>" else ""}$b</measure>""" }.joinToString("") +
        "</part></score-partwise>").byteInputStream()
    private val whole = note(4, "whole")
    private fun words(t: String, more: String = "", place: String = "above") = """<direction placement="$place"><direction-type><words>$t</words></direction-type>$more</direction>"""
    private fun metro(unit: String, n: Int, dot: Boolean = false) = "<direction-type><metronome><beat-unit>$unit</beat-unit>${if (dot) "<beat-unit-dot/>" else ""}<per-minute>$n</per-minute></metronome></direction-type>"
    /** Gespielte Länge jedes Takts in Vierteln des Grundtempos. */
    private fun lengths(s: Score) = Performance.build(s).let { p -> s.measures.indices.map { p.timeline[it].length / TPQ.toFloat() } }

    @Test fun tempowoerter() {
        val kinds = mapOf(
            WordKind.TEMPO to listOf("Allegro", "Andante con moto", "Très lent", "Sehr langsam", "Moderately fast", "Meno mosso", "Poco più mosso", "Etwas schneller", "Allegro ma non troppo"),
            WordKind.RIT to listOf("rit.", "poco rall.", "molto ritardando", "Cédez", "zurückhaltend", "allarg."),
            WordKind.ACCEL to listOf("accel.", "stringendo", "En animant", "schneller werdend"),
            WordKind.A_TEMPO to listOf("a tempo", "Tempo I", "Tempo primo", "Im Zeitmaß", "au Mouvement"),
            WordKind.DIM to listOf("dim.", "morendo", "smorz.", "en diminuant"), WordKind.CRESC to listOf("cresc. molto", "poco a poco cresc."),
            WordKind.SWING to listOf("Swing", "Medium Swing", "Shuffle"), WordKind.STRAIGHT to listOf("Straight 8ths"),
            WordKind.CON_PED to listOf("con Ped.", "mit Pedal", "sempre con Ped."), WordKind.SENZA_PED to listOf("senza Ped.", "Sans Ped.", "Sans Sed."), WordKind.PED_SIM to listOf("Ped. simile"),
        )
        for ((k, ts) in kinds) for (t in ts) assertEquals(t, k, WordKind.of(t))
        for (t in listOf("dolce", "Cantabile", "molto espressivo", "sempre legato", "dolce ed espressivo", "mit Ausdruck", "très doux")) assertEquals(t, WordKind.EXPR, WordKind.phrase(t))
        for (t in listOf("pizz.", "arco", "con sord.", "m.d.")) assertEquals(t, WordKind.TECHNIQUE, WordKind.phrase(t))
        // Alltagswörter eines Liedtexts sind keine Anweisung, die ganze Zeile „Slow“ schon
        for (t in listOf("lent", "slow", "bright", "frei", "marsch")) assertNull(t, WordKind.word(t))
        assertNull(WordKind.phrase("ten", single = true)); assertEquals(WordKind.EXPR, WordKind.phrase("ten."))
        assertEquals(WordKind.TEMPO, WordKind.of("Slow"))
        for (t in listOf("G.P.", "attacca", "tacet", "loco", "½ Ped.", "Sost. Ped.", "lunga")) assertEquals(t, WordKind.EXPR, WordKind.phrase(t))
        assertEquals(WordKind.TECHNIQUE, WordKind.phrase("LH."))
        assertEquals("più" to "p", WordKind.dynamicOf("piùp")); assertEquals("sempre" to "pp", WordKind.dynamicOf("sempre pp")); assertEquals("" to "pppp", WordKind.dynamicOf("PPPp"))
        for (t in listOf("p", "FF", "pop", "ma", "poco", "Philipp p", "f Moll")) assertNull(t, WordKind.dynamicOf(t))
        for (t in listOf("Bright eyes burning", "night", "calm", "Ped.")) assertNull(t, WordKind.phrase(t))
    }

    @Test fun tempowechsel_in_der_datei_gilt_ab_seiner_stelle() {
        val s = MusicXml.parse(xml(
            words("Allegro").replace("</direction>", metro("quarter", 120) + "</direction>") + whole, whole,
            """<direction>${metro("half", 30)}</direction>$whole""", """<sound tempo="90"/>$whole""",
        ))
        assertEquals(120, s.tempo)
        assertEquals(listOf(120f to "Allegro", 60f to "", 90f to ""), s.words.map { it.bpm to it.text })
        assertEquals(listOf(BeatUnit.QUARTER, BeatUnit.HALF, null), s.words.map { it.beat })
        assertEquals(listOf(4f, 4f, 8f, 5.333f), lengths(s).map { Math.round(it * 1000) / 1000f })
        assertEquals(s, ScoreJson.read(ScoreJson.write(s)))
        val back = MusicXml.parse(MusicXmlWriter.write(s).byteInputStream())
        assertEquals(s.words, back.words.map { it.copy(place = -1) }.map { w -> w.copy(place = s.words.first { it.measure == w.measure }.place) })
        // anderes Tempo eingestellt: Die Wechsel ziehen mit
        assertEquals(listOf(60f, 30f, 45f), MusicXml.parse(MusicXmlWriter.write(s, 60).byteInputStream()).words.map { it.bpm })
    }

    @Test fun meno_mosso_und_tempo_primo() {
        val s = MusicXml.parse(xml(words("Moderato") + whole, words("Meno mosso") + whole, words("a tempo") + whole, words("Tempo I") + whole, words("doppio movimento") + whole))
        val l = lengths(s)
        assertEquals(4f / 0.85f, l[1], 0.01f)
        assertEquals("„a tempo“ bleibt beim letzten festen Tempo", 4f / 0.85f, l[2], 0.01f)
        assertEquals(4f, l[3], 0.01f)
        assertEquals(2f, l[4], 0.01f)
    }

    @Test fun ausdruck_steht_wo_er_gedruckt_ist() {
        val s = MusicXml.parse(xml(words("dolce", place = "above") + whole, words("im Hintergrund", place = "below") + whole))
        assertEquals(listOf(WordKind.EXPR to true, WordKind.EXPR to false), s.words.map { it.kind to it.above })
    }

    @Test fun metronomzahl_vom_foto() {
        assertEquals(120, PhotoMarks.metronome("Allegro J = 120"))
        assertEquals(72, PhotoMarks.metronome("(J= ca. 72)"))
        for (x in listOf("= ca, 94", "J = Ca. 94", "=ca.94", "= circa 94", "= env. 94", "= c. 94")) { assertEquals(x, 94, PhotoMarks.metronome(x)); assertEquals(x, 94, com.nicedevelopments.vomblatt.recognize.TitleReader.tempoOf(x)) }
        assertNull(PhotoMarks.metronome("a = b"))
        val ms = (0..3).map { m -> Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(m + 1L, 0, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(0, 5, 0), imgX = 100f + 200 * m, imgY = 120f))))) }
        val g = SystemGeom(100f, 140f, 200f, 240f, 50f, 900f, 10f)
        fun t(x: String, l: Float, y: Float, beat: Float? = null) = OcrText(x, l, y, l + 8f * x.length, y + 15f, beat = beat)
        val sc = PhotoMarks.place(Score("x", 100, ms), listOf(t("Allegro J = 100", 95f, 60f, 1f), t("Allegro", 95f, 60f), t("Meno mosso", 295f, 60f), t("J = 40", 495f, 60f, 2f), t("dolce", 695f, 165f)), emptyList(), listOf(g), hasSheetTempo = true)
        assertEquals(listOf("Allegro", "Meno mosso", "", "dolce"), sc.words.map { it.text })
        assertEquals(listOf(100f, null, 80f, null), sc.words.map { it.bpm })
        assertEquals(listOf(0, 0, 0, 1), sc.words.map { it.place })
    }

    @Test fun pedalzeichen_bleiben_zeichen() {
        val ped = { a: String -> "<direction><direction-type><pedal $a/></direction-type></direction>" }
        val s = MusicXml.parse(xml(ped("""type="start" line="no" sign="yes"""") + whole + ped("""type="stop" line="no" sign="yes""""), ped("""type="start" line="yes" sign="no"""") + whole + ped("""type="stop" line="yes"""")))
        assertEquals(listOf(true, true, false, false), s.pedals.map { it.sign })
        assertEquals(s, ScoreJson.read(ScoreJson.write(s)))
        assertEquals(s.pedals, MusicXml.parse(MusicXmlWriter.write(s).byteInputStream()).pedals)
    }

    @Test fun con_pedale_wechselt_je_takt_bis_senza() {
        val s = MusicXml.parse(xml(words("con Ped.", place = "below") + whole, whole, words("senza Ped.", place = "below") + whole, whole))
        val p = AutoPedal.fill(s)
        assertEquals(listOf(0 to PedalType.DOWN, 1 to PedalType.CHANGE, 2 to PedalType.UP), p.map { it.measure to it.type }.distinct())
        assertTrue("nur in der Wiedergabe, nicht im Notenbild", s.pedals.isEmpty())
    }
}
