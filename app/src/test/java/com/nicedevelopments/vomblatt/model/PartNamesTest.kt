package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Schreibweisen von Instrumenten und Stimmungen in vielen Sprachen (Auftrag 31.12.2026, Quellen in docs/instrumentnamen.md). */
class PartNamesTest {
    private fun shift(n: String, clef: Clef = Clef.TREBLE, fifths: Int = 0) = PartNames.shiftFor(n, clef, fifths)?.chromatic ?: 0
    private fun check(clef: Clef, vararg groups: Pair<Int, String>) {
        val wrong = groups.flatMap { (want, names) -> names.split(" | ").map(String::trim).filter { shift(it, clef) != want }.map { "$it: ${shift(it, clef)} statt $want" } }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun violinschluessel() = check(Clef.TREBLE,
        -2 to "Trompete | 1. Trompete in B | Trompete B | B-Trompete 2 | Trumpet in B♭ | Bb Trumpet | B-flat Trumpet 1 | B flat Trumpet | Trumpet (Bb) | Trompette en si♭ | Trompette en Si bémol | Trompette Sib | Trompeta en Si bemol | " +
            "Trompeta en Sib | Tromba in Sib | Tromba in si bemolle | Trompete em Si bemol | Trumpet i B | Trompet in Bes | Trompet in bes | Trumpetti in B | Trąbka in B | Trubka in B | Trombita B | Труба in B | Труба си-бемоль | " +
            "トランペット(B♭) | 変ロ調トランペット | 小号 降B调 | 트럼펫 in B♭ | Flügelhorn | 1. Flügelhorn in B | Flugelhorn | Bugle en si♭ | Bugle | Flicorno | Flicorno soprano | Fliscorno en Si b | Fliscorne | Bugel 1 | Skrzydłówka | Křídlovka | Szárnykürt | " +
            "Kornett in B | Cornet in B flat | Cornet à pistons en si♭ | Cornetta | Corneta | Kornet | Klarinette | 2. Klarinette in B | Clarinet in B♭ | B♭ Clarinet 1 | Clarinette Sib | Clarinette en Sib | Clarinete en Si♭ | Clarinetto in Sib | Clarinetto Si b | " +
            "Klarinett i B | Klarinet in Bes | Klarnet B | Klarinetti in B | Кларнет in B | Кларнет си-бемоль | クラリネット | 单簧管 | Sopransaxophon | Soprano Sax | Saxophone soprano | Sassofono soprano | Sopraansax | Сопрано-саксофон | B-Flöte 1 | Flöte in B | " +
            "Wagnertuba in B | Kuhlohorn | Jagdhorn in B | Posthorn in B | 1. Stimme in B | 1st part in B♭ | Melodie in B | Fanfare in B | B> Trompete 1 | Solo B♭ Cornet | Solo-B-Klarinette | First B-flat Trumpet",
        -14 to "Basstrompete | Basstrompete in B | Bb Bass-Trompete | B♭ Bass-Trompete | Bass Trumpet in B♭ | Trompette basse | Tromba bassa | Bass-Fanfare in B | Tenorsaxophon | Tenorsax in B | Tenor Sax | Tenor Saxophone | Saxophone ténor | Sax tenore | Saxofón tenor | " +
            "Sassofono tenore | Tenorisaksofoni | Saksofon tenorowy | Тенор-саксофон | Bassklarinette | Bassklarinette in B | Bass Clarinet in Bb | Clarinette basse | Clarinetto basso | Clarinete bajo | Basklarinet | Basklarinett | Бас-кларнет | Klarnet basowy | " +
            "Tenorhorn | Tenorhorn in B | 1. Tenorhorn | Bariton in B | Baritonhorn | Baritone T.C. | Euphonium in B | Euphonium (T.C.) | Bombardino en Si♭ | Baryton en si♭ | Posaune in B | Trombone in B♭ | Trombone (T.C.) | Tenor Horn in B♭ | Corno in Sib basso | Tenortuba in B | Baskřídlovka | Saxophon in B",
        -9 to "Es-Horn | E♭ Horn 1 | Horn in Es | Eb Horn 2 | Horn i Ess | Corno in Mib | Cor en mi♭ | Cor en mi bémol | Trompa en Mi bemol | Hoorn in Es | Althorn | Althorn in Es | Tenor Horn | Tenor Horn in E♭ | Alto Horn | Alto Horn in Eb | Saxhorn alto | Flicorno contralto | " +
            "Altsaxophon | Altsaxophon in Es | Alto Sax | Alto Saxophone in E♭ | Saxophone alto | Saxophone alto en mi♭ | Sax contralto | Saxofón alto en Mib | Altsaxofoon | Alttosaksofoni | Saksofon altowy | Альт-саксофон | アルトサックス | 中音萨克斯 | 알토 색소폰 | Altklarinette | Altklarinette in Es | " +
            "Alto Clarinet in E♭ | E♭ clarinet (alto) | Clarinetto contralto | Es-Bass-Trompete | E♭ Bass-Trompete | Eb Bass-Fanfare | Basstrompete in Es | Parforcehorn in Es | 2. Stimme in Es | E Horn 1 | Saxophon in Es",
        -7 to "Horn | Horn in F | F-Horn | 1. Horn in F | Horn F | French Horn | Waldhorn | Cor | Cor en fa | Cor en Fa | Corno in Fa | Corno | Trompa en Fa | Trompa em Fá | Valthorn i F | Hoorn in F | Käyrätorvi in F | Róg F | Lesní roh in F | Валторна in F | ホルン | 圆号 | " +
            "Englischhorn | English Horn | Cor anglais | Corno inglese | Corno inglés | Engelskt horn | Engelse hoorn | Английский рожок | Bassetthorn | Basset Horn in F | Cor de basset | Corno di bassetto | Mellophone | Althorn in F | 3. Stimme in F | Mezzosopransax in F",
        -21 to "Baritonsaxophon | Baritonsax in Es | Baritone Sax | Bari Sax | Saxophone baryton | Sax baritono | Saxofón barítono | Barytonsax | Barytonsaksofon | Баритон-саксофон | Tuba in Es | Es-Tuba | Tuba en mi♭ | Bass in Es | Es-Bass | E♭ Bass | Kontra-Alt-Klarinette | Contra-alto Clarinet | E♭ Contrabass Clarinet",
        -26 to "Tuba in B | B-Tuba | Bass in B | B♭ Bass | Sousaphon in B | Bass Saxophone | Basssaxophon | Kontrabassklarinette | Contrabass Clarinet in B♭ | Bombardon in B",
        -3 to "Klarinette in A | Clarinet in A | A-Klarinette | Clarinette en la | Clarinetto in La | Clarinete en La | Trompete in A | Oboe d'amore | Hautbois d'amour | Bassettklarinette | Horn in A",
        3 to "Esklarinet | High E♭ Clarinet | Requinta | Trompete in Es | E♭ Trompete 1+2 | Trumpet in E♭ | Es-Fanfare | Fanfare in Es | Es-Klarinette | Klarinette in Es | Clarinet in E♭ | Petite clarinette en mi♭ | Kleine Klarinette in Es | Requinto | Clarinetto piccolo | Soprano Cornet | Soprano Cornet in E♭ | Sopraninosaxophon | Klarinet in es",
        2 to "Trompete in D | Trumpet in D | Tromba in Re | Trompette en ré | D-Trompete | Klarinette in D",
        5 to "Trompete in F | Tromba in Fa", 4 to "Trompete in E | Trumpet in E",
        10 to "Piccolotrompete | Piccolo Trumpet in B♭ | Piccolotrompete in B | Trompette piccolo | Bachtrompete", 9 to "Piccolotrompete in A | Piccolo Trumpet in A",
        12 to "Piccolo | Piccoloflöte | Kleine Flöte | Petite flûte | Flautino | Ottavino | Flautín | Pikkolofløyte | Пикколо", 13 to "Piccolo in Des | Piccolo in D♭",
        -5 to "Altflöte | Altflöte in G | Alto Flute | Flûte alto | Flûte alto en sol | Flauto contralto | Horn in G | Klarinette in G", -8 to "Altflöte in Fes | Fes-Altflöte | Altflöte Fes | Horn in E | Corno in Mi",
        -1 to "Horn in H | Corno in H | Cor en si | Corno in Si naturale | Ces-Flöte 1 | Ces-Flöte 1 (auch Tenorflöte) | Sopranflöte in Ces | Tenorflöte Ces | Lyra (Ces) | Lyra in Ces",
        -10 to "Horn in D | Corno in Re | Cor en ré", -4 to "Horn in As | Horn in A♭ | Horn in Gis | Horn in G♯ | Cor en la♭ | Corno in Lab",
        -6 to "Horn in Fis | Horn in Ges | Horn in F♯ | Horn in F# | Horn in G♭ | Horn in F sharp | Horn in F-sharp | Cor en fa dièse | Cor en fa♯ | Cor en sol♭ | Cor en sol bémol | Corno in Fa diesis | Corno in Fa# | Corno in Solb | Trompa en Fa sostenido | Trompa en Sol bemol | " +
            "Trompa em Fá sustenido | Horn i Fiss | Hoorn in fis | Hoorn in ges | Kürt Fisz | Валторна фа-диез | Валторна соль-бемоль",
        1 to "Trompete in Cis | Trompete in Des | Trumpet in D♭ | Trumpet in C♯ | Trompette en ré♭ | Trompette en do dièse | Tromba in Reb",
        -11 to "Horn in Des | Horn in Cis",
        -12 to "Horn in C | Kontrabass | Double Bass | Contrebasse | Contrabbasso | Contrabajo | Gitarre | Guitar | Guitare | E-Bass | Bass Guitar | Bassflöte | Kontrafagott | Contrebasson | Controfagotto | Violão | Doble bajo | Heckelphon | C-Melody Sax | Basstrompete in C",
        0 to "Wagnertuba | Trompete in C | Trumpet in C | Trompette en ut | Tromba in Do | C-Trompete | Klarinette in C | Flöte | C-Flöte 1 | Flute | Flute B | Flûte | Flauto | Oboe | Hautbois | Violine | Violine II | Violin | Viola | Fagott | Posaune | Posaune in C | Bassposaune | Tuba | Bass in C | 1. Bass in C | Bariton in C | Tenorhorn in C | " +
            "Marimbaphon (wie E♭ Bass-Trompete) | Marimbaphon | Bells | Glockenspiel | Lyra (C) | Blockflöte | Altblockflöte | Bass | Bariton | Tenor | Alt | Sopran | Violine A | Harfe in Ces | Pauken in Es | Klavier | Orgel | Cello",
    )

    @Test fun bassschluessel() = check(Clef.BASS,
        0 to "Baritonsax | Tuba in Es | Tuba in B | Tenorhorn | Bariton in B | Euphonium | Posaune in B | Bass in Es | Es-Bass | Trombone",
        -2 to "Bassklarinette in B | Bass Clarinet", -7 to "Horn in F", -12 to "Kontrabass | Kontrafagott")

    @Test fun oktavierterSchluessel() = check(Clef.TREBLE_8, 0 to "Gitarre | Guitar | Marimbaphon", -2 to "Tenorsax")

    /** Ohne Angabe verrät die Tonart die Spielmannszug-Flöte in Fes. */
    @Test fun altfloeteImSpielmannszug() {
        assertEquals(-8, shift("Altflöte", fifths = 5)); assertEquals(-5, shift("Altflöte", fifths = 1)); assertEquals(-1, shift("Tenorflöte", fifths = 4))
        assertEquals(-3, PartNames.shiftFor("Altflöte", Clef.TREBLE, 5)!!.concertKey(5))
    }

    @Test fun geschriebenWieDerStammton() {
        for ((n, d) in listOf("Trompete in Es" to 2, "Horn in Es" to -5, "Basstrompete in Es" to -5, "Tuba in Es" to -12, "Altflöte in Fes" to -4, "Horn in Fis" to -4, "Kleine Klarinette in As" to 5)) assertEquals(n, d, PartNames.known(n)!!.shift!!.diatonic)
    }

    @Test fun stimmbezeichnungen() {
        val part = "B-Trompete 1 | Trompete 2 in B | Bb Bass-Trompete | E♭ Bass-Trompete | Altflöte | B♭ Trompete 1+2 | Marimbaphon (wie E♭ Bass-Trompete) | Lyra (Ces) | Ces-Flöte 1 | Ces-Flöte 1 (auch Tenorflöte) | 1. Flügelhorn in B | Flicorno soprano | Trompette en si♭ | 1ère Trompette en Si♭ | " +
            "Clarinette basse en si♭ | Clarinetto basso in Sib | Clarinete en Si bemol | Trompa en Fa 2 | Corno II in Fa | Cor anglais | Saxophone alto en mi♭ | Alto Saxophone | Tenor Sax 2 | 1st Clarinet in B♭ | Clarinet 1 in A | Solo Cornet B♭ | Baritone T.C. | Euphonium (T.C.) | " +
            "1. Stimme in B | 2. Stimme in Es | in B♭ | (in Es) | Trompete oder Flügelhorn in B | Trompete/Flügelhorn | Bass in Es | 1. Bass in C | Klarnet B | Altsaxofon in Es | Tenorhorn 1 | Horn in F | Basstrornpete | Fanfare in Es | Horn 1 | Trumpet"
        val title = "Trumpet Voluntary | Sonate für Flöte und Klavier | Wald-Polka | Hornpipe | Heinz Willems | Concerto for Violin | Piano | (wie Hornstimme) | Der Trompeter | Orgel Toccata | Fanfare | Fanfare for the Common Man | Trumpet Tune | Horn Concerto | The Bugle Call | Ein Jäger aus Kurpfalz | " +
            "Polka Française | Klarinettenmuckl | Klarinettist | Trompetenecho | Posaunenchor | Hornquartett | Flötenspieler | Trompeter | Fagottkonzert | Hörnerklang | Waldhornklänge | Alphornruf | Saxophonic | Klarinette und Horn | Trompete und Posaune | Flötenkonzert | Bugle Boy | Carillon de Westminster | in memoriam | In C Dur | La Trompette | A Trumpet Voluntary | Die Forelle | Allegro | Andante in F | Sonata in B♭ | Menuett in G | Etude | Clarinet Polka | Il Silenzio | Klarinette, Tenorsax in B | Marsch der Hornisten | Alphorn"
        assertEquals("", part.split(" | ").map(String::trim).filter { !PartNames.isPart(it) }.joinToString(" | "))
        assertEquals("", title.split(" | ").map(String::trim).filter { PartNames.isPart(it) }.joinToString(" | "))
    }

    private val g = SystemGeom(300f, 340f, 300f, 340f, 100f, 1000f, 10f)
    private fun sheet(fifths: Int) = Score("Polka", 100, List(3) { Measure(2, 4, fifths, listOf(Clef.TREBLE), listOf(Chord(it + 1L, 0, 1, 0, NoteType.HALF, 0, listOf(Note(Pitch(0, 5, 0)))))) })
    private fun low(s: Score) = s.measures[0].chords[0].notes[0].pitch.midi

    @Test fun stimmungInEigenerZeileOderNebenDenNoten() {
        fun at(vararg t: OcrText) = PartNames.place(sheet(0), t.toList(), listOf(g))
        assertEquals(63, low(at(OcrText("Horn", 100f, 200f, 200f, 220f), OcrText("in Es", 100f, 225f, 160f, 245f))))
        assertEquals(58, low(at(OcrText("Bass-Trompete in B", 10f, 310f, 95f, 330f))))
        // Stimme und Titel als eine Zeile gelesen
        val words = listOf(OcrText("B-Trompete", 100f, 200f, 200f, 220f), OcrText("1", 206f, 200f, 214f, 220f), OcrText("Wald-Polka", 400f, 200f, 560f, 220f))
        assertEquals(70, low(at(OcrText("B-Trompete 1 Wald-Polka", 100f, 200f, 560f, 220f, words))))
    }

    /** „Mein Instrument: B“ gilt nur, wo nichts anderes steht – und nie doppelt */
    @Test fun meinInstrument() {
        val b = Shift(-2, -1)
        fun at(s: Score, vararg names: String): Score {
            val t = names.mapIndexed { i, n -> OcrText(n, 100f, 150f + 30 * i, 300f, 170f + 30 * i) }
            return PartNames.assume(PartNames.place(s, t, listOf(g)), t, listOf(g), b)
        }
        assertEquals(70, low(at(sheet(0)))); assertEquals(70, low(at(sheet(0), "Übung 12", "Arban")))
        // steht schon da: einmal, nicht zweimal
        assertEquals(70, low(at(sheet(0), "B-Trompete 1"))); assertEquals(63, low(at(sheet(0), "Horn in Es")))
        val once = at(sheet(0)); assertEquals(once, PartNames.assume(once, emptyList(), listOf(g), b))
        // klingend notierte Instrumente
        for (n in listOf("C-Flöte 1", "Violine", "Sonate für Violine", "Trompete in C", "Oboe")) assertEquals(n, 72, low(at(sheet(0), n)))
        // Klavier, Satz aus mehreren Stimmen, Bassschlüssel, Einstellung aus
        val two = sheet(0).let { s -> s.copy(measures = s.measures.map { m -> m.copy(clefs = listOf(Clef.TREBLE, Clef.BASS), chords = m.chords + m.chords.map { it.copy(id = it.id + 1000, staff = 1) }) }) }
        assertEquals(two, PartNames.assume(two, emptyList(), listOf(g), b))
        val bass = sheet(0).let { s -> s.copy(measures = s.measures.map { it.copy(clefs = listOf(Clef.BASS, Clef.BASS)) }) }
        assertEquals(bass, PartNames.assume(bass, emptyList(), listOf(g), b))
        assertEquals(72, low(PartNames.assume(sheet(0), emptyList(), listOf(g), null)))
        // Akkordsymbole gehen mit, das Notenbild bleibt
        val c = PartNames.assume(sheet(0).copy(chordSymbols = listOf(ChordSymbol(0, 0, "C"))), emptyList(), listOf(g), b)
        assertEquals("Bb", c.chordSymbols[0].text); assertEquals("C", c.written.chordSymbols[0].text)
        assertEquals(b, Shift.parse(b.store())); assertNull(Shift.parse(null)); assertNull(Shift.parse("x"))
    }

    /** Lyra (Ces): Ein paar als Akkorde verlesene Formteile verhindern die Transposition nicht, eine Akkordbegleitung schon */
    @Test fun vereinzelteAkkordeHaltenNichtAuf() {
        val long = sheet(0).let { s -> s.copy(measures = List(20) { s.measures[0] }) }
        fun at(name: String, vararg c: Int) = PartNames.place(long.copy(chordSymbols = c.map { ChordSymbol(it, 0, "D") }), listOf(OcrText(name, 100f, 200f, 200f, 220f)), listOf(g))
        assertEquals(70, low(at("B-Trompete 1", 2, 11)))
        assertEquals(listOf("D", "D"), at("B-Trompete 1", 2, 11).written.chordSymbols.map { it.text })
        assertEquals(72, low(at("B-Trompete 1", 0, 1, 2, 3, 4, 5)))
        assertEquals(72, low(at("Trompete", 2, 11)))
    }

    /** Die Stimmung heißt, wie sie dasteht: Fes, nicht E – und in jeder Sprache landesüblich */
    @Test fun stimmungHeisstWieGedruckt() {
        fun n(s: Shift, lang: String) = com.nicedevelopments.vomblatt.ui.MusicNames.note(s.tone, lang)
        fun e(s: Shift, lang: String) = com.nicedevelopments.vomblatt.ui.MusicNames.world(s.tone, lang)
        assertEquals(" (int. B♭)", e(Shift(-2, -1), "de"))
        assertEquals("H (int. B)", n(Shift(-1, -1), "de") + e(Shift(-1, -1), "de"))
        for ((s, l) in listOf(Shift(-9, -5) to "de", Shift(-1, 0) to "de", Shift(-2, -1) to "en", Shift(-2, -1) to "pl")) assertEquals("", e(s, l))
        assertEquals("Fes", n(Shift(-8, -4), "de")); assertEquals("F♭", n(Shift(-8, -4), "en")); assertEquals("E", n(Shift(-8, -5), "de"))
        assertEquals("Ces", n(Shift(-1, 0), "de")); assertEquals("B", n(Shift(-2, -1), "de")); assertEquals("B♭", n(Shift(-2, -1), "en")); assertEquals("Bes", n(Shift(-14, -8), "nl"))
        assertEquals("Si♭", n(Shift(-2, -1), "fr")); assertEquals("Fis", n(Shift(-6, -4), "de")); assertEquals("Ges", n(Shift(-6, -3), "de")); assertEquals("Ess", n(Shift(-9, -5), "sv"))
    }

    /** „Notiert für“ von Hand: Das Notenbild bleibt, der Klang und die Akkordsymbole gehen mit – und zurück. */
    @Test fun vonHandFestgelegt() {
        val s = sheet(-1).copy(chordSymbols = listOf(ChordSymbol(0, 0, "F"), ChordSymbol(1, 0, "C7/E")))
        val b = PartNames.retune(s, null, Shift(-14, -8))
        assertEquals(58, low(b)); assertEquals(-3, b.measures[0].fifths)
        assertEquals(listOf("Eb", "Bb7/D"), b.chordSymbols.map { it.text })
        assertEquals(72, low(b.written)); assertEquals(listOf("F", "C7/E"), b.written.chordSymbols.map { it.text }); assertEquals(-1, b.key(0, b.measures[0]))
        val back = PartNames.retune(b, null, null)
        assertEquals(s, back)
        assertEquals(b, ScoreJson.read(ScoreJson.write(b)))
        // auch die geschriebene Datei steht notiert da und kommt gleich zurück
        val file = MusicXml.parse(MusicXmlWriter.write(b).byteInputStream())
        assertEquals(b.chordSymbols.map { it.text }, file.chordSymbols.map { it.text }); assertEquals(58, low(file))
    }

    /** Verlorenes ♭ der Stimmung (Waldpolka-Partitur 01.01.2027): Die Vorzeichen sagen, dass es eins ist. */
    @Test fun verlorenesB() {
        val es = Shift(-9, -5)
        for ((a, b) in listOf("E, Horn 1+2" to "E♭ Horn 1+2", "E Trompete 1+2" to "E♭ Trompete 1+2", "EL Bass-Trompete (ad lib.)" to "E♭ Bass-Trompete (ad lib.)")) assertEquals(b, PartNames.flatted(a, es))
        assertEquals("C♭ Flutes 1+2", PartNames.flatted("C Flutes 1+2", Shift(-1, 0)))
        // schon richtig oder gar nicht gemeint
        for (n in listOf("Es-Horn", "E♭ Horn", "English Horn", "Horn in E", "Euphonium")) assertEquals(n, PartNames.flatted(n, es))
        assertEquals("B-Trompete", PartNames.flatted("B-Trompete", Shift(-2, -1)))
        assertEquals("C Flutes", PartNames.flatted("C Flutes", null))
    }

    /** Spielanweisungen in einer Partitur sind kein Liedtext, eine gesungene Stimme schon. */
    @Test fun partiturOhneLiedtext() {
        val sys = List(9) { SystemGeom(200f * it + 100, 200f * it + 140, 200f * it + 100, 200f * it + 140, 100f, 1100f, 10f) }
        fun w(t: String, x: Float, i: Int) = OcrText(t, x, 200f * i + 165, x + 12 * t.length, 200f * i + 185)
        val words = (0..8).flatMap { listOf(w("subito", 300f, it), w("p", 400f, it)) } + listOf(w("Holzblock", 600f, 6), w("hoch", 720f, 6))
        assertTrue(PhotoLyrics.lines(words, sys).isEmpty())
        val song = List(10) { w("la", 120f + 95 * it, 0) }
        assertEquals(10, PhotoLyrics.lines(words.drop(2) + song, sys).first { it.first == 0 }.second.first().words.count { it.text == "la" })
    }

    /** Gedruckte Anweisungen in einer Partitur bleiben stehen, Überschrift, Rechtezeile, Lautstärken und Lesereste nicht. */
    @Test fun anweisungenInDerPartitur() {
        val sys = List(9) { SystemGeom(200f * it + 100, 200f * it + 140, 200f * it + 100, 200f * it + 140, 100f, 1100f, 10f) }
        fun w(t: String, x: Float, y: Float) = OcrText(t, x, y, x + 9 * t.length, y + 14)
        val said = PhotoMarks.remarks(listOf(
            w("Wald-Polka - Partitur", 400f, 40f), w("Triangel", 300f, 270f), w("VSolo!", 700f, 560f), w("subito p", 300f, 760f), w("(ad lib.)", 20f, 760f), w("nf", 500f, 760f),
            w("Bei Wh. spielt die Hälfte der", 300f, 950f), w("Spieler die Noten auf dem Rand", 302f, 968f), w("© Musikverlag Alle Rechte vorbehalten", 300f, 1790f), w("Cresc.", 800f, 1160f), w("?", 300f, 1160f),
        ), sys).values.filter { it.isNotEmpty() }
        assertEquals(listOf("Triangel", "Solo!", "Bei Wh. spielt die Hälfte der Spieler die Noten auf dem Rand"), said)
    }
}
