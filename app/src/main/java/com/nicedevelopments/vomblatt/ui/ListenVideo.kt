package com.nicedevelopments.vomblatt.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.audio.Tone
import kotlin.math.exp
import kotlin.math.sin

/**
 * Bilder zum Video, das man zum Anhören verschickt (Gideon 01.01.2027: „einfach, dass das cooler aussieht und Bock macht“): Die Töne fallen
 * auf eine Klaviatur, die Tasten leuchten, wenn sie klingen. Kein Notenbild – das Blatt ist oft geschützt.
 */
internal class ListenVideo(context: Context, title: String, heard: String, tones: List<Tone>) {
    private val tones = tones.sortedBy { it.from }
    private val longest = tones.maxOfOrNull { it.to - it.from } ?: 0.0
    private val low: Int; private val high: Int
    private val whites: List<Int>
    private val keyW: Float
    private val back = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bmp)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val veil = Paint().apply { shader = LinearGradient(0f, TOP, 0f, TOP + 110f, BG, BG and 0xFFFFFF, Shader.TileMode.CLAMP) }
    private val glow: Map<Int, Bitmap> = listOf(MAIN, SECOND, BAND).associateWith { c ->
        Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { b ->
            Canvas(b).drawCircle(64f, 64f, 64f, Paint().apply { shader = RadialGradient(64f, 64f, 64f, intArrayOf(ColorUtils.setAlphaComponent(ColorUtils.blendARGB(c, Color.WHITE, 0.45f), 255), ColorUtils.setAlphaComponent(c, 110), c and 0xFFFFFF), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP) })
        }
    }
    private val rect = RectF()

    init {
        var lo = (this.tones.minOfOrNull { it.midi } ?: 48) - 2; var hi = (this.tones.maxOfOrNull { it.midi } ?: 84) + 2
        val pad = (36 - (hi - lo)).coerceAtLeast(0); lo -= pad / 2; hi += pad - pad / 2
        while (black(lo)) lo--
        while (black(hi)) hi++
        low = lo; high = hi
        whites = (lo..hi).filter { !black(it) }
        keyW = WIDTH.toFloat() / whites.size
    }

    private fun black(m: Int) = BLACK[Math.floorMod(m, 12)]
    /** Linke und rechte Kante der Taste. */
    private fun key(m: Int): Pair<Float, Float> {
        if (!black(m)) return whites.indexOf(m).let { it * keyW to (it + 1) * keyW }
        val x = whites.indexOf(m + 1) * keyW; val w = keyW * 0.6f
        return x - w / 2 to x + w / 2
    }
    private val edges = (low..high).map(::key)

    init { backdrop(context, title, heard) }

    private fun tint(t: Tone) = if (t.band) BAND else if (t.second) SECOND else MAIN

    /** Das Bild zur Zeit [now] (Sekunden); gilt bis zum nächsten Aufruf. */
    fun frame(now: Double): Bitmap {
        val c = canvas
        c.drawBitmap(back, 0f, 0f, copy)
        c.save(); c.clipRect(0f, TOP, WIDTH.toFloat(), KEYS)
        // alle Töne, die gerade zu sehen sind; die Liste ist nach dem Anfang geordnet
        val seen = ArrayList<Tone>(); val lit = HashMap<Int, Tone>()
        var i = first(now - longest - SPARK)
        while (i < tones.size && tones[i].from < now + AHEAD) { val t = tones[i++]; if (t.to > now - SPARK) seen.add(t) }
        for (pass in 0..1) for (t in seen) {
            if ((pass == 0) != t.band || t.to <= now) continue
            val (x0, x1) = edges[t.midi - low]
            val gap = if (black(t.midi)) 0f else keyW * 0.12f
            val y1 = KEYS - ((t.from - now) * SPEED).toFloat(); val y0 = minOf(KEYS - ((t.to - now) * SPEED).toFloat() + 5f, y1 - 9f)
            val sounding = t.from <= now
            if (sounding) lit[t.midi] = t
            p.color = ColorUtils.blendARGB(tint(t), if (sounding) Color.WHITE else BG, if (sounding) 0.3f else if (black(t.midi)) 0.28f else 0.12f)
            rect.set(x0 + gap, y0, x1 - gap, y1)
            val r = minOf((x1 - x0) * 0.3f, 8f)
            c.drawRoundRect(rect, r, r, p)
        }
        // oben laufen die Balken weich ins Bild
        c.drawRect(0f, TOP, WIDTH.toFloat(), TOP + 110f, veil)
        for (t in seen) if (t.from <= now && !t.band) {
            val age = now - t.from; val (x0, x1) = edges[t.midi - low]; val x = (x0 + x1) / 2
            val on = if (t.to > now) 0.5 else 0.5 * exp(-(now - t.to) * 9)
            val strength = (on + 0.5 * exp(-age * 5)).coerceIn(0.0, 1.0)
            val size = (keyW * 2.2f + 46f) * (0.75f + 0.5f * exp(-age * 6).toFloat())
            glowPaint.alpha = (strength * 235).toInt()
            rect.set(x - size, KEYS - size, x + size, KEYS + size)
            c.drawBitmap(glow.getValue(tint(t)), null, rect, glowPaint)
            // Funken: steigen auf und verglühen, für jeden Ton immer gleich
            if (age < SPARK) for (k in 0 until 6) {
                val seed = t.midi * 31 + k * 17 + (t.from * 100).toInt()
                val vx = sin(seed * 1.7) * 70; val vy = 120 + 90 * (0.5 + 0.5 * sin(seed * 2.9))
                val f = (age / SPARK).toFloat()
                p.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(tint(t), Color.WHITE, 0.55f), ((1 - f) * (1 - f) * 230).toInt())
                c.drawCircle((x + vx * age).toFloat(), (KEYS - vy * age + 130 * age * age).toFloat(), 3.4f * (1 - 0.6f * f), p)
            }
        }
        c.restore()
        keyboard(c, lit)
        return bmp
    }

    private fun first(from: Double): Int {
        var lo = 0; var hi = tones.size
        while (lo < hi) { val m = (lo + hi) / 2; if (tones[m].from < from) lo = m + 1 else hi = m }
        return lo
    }

    private fun keyboard(c: Canvas, lit: Map<Int, Tone>) {
        val end = KEYS + KEY_H
        for (m in low..high) if (!black(m)) {
            val (x0, x1) = edges[m - low]; val t = lit[m]
            if (t == null && c === canvas) continue          // liegt schon im Hintergrund
            p.color = if (t == null) Color.rgb(0xE8, 0xEA, 0xEE) else ColorUtils.blendARGB(tint(t), Color.WHITE, 0.12f)
            rect.set(x0 + 1f, KEYS - 8f, x1 - 1f, end); c.save(); c.clipRect(0f, KEYS, WIDTH.toFloat(), end + 1); c.drawRoundRect(rect, 5f, 5f, p); c.restore()
        }
        for (m in low..high) if (black(m)) {
            val (x0, x1) = edges[m - low]; val t = lit[m]
            p.color = if (t == null) BG else tint(t)
            rect.set(x0, KEYS - 6f, x1, KEYS + KEY_H * 0.62f); c.save(); c.clipRect(0f, KEYS, WIDTH.toFloat(), end); c.drawRoundRect(rect, 4f, 4f, p)
            if (t != null) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = BG; c.drawRoundRect(rect, 4f, 4f, p); p.style = Paint.Style.FILL }
            c.restore()
        }
        p.color = MAIN; c.drawRect(0f, KEYS - 2f, WIDTH.toFloat(), KEYS, p)
    }

    /** Was sich nicht bewegt: Titel, Stimme, Oktavlinien, Tasten, Logo. */
    private fun backdrop(context: Context, title: String, heard: String) {
        val c = Canvas(back); c.drawColor(BG)
        val ui = ResourcesCompat.getFont(context, R.font.instrument_sans)
        val bold = ui?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
        val side = 40
        fun block(text: String, face: Typeface?, big: Float, small: Float, lines: Int, tint: Int): StaticLayout {
            var px = big
            while (true) {
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px; color = tint }
                val l = StaticLayout.Builder.obtain(text, 0, text.length, tp, WIDTH - 2 * side).setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(if (px > small) Int.MAX_VALUE else lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
                if (l.lineCount <= lines || px <= small) return l
                px -= 2f
            }
        }
        val head = block(title, bold, 46f, 32f, 2, Color.WHITE)
        val sub = heard.ifEmpty { null }?.let { block(it, ui, 26f, 22f, 1, Color.rgb(0x9A, 0xA0, 0xAC)) }
        var y = (TOP - head.height - (sub?.let { it.height + 8f } ?: 0f)) / 2f + 8f
        for (l in listOfNotNull(head, sub)) { c.save(); c.translate(side.toFloat(), y); l.draw(c); c.restore(); y += l.height + 8f }
        p.color = Color.rgb(0x1B, 0x1F, 0x27)
        for (m in low..high) if (Math.floorMod(m, 12) == 0) edges[m - low].first.let { c.drawRect(it - 1f, TOP, it + 1f, KEYS, p) }
        keyboard(c, emptyMap())
        val h = 44f; val s = h / LogoPaths.HEIGHT; val under = KEYS + KEY_H
        c.save(); c.translate((WIDTH - LogoPaths.WIDTH * s) / 2, under + (HEIGHT - under - h) / 2); c.scale(s, s)
        p.color = Color.rgb(0xEC, 0xEE, 0xF2); for (d in LogoPaths.ink) c.drawPath(PathParser.createPathFromPathData(d), p)
        p.color = MAIN; for (d in LogoPaths.accent) c.drawPath(PathParser.createPathFromPathData(d), p)
        c.restore()
    }

    companion object {
        // Vielfache von 16: Manche Encoder nehmen nichts anderes
        const val WIDTH = 720; const val HEIGHT = 896
        private const val TOP = 140f
        private const val KEYS = 640f
        private const val KEY_H = 156f
        /** So lange (Sekunden) ist ein Ton zu sehen, bevor er klingt. */
        private const val AHEAD = 2.8
        private const val SPEED = (KEYS - TOP) / AHEAD
        private const val SPARK = 0.7
        private val BG = Color.rgb(0x0E, 0x10, 0x14)
        private val MAIN = Color.rgb(0x5C, 0x78, 0xFF)
        private val SECOND = Color.rgb(0xA9, 0xB9, 0xFF)
        private val BAND = Color.rgb(0x56, 0x5F, 0x75)
        private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)
    }
}
