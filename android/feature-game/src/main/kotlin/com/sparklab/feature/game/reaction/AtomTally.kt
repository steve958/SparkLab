package com.sparklab.feature.game.reaction

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.model.Element

private val GAP = 2.dp

/**
 * Conservation at a glance: the atoms that went in, and right under them
 * the same atoms coming out in finished molecules. Each dot is a tiny
 * labelled atom, so it doesn't rely on colour.
 */
@Composable
internal fun AtomTally(room: Dp, totals: Map<String, Int>, into: (String) -> Int, out: (String) -> Int, elementFor: (String) -> Element?) {
    // As large as [room] allows: 9 atoms on a small phone still fit, 4 atoms don't get silly.
    // Labels grow with the system text size, so their real size sets the row height and the room left.
    val inLabel = stringResource(R.string.android_reaction_in)
    val outLabel = stringResource(R.string.android_reaction_out)
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val labels = listOf(inLabel, outLabel).map { measurer.measure(it, labelStyle).size }
    val (labelWidth, labelHeight) = with(LocalDensity.current) { labels.maxOf { it.width }.toDp() to labels.maxOf { it.height }.toDp() }
    val dot = ((room - labelWidth - 4.dp - 10.dp * totals.size) / totals.values.sum() - GAP).coerceIn(13.dp, 22.dp)
    val row = maxOf(dot, labelHeight)
    fun words(label: String, count: (String) -> Int) = "$label: " + totals.keys.joinToString(", ") { "$it ${count(it)}" }
    Row(
        Modifier.clearAndSetSemantics { contentDescription = words(inLabel, into) + ". " + words(outLabel, out) + "." },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (label in listOf(inLabel, outLabel)) Row(Modifier.height(row), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = labelStyle, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for ((element, total) in totals) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val color = elementFor(element)?.tokenColor() ?: Color.Gray
            Box(Modifier.height(row), contentAlignment = Alignment.Center) { Dots(dot, element, color, total, into(element)) }
            Box(Modifier.height(row), contentAlignment = Alignment.Center) { Dots(dot, element, color, total, out(element)) }
        }
    }
}

@Composable
private fun Dots(dot: Dp, symbol: String, color: Color, total: Int, filled: Int) {
    val shown by animateFloatAsState(filled.toFloat(), if (LocalReducedMotion.current) snap() else tween(450), label = "dots")
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.width(dot * total + GAP * (total - 1)).height(dot)) {
        val r = dot.toPx() / 2
        repeat(total) { i ->
            val center = Offset(r + i * (dot + GAP).toPx(), r)
            drawAtomOutline(center, r - 1.dp.toPx() / 2, symbol, color, measurer)
            val fill = (shown - i).coerceIn(0f, 1f)
            if (fill > 0f) {
                drawCircle(color, r * fill, center)
                if (fill > 0.6f) {
                    val label = measurer.measure(symbol, TextStyle(color = Color.White, fontSize = (r * 1.05f).toSp(), fontWeight = FontWeight.Bold))
                    drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
                }
            }
        }
    }
}
