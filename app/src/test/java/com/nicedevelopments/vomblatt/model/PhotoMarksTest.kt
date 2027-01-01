package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoMarksTest {
    @Test fun akkordsymbole_erkennen() {
        assertEquals("Bb", PhotoMarks.chordOf("B♭"))
        assertEquals("F/G", PhotoMarks.chordOf("F/G"))
        assertEquals("Em/B", PhotoMarks.chordOf("Em/B"))
        assertEquals("Dm7", PhotoMarks.chordOf("Dm7"))
        assertEquals("Csus4", PhotoMarks.chordOf("Csus4"))
        assertNull(PhotoMarks.chordOf("Synkope"))
        assertNull(PhotoMarks.chordOf("38"))
        assertNull(PhotoMarks.chordOf("Florian"))
    }

    /** Ein System (Linien bei y 100–140 und 200–240, ls = 10), zwei Takte mit je zwei Vierteln … */
    private fun score(): Score {
        fun c(id: Long, start: Int, x: Float, staff: Int = 0) = Chord(
            id, staff, 1, start, NoteType.HALF, 0,
            listOf(Note(Pitch(0, if (staff == 0) 5 else 3, 0), imgX = x, imgY = if (staff == 0) 120f else 220f)),
        )
        val m1 = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(c(1, 0, 100f), c(2, 48.t, 200f), c(3, 0, 100f, 1)))
        val m2 = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(c(4, 0, 300f), c(5, 48.t, 400f), c(6, 0, 300f, 1)))
        return Score("T", 100, listOf(m1, m2))
    }

    private val sys = listOf(SystemGeom(100f, 140f, 200f, 240f, 20f, 500f, 10f))
    private fun t(s: String, l: Float, top: Float) = OcrText(s, l, top, l + 10f * s.length, top + 12f, listOf(OcrText(s, l, top, l + 10f * s.length, top + 12f)))

    /** Enge Zeile: Beide Symbole liegen näher an der ersten Note – das rechte gehört zur zweiten, auch doppelt gelesen */
    @Test fun zwei_akkorde_beim_selben_anschlag() {
        val left = t("F", 98f, 75f); val right = t("G", 142f, 75f); val again = t("G", 141f, 75f)
        for (order in listOf(listOf(left, right), listOf(right, left), listOf(again, right, left))) {
            val c = PhotoMarks.place(score(), order, emptyList(), sys).chordSymbols
            assertEquals(listOf(Triple(0, 0, "F"), Triple(0, 48.t, "G")), c.map { Triple(it.measure, it.tick, it.text) }.sortedBy { it.second })
        }
        // Ist die nächste Note schon vergeben, bleibt der Akkord dort, wo er gelesen wurde
        val c = PhotoMarks.place(score(), listOf(left, right, t("C", 198f, 75f)), emptyList(), sys).chordSymbols
        assertEquals(listOf("F", "C"), c.sortedBy { it.tick }.map { it.text })
    }

    /** Skrjabin, 6. Sonate: Tempowort hoch über der ersten Zeile, verlesenes „cresc.“, Initiale des Komponisten */
    @Test fun kopfzeile_gedruckter_noten() {
        val name = OcrText("A. Skrjabin", 200f, 60f, 310f, 72f, listOf(OcrText("A.", 200f, 60f, 215f, 72f), OcrText("Skrjabin", 220f, 60f, 310f, 72f)))
        val s = PhotoMarks.place(score(), listOf(t("Modéré.", 95f, 25f), t("CTesc. poco", 195f, 160f), name), emptyList(), sys)
        assertEquals(listOf(WordKind.TEMPO, WordKind.CRESC), s.words.map { it.kind })
        assertEquals("cresc. poco", s.words[1].text)
        assertTrue(s.chordSymbols.isEmpty())
        // ein Akkord mit Punkt bleibt einer, ein Name so weit oben wird keine Anweisung
        val chords = OcrText("A. Dmaj7", 95f, 75f, 240f, 87f, listOf(OcrText("A.", 95f, 75f, 110f, 87f), OcrText("Dmaj7", 200f, 75f, 240f, 87f)))
        assertEquals(2, PhotoMarks.place(score(), listOf(chords), emptyList(), sys).chordSymbols.size)
        assertNull(WordKind.of("geschwind")); assertNull(WordKind.of("desc"))
    }

    @Test fun klammertext_und_dreimal() {
        assertEquals(listOf(1, 2), PhotoMarks.voltasOf("1., 2."))
        assertEquals(listOf(1, 2), PhotoMarks.voltasOf("1. 2."))
        assertEquals(listOf(1, 2, 3), PhotoMarks.voltasOf("1.-3."))
        assertEquals(listOf(3), PhotoMarks.voltasOf("3."))
        assertTrue(PhotoMarks.voltasOf("12").isEmpty() && PhotoMarks.voltasOf("5 3 1").isEmpty())
        assertEquals(listOf(3, 3, 4, 3, null, null), listOf("3x", "(3×)", "play 4 times", "3 mal", "13", "x").map { PhotoMarks.timesOf(it) })
        val s = score().let { s -> s.copy(measures = listOf(s.measures[0].copy(volta = 1, voltaClosed = true, repeatEnd = true), s.measures[1].copy(volta = 2, voltaClosed = true))) }
        assertEquals(listOf(listOf(1, 2), listOf(3)), PhotoMarks.place(s, listOf(t("1., 2.", 92f, 60f)), emptyList(), sys).measures.map { it.voltas })
        assertEquals(listOf(listOf(1), listOf(2)), PhotoMarks.place(s, listOf(t("1.", 92f, 60f), t("2.", 285f, 60f)), emptyList(), sys).measures.map { it.voltas })
        assertEquals(3, PhotoMarks.place(s, listOf(t("3x", 240f, 60f)), emptyList(), sys).measures[0].times)
    }

    @Test fun fingersaetze_werden_den_noten_zugeordnet() {
        // Akkord C-E-G (rechte Hand) bei x=100, darüber gestapelt „5 3 1“; Bass-Ton bei x=300 mit „2“ darunter
        val chord = Chord(1, 0, 1, 0, NoteType.HALF, 0, listOf(
            Note(Pitch(0, 4, 0), imgX = 100f, imgY = 130f), Note(Pitch(2, 4, 0), imgX = 100f, imgY = 125f), Note(Pitch(4, 4, 0), imgX = 100f, imgY = 120f),
        ))
        val bass = Chord(2, 1, 1, 0, NoteType.HALF, 0, listOf(Note(Pitch(0, 3, 0), imgX = 300f, imgY = 225f)))
        val s = Score("T", 100, listOf(Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(chord, bass))))
        fun d(t: String, x: Float, y: Float) = OcrText(t, x - 4, y - 5, x + 4, y + 5)
        val out = PhotoMarks.fingerings(s, listOf(d("5", 100f, 70f), d("3", 100f, 82f), d("1", 100f, 94f), d("2", 300f, 260f), d("12", 30f, 80f)), sys)
        val fs = out.measures[0].chords.first { it.id == 1L }.notes.map { it.finger }
        assertEquals(listOf(1, 3, 5), fs) // C=1, E=3, G=5
        assertEquals(2, out.measures[0].chords.first { it.id == 2L }.notes.single().finger)
        assertEquals(out, ScoreJson.read(ScoreJson.write(out)))
    }

    /** „5 1“ dicht nebeneinander über einer Note ist ein Fingerwechsel; über zwei Noten sind es zwei Fingersätze */
    /** Waldpolka: „1.“ und „2.“ über den Klammern standen zusätzlich als Fingersatz über den Noten. */
    @Test fun klammerziffern_sind_keine_fingersaetze() {
        fun f4(id: Long, start: Int, f: Int?, dy: Float?) = Chord(id, 0, 1, start, NoteType.HALF, 0, listOf(Note(Pitch(3, 4, 0), finger = f, fingerDx = dy?.let { 0f }, fingerDy = dy)))
        fun bar(volta: Int, vararg c: Chord) = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), c.toList(), volta = volta, voltaClosed = volta > 0)
        // F4 liegt 3,5 Linienabstände unter der obersten Linie: −6,13 heißt 2,6 darüber, −4,5 nur 1
        val s = Score("t", 100, listOf(
            bar(0, f4(1, 0, 1, -6.13f), f4(2, 48.t, null, null)),
            bar(1, f4(3, 0, 1, -6.13f), f4(4, 48.t, 1, -6.13f)),
            bar(2, f4(5, 0, 2, -4.5f), f4(6, 48.t, null, null)),
            bar(2, f4(7, 0, 2, null), f4(8, 48.t, null, null)),
            bar(2, f4(9, 0, 3, -6.13f), f4(10, 48.t, null, null)),
        ))
        val r = PhotoMarks.withoutVoltaDigits(s).measures.flatMap { it.chords }.associate { it.id to it.notes[0].finger }
        assertEquals(null, r[3L])
        assertEquals(listOf(1, 1, 2, 2, 3), listOf(1L, 4L, 5L, 7L, 9L).map { r[it] })
    }

    /** Die „2.“ einer Klammer hing unter der Note der Zeile darüber. */
    @Test fun klammerziffer_haengt_nicht_an_der_zeile_darueber() {
        fun bar(id: Long, y: Float, volta: Int) = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(id, 0, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(3, 4, 0), imgX = 100f, imgY = y)))), volta = volta)
        val s = Score("t", 100, listOf(bar(1, 135f, 0), bar(2, 235f, 2)))
        val rows = listOf(SystemGeom(100f, 140f, 100f, 140f, 20f, 500f, 10f), SystemGeom(200f, 240f, 200f, 240f, 20f, 500f, 10f))
        fun d(t: String, x: Float, y: Float) = OcrText(t, x - 3, y - 5, x + 3, y + 5)
        val out = PhotoMarks.fingerings(s, listOf(d("2", 95f, 165f)), rows)
        assertEquals(listOf(null, null), out.measures.map { it.chords[0].notes[0].finger })
        assertEquals(2, PhotoMarks.fingerings(s.copy(measures = listOf(s.measures[0], bar(2, 235f, 0))), listOf(d("2", 95f, 155f)), rows).measures[0].chords[0].notes[0].finger)
    }

    @Test fun fingerwechsel() {
        fun d(t: String, x: Float, y: Float) = OcrText(t, x - 3, y - 5, x + 3, y + 5)
        val out = PhotoMarks.fingerings(score(), listOf(d("5", 95f, 85f), d("1", 104f, 85f), d("3", 200f, 85f)), sys)
        val ns = out.measures[0].chords.associate { it.id to it.notes[0] }
        assertEquals(listOf(5 to 1, 3 to null), listOf(ns[1L]!!, ns[2L]!!).map { it.finger to it.finger2 })
        assertEquals(out, ScoreJson.read(ScoreJson.write(out)))
    }

    @Test fun unbekannte_anweisung_fuer_das_sicherheitsnetz() {
        val two = sys + SystemGeom(400f, 440f, 500f, 540f, 20f, 500f, 10f)
        fun l(s: String, y: Float) = OcrText(s, 60f, y, 260f, y + 14f, s.split(" ").mapIndexed { i, w -> OcrText(w, 60f + 40 * i, y, 95f + 40 * i, y + 14f) })
        val hit = l("the melody well marked", 163f)
        assertEquals(1, PhotoMarks.unreadText(listOf(hit), two).size)
        // Titel über der ersten Zeile, Akkorde, bekannte Wörter und Fußzeile nicht
        assertEquals(0, PhotoMarks.unreadText(listOf(l("Lied ohne Worte", 60f), l("Am7 Dm7 G7", 370f), l("poco a poco cresc.", 163f), l("Copyright by somebody", 580f)), two).size)
    }

    private fun word(s: String, look: ChordLook?) = OcrText(s, 0f, 0f, 20f, 12f, look = look)
    private fun look(root: Char, flat: Float, sharp: Float = 0f, bass: ChordLook? = null) = ChordLook(root, 1f, flat, sharp, bass)

    /** Rückmeldung aus dem Forum (27.12.): „statt Bb stand dann nur B“. */
    @Test fun verlesenes_b_vorzeichen_hinter_dem_buchstaben() {
        for ((read, want) in listOf("B»" to "Bb", "D>" to "Db", "E:" to "Eb", "Et" to "Eb", "As" to "Ab", "B»maj7" to "Bbmaj7", "Brmaj7" to "Bbmaj7", "B»/D" to "Bb/D", "B-D" to "Bb/D"))
            assertEquals(read, want, PhotoMarks.chordOf(word(read, look(want[0], 0.9f))))
        // übersehener Schrägstrich: Zwei Buchstaben allein sind nie so breit; über das ♭ entscheidet danach [PhotoMarks.checked]
        assertEquals("B/D", PhotoMarks.chordOf(OcrText("BD", 934f, 531f, 975f, 547f, look = look('B', 0.99f))))
        assertEquals("C/A", PhotoMarks.chordOf(OcrText("CA", 1438f, 1446f, 1492f, 1474f, look = look('C', 0.66f))))
        assertNull(PhotoMarks.chordOf(OcrText("CA", 0f, 0f, 38f, 28f, look = look('C', 0.66f))))
        // noch breiter: zwei Akkorde nebeneinander
        assertNull(PhotoMarks.chordOf(OcrText("GF", 1105f, 705f, 1223f, 736f, look = look('G', 0f))))
        assertEquals(listOf("G", "F"), PhotoMarks.parted(OcrText("GF", 1105f, 705f, 1223f, 736f)).map { it.text })
        assertEquals(1, PhotoMarks.parted(OcrText("BD", 934f, 531f, 975f, 547f)).size)
        assertEquals("Bb", PhotoMarks.chordOf(OcrText("Ba", 313f, 911f, 333f, 926f, look = look('B', 0.99f))))
        assertNull(PhotoMarks.chordOf(word("B»", look('B', 0.1f)))) // im Bild steht keins
        assertNull(PhotoMarks.chordOf(word("B»", null)))
        assertNull(PhotoMarks.chordOf(word("LA", look('E', 0.9f))))
        assertEquals("B7", PhotoMarks.chordOf(word("B7", look('B', 0.9f)))) // darüber entscheiden erst die Noten mit
    }

    /** Gewölbte Seite: Die Akkordzeile entfernt sich nach rechts von den Notenlinien. */
    @Test fun schraege_akkordzeile() {
        val line = PhotoMarks.slant(listOf(553f to 4.5f, 883f to 5.4f, 1117f to 6.4f, 1210f to 6.4f), 12f)!!
        assertEquals(3.5f, line(230f), 0.4f)
        assertNull(PhotoMarks.slant(listOf(100f to 3f, 500f to 5.5f, 900f to 3f), 12f)) // ein Ausreißer ist keine Schräge
        assertNull(PhotoMarks.slant(listOf(100f to 3f, 900f to 4f), 12f))
    }

    @Test fun bild_und_noten_entscheiden_ueber_das_b_vorzeichen() {
        fun bar(fifths: Int, vararg p: Pitch) = Measure(4, 4, fifths, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(1, 1, 1, 0, NoteType.WHOLE, 0, p.map { Note(it) })))
        val flat = bar(0, Pitch(6, 2, -1), Pitch(1, 3, 0), Pitch(3, 3, 0)) // B♭ D F
        val plain = bar(0, Pitch(6, 2, 0), Pitch(3, 3, 1), Pitch(5, 3, 0)) // B D♯ A
        val none = bar(0, Pitch(0, 3, 0), Pitch(4, 3, 0))
        fun check(read: String, k: ChordLook?, m: Measure) = PhotoMarks.checked(read, k, m, 0, 96.t)
        assertEquals("Bb", check("B", look('B', 0.95f), none)) // klar im Bild
        assertEquals("Bb", check("B", null, flat)) // B♭ im Bass, kein B: kann kein B-Dur sein
        assertEquals("Bb7", check("B7", look('B', 0.2f), flat))
        assertEquals("B7", check("B7", look('B', 0.6f), plain)) // Noten sprechen dagegen
        assertEquals("B", check("B", look('B', 0.3f), none))
        assertEquals("B7", check("B7", look('B', 0.94f), plain)); assertEquals("Bb7", check("B7", look('B', 0.99f), plain))
        assertEquals("Dm", check("Dm", look('B', 0.98f), none)) // Buchstabe passt nicht zum Gelesenen: Das Bild zählt nicht
        assertEquals("Bb", check("B", look('B', 0.7f), none))
        assertEquals("C", check("C", look('C', 0.95f), none)) // C♭ gibt es so gut wie nie: „C/A“ sieht schnell danach aus
        assertEquals("Bb", check("B", null, bar(-1, Pitch(0, 3, 0)))) // F-Dur: wie bisher nach der Tonart
        assertEquals("Bdim", check("Bdim", look('B', 0.02f), bar(-1, Pitch(6, 2, 0), Pitch(1, 3, 0)))) // auch in F-Dur, wenn B klingt
        assertEquals("Gm/Bb", check("Gm/B", look('G', 0.05f, bass = look('B', 0.95f)), none))
        assertEquals("Gm/Bb", check("Gm/B", look('G', 0.05f), flat))
        assertEquals("Em/B", check("Em/B", look('E', 0.02f, bass = look('B', 0.02f)), plain))
        assertEquals("H7", check("H7", look('H', 0f), plain))
        assertEquals("C#m", check("C#m", look('C', 0f, 0.98f), none))
    }

    /** Auf unscharfen Fotos verschmilzt „E♭“ zu „B“. */
    @Test fun es_als_b_gelesen() {
        val es = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(1, 1, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(2, 3, -1)), Note(Pitch(4, 3, 0)), Note(Pitch(6, 3, -1))))))
        assertEquals("Eb7", PhotoMarks.checked("B7", look('E', 0.7f), es, 0, 96.t))
        // die Quinte B♭ klingt hier länger als der Grundton
        val melody = Measure(4, 4, -1, listOf(Clef.TREBLE, Clef.BASS), es.chords + Chord(2, 0, 0, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(6, 4, -1)))))
        assertEquals("Eb", PhotoMarks.checked("B", look('E', 0.999f), melody, 0, 96.t))
        val b = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(1, 1, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(6, 2, 0)), Note(Pitch(3, 3, 1))))))
        assertEquals("B7", PhotoMarks.checked("B7", look('E', 0.7f), b, 0, 96.t))
        // „F“ und „D“ statt „E♭“: nur mit klarem ♭ im Bild und passenden Noten
        assertEquals("Eb", PhotoMarks.checked("F", look('E', 0.999f), es, 0, 96.t))
        assertEquals("F", PhotoMarks.checked("F", look('E', 0.6f), es, 0, 96.t))
        assertEquals("Dm", PhotoMarks.checked("Dm", ChordLook('B', 0.954f, 0.976f, 0f), es, 0, 96.t))
        val f = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(1, 1, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(3, 3, 0)), Note(Pitch(5, 3, 0)), Note(Pitch(0, 4, 0))))))
        assertEquals("F", PhotoMarks.checked("F", look('E', 0.999f), f, 0, 96.t))
        assertEquals("F", PhotoMarks.checked("F", look('H', 0.999f), es, 0, 96.t))
    }

    /** Gideon zu „Stay Together“ (27.12.): „C(sus4)“ blieb als Zeichnung stehen. Lesungen vom Pixel und übliche Schreibweisen anderer Verlage. */
    @Test fun schreibweisen_der_verlage() {
        assertEquals("", listOf(
            "C(SUS4)" to "Csus4", "F(SUs2)" to "Fsus2", "GSUS4)" to "Gsus4", "C(SLS2)" to "Csus2", "GSUs2)/B" to "Gsus2/B", "A(Sus4)" to "Asus4", "Dsus" to "Dsus", "G7sus" to "G7sus4",
            "A-7" to "Am7", "Ami7" to "Am7", "AMI" to "Am", "Dmin7" to "Dmin7", "CM7" to "Cmaj7", "CMA7" to "Cmaj7", "Cma7" to "Cmaj7", "Cj7" to "Cmaj7", "CΔ" to "Cmaj7", "B♭Δ7" to "Bbmaj7", "CMAJ7" to "Cmaj7",
            "C7(♭9)" to "C7b9", "C7(b9)" to "C7b9", "E7(#9)" to "E7#9", "Dm7(b5)" to "Dm7b5", "Dm7-5" to "Dm7b5", "Bø7" to "Bø7", "Bº7" to "B°7", "Bo7" to "Bdim7", "BDIM" to "Bdim",
            "C(ADD9)" to "Cadd9", "C6/9" to "C69", "C6/9/G" to "C69/G", "Am(maj7)" to "Ammaj7", "C+" to "C+", "C7+5" to "C7#5", "G9(13)" to null, "F#m7/C#" to "F#m7/C#", "C(7)" to "C7", "H7" to "H7",
            "A7(69)" to "A7b9", "Bm7(65)" to "Bm7b5", "D7(*9)" to "D7#9", "DT(89)," to "D7#9", "FA7" to "Fmaj7", "CW?" to "Cmaj7", "Gma?" to "Gmaj7", "C(adda)" to "Cadd9", "Co/4" to "C69", "EG/a" to null, "DSUSA" to "Dsus4", "Amz" to "Am7",
            "Demo" to null, "Go" to null, "Do" to null, "Hey" to null, "Am." to "Am", "Fine" to null, "Band" to null, "A" to "A", "Das" to null, "Ach" to null, "Er" to null, "C7alt" to null,
        ).filter { PhotoMarks.chordOf(it.first) != it.second }.joinToString { "${it.first}: ${PhotoMarks.chordOf(it.first)} statt ${it.second}" })
        for (s in listOf("Csus4", "Fsus2", "Gsus2/B", "Am7", "Cmaj7", "C7b9", "Dm7b5", "Bø7", "Cadd9", "C69", "Ammaj7", "C7#5", "G7sus4")) assertTrue(s, Accompaniment.parse(s) != null)
        assertEquals(setOf(0, 3, 7, 11), Accompaniment.parse("Ammaj7")!!.tones)
        assertEquals("C7", ChordText.start("C7alt")); assertNull(ChordText.start("Demo")); assertNull(ChordText.start("Cha"))
        assertEquals(listOf("Gsus4)", "G"), PhotoMarks.parted(OcrText("Gsus4)G", 1304f, 1228f, 1449f, 1260f)).map { it.text })
        assertEquals(1, PhotoMarks.parted(OcrText("GSUs2)/B", 1461f, 1228f, 1586f, 1260f)).size)
        assertEquals(listOf("G(SUS4)", "G"), PhotoMarks.joined(listOf(OcrText("G(SUS", 994f, 280f, 1071f, 311f), OcrText("4)", 1073f, 280f, 1093f, 308f), OcrText("G", 1354f, 287f, 1379f, 315f))).map { it.text })
        assertEquals(WordKind.TEMPO, WordKind.of("Slower")); assertEquals(WordKind.REHEARSAL, WordKind.of("Refrain")); assertEquals(WordKind.REHEARSAL, WordKind.of("Verse 2"))
    }

    /** Ein „H“ im Bild oder im Text ließ die ganze Erkennung abbrechen (gefunden vor 0.1.12). */
    @Test fun jeder_buchstabe_im_bild_und_im_text() {
        val c = Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), listOf(Chord(1, 1, 1, 0, NoteType.WHOLE, 0, listOf(Note(Pitch(0, 3, 0)), Note(Pitch(2, 3, 0)), Note(Pitch(4, 3, 0))))))
        for (read in 'A'..'H') for (seen in 'A'..'H') for (bass in 'A'..'H') for (kind in listOf("", "m", "dim", "7")) for (sign in listOf("", "b", "#")) for ((flat, sharp) in listOf(0f to 0f, 0.95f to 0f, 0f to 0.95f, 0.5f to 0.5f)) {
            val k = look(seen, flat, sharp, look(seen, flat, sharp))
            for (text in listOf("$read$sign$kind", "$read$sign$kind/$bass")) assertTrue(PhotoMarks.checked(text, k, c, 0, 96.t).isNotEmpty())
        }
    }

    /** Achtel im Abstand von 2,5 Linienabständen: Breite Akkorde treffen nur, wenn die App merkt, ob sie mittig oder linksbündig stehen. */
    @Test fun breite_akkorde_mittig_oder_linksbuendig() {
        val eighths = (0 until 8).map { i -> Chord(i + 1L, 0, 1, i * 12.t, NoteType.EIGHTH, 0, listOf(Note(Pitch(0, 5, 0), imgX = 100f + 25 * i, imgY = 120f))) }
        val s = Score("T", 100, listOf(Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), eighths)))
        val want = listOf(ChordSymbol(0, 12.t, "Am/G"), ChordSymbol(0, 48.t, "Em/B"), ChordSymbol(0, 84.t, "Dm/C"))
        fun at(c: ChordSymbol) = 100f + 25 * (c.tick / 12.t)
        assertEquals(want, PhotoMarks.place(s, want.map { t(it.text, at(it) - 20, 75f) }, emptyList(), sys).chordSymbols)
        assertEquals(want, PhotoMarks.place(s, want.map { t(it.text, at(it) - 5, 75f) }, emptyList(), sys).chordSymbols)
    }

    @Test fun text_wird_den_takten_zugeordnet() {
        val texts = listOf(
            t("C", 96f, 75f), t("G7", 298f, 75f),            // Akkorde über dem System
            t("9B", 30f, 80f),                                // Formteil links vom ersten Ton, mit Taktzahl gelesen
            t("sim.", 198f, 165f),                            // zwischen den Systemen
            t("una corda", 296f, 255f),                       // unter dem Bass-System
            t("4", 100f, 88f),                                // Fingersatz
            t("♩ = 120", 60f, 60f),                           // Tempoangabe – liest der Kopf
            OcrText("Andante", 96f, 62f, 170f, 74f),          // Tempowort
            t("Fine", 430f, 80f),
        )
        val pins = listOf(PhotoHairpin(95f, 260f, 170f, true, 0))
        val s = PhotoMarks.place(score(), texts, pins, sys)
        assertEquals(listOf(ChordSymbol(0, 0, "C"), ChordSymbol(1, 0, "G7")), s.chordSymbols)
        assertEquals(
            listOf(0 to WordKind.REHEARSAL, 0 to WordKind.TEMPO, 0 to WordKind.SIM, 1 to WordKind.UNA_CORDA, 1 to WordKind.FINE),
            s.words.map { it.measure to it.kind }.sortedBy { it.first },
        )
        assertEquals(1, s.words.first { it.kind == WordKind.UNA_CORDA }.staff)
        assertEquals(120, s.tempo) // die gedruckte Zahl gilt vor dem Wort
        assertEquals(80, PhotoMarks.place(score(), texts.filter { '=' !in it.text }, pins, sys).tempo) // Andante ohne Zahl
        assertEquals(94, PhotoMarks.place(score(), listOf(t("♩ = ca. 94", 60f, 60f)), emptyList(), sys).tempo)
        assertEquals(listOf(Hairpin(0, 0, 0, 96.t, true)), s.hairpins)
        assertEquals(100, PhotoMarks.place(score(), texts, pins, sys, hasSheetTempo = true).tempo)
        // F-Dur: „B“ ohne ♭ gelesen ist der B♭-Akkord; „Bb“ bleibt, in C-Dur bleibt „B“
        val f = score().let { sc -> sc.copy(measures = sc.measures.map { it.copy(fifths = -1) }) }
        assertEquals(listOf("Bb", "Bbm"), PhotoMarks.place(f, listOf(t("B", 96f, 75f), t("Bbm", 298f, 75f)), emptyList(), sys).chordSymbols.map { it.text })
        assertEquals("H", PhotoMarks.place(f, listOf(t("H", 96f, 75f)), emptyList(), sys).chordSymbols.single().text)
        assertEquals("B", PhotoMarks.place(score(), listOf(t("B", 96f, 75f)), emptyList(), sys).chordSymbols.single().text)
    }

    /** Liederbuch: Liedtext unter einem einzelnen System ist Druck – samt der Silben, die niemand gelesen hat. */
    @Test fun liedtext_ist_druck() {
        val g = listOf(SystemGeom(100f, 140f, 100f, 140f, 50f, 900f, 10f), SystemGeom(300f, 340f, 300f, 340f, 50f, 900f, 10f))
        fun w(t: String, x: Float, y: Float) = OcrText(t, x, y, x + 40f, y + 14f)
        val words = listOf(w("Sing", 100f, 160f), w("me", 200f, 160f), w("old", 400f, 161f), w("Come", 100f, 180f), w("my", 200f, 180f), w("days", 500f, 360f))
        val rows = PhotoMarks.lyricRows(words, g)
        assertEquals(listOf(2, 2), rows.map { it.second.size })
        assertTrue(PhotoMarks.printBoxes(words, g).any { 320f in it[0]..it[2] && 167f in it[1]..it[3] })
        assertTrue(PhotoMarks.lyricRows(words.take(3), g).isEmpty()) // zu wenig: kann Handschrift sein
        val piano = g.map { it.copy(top1 = it.top0 + 90f, bot1 = it.bot0 + 90f) }
        assertTrue(PhotoMarks.lyricRows(words, piano).isEmpty())
    }

    /** Wald-Polka: „A“, „B“, „D“, „E“ im Rahmen sind Formteile, keine Akkorde – auch wenn ein ♭ dazugeraten wurde */
    @Test fun formteile_sind_keine_akkorde() {
        val long = score().let { it.copy(measures = List(52) { i -> it.measures[i % 2] }) }
        val read = listOf(Triple(2, 0, "Ab"), Triple(2, 24.t, "Ab"), Triple(10, 90.t, "Bb"), Triple(11, 0, "Bb"), Triple(30, 0, "Db"), Triple(36, 24.t, "Eb"))
        assertEquals(listOf(2 to "A", 11 to "B", 30 to "D", 36 to "E"), PhotoMarks.sectionLetters(read, emptyList(), long))
        val c = WordMark(20, 0, 0, "C", WordKind.REHEARSAL)
        assertEquals(4, PhotoMarks.sectionLetters(read, listOf(c), long)?.size)
        // ein verlesenes Zeichen daneben ändert nichts (B-Flöte 1: ein Bogen als „H“)
        assertEquals(4, PhotoMarks.sectionLetters(read + Triple(16, 0, "H"), listOf(c), long)?.size)
        // Lyra: Formteil C ist eine einzige Mehrtaktpause
        assertEquals(4, PhotoMarks.sectionLetters(listOf(Triple(2, 0, "Ab"), Triple(11, 0, "B"), Triple(20, 0, "C"), Triple(22, 0, "Db")), emptyList(), long)?.size)
        assertEquals(2, PhotoMarks.sectionLetters(listOf(Triple(2, 0, "Ab"), Triple(11, 0, "Bb")), listOf(WordMark(22, 0, 0, "D", WordKind.REHEARSAL), WordMark(22, 0, 0, "C", WordKind.REHEARSAL), WordMark(28, 0, 0, "E", WordKind.REHEARSAL)), long)?.size)
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(0, 0, "A"), Triple(2, 0, "B"), Triple(4, 0, "C"), Triple(20, 0, "D")), emptyList(), long))
        // Ces-Flöte 1: „P“ schon als Formteil gelesen, C übersehen
        val known = listOf(WordMark(8, 0, 0, "P", WordKind.REHEARSAL), WordMark(30, 0, 0, "D", WordKind.REHEARSAL))
        val abe = listOf(Triple(2, 0, "Ab"), Triple(11, 0, "Bb"), Triple(36, 0, "Eb"))
        assertEquals(3, PhotoMarks.sectionLetters(abe, known, long)?.size)
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(2, 0, "A"), Triple(11, 0, "E")), known, long))
        assertEquals(3, PhotoMarks.sectionLetters(listOf(Triple(2, 0, "A"), Triple(11, 0, "Bb"), Triple(36, 0, "Eb")), emptyList(), long)?.size)
        // echte Akkorde: Wiederholung, Zusätze, dicht beieinander, andere Reihenfolge
        assertNull(PhotoMarks.sectionLetters(read + Triple(40, 0, "A"), emptyList(), long))
        assertNull(PhotoMarks.sectionLetters(read + Triple(41, 0, "F7"), emptyList(), long))
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(0, 0, "A"), Triple(1, 0, "B"), Triple(2, 0, "C")), emptyList(), long))
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(0, 0, "C"), Triple(8, 0, "F"), Triple(16, 0, "G")), emptyList(), long))
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(0, 0, "A"), Triple(8, 0, "B")), emptyList(), long))
        // Partitur mit vielen Stimmen: schon zwei genügen, aber nur von A an
        val big = long.copy(ensemble = Ensemble(List(5) { PartLine(if (it == 0) 0 else it + 1, "") }))
        assertEquals(listOf(2 to "A", 11 to "B"), PhotoMarks.sectionLetters(listOf(Triple(2, 0, "Ab"), Triple(11, 0, "Bb")), emptyList(), big))
        assertNull(PhotoMarks.sectionLetters(listOf(Triple(0, 0, "B"), Triple(8, 0, "C")), emptyList(), big))
    }
}
