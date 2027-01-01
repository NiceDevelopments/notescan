package com.nicedevelopments.vomblatt.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * Tiefe (Gideon, 31.12.2026: „sehr viel Weiß“; übernommen aus Sheet to Tabs, Schattenfarbe zum Porzellangrau). Wenige Stufen, mehr nicht:
 * Karten und Hauptknöpfe liegen knapp auf dem Grund (kein weiter blauer Schein, Gideon), das untere Blatt über den Noten.
 */
private val SHADE = Color(0xFF10162A)

/** Karte oder Knopf mit weichem Schatten; vor `clip` setzen. */
@Composable
internal fun Modifier.lifted(shape: Shape, height: Dp = 3.dp): Modifier {
    // Zweimal zurückgenommen (Gideon, 01.01.2027)
    val c = (if (LocalInk.current.dark) Color.Black else SHADE).copy(alpha = .35f)
    return shadow(height, shape, clip = false, ambientColor = c, spotColor = c)
}

/**
 * Schatten des unteren Blatts nach oben auf die Noten. Der Systemschatten fällt nach unten und wäre an der Oberkante kaum
 * zu sehen, deshalb selbst gezeichnet. Als vorgerechnetes Bild statt mit Verläufen: Mit kreisförmigen Verläufen stürzte der
 * Emulator beim Öffnen eines Lieds ab (SwiftShader, 31.12.2026, fünfmal), und darauf laufen auch Googles Vorabtests.
 */
@Composable
internal fun Modifier.sheetShadow(corner: Dp, reach: Dp = 30.dp): Modifier {
    val dark = LocalInk.current.dark
    return drawWithCache {
        val r = corner.roundToPx(); val far = reach.roundToPx(); val side = r + far
        // linke Ecke: Mittelpunkt des Bogens unten rechts im Bild; die letzte Spalte ist zugleich die gerade Kante
        val image = shade(side, if (dark) Color.Black else SHADE, if (dark) .09f else .035f) { x, y -> (hypot(side - 1f - x, side - 1f - y) - r) / far }
        val wide = size.width.roundToInt()
        onDrawBehind {
            if (wide <= 2 * r) return@onDrawBehind
            // außerhalb des Bildschirms liegt nur, was links über den Rand ragt
            drawImage(image, IntOffset(far, 0), IntSize(r, side), IntOffset(0, -far), IntSize(r, side))
            drawImage(image, IntOffset(side - 1, 0), IntSize(1, side), IntOffset(r, -far), IntSize(wide - 2 * r, side))
            scale(-1f, 1f) { drawImage(image, IntOffset(far, 0), IntSize(r, side), IntOffset(0, -far), IntSize(r, side)) }
        }
    }
}

/** Quadratisches Bild, dessen Deckkraft mit dem Abstand [away] (0 = Kante, 1 = Ende) erst steil, dann sanft abnimmt. */
private fun shade(side: Int, color: Color, peak: Float, away: (Int, Int) -> Float): ImageBitmap {
    val rgb = color.toArgb() and 0xFFFFFF
    val dots = IntArray(side * side) { i ->
        val left = 1 - away(i % side, i / side).coerceIn(0f, 1f)
        ((peak * left * left * 255).roundToInt() shl 24) or rgb
    }
    return Bitmap.createBitmap(dots, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Was unter eine Leiste scrollt, verschwindet weich im Grund, statt an ihrer Oberkante abgeschnitten zu werden. */
internal fun Modifier.fadeAbove(ground: Color, reach: Dp = 24.dp): Modifier = drawBehind {
    val h = reach.toPx()
    drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), startY = -h, endY = 0f), Offset(0f, -h), Size(size.width, h))
}

/** Aufklappmenüs: ein Drittel so hoch wie von Haus aus, passend zu den übrigen Schatten. */
internal val MENU_RISE = 1.dp
