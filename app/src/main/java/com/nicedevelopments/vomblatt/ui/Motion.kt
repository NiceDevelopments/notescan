package com.nicedevelopments.vomblatt.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.nicedevelopments.vomblatt.R

/*
 * Bewegung (Gideon, 01.01.2027: „corporate, smooth“, seriös, nicht übertrieben): kurz, ohne Federn und Wippen. Ankommen bremst weich ab,
 * Gehen ist schneller als Kommen. Sie zeigt nur, was sich gerade ändert. Bei abgeschalteten Animationen entfällt alles von selbst.
 */
internal val ARRIVE = CubicBezierEasing(.16f, 1f, .3f, 1f)

/** Farbe gleitet beim Umschalten, statt umzuspringen. */
@Composable
internal fun glide(color: Color): Color = animateColorAsState(color, tween(160), label = "Farbe").value

/** Hauptknopf gibt unter dem Finger leicht nach wie eine Taste. Vor Schatten und `clip` setzen. */
@Composable
internal fun Modifier.yields(source: InteractionSource): Modifier {
    val down by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (down) .96f else 1f, tween(if (down) 80 else 220, easing = ARRIVE), label = "Druck")
    return graphicsLayer { scaleX = size; scaleY = size }
}

/** Abspielen/Anhalten: Das eine Zeichen geht im anderen auf. */
@Composable
internal fun PlayIcon(playing: Boolean, tint: Color, size: Dp) = AnimatedContent(
    playing, label = "Abspielen",
    transitionSpec = { (fadeIn(tween(140)) + scaleIn(tween(200, easing = ARRIVE), .7f)) togetherWith (fadeOut(tween(90)) + scaleOut(tween(140), .7f)) using null },
) { on -> Icon(if (on) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, stringResource(if (on) R.string.pause else R.string.play), tint = tint, modifier = Modifier.size(size)) }
