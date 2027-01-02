package com.nicedevelopments.vomblatt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import kotlinx.coroutines.launch

/**
 * Rollbare Liste in einem Dialog, der man ansieht, dass es weitergeht (Gideon, 31.12.2026: „bei G-Instrument wäre es schon zu Ende“):
 * Solange unten noch etwas kommt, läuft der Rand aus und ein Pfeil steht da; ein Tipp darauf rollt weiter.
 */
@Composable
internal fun ScrollList(modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    val ink = LocalInk.current
    val scope = rememberCoroutineScope()
    val more = scroll.canScrollForward
    val fade by animateFloatAsState(if (more) 1f else 0f, label = "Auslauf")
    Box {
        Column(
            modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val h = 72.dp.toPx()
                if (fade > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - fade)), size.height - h, size.height), blendMode = BlendMode.DstIn)
            }.verticalScroll(scroll),
            content = content,
        )
        AnimatedVisibility(more, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            // Vorlesehilfen rollen selbst, für sie ist der Pfeil nur im Weg
            Box(
                Modifier.clearAndSetSemantics { }.size(40.dp).clip(CircleShape).background(ink.accent)
                    .clickable { scope.launch { scroll.animateScrollBy(scroll.viewportSize * .7f) } },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.KeyboardArrowDown, null, tint = ink.onAccent) }
        }
    }
}

/** Seitlich schiebbare Reihe: Wo noch etwas kommt, läuft der Rand aus, statt dass ein Knopf „einfach nur sinnlos abgeschnitten“ aussieht (Gideon 02.01.2027). Vor `horizontalScroll` setzen. */
@Composable
internal fun Modifier.fadeSides(scroll: ScrollState, reach: androidx.compose.ui.unit.Dp = 44.dp): Modifier {
    val start by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, label = "Auslauf links")
    val end by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, label = "Auslauf rechts")
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = reach.toPx()
        // Arabisch läuft von rechts: dort ist „zurück“ der rechte Rand
        val (left, right) = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) end to start else start to end
        if (left > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - left), Color.Black), 0f, w), blendMode = BlendMode.DstIn)
        if (right > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - right)), size.width - w, size.width), blendMode = BlendMode.DstIn)
    }
}
