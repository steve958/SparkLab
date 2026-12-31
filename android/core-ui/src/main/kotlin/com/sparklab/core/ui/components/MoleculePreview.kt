package com.sparklab.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.game.MoleculeShape
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.Molecule
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Static 2D Lewis-style picture of a molecule. Port of the web's
 * components/MoleculePreview.tsx with the same layered bonds, but in the
 * molecule's proper shape ([MoleculeLayout]).
 * Decorative: callers describe the molecule in text.
 */
@Composable
fun MoleculePreview(molecule: Molecule, elementFor: (String) -> Element?, modifier: Modifier = Modifier) {
    // Advanced molecules bring their own drawing and are shown without hydrogens, as when building them.
    val graph = remember(molecule) { if (molecule.coords2d == null) molecule.allowedBondGraph else PartsBuilder.withoutHydrogens(molecule.allowedBondGraph) }
    val layout = remember(molecule) { molecule.coords2d?.let { MoleculeLayout.of(it.take(graph.nodes.size)) } ?: MoleculeLayout.of(graph) }
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier.clearAndSetSemantics {}) {
        val unit = size.minDimension / 100f
        val origin = Offset((size.width - 100f * unit) / 2f, (size.height - 100f * unit) / 2f)
        fun p(i: Int) = origin + layout.positions[i] * unit
        val atomR = layout.atomRadius * unit
        val colors = graph.nodes.map { elementFor(it.elementId)?.tokenColor() ?: Color(0xFF94A3B8) }

        for (e in graph.edges) drawPreviewBond(p(e.from), p(e.to), e.type, colors[e.from], colors[e.to], unit)
        graph.nodes.forEachIndexed { i, node ->
            val c = p(i)
            drawCircle(colors[i], atomR, c)
            drawCircle(Color(0xFF0F172A), atomR, c, style = Stroke(0.6f * unit))
            val label = textMeasurer.measure(node.elementId, TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = (atomR * 1.05f).toSp()))
            drawText(label, topLeft = c - Offset(label.size.width / 2f, label.size.height / 2f))
        }
    }
}

private val BOND_SHADOW = Color(0xFFCBD5E1)
private val BOND_OUTLINE = Color(0xFF0F172A)
private val IONIC = Color(0xFF7C3AED)

private fun DrawScope.drawPreviewBond(a: Offset, b: Offset, type: BondType, colorA: Color, colorB: Color, unit: Float) {
    val d = b - a
    val len = sqrt(d.x * d.x + d.y * d.y)
    if (len == 0f) return
    val perp = Offset(-d.y / len, d.x / len)
    if (type == BondType.IONIC) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(3f * unit, 1.6f * unit))
        drawLine(BOND_OUTLINE.copy(alpha = 0.85f), a, b, 2.4f * unit, StrokeCap.Round, dash)
        drawLine(IONIC, a, b, 1.4f * unit, StrokeCap.Round, dash)
        return
    }
    val brush = Brush.linearGradient(listOf(colorA, colorB), start = a, end = b)
    fun layered(s: Offset, e: Offset, inner: Float, outline: Float, shadow: Float) {
        drawLine(BOND_SHADOW.copy(alpha = 0.55f), s, e, shadow * unit, StrokeCap.Round)
        drawLine(BOND_OUTLINE, s, e, outline * unit, StrokeCap.Round)
        drawLine(brush, s, e, inner * unit, StrokeCap.Round)
    }
    when (type) {
        BondType.COVALENT_DOUBLE -> {
            val o = perp * (1.8f * unit)
            layered(a + o, b + o, 1.2f, 2.2f, 3.4f)
            layered(a - o, b - o, 1.2f, 2.2f, 3.4f)
        }
        BondType.COVALENT_TRIPLE -> {
            val o = perp * (2.4f * unit)
            layered(a + o, b + o, 1.1f, 2.0f, 3.0f)
            layered(a, b, 1.1f, 2.0f, 3.0f)
            layered(a - o, b - o, 1.1f, 2.0f, 3.0f)
        }
        else -> layered(a, b, 1.7f, 2.8f, 4.2f)
    }
}

/**
 * Layout in a 100×100 box, with the same shapes as on the canvas
 * ([MoleculeShape]: bent water, zigzag H₂O₂). The web draws these straight.
 */
class MoleculeLayout private constructor(val positions: List<Offset>, val atomRadius: Float) {
    companion object {
        private const val RADIUS = 14f
        private const val GAP = 14f

        /** A ready drawing (coords2d), scaled to the box. */
        fun of(coords: List<List<Float>>): MoleculeLayout {
            val midX = (coords.minOf { it[0] } + coords.maxOf { it[0] }) / 2
            val midY = (coords.minOf { it[1] } + coords.maxOf { it[1] }) / 2
            val span = maxOf(coords.maxOf { it[0] } - midX, coords.maxOf { it[1] } - midY)
            // A bond is 1 long; atoms take a third of it.
            val scale = minOf(28f, 48f / (span + 0.33f))
            return MoleculeLayout(coords.map { (x, y) -> Offset(50f + (x - midX) * scale, 50f + (y - midY) * scale) }, 0.33f * scale)
        }

        fun of(graph: BondGraph): MoleculeLayout {
            if (graph.nodes.isEmpty()) return MoleculeLayout(emptyList(), RADIUS)
            val shape = MoleculeShape.of(graph, radius = { RADIUS }, gap = GAP)
            val reach = shape.maxOf { maxOf(abs(it.x), abs(it.y)) } + RADIUS
            val scale = minOf(1f, 48f / reach)
            return MoleculeLayout(shape.map { Offset(50f + it.x * scale, 50f + it.y * scale) }, RADIUS * scale)
        }
    }
}
