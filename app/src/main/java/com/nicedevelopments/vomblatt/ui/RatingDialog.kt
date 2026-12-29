package com.nicedevelopments.vomblatt.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** „App bewerten?“ mit fünf ruhig atmenden Sternen – derselbe Dialog wie in Harmonica Cheatsheet, im Kleid von NoteScan. */
@Composable
fun RatingDialog(onRate: () -> Unit, onDismiss: () -> Unit) {
    val ink = LocalInk.current
    Dialog(onDismiss) {
        Column(
            Modifier.clip(RoundedCornerShape(28.dp)).background(ink.surface).padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.rate_question), style = Type.title, color = ink.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Stars()
            Spacer(Modifier.height(26.dp))
            PrimaryButton(stringResource(R.string.rate_yes), null, onRate, Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            TextButton(onDismiss) { Text(stringResource(R.string.pro_later), style = Type.label, color = ink.ink2) }
        }
    }
}

private val GOLD = Color(0xFFF5B301)
private val GOLD_LIGHT = Color(0xFFFFD766)

@Composable
private fun Stars() {
    val breath = rememberInfiniteTransition(label = "Sterne")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(5) { i ->
            val size by breath.animateFloat(
                1f, 1.16f,
                infiniteRepeatable(tween(2700, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(i * 360)),
                label = "Stern $i",
            )
            Canvas(Modifier.size(42.dp)) {
                val r = this.size.minDimension / 2f * 0.94f
                val star = star(r)
                scale(size) {
                    translate(center.x, center.y) { drawPath(star, Brush.verticalGradient(listOf(GOLD_LIGHT, GOLD), -r, r)) }
                }
            }
        }
    }
}

/** Fünfzackiger Stern um (0, 0) mit runden Zacken und leicht runden Kerben. */
private fun star(radius: Float): Path {
    val v = List(10) { i ->
        val r = if (i % 2 == 0) radius else radius * 0.382f
        val a = -PI / 2 + i * PI / 5
        (r * cos(a)).toFloat() to (r * sin(a)).toFloat()
    }
    val path = Path()
    for (i in v.indices) {
        val (x, y) = v[i]
        val round = if (i % 2 == 0) 0.46f else 0.28f
        val (px, py) = v[(i + 9) % 10]
        val (nx, ny) = v[(i + 1) % 10]
        if (i == 0) path.moveTo(x + (px - x) * round, y + (py - y) * round) else path.lineTo(x + (px - x) * round, y + (py - y) * round)
        path.quadraticTo(x, y, x + (nx - x) * round, y + (ny - y) * round)
    }
    path.close()
    return path
}
