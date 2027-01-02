package com.nicedevelopments.vomblatt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.res.stringResource
import com.nicedevelopments.vomblatt.R
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type

/** Die eine Hauptaktion eines Bildschirms – Kobalt, voll abgerundet. */
@Composable
fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val ink = LocalInk.current
    val press = remember { MutableInteractionSource() }
    Row(
        modifier
            .yields(press)
            .heightIn(min = 56.dp)
            .then(if (enabled) Modifier.lifted(RoundedCornerShape(28.dp), 2.dp) else Modifier)
            .clip(RoundedCornerShape(28.dp))
            .background(if (enabled) ink.accent else ink.raised)
            .clickable(press, ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (enabled) ink.onAccent else ink.ink3, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        WholeWords(text, Type.button, if (enabled) ink.onAccent else ink.ink3)
    }
}

/** Zweitrangige Aktion: Tinte auf leicht erhabener Fläche. */
@Composable
fun SecondaryButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(ink.raised)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = ink.ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        WholeWords(text, Type.label, ink.ink)
    }
}

/** Runder Symbolknopf. */
@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, filled: Boolean = false) {
    val ink = LocalInk.current
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) ink.raised else ink.bg.copy(alpha = 0f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = ink.ink, modifier = Modifier.size(24.dp)) }
}

/** Symbolknopf, der sich mit anderen die Zeile teilt: 48 dp hoch, so breit wie Platz ist. */
@Composable
fun IconPill(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(ink.raised).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = ink.ink, modifier = Modifier.size(24.dp)) }
}

/**
 * „♩ / min“ mit der Viertelnote aus Bravura. Als Schriftzeichen kam die Note aus irgendeiner Schrift des Handys und war dort winzig oder
 * ohne Hals (Gideon 01.01.2027, Mate 9).
 */
@Composable
fun PerMinute(style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val font = rememberMusicFont()
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = font.typeface } }
    val bounds = remember { android.graphics.Rect() }
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { style.fontSize.toPx() }
    val note = "\uECA5"
    // Größe nach den wirklichen Umrissen: Die Note ist etwas höher als ein Großbuchstabe
    paint.textSize = px; paint.getTextBounds(note, 0, note.length, bounds)
    paint.textSize = px * px * 0.95f / bounds.height().coerceAtLeast(1); paint.getTextBounds(note, 0, note.length, bounds)
    val d = androidx.compose.ui.platform.LocalDensity.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(Modifier.size(with(d) { (bounds.width() + 2).toDp() }, with(d) { (bounds.height() + 2).toDp() })) {
            paint.color = color.toArgb()
            drawContext.canvas.nativeCanvas.drawText(note, 1f - bounds.left, 1f - bounds.top, paint)
        }
        Text(" / min", style = style, color = color, maxLines = 1, softWrap = false)
    }
}

/**
 * Einzeiliger Text, der nicht in seinen Platz passt, wird kleiner statt abgeschnitten (bis [min] der üblichen Größe) – für Knöpfe auf
 * schmalen Bildschirmen, in langen Sprachen und bei großer Schrift (Gideon 01.01.2027).
 */
fun Modifier.fit(min: Float = 0.6f) = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, maxWidth = if (c.hasBoundedWidth) (c.maxWidth / min).toInt() else c.maxWidth))
    val k = if (c.hasBoundedWidth && p.width > c.maxWidth) c.maxWidth / p.width.toFloat() else 1f
    layout((p.width * k).toInt(), (p.height * k).toInt()) {
        p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    }
}

/** Läge ein Zeilenende an der Stelle [end] mitten in einem Wort? Thailändisch, Chinesisch, Japanisch, Koreanisch trennen ohne Leerzeichen. */
internal fun splitsWord(text: String, end: Int): Boolean =
    end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter() && text.none { it.code >= 0x0E00 && it.isLetter() && it.code !in 0x1E00..0x1FFF }

/** Knopftext, der auf schmalen Bildschirmen umbricht, aber nie mitten im Wort: Passt ein Wort nicht, wird die Schrift kleiner. */
@Composable
private fun WholeWords(text: String, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color) {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    var k by remember(text, cfg.screenWidthDp, cfg.fontScale) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Text(text, style = style.copy(fontSize = style.fontSize * k, lineHeight = style.lineHeight * k), color = color, onTextLayout = { l ->
        if (k > 0.66f && (0 until l.lineCount - 1).any { i -> splitsWord(text, l.getLineEnd(i)) }) k -= 0.07f
    })
}

/** Platz für Systemtasten und Kameraloch an den Seiten (Querformat): Sie liegen sonst über unseren Knöpfen. */
@Composable
fun Modifier.clearSides(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** Kleines Schloss oben rechts am Symbol: gehört zu NoteScan Pro (nur solange nicht gekauft). */
@Composable
fun androidx.compose.foundation.layout.BoxScope.LockMark() {
    val ink = LocalInk.current
    Icon(Icons.Outlined.Lock, stringResource(R.string.pro_title), tint = ink.ink3, modifier = Modifier.align(Alignment.TopEnd).offset(x = 11.dp, y = (-3).dp).size(11.dp))
}

/** Umschalter mit Symbol und kurzer Beschriftung (Hände, Schleife, Metronom). */
@Composable
fun ToggleTile(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, locked: Boolean = false) {
    val ink = LocalInk.current
    androidx.compose.foundation.layout.Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(glide(if (on) ink.accentSoft else ink.accentSoft.copy(alpha = 0f)))
            .toggleable(on, role = Role.Switch) { onClick() }
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp, maxWidth = 96.dp)
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (on) ink.accent else ink.ink2, modifier = Modifier.size(22.dp))
            if (locked) LockMark()
        }
        Spacer(Modifier.height(3.dp))
        Text(label, style = Type.small, color = if (on) ink.accent else ink.ink2, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.fit())
    }
}

/** Notensymbol-Knopf: Bravura-Glyph, optisch mittig über seine tatsächlichen Umrisse gesetzt. */
@Composable
fun SymbolPill(symbol: String, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    val font = rememberMusicFont()
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = font.typeface } }
    val bounds = remember { android.graphics.Rect() }
    val color = glide(if (selected) ink.bg else ink.ink)
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(glide(if (selected) ink.ink else ink.raised))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            paint.textSize = 30.dp.toPx()
            paint.color = color.toArgb()
            paint.getTextBounds(symbol, 0, symbol.length, bounds)
            val x = size.width / 2 - bounds.exactCenterX()
            val y = size.height / 2 - bounds.exactCenterY()
            drawContext.canvas.nativeCanvas.drawText(symbol, x, y, paint)
        }
    }
}

/** Kleine Auswahlpille (Notenwerte, Vorzeichen). */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(glide(if (selected) ink.ink else ink.raised))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.label, color = glide(if (selected) ink.bg else ink.ink)) }
}

/** Segmentierter Umschalter (z. B. Noten | Foto). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, tight: Boolean = false) {
    val ink = LocalInk.current
    // Die dunkle Fläche gleitet zur neuen Wahl: Lage und Breite jeder Möglichkeit
    val spots = remember(options.size) { androidx.compose.runtime.mutableStateListOf(*Array(options.size) { Offset.Zero }) }
    val at by animateFloatAsState(selected.toFloat(), tween(240, easing = ARRIVE), label = "Wahl")
    Row(
        modifier
            .fit()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, ink.line, RoundedCornerShape(20.dp))
            .padding(3.dp)
            .drawBehind {
                val i = at.toInt().coerceIn(0, spots.lastIndex); val a = spots[i]; val b = spots[(i + 1).coerceAtMost(spots.lastIndex)]; val t = at - i
                val x = a.x + (b.x - a.x) * t
                if (a.y > 0f) drawRoundRect(ink.ink, Offset(x, 0f), Size(a.y + (b.y - a.y) * t, size.height), CornerRadius(size.height / 2))
            }
    ) {
        options.forEachIndexed { i, s ->
            Box(
                Modifier
                    .onPlaced { spots[i] = Offset(it.positionInParent().x, it.size.width.toFloat()) }
                    .clip(RoundedCornerShape(17.dp))
                    .selectable(i == selected, role = Role.Tab) { onSelect(i) }
                    .padding(horizontal = if (tight) 9.dp else 14.dp, vertical = 9.dp),
            ) { Text(s, style = Type.label, color = glide(if (i == selected) ink.bg else ink.ink2), maxLines = 1, softWrap = false) }
        }
    }
}
