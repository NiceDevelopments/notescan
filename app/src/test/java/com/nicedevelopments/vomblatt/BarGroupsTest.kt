package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.engrave.BarGroups
import org.junit.Assert.assertEquals
import org.junit.Test

/** Zeilen bei „2 oder 3“: einzelne Takte nur vor einem neuen Abschnitt. */
class BarGroupsTest {
    private fun sizes(now: List<Int>, sections: Set<Int> = emptySet(), fits: (Int, Int) -> Boolean): List<Int> {
        var at = 0
        val g = now.map { s -> (at to at + s).also { at = it.second } }
        val out = BarGroups.regroup(at, g, fits) { it in sections }
        assertEquals((0 until at).toList(), out.flatMap { (a, b) -> (a until b).toList() })
        return out.map { it.second - it.first }
    }

    @Test fun `passt alles, bleibt die Aufteilung vom Blatt`() =
        assertEquals(listOf(2, 3, 2, 2, 3), sizes(listOf(2, 3, 2, 2, 3)) { _, _ -> true })

    @Test fun `zu dichte Dreier werden Zweier, auch ueber Fotozeilen`() {
        // Für Elise: 5, 4, 4, 4, 3 Takte je Fotozeile, drei nebeneinander sind immer zu dicht
        val s = sizes(listOf(2, 3, 2, 2, 2, 2, 2, 2, 3)) { a, b -> b - a <= 2 }
        assertEquals(List(10) { 2 }, s)
    }

    @Test fun `ein Takt darf vor einem neuen Abschnitt allein stehen`() {
        // Nach Takt 5 beginnt ein neuer Abschnitt
        assertEquals(listOf(2, 2, 1, 2, 2), sizes(listOf(2, 3, 2, 2), setOf(5)) { a, b -> b - a <= 2 })
    }

    @Test fun `eine dichte Stelle verschiebt nicht das ganze Stueck`() {
        // Nur 2..5 ist zu dicht; danach passen Dreier
        val s = sizes(listOf(2, 3, 2, 2, 2, 2, 2, 2)) { a, b -> b - a <= 2 || a >= 4 }
        assertEquals(listOf(2, 2, 3, 2, 2, 2, 2, 2), s)
    }

    @Test fun `passt ein Takt neben keinen Nachbarn, steht er allein`() =
        assertEquals(listOf(2, 1, 2), sizes(listOf(2, 3)) { a, b -> 2 !in a until b })
}
