package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mehrstimmige Sätze: Zuordnung der Systeme, Klammern, transponierende Instrumente (Gideon 27.12.2026). */
class EnsembleTest {
    /** Ein System: Schlüssel („G“, „F“, „C3“, „G8“), Vorzeichen, Ton je Takt, läuft der Taktstrich zum nächsten System durch? */
    private class V(val clef: String, val fifths: Int, val note: String, val next: String? = null, val name: String = "Voice", val extra: String = "")

    private fun note(p: String, staff: Int = 0): String {
        val alter = if ('#' in p) "<alter>1</alter>" else if ('b' in p) "<alter>-1</alter>" else ""
        return "<note><pitch><step>${p[0]}</step>$alter<octave>${p.last()}</octave></pitch><duration>4</duration><voice>${staff.coerceAtLeast(1)}</voice><type>whole</type>${if (staff > 0) "<staff>$staff</staff>" else ""}</note>"
    }

    private fun clef(c: String, number: Int = 0) = if (c == "P") "<clef><sign>percussion</sign></clef>" else "<clef${if (number > 0) " number=\"$number\"" else ""}><sign>${c[0]}</sign><line>${if (c == "C3") 3 else if (c == "C4" || c == "F") 4 else 2}</line>" +
        (if (c == "G8") "<clef-octave-change>-1</clef-octave-change>" else "") + "</clef>"

    private fun xml(vararg parts: Any, groups: String? = null, bars: Int = 4): String = buildString {
        append("<score-partwise><part-list>")
        if (groups != null) append(groups) else parts.forEachIndexed { i, p -> append("<score-part id=\"P$i\"><part-name>${if (p is V) p.name else "Piano"}</part-name></score-part>") }
        append("</part-list>")
        parts.forEachIndexed { i, p ->
            append("<part id=\"P$i\">")
            repeat(bars) { b ->
                if (p is V) {
                    append("<measure number=\"${b + 1}\"${p.next?.let { " notescan-next=\"$it\"" } ?: ""}>")
                    if (b == 0) append("<attributes><divisions>1</divisions><key><fifths>${p.fifths}</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>${clef(p.clef)}${p.extra}</attributes>")
                    append(note(p.note)).append("</measure>")
                } else {
                    @Suppress("UNCHECKED_CAST") val (inner, next) = p as Pair<String?, String?>
                    append("<measure number=\"${b + 1}\"${inner?.let { " notescan-inner=\"$it\"" } ?: ""}${next?.let { " notescan-next=\"$it\"" } ?: ""}>")
                    if (b == 0) append("<attributes><divisions>1</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><staves>2</staves>${clef("G", 1)}${clef("F", 2)}</attributes>")
                    append(note("G4", 1)).append("<backup><duration>4</duration></backup>").append(note("C3", 2)).append("</measure>")
                }
            }
            append("</part>")
        }
        append("</score-partwise>")
    }

    private fun parse(s: String) = MusicXml.parse(s.byteInputStream())
    private fun Score.first(staff: Int) = measures[0].chords.first { it.staff == staff }.notes[0].pitch

    @Test fun drei_geigen_ohne_klavier() {
        val s = parse(xml(V("G", 1, "D5", "yes"), V("G", 1, "B4", "yes"), V("G", 1, "G4")))
        val e = s.ensemble!!
        assertEquals(listOf(0, 2, 3), s.rows)
        assertEquals(listOf(0, 2, 3), s.staves)
        assertEquals(listOf(PartGroup(0, 2, brace = false, bars = true)), e.groups)
        assertEquals(3, e.voices.size)
        assertNull(s.third)
        assertEquals("D5 B4 G4", listOf(0, 2, 3).joinToString(" ") { s.first(it).let { p -> "CDEFGAB"[p.step].toString() + p.octave } })
        assertEquals(setOf(3), s.bassStaves)
    }

    @Test fun blaesersatz_transponiert_nach_den_vorzeichen() {
        // Trompete, Altsax, Tenorsax, Posaune: alle spielen klingend C
        val s = parse(xml(V("G", 2, "D5", "yes"), V("G", 3, "A4", "yes"), V("G", 2, "D5", "yes"), V("F", 0, "C3")))
        assertEquals(0, s.measures[0].fifths)
        assertEquals(listOf(72, 60, 72, 48), s.rows.map { s.first(it).midi })
        assertEquals(listOf(2, 3, 2, 0), s.rows.map { s.key(it, s.measures[0]) })
        // Im Notenbild steht, was auf dem Blatt steht
        assertEquals(listOf(74, 69, 74, 48), s.rows.map { s.written.first(it).midi })
        // Namen verfeinern: Das Tenorsaxophon klingt noch eine Oktave tiefer
        val sys = (0..3).map { SystemGeom(100f + 100 * it, 140f + 100 * it, 100f + 100 * it, 140f + 100 * it, 200f, 900f, 10f) }
        val named = PartNames.place(s, listOf("Trompete", "Altsax", "Tenor Sax", "Trombone").mapIndexed { i, t -> OcrText(t, 60f, 110f + 100 * i, 180f, 130f + 100 * i) }, sys)
        assertEquals(listOf("Trompete", "Altsax", "Tenor Sax", "Trombone"), named.ensemble!!.lines.map { it.name })
        assertEquals(listOf(72, 60, 60, 48), named.rows.map { named.first(it).midi })
        assertEquals(listOf(74, 69, 74, 48), named.rows.map { named.written.first(it).midi })
        assertEquals(listOf(Instrument.TRUMPET, Instrument.ALTOSAX, Instrument.ALTOSAX, Instrument.TROMBONE), PartNames.sounds(named.ensemble!!).values.toList())
    }

    @Test fun ein_einzelnes_vorzeichen_unterschied_ist_kein_horn() {
        val s = parse(xml(V("G", 1, "D5", "yes"), V("G", 0, "B4", "yes"), V("G", 1, "G4")))
        assertTrue(s.ensemble!!.lines.all { it.shift == null })
    }

    @Test fun streicher_mit_cembalo() {
        val s = parse(xml(V("G", 0, "E5", "no"), V("G", 0, "B4", "yes"), V("C3", 0, "G4", "yes"), V("F", 0, "E3", "yes"), V("F", 0, "E2", "no"), "yes" to null))
        val e = s.ensemble!!
        assertEquals(listOf(2, 3, 4, 5, 6, 0, 1), s.rows)
        assertEquals(listOf(PartGroup(1, 4, brace = false, bars = true), PartGroup(5, 6, brace = true, bars = true)), e.groups)
        assertEquals(Clef.ALTO, s.measures[0].clefs[4])
        assertEquals(5, e.voices.size)
    }

    @Test fun klavier_mit_einer_stimme_bleibt_wie_bisher() {
        for (inner in listOf("yes", null)) {
            val s = parse(xml(V("G", 0, "E5", inner?.let { "no" }), inner to null))
            assertNull(s.ensemble)
            assertEquals(Third.MELODY, s.third)
            assertEquals(listOf(2, 0, 1), s.rows)
        }
        val organ = parse(xml("yes" to "no", V("F", 0, "C2")))
        assertNull(organ.ensemble)
        assertEquals(Third.PEDAL, organ.third)
        assertNull(parse(xml("yes" to null)).ensemble)
    }

    @Test fun chor_ohne_klavier_hat_keine_haende() {
        val s = parse(xml(V("G", 0, "E5", "no"), V("G", 0, "C5", "no"), V("G8", 0, "G3", "no"), V("F", 0, "C3")))
        assertEquals(4, s.ensemble!!.voices.size)
        assertTrue(s.ensemble!!.groups.isEmpty())
        assertEquals(Clef.TREBLE_8, s.measures[0].clefs[3])
    }

    @Test fun datei_mit_gruppe_namen_und_transposition() {
        val groups = "<part-group type=\"start\" number=\"1\"><group-symbol>bracket</group-symbol><group-barline>yes</group-barline></part-group>" +
            "<score-part id=\"P0\"><part-name>Clarinet in Bb</part-name></score-part><score-part id=\"P1\"><part-name>Cello</part-name></score-part><part-group type=\"stop\" number=\"1\"/>"
        val t = "<transpose><diatonic>-1</diatonic><chromatic>-2</chromatic></transpose>"
        val s = parse(xml(V("G", 2, "D5", extra = t), V("F", 0, "C3"), groups = groups))
        assertEquals(listOf("Clarinet in Bb", "Cello"), s.ensemble!!.lines.map { it.name })
        assertEquals(72, s.first(0).midi)
        assertEquals(0, s.measures[0].fifths)
        // hin und zurück: MusicXML und Speicherformat
        val again = parse(MusicXmlWriter.write(s))
        assertEquals(s.ensemble, again.ensemble)
        assertEquals(s.rows.map { s.first(it) }, again.rows.map { again.first(it) })
        assertTrue("<fifths>2</fifths>" in MusicXmlWriter.write(s))
        val json = ScoreJson.read(ScoreJson.write(s))
        assertEquals(s.ensemble, json.ensemble)
        assertEquals(s.measures, json.measures)
    }

    @Test fun tenorsax_hin_und_zurueck_mit_oktave() {
        val s = parse(xml(V("G", 2, "D5", extra = "<transpose><diatonic>-1</diatonic><chromatic>-2</chromatic><octave-change>-1</octave-change></transpose>")))
        assertEquals(Shift(-14, -8), s.ensemble!!.lines[0].shift)
        assertEquals(60, s.first(0).midi)
        assertEquals(s.ensemble, parse(MusicXmlWriter.write(s)).ensemble)
    }

    @Test fun umrechnung_trifft_jeden_ton() {
        for (shift in listOf(Shift(-2, -1), Shift(-9, -5), Shift(-14, -8), Shift(-7, -4), Shift(-3, -2), Shift(-12, -7))) for (key in -7..7) for (midi in 50..80) {
            val p = Pitch.fromMidi(midi, key < 0)
            val w = shift.written(p, key)
            assertEquals(p.midi - shift.chromatic, w.midi)
            assertEquals(p, shift.sounding(w, key))
            assertTrue(shift.key(key) in -7..7)
        }
        assertEquals(listOf(2, 3, 2, 1, 0), listOf(Shift(-2, -1), Shift(-9, -5), Shift(-14, -8), Shift(-7, -4), Shift(-12, -7)).map { it.fifths })
        // Leitereigene Töne bleiben leitereigen
        for (key in -7..7) for (step in 0..6) {
            val w = Shift(-9, -5).written(Pitch(step, 4, keyAlter(key, step)), key)
            assertEquals(keyAlter(Shift(-9, -5).key(key), w.step), w.alter)
        }
    }

    @Test fun korrigieren_im_notierten_system() {
        val s = parse(xml(V("G", 2, "D5", "yes"), V("G", 3, "A4", "yes"), V("G", 2, "D5", "yes"), V("F", 0, "C3")))
        // notiert F im Violinschlüssel (2 ♯ → Fis) klingt auf der B-Trompete e
        val (ns, sel) = ScoreEdit.insertAt(s, 0, 0, 0, 5 * 7 + 3)
        val n = ns.chordById(sel!!.first)!!.second.notes[sel.second].pitch
        assertEquals(76, n.midi)
        assertEquals(78, ns.written.chordById(sel.first)!!.second.notes[sel.second].pitch.midi)
        // Auflösungszeichen im Notenbild: notiertes f klingt es
        assertEquals(75, ScoreEdit.setAlter(ns, sel.first, sel.second, 0).chordById(sel.first)!!.second.notes[sel.second].pitch.midi)
    }

    /** Spielmannszug: Ces-Flöten in E, Es-Hörner in C, Pauken in Es, Schlagzeug ohne Vorzeichen – alles klingt in Es-Dur */
    @Test fun schlagzeug_ohne_vorzeichen_stoert_die_tonart_nicht() {
        val s = parse(xml(V("G", 4, "B4", "yes"), V("G", 0, "G4", "yes"), V("F", -3, "Bb2", "yes"), V("P", 0, "C5")))
        val sys = (0..3).map { SystemGeom(100f + 100 * it, 140f + 100 * it, 100f + 100 * it, 140f + 100 * it, 200f, 900f, 10f) }
        val named = PartNames.place(s, listOf("Cb Flutes", "Eb Horn", "Pauken", "Snare Drum").mapIndexed { i, t -> OcrText(t, 60f, 110f + 100 * i, 180f, 130f + 100 * i) }, sys)
        for (x in listOf(s, named)) {
            assertEquals(-3, x.measures[0].fifths)
            assertEquals(null, x.ensemble!!.lines[3].shift)
            assertEquals(30 + 5, x.first(x.rows[3]).diatonic)
            assertEquals(listOf(4, 0, -3), x.rows.take(3).map { x.key(it, x.measures[0]) })
            assertEquals(listOf(70, 58, 46), x.rows.take(3).map { x.first(it).midi })
            assertEquals(listOf(71, 67, 46), x.rows.take(3).map { x.written.first(it).midi })
        }
    }

    @Test fun namen() {
        val want = mapOf("Trompete in B" to Instrument.TRUMPET, "Altsaxophon" to Instrument.ALTOSAX, "Violino principale" to Instrument.VIOLIN, "Violini I, II" to Instrument.VIOLIN,
            "Viole" to Instrument.CELLO, "Violoncelli" to Instrument.CELLO, "Contrabbassi" to Instrument.DOUBLEBASS, "Cembalo" to Instrument.HARPSICHORD, "Tenor" to Instrument.CHOIR,
            "Bass" to Instrument.CHOIR, "Klarinette" to Instrument.CLARINET, "Horn in F" to Instrument.HORN, "Posaune" to Instrument.TROMBONE, "Tuba" to Instrument.TUBA, "Tenorhorn" to Instrument.TUBA, "Gitarre" to Instrument.STEEL, "Kontrabass" to Instrument.DOUBLEBASS,
            "Violoncello" to Instrument.CELLO, "Flauto" to Instrument.FLUTE, "Tenor Sax" to Instrument.ALTOSAX)
        for ((n, i) in want) assertEquals(n, i, PartNames.known(n)?.sound)
        assertNull(PartNames.known("Voice"))
        assertNull(PartNames.known("Trumpet in C")!!.shift)
        assertEquals(-14, PartNames.known("Tenor Sax")!!.shift!!.chromatic)
    }

    @Test fun verlesene_namen() {
        val want = mapOf("Altax" to "Altsax", "Tenor Sar" to "Tenor Sax", "Tenor" to "Tenor", "Tenor Sax" to "Tenor Sax", "Violini I.e II." to "Violini I e II", "Violini Le II." to "Violini I e II", "Violimi I.e II." to "Violini I e II",
            "Trompele in B" to "Trompete in B", "Viole" to "Viole", "Violoncclli" to "Violoncelli", "Contrabbassl" to "Contrabbassl", "Violine 2" to "Violine 2", "Violino principalo" to "Violino principale",
            "Violiai Le li" to "Violini I e II", "Vialiai I e II" to "Violini I e II", "Costrabbasi" to "Contrabbassi", "Bass" to "Bass", "Allegro" to "Allegro", "Strophe" to "Strophe", "Horn in F" to "Horn in F")
        for ((n, w) in want) assertEquals(w, PartNames.spelled(n))
    }

    @Test fun lautstaerke_vom_foto_nur_wenn_die_stimmen_sich_einig_sind() {
        fun d(t: String) = "</attributes><direction><direction-type><dynamics><$t/></dynamics></direction-type></direction><attributes>"
        fun v(join: String?, dyn: String) = V("G", 0, "D5", join, extra = if (dyn.isEmpty()) "" else d(dyn))
        fun marks(vararg t: String) = parse(xml(*t.mapIndexed { i, x -> v(if (i < t.size - 1) "yes" else null, x) }.toTypedArray())).dynamics.map { it.text }
        assertEquals(emptyList<String>(), marks("f", "", ""))
        assertEquals(emptyList<String>(), marks("p", "p", "f", "p"))
        assertEquals(listOf("f"), marks("", "f", "f", ""))
        assertEquals(listOf("p"), marks("p", "p", "p"))
        // Partitur: zwei übereinstimmende Stimmen genügen, eine einzelne oder ein Gleichstand nicht
        assertEquals(listOf("mf"), marks("mf", "", "pp", "mf", "", "", "", "", ""))
        assertEquals(emptyList<String>(), marks("", "", "p", "", "", "", "", "", ""))
        assertEquals(emptyList<String>(), marks("p", "p", "f", "f", "", "", "", "", ""))
    }

    @Test fun erfundene_pause_am_taktanfang() {
        // zweite Stimme: „(f)“ als Viertelpause gelesen → fünf Viertel im Vierertakt
        val s = parse(xml(V("G", 0, "D5", "yes"), V("G", 0, "B4", "yes"), V("G", 0, "G4"))
            .replaceFirst("<part id=\"P1\">", "<part id=\"P1\"><!-- -->").let { x ->
                val at = x.indexOf("<note>", x.indexOf("<part id=\"P1\">"))
                x.substring(0, at) + "<note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>" + x.substring(at)
            })
        val m = s.measures[0]
        assertEquals(4, m.beats)
        assertEquals(listOf(0, 0, 0), m.chords.map { it.start })
        assertTrue(m.chords.none { it.isRest })
        assertTrue(s.rows.all { m.imbalance(it) == 0 })
    }

    @Test fun cembalo_klingt_als_cembalo() {
        val e = Ensemble(listOf(PartLine(2, "Violino"), PartLine(3, "Viole"), PartLine(0, "Cembalo"), PartLine(1)))
        val p = PartNames.preset(e, Sounds())
        assertEquals(listOf(Instrument.HARPSICHORD, Instrument.HARPSICHORD), listOf(p.right, p.left))
        assertEquals(mapOf(2 to Instrument.VIOLIN, 3 to Instrument.CELLO), p.parts)
        // eigene Wahl bleibt
        assertEquals(Instrument.PIANO, PartNames.preset(e, p.copy(right = Instrument.PIANO)).right)
    }

    @Test fun akkorde_unter_der_untersten_stimme() {
        val at = listOf(100f, 200f, 300f)
        val s = parse(xml(V("G", 1, "D5", "yes"), V("G", 1, "B4", "yes"), V("G", 1, "G4")))
        val rows = listOf(0, 2, 3)
        val photo = s.copy(measures = s.measures.mapIndexed { mi, m -> m.copy(chords = m.chords.map { c -> c.copy(notes = c.notes.map { it.copy(imgX = 100f + 100 * mi, imgY = at[rows.indexOf(c.staff)]) }) }) })
        val systems = at.map { SystemGeom(it - 20, it + 20, it - 20, it + 20, 50f, 480f, 10f) }
        fun t(x: String, cx: Float) = OcrText(x, cx - 8, 355f, cx + 8, 370f)
        val out = PhotoMarks.place(photo, listOf(t("D7", 105f), t("G", 200f), t("D7", 305f), t("G", 400f)), emptyList(), systems)
        assertEquals("D7 G D7 G", out.chordSymbols.sortedBy { it.measure }.joinToString(" ") { it.text })
        assertEquals(listOf(0, 1, 2, 3), out.chordSymbols.map { it.measure }.sorted())
    }

    @Test fun ohne_transposition_ist_notiert_gleich_klingend() {
        val s = parse(xml(V("G", 1, "D5", "yes"), V("G", 1, "B4", "yes"), V("G", 1, "G4")))
        assertSame(s, s.written)
        assertNotNull(s.foundChords)
    }

    @Test fun stimmungAusDemNamen() {
        fun s(n: String) = PartNames.known(n)?.shift?.let { it.chromatic to it.diatonic }
        for ((n, want) in listOf(
            "B-Trompete 1" to (-2 to -1), "B♭ Trompete 1+2" to (-2 to -1), "B> Trompete 1" to (-2 to -1), "Trompete" to (-2 to -1), "Trompete in C" to null, "Trumpet in D" to (2 to 1),
            "Trompete in Es" to (3 to 2), "Es-Horn" to (-9 to -5), "E♭ Horn 1" to (-9 to -5), "Eb Horn 1" to (-9 to -5), "E Horn 1" to (-9 to -5), "Horn in Es" to (-9 to -5), "Horn in E" to (-8 to -5),
            "Horn in F" to (-7 to -4), "Horn" to (-7 to -4), "F-Horn" to (-7 to -4), "Ces-Flöte 1" to (-1 to 0), "C-Flöte 1" to null, "B-Flöte 2" to (-2 to -1), "Flöte" to null,
            "Clarinet in B♭" to (-2 to -1), "Clarinet in Bb" to (-2 to -1), "Klarinette in A" to (-3 to -2), "Es-Klarinette" to (3 to 2), "Clarinette en Si♭" to (-2 to -1), "Clarinetto in La" to (-3 to -2),
            "Corno in Fa" to (-7 to -4), "Altsax in Es" to (-9 to -5), "Tenorhorn in B" to (-14 to -8), "Tuba in Es" to (-21 to -12), "Violine" to null, "Bassklarinette in B" to (-14 to -8),
        )) assertEquals(n, want, s(n))
    }

    @Test fun stimmbezeichnungAlsGanzeZeile() {
        for (n in listOf("B-Trompete 1", "B♭ Trompete 1+2", "E♭ Horn 1", "Ces-Flöte 1", "Trumpet in B♭", "Violine II", "1. Posaune", "Altsaxophon", "Klarinette in A", "Horn in F")) assertTrue(n, PartNames.isPart(n))
        for (n in listOf("Trumpet Voluntary", "Sonate für Flöte und Klavier", "Wald-Polka", "Hornpipe", "Heinz Willems", "Concerto for Violin", "Piano", "(wie Hornstimme)", "Der Trompeter", "Orgel Toccata")) assertTrue(n, !PartNames.isPart(n))
    }

    @Test fun einzelstimmeKlingtTransponiert() {
        val c5 = Pitch(0, 5, 0)
        fun sheet(fifths: Int) = Score("Wald-Polka", 100, List(4) { Measure(2, 4, fifths, listOf(Clef.TREBLE), listOf(Chord(it + 1L, 0, 1, 0, NoteType.HALF, 0, listOf(Note(c5))))) })
        val g = SystemGeom(300f, 340f, 300f, 340f, 100f, 1000f, 10f)
        fun text(t: String) = OcrText(t, 100f, 200f, 300f, 220f)
        val trp = PartNames.place(sheet(-1), listOf(text("Wald-Polka"), text("B-Trompete 1")), listOf(g))
        assertEquals(-3, trp.measures[0].fifths)
        assertEquals(70, trp.measures[0].chords[0].notes[0].pitch.midi)
        assertEquals(-1, trp.key(0, trp.measures[0])); assertEquals(72, trp.written.measures[0].chords[0].notes[0].pitch.midi)
        // alle Stimmen desselben Stücks kommen auf dieselbe klingende Tonart
        assertEquals(-3, PartNames.place(sheet(0), listOf(text("E♭ Horn 1")), listOf(g)).measures[0].fifths)
        assertEquals(-3, PartNames.place(sheet(4), listOf(text("Ces-Flöte 1")), listOf(g)).measures[0].fifths)
        // Akkordsymbole gelten für die gedruckten Töne: nichts verschieben
        val lead = sheet(-1).copy(chordSymbols = listOf(ChordSymbol(0, 0, "F")))
        assertEquals(lead, PartNames.place(lead, listOf(text("Trompete in B")), listOf(g)))
        assertEquals(sheet(-1), PartNames.place(sheet(-1), listOf(text("Wald-Polka")), listOf(g)))
    }
}
