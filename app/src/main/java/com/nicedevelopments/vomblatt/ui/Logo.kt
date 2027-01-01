package com.nicedevelopments.vomblatt.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import kotlinx.coroutines.launch

/** Kobalt des Logos (Gideons Entwurf, etwas kräftiger als die Signalfarbe der App). */
private val LogoBlue = Color(0xFF0C3BE6)

// Versteckte Bewegung, siehe [NoteScanLogo]: erst kräftig hinein, dann ruhiger zurück (exponentiell, S und Note schwingen etwas über)
private const val SHOT_MS = 720
private val INTO = CubicBezierEasing(.87f, 0f, .13f, 1f)
private val BACK = CubicBezierEasing(.5f, 0f, .3f, 1.5f)
private val HOME = CubicBezierEasing(.5f, 0f, .15f, 1f)
private val OVER = CubicBezierEasing(.5f, 0f, .2f, 1.45f)

/** Schließt das S oben: Im Entwurf ist es dort offen, weil der Notenhals davorsteht. Zu sehen nur, solange der Hals nach unten fährt. */
private const val BRIDGE = "M630,47 L633,46.7 L641,46.7 L645,46.9 L645,64.5 L641.8,64.5 L633,64.2 L630,64.8Z"

/** Zeitpunkte des Blitzes in ms und wie hell die Ecken dann sind: kurzer Vorblitz, dann der eigentliche. */
private val FLASH = listOf(0f to 1f, 16f to 0f, 50f to 0f, 75f to 1f, 120f to 1f, 136f to 0f, 205f to 0f, 275f to 1f)

private fun lit(ms: Float): Float {
    val i = FLASH.indexOfLast { it.first <= ms }
    val (t, a) = FLASH[i]
    val (u, b) = FLASH.getOrNull(i + 1) ?: return 1f
    return a + (b - a) * (ms - t) / (u - t)
}

/** So weit sitzen die Ecken beim zweiten Aufleuchten weiter innen; danach gleiten sie an ihren Platz zurück (Gideon 01.01.2027). */
private const val INSET = 14f
private fun inset(ms: Float): Float = if (ms < 170f) 0f else INSET * (1f - HOME.transform(((ms - 300f) / 360f).coerceIn(0f, 1f)))

/** 0 = Ruhe, 1 = ganz ausgelenkt: ab [from] in [into] ms hin, danach in [back] ms zurück. */
private fun dip(ms: Float, from: Int, into: Int, back: Int, home: Easing): Float {
    val t = ms - from
    return if (t <= 0f) 0f else if (t < into) INTO.transform(t / into) else 1f - home.transform(((t - into) / back).coerceAtMost(1f))
}

/**
 * Langes Logo „NoteScan“ (Optik/Logo lang 2.svg): Schrift in der Textfarbe, Notenhals, Notenkopf und Sucherecken in Kobalt.
 * Im dunklen Modus hell auf dunkel; die Innenflächen der Buchstaben sind Löcher, kein Weiß.
 *
 * Kleine Überraschung, von der niemand weiß (Gideon 01.01.2027): Ein Tipp auf das S löst ein Foto aus – die Ecken blitzen zweimal, beim zweiten Mal etwas weiter innen, das S zieht
 * sich zusammen, die Note taucht kurz ab. Absichtlich ohne Hinweis, auch nicht für Vorleseprogramme.
 */
@Composable
fun NoteScanLogo(height: Dp, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    fun paths(l: List<String>) = l.map { PathParser().parsePathString(it).toPath() }
    val frame = remember { paths(LogoPaths.accent).map { it.getBounds() }.let { b -> Rect(b.minOf { it.left }, b.minOf { it.top }, b.maxOf { it.right }, b.maxOf { it.bottom }) } }
    // Das S sind die schwarzen Teile im Sucher, die Note das Blaue in seiner Mitte; die Ecken liegen außen
    val (ess, letters) = remember { paths(LogoPaths.ink).partition { it.getBounds().let { b -> b.left > frame.left && b.right < frame.right } } }
    val (note, corners) = remember { paths(LogoPaths.accent).partition { it.getBounds().center.x.let { x -> x > frame.left + frame.width * .25f && x < frame.right - frame.width * .25f } } }
    val bridge = remember { PathParser().parsePathString(BRIDGE).toPath() }
    val accent = if (ink.dark) ink.accent else LogoBlue
    val clock = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    Canvas(
        modifier.height(height).aspectRatio(LogoPaths.WIDTH / LogoPaths.HEIGHT).semantics { contentDescription = "NoteScan" }.pointerInput(Unit) {
            detectTapGestures { p ->
                val x = p.x / size.height * LogoPaths.HEIGHT
                if (x < frame.left - 25f || x > frame.right + 25f || clock.isRunning) return@detectTapGestures
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch { clock.snapTo(0f); clock.animateTo(SHOT_MS.toFloat(), tween(SHOT_MS, easing = LinearEasing)); clock.snapTo(0f) }
            }
        },
    ) {
        val s = size.height / LogoPaths.HEIGHT
        val ms = clock.value
        scale(s, s, pivot = Offset.Zero) {
            for (p in letters) drawPath(p, ink.ink)
            val shrink = 1f - .26f * dip(ms, 0, 200, 420, BACK)
            scale(shrink, shrink, pivot = Offset(frame.center.x, 148f)) {
                drawPath(bridge, ink.ink)
                for (p in ess) drawPath(p, ink.ink)
            }
            val deep = dip(ms, 40, 200, 480, OVER)
            translate(0f, 10f * deep) { scale(1f - .04f * deep, 1f - .04f * deep, pivot = Offset(frame.center.x, 281f)) { for (p in note) drawPath(p, accent) } }
            val inside = inset(ms)
            for (p in corners) {
                val c = p.getBounds().center
                translate(if (c.x < frame.center.x) inside else -inside, if (c.y < frame.center.y) inside else -inside) { drawPath(p, accent, alpha = lit(ms)) }
            }
        }
    }
}
