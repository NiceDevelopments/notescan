package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk

private const val FADE_NS = 240_000_000f
private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)

/**
 * Klaviatur über den Tonumfang des Stücks. Klingende Tasten leuchten:
 * rechte Hand in Kobalt, linke Hand im helleren Kobalt.
 */
@Composable
fun KeyboardStrip(low: Int, high: Int, right: Set<Int>, left: Set<Int>, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    // Auf weiße Tasten erweitern
    var lo = low; while (BLACK[lo % 12]) lo--
    var hi = high; while (BLACK[hi % 12]) hi++
    val whites = (lo..hi).filter { !BLACK[it % 12] }
    // Eine Taste leuchtet sofort und klingt nach dem Loslassen kurz aus wie der Ton
    val glow = remember { FloatArray(128) }
    val hue = remember { arrayOfNulls<Color>(128) }
    for (m in left) if (m in 0..127) { glow[m] = 1f; hue[m] = ink.leftHand }
    for (m in right) if (m in 0..127) { glow[m] = 1f; hue[m] = ink.accent }
    var beat by remember { mutableLongStateOf(0L) }
    LaunchedEffect(right, left) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            var more = false
            for (m in 0..127) if (glow[m] > 0f && m !in right && m !in left) { glow[m] = (glow[m] - (now - last) / FADE_NS).coerceAtLeast(0f); more = true }
            last = now; beat = now
            if (!more) break
        }
    }
    fun tone(m: Int, rest: Color) = hue[m]?.takeIf { glow[m] > 0f }?.let { lerp(rest, it, glow[m]) } ?: rest
    Canvas(modifier.fillMaxWidth().height(56.dp)) {
        beat // neu zeichnen, solange etwas ausklingt
        val w = size.width / whites.size
        val h = size.height
        val gap = 1.5.dp.toPx()
        val r = CornerRadius(3.dp.toPx())
        whites.forEachIndexed { i, m ->
            val col = tone(m, if (ink.dark) ink.ink2 else ink.raised)
            drawRoundRect(col, Offset(i * w + gap / 2, 0f), Size(w - gap, h), r)
        }
        val bw = w * 0.58f
        val bh = h * 0.6f
        for (m in lo..hi) if (BLACK[m % 12]) {
            val idx = whites.indexOfFirst { it > m }
            if (idx <= 0) continue
            val x = idx * w - bw / 2
            val col = tone(m, if (ink.dark) ink.raised else ink.ink)
            drawRoundRect(col, Offset(x, 0f), Size(bw, bh), CornerRadius(2.dp.toPx()))
        }
    }
}
