package com.sparklab.feature.game.scene

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.chem.Bohr
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draw functions for the molecule-builder scene: Compose port of
 * src/game/atom-sprite.ts and bond-graphics.ts. All coordinates are
 * scene-local; the caller applies pan/zoom with a DrawScope transform.
 *
 * Bohr-zoom layers (nucleus, shells, bond flow) take their geometry from
 * [Bohr] in :engine and draw it here with the web's colours.
 *
 * Still to port from PixiApp.tsx: stability pulse, bond preview line +
 * snap ring, particles.
 */
object SceneRenderer {
    const val ATOM_RADIUS = 32f

    /** Minimum touch radius (the web uses 40px so H/He stay ≥ 44px wide). */
    const val HIT_RADIUS = 40f

    private val PERIOD_SCALE = mapOf(1 to 0.78f, 2 to 0.92f, 3 to 1.06f, 4 to 1.18f, 5 to 1.26f, 6 to 1.32f, 7 to 1.36f)

    private val SELECTION = Color(0xFF15803D)
    private val BOND_OUTLINE = Color(0xFF0F172A)
    private val BOND_SHADOW = Color(0xFFCBD5E1)
    private val BOND_FALLBACK = Color(0xFF475569)
    private val IONIC = Color(0xFF7C3AED)

    /** Same row-based scaling as the web's getAtomRadius. */
    fun atomRadius(element: Element?): Float =
        (ATOM_RADIUS * (PERIOD_SCALE[element?.period ?: 2] ?: 1f)).roundToInt().toFloat()

    fun DrawScope.drawBond(
        bond: SceneBond,
        a: SceneAtom,
        b: SceneAtom,
        colorA: Color?,
        colorB: Color?,
        selected: Boolean,
    ) {
        val start = Offset(a.x, a.y)
        val end = Offset(b.x, b.y)
        val d = end - start
        val len = sqrt(d.x * d.x + d.y * d.y)
        if (len == 0f) return
        val normal = Offset(-d.y / len, d.x / len)

        if (selected) drawLine(SELECTION.copy(alpha = 0.35f), start, end, strokeWidth = 18f, cap = StrokeCap.Round)

        when (bond.bondType) {
            BondType.IONIC -> {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                drawLine(BOND_OUTLINE, start, end, strokeWidth = 5f, cap = StrokeCap.Round, pathEffect = dash)
                drawLine(IONIC, start, end, strokeWidth = 3.5f, cap = StrokeCap.Round, pathEffect = dash)
            }
            else -> {
                val count = when (bond.bondType) {
                    BondType.COVALENT_DOUBLE -> 2
                    BondType.COVALENT_TRIPLE -> 3
                    else -> 1
                }
                val spacing = 7f
                val brush = Brush.linearGradient(
                    listOf(colorA ?: BOND_FALLBACK, lerp(colorA ?: BOND_FALLBACK, colorB ?: BOND_FALLBACK, 0.5f), colorB ?: BOND_FALLBACK),
                    start = start,
                    end = end,
                )
                val inner = if (count == 1) 6f else 3.5f
                for (i in 0 until count) {
                    val shift = normal * ((i - (count - 1) / 2f) * spacing)
                    val s = start + shift
                    val e = end + shift
                    if (count == 1) drawLine(BOND_SHADOW, s + Offset(0f, 2f), e + Offset(0f, 2f), strokeWidth = 10f, cap = StrokeCap.Round)
                    drawLine(BOND_OUTLINE, s, e, strokeWidth = inner + 2f, cap = StrokeCap.Round)
                    drawLine(brush, s, e, strokeWidth = inner, cap = StrokeCap.Round)
                }
            }
        }
    }

    /** Lewis layout: dots per side (N, E, S, W), singles before pairs. Same table as PixiApp's VALENCE_LAYOUTS. */
    private val VALENCE_LAYOUTS = arrayOf(
        intArrayOf(0, 0, 0, 0), intArrayOf(1, 0, 0, 0), intArrayOf(1, 0, 1, 0), intArrayOf(1, 1, 1, 0),
        intArrayOf(1, 1, 1, 1), intArrayOf(2, 1, 1, 1), intArrayOf(2, 1, 2, 1), intArrayOf(2, 2, 2, 1),
        intArrayOf(2, 2, 2, 2),
    )

    /** Lone valence electrons as Lewis dots just outside the atom (web: valenceDotPositions + drawValenceDots). */
    fun DrawScope.drawValenceDots(center: Offset, radius: Float, count: Int) {
        if (count <= 0) return
        val layout = VALENCE_LAYOUTS[count.coerceIn(0, 8)]
        val r = radius + 8f
        val angles = floatArrayOf((-Math.PI / 2).toFloat(), 0f, (Math.PI / 2).toFloat(), Math.PI.toFloat())
        for (i in 0 until 4) {
            val a = angles[i]
            val c = center + Offset(kotlin.math.cos(a) * r, kotlin.math.sin(a) * r)
            val perpendicular = Offset(-kotlin.math.sin(a), kotlin.math.cos(a)) * 5f
            val dots = when (layout[i]) {
                1 -> listOf(c)
                2 -> listOf(c + perpendicular, c - perpendicular)
                else -> emptyList()
            }
            for (d in dots) {
                drawCircle(Color.White, 2.5f, d)
                drawCircle(Color(0xB3334155), 2.5f, d, style = Stroke(0.8f))
            }
        }
    }

    /** Ionic charge pill at the atom's upper right: red for +, blue for −. */
    fun DrawScope.drawChargePill(center: Offset, radius: Float, charge: Int, textMeasurer: TextMeasurer) {
        val positive = charge > 0
        val label = textMeasurer.measure(
            com.sparklab.engine.chem.Electrons.chargeLabel(charge),
            TextStyle(color = Color.White, fontSize = 16f.toSp(), fontWeight = FontWeight.Black),
        )
        val w = label.size.width + 12f
        val h = label.size.height + 4f
        val c = center + Offset(radius + 4f, -radius - 2f)
        val topLeft = c - Offset(w / 2, h / 2)
        val corner = androidx.compose.ui.geometry.CornerRadius(h / 2)
        drawRoundRect(if (positive) Color(0xFFDC2626) else Color(0xFF2563EB), topLeft, androidx.compose.ui.geometry.Size(w, h), corner)
        drawRoundRect(if (positive) Color(0xFF991B1B) else Color(0xFF1E3A8A), topLeft, androidx.compose.ui.geometry.Size(w, h), corner, style = Stroke(2f))
        drawText(label, topLeft = c - Offset(label.size.width / 2f, label.size.height / 2f))
    }

    fun DrawScope.drawAtom(
        atom: SceneAtom,
        element: Element?,
        selected: Boolean,
        textMeasurer: TextMeasurer,
    ) {
        val center = Offset(atom.x, atom.y)
        val r = atomRadius(element)
        val base = element?.tokenColor() ?: BOND_FALLBACK
        val light = lerp(base, Color.White, 0.45f)
        val dark = lerp(base, Color.Black, 0.22f)
        val rim = lerp(base, Color.Black, 0.35f)

        if (selected) {
            drawCircle(SELECTION.copy(alpha = 0.32f), r + 11f, center, style = Stroke(3f))
            drawCircle(SELECTION.copy(alpha = 0.95f), r + 6f, center, style = Stroke(3f))
        }
        // Radial gradient offset up-left, like the web's FillGradient (center 0.38/0.32).
        val gradient = Brush.radialGradient(
            0f to light, 0.55f to base, 1f to dark,
            center = center + Offset(-0.24f * r, -0.36f * r),
            radius = r * 1.3f,
        )
        drawCircle(gradient, r, center)
        drawCircle(rim.copy(alpha = 0.85f), r, center, style = Stroke(1.5f))

        val label = textMeasurer.measure(
            atom.elementId,
            // Sized in scene units (px before the zoom transform) so the label scales with the atom.
            TextStyle(color = Color.White, fontSize = (r * 0.62f).toSp(), fontWeight = FontWeight.Bold),
        )
        drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
    }

    // --- Bohr zoom ------------------------------------------------------------

    private val NUCLEUS_FILL = Color(0xFF0F172A)
    private val PROTON = Color(0xFFEF4444)
    private val PROTON_RIM = Color(0xFF991B1B)
    private val NEUTRON = Color(0xFF94A3B8)
    private val NEUTRON_RIM = Color(0xFF475569)
    private val SHELL_RING = Color(0xFF64748B)
    private val ELECTRON_RIM = Color(0xFF334155)
    private val FLOW_CORE = Color(0xFFFDE047)
    private val FLOW_HALO = Color(0xFFFACC15)
    private val FLOW_RIM = Color(0xFF854D0E)

    /** Protons (red) then neutrons (slate) packed in the nucleus (web drawNuclei). */
    fun DrawScope.drawNucleus(center: Offset, atomRadius: Float, protons: Int, neutrons: Int, alpha: Float) {
        val total = protons + neutrons
        if (total <= 0 || alpha <= 0f) return
        val nr = Bohr.nucleusRadius(atomRadius)
        drawCircle(NUCLEUS_FILL, nr + 2f, center, alpha = 0.18f * alpha)
        val dot = Bohr.nucleonDotRadius(total, nr)
        Bohr.nucleonPositions(total, nr).forEachIndexed { i, p ->
            val c = center + Offset(p.x, p.y)
            val proton = i < protons
            drawCircle(if (proton) PROTON else NEUTRON, dot, c, alpha = alpha)
            drawCircle(if (proton) PROTON_RIM else NEUTRON_RIM, dot, c, alpha = alpha, style = Stroke(0.4f))
        }
    }

    /** Faint shell rings with white electrons riding them (web drawElectronShells). */
    fun DrawScope.drawShells(center: Offset, atomRadius: Float, shells: List<Int>, timeSec: Float, reducedMotion: Boolean, alpha: Float) {
        if (shells.isEmpty() || alpha <= 0f) return
        Bohr.shellRadii(shells.size, atomRadius).forEachIndexed { s, radius ->
            drawCircle(SHELL_RING, radius, center, alpha = 0.35f * alpha, style = Stroke(0.7f))
            for (e in Bohr.shellElectrons(shells[s], s, shells.size, radius, timeSec, reducedMotion)) {
                val c = center + Offset(e.x, e.y)
                drawCircle(Color.White, 2.2f, c, alpha = alpha)
                drawCircle(ELECTRON_RIM, 2.2f, c, alpha = 0.7f * alpha, style = Stroke(0.5f))
            }
        }
    }

    /** Amber electrons moving along bonds: shared pairs or a transferred electron (web drawBondFlow). */
    fun DrawScope.drawBondFlow(electrons: List<Bohr.FlowElectron>, alpha: Float) {
        if (alpha <= 0f) return
        for (e in electrons) {
            val c = Offset(e.x, e.y)
            val (halo, core, haloAlpha) = if (e.ionic) Triple(5.5f, 2.6f, 0.42f) else Triple(4.5f, 2.3f, 0.4f)
            drawCircle(FLOW_HALO, halo, c, alpha = haloAlpha * alpha)
            drawCircle(FLOW_CORE, core, c, alpha = alpha)
            drawCircle(FLOW_RIM, core, c, alpha = 0.7f * alpha, style = Stroke(0.5f))
        }
    }
}
