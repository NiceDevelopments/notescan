package com.nicedevelopments.vomblatt.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

/** Notenlinien und Hälse, verschieden stark weichgezeichnet. */
class SharpnessTest {
    private fun page(sigma: Double, ink: Int = 30): Triple<IntArray, Int, Int> {
        val w = 1350; val h = 1000
        val g = DoubleArray(w * h) { i -> val x = i % w; val y = i / w; if (y % 130 in setOf(20, 21, 33, 34, 46, 47, 59, 60, 72, 73) || x % 90 in 0..2 && y % 130 in 20..73) ink.toDouble() else 235.0 }
        val r = (3 * sigma).toInt() + 1
        val k = DoubleArray(2 * r + 1) { exp(-(it - r) * (it - r) / (2 * sigma * sigma)) }.let { a -> val s = a.sum(); DoubleArray(a.size) { a[it] / s } }
        fun pass(a: DoubleArray, step: Int, n: Int, at: (Int) -> Int) = DoubleArray(a.size) { i -> var s = 0.0; for (j in k.indices) { val p = (at(i) + j - r).coerceIn(0, n - 1); s += k[j] * a[i + (p - at(i)) * step] }; s }
        val b = pass(pass(g, 1, w) { it % w }, w, h) { it / w }
        return Triple(IntArray(w * h) { b[it].toInt() }, w, h)
    }

    @Test fun scharf_und_unscharf() {
        page(0.6).let { (a, w, h) -> assertFalse(Sharpness.blurred(a, w, h)) }
        page(2.2).let { (a, w, h) -> assertTrue(Sharpness.blurred(a, w, h)) }
    }

    @Test fun leeres_blatt_sagt_nichts() = assertNull(Sharpness.of(IntArray(1350 * 1000) { 230 }, 1350, 1000))
}
