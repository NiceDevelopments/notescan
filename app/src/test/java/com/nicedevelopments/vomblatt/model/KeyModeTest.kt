package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Dur oder Moll aus den Noten (KeyMode). */
class KeyModeTest {
    @Test fun grundtoene() {
        assertEquals(0 to 0, KeyMode.majorTonic(0))    // C
        assertEquals(5 to 0, KeyMode.minorTonic(0))    // a
        assertEquals(2 to 0, KeyMode.minorTonic(1))    // e
        assertEquals(1 to 0, KeyMode.minorTonic(-1))   // d
        assertEquals(6 to -1, KeyMode.minorTonic(-5))  // b-Moll
        assertEquals(4 to 1, KeyMode.minorTonic(5))    // gis-Moll
        assertEquals(5 to 1, KeyMode.minorTonic(7))    // ais-Moll
        assertEquals(0 to -1, KeyMode.majorTonic(-7))  // Ces
    }

    @Test fun namen() {
        assertEquals("a-Moll", Score.keyName(0, true))
        assertEquals("fis-Moll", Score.keyName(3, true))
        assertEquals("b-Moll", Score.keyName(-5, true))
        assertEquals("C-Dur", Score.keyName(0))
    }

    /** Für Elise (gemeinfrei, verovio-Fassung der Store-Grafiken): a-Moll – Schluss auf A, Leitton gis. */
    @Test fun fuer_elise_ist_moll() {
        val s = File("src/test/resources/keys/fuer_elise.musicxml").inputStream().use { MusicXml.parse(it) }
        assertTrue("Punkte ${KeyMode.minorScore(s)}", s.minor)
        assertEquals("a-Moll", s.keyName)
    }

    @Test fun stufe_zwei_bleibt_dur() {
        val s = File("src/test/resources/stufe2.musicxml").inputStream().use { MusicXml.parse(it) }
        assertFalse("Punkte ${KeyMode.minorScore(s)}", s.minor)
    }

    /**
     * Echte Erkennungsergebnisse (geschützte Stücke, nur lokal in tools/_homr/test/keys – nicht im öffentlichen Repo).
     * Fehlen die Dateien, wird nichts geprüft.
     */
    @Test fun echte_stuecke() {
        val dir = File("../tools/_homr/test/keys")
        val expect = mapOf("summer_reggae" to false, "bohemian" to false, "coming_home" to false, "harmony" to false)
        for ((name, minor) in expect) {
            val f = File(dir, "$name.json")
            if (!f.exists()) continue
            val s = ScoreJson.read(f.readText())
            println("$name: ${s.keyName} (Punkte ${KeyMode.minorScore(s)})")
            assertEquals(name, minor, s.minor)
        }
    }
}
