package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Akkordblatt und Liedtext: „Stille Nacht“ aus tools/make_lyrics_test.py. */
class ChordSheetTest {
    private fun load(n: String, title: String) = MusicXml.parse(javaClass.getResourceAsStream("/lyrics/$n.musicxml")!!, title)

    @Test fun drei_strophen() {
        val s = load("en", "Silent Night")
        assertEquals(setOf(1, 2, 3), s.lyrics.map { it.verse }.toSet())
        val t = ChordSheet.of(s).text("C major · 6/8")
        println(t)
        assertTrue(t.startsWith("Silent Night\nC major · 6/8\n\n[1]\nC"))
        assertTrue("[2]" in t && "[3]" in t)
        // jeder Akkord steht genau über seiner Silbe
        val lines = t.lines()
        val i = lines.indexOfFirst { "All is calm" in it }
        assertEquals("G", lines[i - 1].substring(lines[i].indexOf("All is calm")).substringBefore(' '))
        val pro = ChordSheet.of(s).chordPro()
        println(pro)
        assertTrue("{title: Silent Night}\n{key: C}\n{time: 6/8}" in pro)
        assertTrue("[C]Silent night, Holy night,\n[G]All is calm, [C]All is bright\n" in pro)
        assertTrue("[C]peace, [Am]" in pro)
    }

    @Test fun ohne_text_stehen_takte() {
        val s = load("en", "x").copy(lyrics = emptyList())
        val t = ChordSheet.of(s).text()
        assertTrue(t, "| C  | %     | G     | C |\n| F  | C     | F     | C |\n| G7 | C  Am | C  G7 | C |" in t)
        // Schalter „Mit Liedtext“ aus: dasselbe Blatt
        assertEquals(t, ChordSheet.of(load("en", "x"), lyrics = false).text())
        assertTrue("| C . . . . .  | . . . . . .  | G . . . . .  | C . . . . . |" in ChordSheet.of(s).chordPro())
    }

    /** Zeilen mit gleich vielen Takten sind gleich breit, Taktstriche stehen untereinander – auch mit Wiederholungszeichen mitten in der Zeile. */
    @Test fun taktstriche_untereinander() {
        val base = load("en", "x").copy(lyrics = emptyList())
        val s = base.copy(measures = base.measures.mapIndexed { i, m -> m.copy(repeatStart = i == 4, repeatEnd = i == 1 || i == 11) })
        for (t in listOf(base, s).flatMap { listOf(ChordSheet.of(it).text(), ChordSheet.of(it).chordPro()) }) {
            println(t)
            val rows = t.lines().filter { it.startsWith("|") }
            assertEquals(3, rows.size)
            assertEquals(1, rows.map { r -> r.indices.filter { r[it] == '|' } }.toSet().size)
        }
        val rows = ChordSheet.of(s).text().lines().filter { it.startsWith("|") }
        assertTrue(rows[0], Regex("%\\s+:\\|").containsMatchIn(rows[0]))
        assertTrue(rows[1], rows[1].startsWith("|: F"))
        assertTrue(rows[2], rows[2].endsWith(":|"))
    }

    /** Strophen in den ersten sechs Takten, danach eine gemeinsame Textzeile: Refrain einmal nach den Strophen. */
    @Test fun refrain_nur_einmal() {
        val s = load("en", "x").let { sc -> sc.copy(lyrics = sc.lyrics.filter { it.verse == 1 || it.measure < 6 }) }
        val t = ChordSheet.of(s).text()
        println(t)
        assertEquals(1, Regex("tender and mild").findAll(t).count())
        assertTrue(t.indexOf("[3]") < t.indexOf("Holy Infant"))
        assertTrue(t.indexOf("Mother and Child") < t.indexOf("[2]"))
    }

    /** Vorspiel ohne Text und lange Pause im Gesang erscheinen als Takte. */
    @Test fun vorspiel() {
        val s = load("en", "x").let { sc -> sc.copy(lyrics = sc.lyrics.filter { it.verse == 1 && it.measure >= 4 && it.measure !in 6..8 }) }
        val t = ChordSheet.of(s).text()
        println(t)
        assertTrue("| C | % | G  | C |\nF" in t)
        assertTrue("| F | C | G7 |" in t)
    }

    /** Braucht der Akkord mehr Platz als die Silbe, rückt der Text nach – nie stehen zwei Akkorde ineinander. */
    @Test fun platz_fuer_lange_akkorde() {
        val segs = listOf(ChordSheet.Seg("Cmaj7", "a", true), ChordSheet.Seg("F#m7", "ve"), ChordSheet.Seg("G", "Ma", true), ChordSheet.Seg(null, "ria"))
        val spots = ChordSheet.place(segs, 1f) { t, _ -> t.length.toFloat() }
        val c = spots.filter { it.chord }
        for ((a, b) in c.zipWithNext()) assertTrue(b.x >= a.x + a.text.length + 1)
        assertEquals("a  -  ve", spots.filter { !it.chord }.fold("") { r, x -> r.padEnd(x.x.toInt()) + x.text }.substring(0, 8))
    }

    @Test fun speichern_und_musicxml() {
        for (n in listOf("en", "de")) {
            val s = load(n, "x")
            assertEquals(s.lyrics, ScoreJson.read(ScoreJson.write(s)).lyrics)
            val back = MusicXml.parse(MusicXmlWriter.write(s).byteInputStream(), "x")
            assertEquals(s.lyrics.sortedBy { it.toString() }, back.lyrics.sortedBy { it.toString() })
            assertEquals(s.chordSymbols, back.chordSymbols)
        }
        assertTrue("[C]Stille Nacht, heilige Nacht!\n[G]Alles schläft, [C]einsam wacht\n[F]nur das traute hoch[C]heilige Paar." in ChordSheet.of(load("de", "x")).chordPro())
    }

    private fun words(s: Score) = ChordSheet.of(s).lines.filterIsInstance<ChordSheet.Line.Sung>().map { l ->
        l.segs.joinToString("") { it.text + if (it.inWord || it.text.isEmpty()) "" else " " }.trim()
    }

    /** Zeilen wie im Liederbuch: nach „schläft,“ geht es weiter, auch wenn das Komma als Punkt gelesen wurde. */
    @Test fun umbruch_nach_liedzeilen() {
        val lines = listOf(
            "Stille Nacht, heilige Nacht!", "Alles schläft, einsam wacht", "nur das traute hochheilige Paar.",
            "Holder Knabe im lockigen Haar,", "schlaf in himmlischer Ruh,", "schlaf in himmlischer Ruh.",
        )
        val s = load("de", "x")
        assertEquals(lines, words(s))
        val misread = s.copy(lyrics = s.lyrics.map { if (it.text == "schläft,") it.copy(text = "schläft.") else it })
        assertEquals(lines.map { it.replace("schläft,", "schläft.") }, words(misread))
        // ganz ohne Satzzeichen
        val bare = s.copy(lyrics = s.lyrics.map { it.copy(text = it.text.trimEnd(',', '.', '!')) })
        assertEquals(lines.map { it.replace(Regex("[,.!]"), "") }, words(bare))
        val en = words(load("en", "x"))
        println(en.joinToString("\n"))
        assertEquals(18, en.size)
        assertEquals(listOf("Silent night, Holy night,", "All is calm, All is bright", "Round yon Virgin Mother and Child,", "Holy Infant so tender and mild,", "Sleep in heavenly peace,", "Sleep in heavenly peace."), en.take(6))
        assertEquals("Shepherds quake at the sight,", en[7])
    }

    /** Chorsatz: Der Taktstrich läuft durch die Textzeile – kein „lalles“, kein „Kuh“ aus „|Ruh“; echtes „Ich“ bleibt. */
    @Test fun taktstrich_ist_kein_buchstabe() {
        val ls = 10f
        fun ch(id: Long, start: Int, x: Float) = Chord(id, 0, 1, start, NoteType.QUARTER, 0, listOf(Note(Pitch(0, 5, 0), imgX = x, imgY = 120f)))
        val ms = (0..1).map { m -> Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), (0..3).map { k -> ch(m * 4L + k + 1, k * 24, 100f + 100 * k + 400 * m) }) }
        val sys = listOf(SystemGeom(100f, 140f, 200f, 240f, 50f, 900f, ls))
        fun w(t: String, l: Float, r: Float) = OcrText(t, l, 162f, r, 177f)
        fun bar(x: Float) = OcrText(PhotoLyrics.BAR, x - 1, 160f, x + 1, 180f)
        val first = listOf(w("Ich", 85f, 112f), w("bin", 188f, 212f), w("nun", 288f, 312f), w("da", 390f, 410f), w("Ialles", 470f, 520f), w("schläft", 580f, 625f), w("Kuh", 668f, 715f), w("|", 455f, 460f))
        val strip = listOf(bar(473f), bar(670f), bar(457f), w("alles", 480f, 520f), w("Ruh", 680f, 715f))
        val l = PhotoLyrics.place(Score("x", 100, ms), first + strip, sys)
        assertEquals(listOf("Ich", "bin", "nun", "da", "Alles", "schläft", "Ruh").map { it.lowercase() }, l.map { it.text.lowercase() })
        // der Strich läuft durch das „s“: die erste Lesung ist die vollständige; „AI“ ist „Al“
        val more = listOf(w("AI", 85f, 112f), w("-", 140f, 150f), w("les", 188f, 212f), w("ist", 288f, 312f), w("da", 390f, 410f), w("schlaf", 480f, 525f), w("gut", 580f, 625f), w("SO", 680f, 715f)) +
            listOf(bar(482f), w("chlaf", 488f, 525f))
        assertEquals(listOf("Al", "les", "ist", "da", "schlaf", "gut", "so"), PhotoLyrics.place(Score("x", 100, ms), more, sys).map { it.text })
        // auch ohne zweite Lesung fällt der Strich weg
        assertEquals("alles", PhotoLyrics.place(Score("x", 100, ms), first + bar(473f) + bar(457f), sys)[4].text)
    }

    /** Text aus dem Foto: Silben kommen unter ihre Note, Strophennummer und Akkordzeile des nächsten Systems nicht dazu. */
    @Test fun text_aus_dem_foto() {
        val ls = 10f
        fun ch(id: Long, start: Int, x: Float, y: Float) = Chord(id, 0, 1, start, NoteType.QUARTER, 0, listOf(Note(Pitch(0, 5, 0), imgX = x, imgY = y)))
        val ms = (0..1).map { m -> Measure(4, 4, 0, listOf(Clef.TREBLE, Clef.BASS), (0..3).map { k -> ch(m * 4L + k + 1, k * 24, 100f + 100 * k, 120f + 250 * m) }) }
        val sys = (0..1).map { SystemGeom(100f + 250 * it, 140f + 250 * it, 100f + 250 * it, 140f + 250 * it, 50f, 500f, ls) }
        fun w(t: String, cx: Float, y: Float) = OcrText(t, cx - 5f * t.length, y, cx + 5f * t.length, y + 15f)
        val texts = listOf(
            w("1.", 65f, 170f), w("Si-", 105f, 170f), w("lent", 200f, 170f), w("night", 300f, 170f),
            w("2.", 65f, 195f), w("Shep", 100f, 195f), w("-", 150f, 195f), w("herds", 200f, 195f), w("quake,", 300f, 195f), w("A", 400f, 195f),
            w("C", 100f, 325f), w("G7", 300f, 325f),
            // zweimal gelesen: die glaubwürdigere Fassung gilt
            w("all", 100f, 420f), w("Îll", 98f, 420f), w("1s", 200f, 420f), w("calm.", 400f, 420f), w("©", 100f, 445f), w("Verlag", 200f, 445f),
        )
        val l = PhotoLyrics.place(Score("x", 100, ms), texts, sys)
        assertEquals(
            listOf(
                Lyric(0, 0, 1, "Si", true), Lyric(0, 24, 1, "lent"), Lyric(0, 48, 1, "night"),
                Lyric(0, 0, 2, "Shep", true), Lyric(0, 24, 2, "herds"), Lyric(0, 48, 2, "quake,"), Lyric(0, 72, 2, "A"),
                Lyric(1, 0, 1, "all"), Lyric(1, 24, 1, "is"), Lyric(1, 72, 1, "calm."),
            ), l,
        )
    }
}
