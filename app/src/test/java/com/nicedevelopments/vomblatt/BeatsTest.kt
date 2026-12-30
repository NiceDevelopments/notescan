package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.audio.nextBeatAfter
import com.nicedevelopments.vomblatt.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Metronom: Am Stückende suchte es endlos nach dem nächsten Schlag – Pause, Start und Spulen gingen dann nicht mehr. */
class BeatsTest {
    @Test fun metronomKommtImmerVoranUndHoertAmEndeAuf() {
        val files = File("src/test/resources").walk().filter { it.extension == "musicxml" && "notescan" !in it.path }.toList()
        assertTrue(files.size > 5)
        for (f in files) {
            val p = Performance.build(f.inputStream().use { MusicXml.parse(it) })
            if (p.totalTicks == 0) continue
            // wie im Audio-Thread: Schläge abholen, bis der Block hinter dem Ende liegt
            for (from in listOf(0.0, p.totalTicks * .37, p.totalTicks - 1.0, p.totalTicks.toDouble())) {
                var beat = nextBeatAfter(p, from); var n = 0
                while (beat < p.totalTicks + 500.0) {
                    val next = nextBeatAfter(p, beat + 0.5)
                    assertTrue("${f.name}: $beat -> $next", next > beat)
                    beat = next
                    assertTrue(f.name, ++n < 100_000)
                }
            }
        }
    }

    @Test fun balkenStehtBeimVorzaehlen() {
        var shown = 1000.0
        repeat(300) { shown = com.nicedevelopments.vomblatt.audio.shownNext(shown, 1000.0, 60.0, waiting = true) }
        assertEquals(1000.0, shown, 0.0)
        // danach geht es ohne Ruck los
        shown = com.nicedevelopments.vomblatt.audio.shownNext(shown, 1005.0, 60.0, waiting = false)
        assertTrue(shown > 1000.0 && shown <= 1060.0)
        // Spulen während des Vorzählens wirkt sofort
        assertEquals(0.0, com.nicedevelopments.vomblatt.audio.shownNext(20000.0, 0.0, 60.0, waiting = true), 0.0)
    }
}
