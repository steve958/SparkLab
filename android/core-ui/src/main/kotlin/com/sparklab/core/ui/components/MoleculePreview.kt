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
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.Molecule
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Static 2D Lewis-style picture of a molecule. Port of the web's
 * components/MoleculePreview.tsx: same 100×100 unit layout (single atom,
 * diatomic, star around a centre, or chain) and the same layered bonds.
 * Decorative: callers describe the molecule in text.
 */
@Composable
fun MoleculePreview(molecule: Molecule, elementFor: (String) -> Element?, modifier: Modifier = Modifier) {
    val graph = molecule.allowedBondGraph
    val positions = remember(molecule.moleculeId) { MoleculeLayout.layout(graph) }
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier.clearAndSetSemantics {}) {
        val unit = size.minDimension / 100f
        val origin = Offset((size.width - 100f * unit) / 2f, (size.height - 100f * unit) / 2f)
        fun p(i: Int) = origin + positions[i] * unit
        val atomR = MoleculeLayout.atomRadiusFor(graph.nodes.size) * unit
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

/** Shape-based layout in a 100×100 box (web layoutMolecule). Pure, so it is unit-testable. */
object MoleculeLayout {

    fun atomRadiusFor(nodeCount: Int): Float = when {
        nodeCount <= 2 -> 14f
        nodeCount <= 3 -> 12f
        nodeCount <= 5 -> 10f
        else -> 8f
    }

    fun layout(graph: BondGraph): List<Offset> {
        val n = graph.nodes.size
        if (n == 0) return emptyList()
        if (n == 1) return listOf(Offset(50f, 50f))
        if (n == 2) return listOf(Offset(22f, 50f), Offset(78f, 50f))

        val adj = List(n) { mutableListOf<Int>() }
        graph.edges.forEach { adj[it.from] += it.to; adj[it.to] += it.from }

        // Star: one node bonded to all others (CH₄, NH₃, H₂O, CO₂).
        var center = 0
        for (i in 1 until n) if (adj[i].size > adj[center].size) center = i
        if (adj[center].size == n - 1) {
            val positions = Array(n) { Offset.Zero }
            positions[center] = Offset(50f, 50f)
            val leaves = adj[center]
            if (leaves.size == 2) {
                // Two-leaf stars read left-to-right like a textbook diagram.
                positions[leaves[0]] = Offset(22f, 50f)
                positions[leaves[1]] = Offset(78f, 50f)
                return positions.toList()
            }
            val radius = if (leaves.size >= 4) 32f else 30f
            leaves.forEachIndexed { i, leaf ->
                val angle = -PI / 2 + i * 2 * PI / leaves.size
                positions[leaf] = Offset(50f + cos(angle).toFloat() * radius, 50f + sin(angle).toFloat() * radius)
            }
            return positions.toList()
        }

        // Chain: breadth-first from a degree-1 end, laid out left to right (H₂O₂).
        val start = (0 until n).firstOrNull { adj[it].size == 1 } ?: 0
        val order = mutableListOf<Int>()
        val visited = mutableSetOf(start)
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            order += current
            for (next in adj[current]) if (visited.add(next)) queue.addLast(next)
        }
        val positions = Array(n) { Offset(50f, 50f) }
        val span = 76f
        val left = (100f - span) / 2f
        order.forEachIndexed { i, node ->
            val t = if (order.size == 1) 0.5f else i / (order.size - 1f)
            positions[node] = Offset(left + t * span, 50f)
        }
        return positions.toList()
    }
}
