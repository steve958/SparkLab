package com.sparklab.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.chem.Molecule3D
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.Molecule
import kotlin.math.max
import kotlin.math.min

/**
 * "View 3D" for the mission's target molecules: port of GameHUD's 3D modal
 * and components/Molecule3DCanvas.tsx. The web renders with 3Dmol;
 * Android draws the same ball-and-stick picture on a Canvas from the same
 * preset coordinates ([Molecule3D]): 3Dmol's Jmol colours, spheres at
 * 0.22 × van der Waals radius, one stick per shared electron pair (a
 * dashed line for ionic bonds), a slow spin about the vertical axis (off
 * with reduced motion), and drag to rotate.
 *
 * Several unique targets get a row of tabs, as on the web. Molecule names
 * are the content's English display names, as on the web.
 */
@Composable
fun Molecule3DDialog(molecules: List<Molecule>, elementFor: (String) -> Element?, onClose: () -> Unit) {
    if (molecules.isEmpty()) return
    var index by rememberSaveable { mutableIntStateOf(0) }
    val active = molecules[index.coerceIn(0, molecules.lastIndex)]
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp, modifier = Modifier.widthIn(max = 512.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.game_view_3d_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close)) }
                }
                if (molecules.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    ) {
                        molecules.forEachIndexed { i, m ->
                            FilterChip(
                                selected = m == active,
                                onClick = { index = i },
                                label = { Text(m.displayName, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFFF0F9FF), labelColor = Color(0xFF0369A1),
                                    selectedContainerColor = Color(0xFF0284C7), selectedLabelColor = Color.White,
                                ),
                            )
                        }
                    }
                }
                // Same size rule as the web: up to 300 tall, at least 220, else 45% of the screen.
                val height = min(300f, max(220f, screenHeight * 0.45f)).dp
                // Remount per molecule so the rotation restarts, like the web's key={moleculeId}.
                key(active.moleculeId) {
                    MoleculeBallAndStick(active, elementFor, Modifier.fillMaxWidth().height(height))
                }
                Spacer(Modifier.size(12.dp))
                Text(active.displayName, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF64748B), textAlign = TextAlign.Center)
            }
        }
    }
}

/** The ball-and-stick canvas. Drag rotates; it spins slowly unless reduced motion is on. */
@Composable
fun MoleculeBallAndStick(molecule: Molecule, elementFor: (String) -> Element?, modifier: Modifier = Modifier) {
    val atoms = remember(molecule) { Molecule3D.atoms(molecule) }
    val edges = molecule.allowedBondGraph.edges
    val colors = remember(molecule) {
        atoms.map { a -> Molecule3D.jmolColor(a.elementId)?.let { Color(it) } ?: elementFor(a.elementId)?.tokenColor() ?: Color.Gray }
    }
    val reach = remember(molecule) {
        Molecule3D.boundingRadius(atoms) + (atoms.maxOfOrNull { Molecule3D.vdwRadius(it.elementId) * Molecule3D.SPHERE_SCALE } ?: 0.5)
    }
    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0f) }
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                yaw += SPIN_RAD_PER_SEC * (now - last) / 1_000_000_000f
                last = now
            }
        }
    }

    val description = "${stringResource(R.string.game_view_3d_title)}: ${molecule.displayName}"
    Canvas(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
            .semantics { contentDescription = description }
            .pointerInput(molecule) {
                detectDragGestures { change, drag ->
                    change.consume()
                    yaw += drag.x * DRAG_RAD_PER_PX
                    pitch = (pitch + drag.y * DRAG_RAD_PER_PX).coerceIn(-1.5f, 1.5f)
                }
            },
    ) {
        drawRect(Color.White)
        val scale = (min(size.width, size.height) * 0.45f / reach.toFloat())
        val c = Offset(size.width / 2f, size.height / 2f)
        val rotated = atoms.map { Molecule3D.rotate(it, yaw.toDouble(), pitch.toDouble()) }
        // Mild perspective: nearer atoms (larger z) are slightly larger and farther from the centre.
        fun perspective(z: Double) = (PERSPECTIVE / (PERSPECTIVE - z)).toFloat()
        fun screen(i: Int): Offset {
            val r = rotated[i]
            val p = perspective(r.z)
            return c + Offset(r.x.toFloat() * scale * p, -r.y.toFloat() * scale * p)
        }

        // Painter's algorithm: sticks and spheres sorted far to near. A stick sits just behind its nearer atom.
        data class Item(val depth: Double, val draw: () -> Unit)
        val items = ArrayList<Item>(atoms.size + edges.size)
        for (e in edges) {
            val a = screen(e.from)
            val b = screen(e.to)
            val mid = a + (b - a) * 0.5f
            val angstrom = scale * perspective((rotated[e.from].z + rotated[e.to].z) / 2)
            val depth = min(rotated[e.from].z, rotated[e.to].z) - 0.01
            if (e.type == BondType.IONIC) {
                items += Item(depth) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(0.2f * angstrom, 0.13f * angstrom))
                    drawLine(IONIC_COLOR, a, b, strokeWidth = 0.14f * angstrom, pathEffect = dash)
                }
                continue
            }
            // Across the bond on screen, so the sticks of a double or triple bond stay apart from every angle.
            val length = (b - a).getDistance().coerceAtLeast(0.01f)
            val across = Offset(-(b - a).y / length, (b - a).x / length)
            for (stick in Molecule3D.sticks(e.type)) {
                val shift = across * (stick.offset.toFloat() * angstrom)
                val half = across * (stick.radius.toFloat() * angstrom)
                items += Item(depth) {
                    for ((from, p0, p1) in listOf(Triple(e.from, a, mid), Triple(e.to, mid, b))) {
                        // One smoothly shaded cylinder. No bright streak: on white hydrogen over the white
                        // background it split the stick into two lines that looked like a double bond.
                        val edge = lerp(colors[from], Color.Black, 0.45f)
                        val body = lerp(colors[from], Color.Black, 0.12f)
                        val shade = Brush.linearGradient(
                            0f to edge, 0.35f to body, 0.6f to body, 1f to edge,
                            start = p0 + shift - half, end = p0 + shift + half,
                        )
                        drawLine(shade, p0 + shift, p1 + shift, strokeWidth = 2f * half.getDistance())
                    }
                }
            }
        }
        atoms.forEachIndexed { i, a ->
            val center = screen(i)
            val radius = (Molecule3D.vdwRadius(a.elementId) * Molecule3D.SPHERE_SCALE).toFloat() * scale * perspective(rotated[i].z)
            val base = colors[i]
            items += Item(rotated[i].z) {
                drawCircle(
                    Brush.radialGradient(
                        0f to lerp(base, Color.White, 0.65f), 0.45f to base, 1f to lerp(base, Color.Black, 0.35f),
                        center = center + Offset(-0.35f * radius, -0.35f * radius),
                        radius = radius * 1.35f,
                    ),
                    radius, center,
                )
                drawCircle(lerp(base, Color.Black, 0.45f).copy(alpha = 0.6f), radius, center, style = Stroke(1f))
            }
        }
        items.sortedBy { it.depth }.forEach { it.draw() }
    }
}

/** A gentle turn like the web's `viewer.spin("y", 0.5)`. */
private const val SPIN_RAD_PER_SEC = 0.5f

private const val DRAG_RAD_PER_PX = 0.01f

/** The ionic bond colour of the 2D canvas (SceneRenderer). */
private val IONIC_COLOR = Color(0xFF7C3AED)

/** Camera distance in Å for the mild perspective. */
private const val PERSPECTIVE = 12.0
