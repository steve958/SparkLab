package com.sparklab.engine.chem

import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Molecule
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry for the 3D molecule viewer: port of the preset coordinates in
 * src/components/Molecule3DCanvas.tsx, plus the rotation and projection
 * that 3Dmol does on the web. Pure, so it's unit-tested on the JVM; the
 * Android viewer only draws the result.
 *
 * [PRESET_COORDS] must stay identical to the web's PRESET_COORDS
 * (Molecule3DTest checks this by reading the .tsx file). Coordinates are
 * in ångströms and follow the order of each molecule's bond-graph nodes.
 */
object Molecule3D {

    val PRESET_COORDS: Map<String, List<Triple<Double, Double, Double>>> = mapOf(
        "water" to listOf(Triple(0.0, 0.0, 0.0), Triple(0.96, 0.0, 0.0), Triple(-0.24, 0.93, 0.0)),
        "carbon_dioxide" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.16, 0.0, 0.0), Triple(-1.16, 0.0, 0.0)),
        "methane" to listOf(
            Triple(0.0, 0.0, 0.0), Triple(0.63, 0.63, 0.63), Triple(0.63, -0.63, -0.63),
            Triple(-0.63, 0.63, -0.63), Triple(-0.63, -0.63, 0.63),
        ),
        "ammonia" to listOf(Triple(0.0, 0.0, 0.0), Triple(0.0, 0.0, 1.01), Triple(0.95, 0.0, -0.33), Triple(-0.48, 0.82, -0.33)),
        "oxygen_gas" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.21, 0.0, 0.0)),
        "nitrogen_gas" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.10, 0.0, 0.0)),
        "hydrogen_gas" to listOf(Triple(0.0, 0.0, 0.0), Triple(0.74, 0.0, 0.0)),
        "hydrogen_chloride" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.27, 0.0, 0.0)),
        "sodium_chloride" to listOf(Triple(0.0, 0.0, 0.0), Triple(2.36, 0.0, 0.0)),
        "chlorine_gas" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.99, 0.0, 0.0)),
        // Added 2026-12-06 on both platforms: these used the 1.8 Å straight-line fallback.
        "carbon_monoxide" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.13, 0.0, 0.0)),
        "hydrogen_peroxide" to listOf(Triple(-0.08, 0.95, 0.0), Triple(0.0, 0.0, 0.0), Triple(1.47, 0.0, 0.0), Triple(1.55, -0.35, 0.88)),
        "sodium_hydroxide" to listOf(Triple(0.0, 0.0, 0.0), Triple(1.95, 0.0, 0.0), Triple(2.92, 0.0, 0.0)),
        "ethane" to listOf(
            Triple(0.0, 0.0, 0.0), Triple(1.54, 0.0, 0.0),
            Triple(-0.36, 1.03, 0.0), Triple(-0.36, -0.51, 0.89), Triple(-0.36, -0.51, -0.89),
            Triple(1.9, 0.51, 0.89), Triple(1.9, -1.03, 0.0), Triple(1.9, 0.51, -0.89),
        ),
    )

    /** Spacing of the web's fallback for molecules without a preset: atoms on a line. */
    const val FALLBACK_SPACING = 1.8

    data class Atom3D(val elementId: String, val x: Double, val y: Double, val z: Double)

    /** Atoms with coordinates centred on their centroid (3Dmol's zoomTo centres the model). */
    fun atoms(molecule: Molecule): List<Atom3D> {
        val preset = molecule.coords3d?.map { (x, y, z) -> Triple(x, y, z) } ?: PRESET_COORDS[molecule.moleculeId]
        val raw = molecule.allowedBondGraph.nodes.mapIndexed { i, node ->
            val c = preset?.getOrNull(i) ?: Triple(i * FALLBACK_SPACING, 0.0, 0.0)
            Atom3D(node.elementId, c.first, c.second, c.third)
        }
        if (raw.isEmpty()) return raw
        val cx = raw.sumOf { it.x } / raw.size
        val cy = raw.sumOf { it.y } / raw.size
        val cz = raw.sumOf { it.z } / raw.size
        return raw.map { it.copy(x = it.x - cx, y = it.y - cy, z = it.z - cz) }
    }

    /** A point after rotation: screen-plane x/y (y up) and depth z (larger = nearer the viewer). */
    data class Rotated(val x: Double, val y: Double, val z: Double)

    /** Rotates by [yaw] about the vertical axis, then [pitch] about the horizontal axis (radians). */
    fun rotate(a: Atom3D, yaw: Double, pitch: Double): Rotated {
        val x1 = a.x * cos(yaw) + a.z * sin(yaw)
        val z1 = -a.x * sin(yaw) + a.z * cos(yaw)
        val y2 = a.y * cos(pitch) - z1 * sin(pitch)
        val z2 = a.y * sin(pitch) + z1 * cos(pitch)
        return Rotated(x1, y2, z2)
    }

    /**
     * How far the camera stands from the centre (Å), for a mild perspective.
     * Large molecules push it back, so no atom comes near or behind it.
     */
    fun cameraDistance(reach: Double): Double = maxOf(12.0, 3.0 * reach)

    /** Largest distance of any atom from the centre, for fitting the model into the view. */
    fun boundingRadius(atoms: List<Atom3D>): Double = atoms.maxOfOrNull { sqrt(it.x * it.x + it.y * it.y + it.z * it.z) } ?: 0.0

    /**
     * 3Dmol's default (Jmol) element colours, used by the web viewer's
     * ball-and-stick style. Null for elements not listed: the caller falls
     * back to the content colour token.
     */
    fun jmolColor(symbol: String): Long? = JMOL[symbol]

    /** Van der Waals radius in Å as 3Dmol uses it (sphere scale 0.22 × this); 1.7 when unknown. */
    fun vdwRadius(symbol: String): Double = VDW[symbol] ?: 1.7

    /** Web style: `sphere: { scale: 0.22 }`, `stick: { radius: 0.15 }`. */
    const val SPHERE_SCALE = 0.22
    const val STICK_RADIUS = 0.15

    /** One stick of a bond: its distance from the line between the atoms, and its radius (Å). */
    data class Stick(val offset: Double, val radius: Double)

    /** A single bond is one stick, a double two and a triple three. Ionic bonds have none: they are drawn dashed. */
    fun sticks(type: BondType): List<Stick> = when (type) {
        BondType.IONIC -> emptyList()
        BondType.COVALENT_SINGLE -> listOf(Stick(0.0, STICK_RADIUS))
        BondType.COVALENT_DOUBLE -> listOf(Stick(-0.16, 0.09), Stick(0.16, 0.09))
        BondType.COVALENT_TRIPLE -> listOf(Stick(-0.22, 0.07), Stick(0.0, 0.07), Stick(0.22, 0.07))
    }

    private val JMOL = mapOf(
        "H" to 0xFFFFFFFFL, "He" to 0xFFD9FFFFL, "Li" to 0xFFCC80FFL, "Be" to 0xFFC2FF00L, "B" to 0xFFFFB5B5L,
        "C" to 0xFF909090L, "N" to 0xFF3050F8L, "O" to 0xFFFF0D0DL, "F" to 0xFF90E050L, "Ne" to 0xFFB3E3F5L,
        "Na" to 0xFFAB5CF2L, "Mg" to 0xFF8AFF00L, "Al" to 0xFFBFA6A6L, "Si" to 0xFFF0C8A0L, "P" to 0xFFFF8000L,
        "S" to 0xFFFFFF30L, "Cl" to 0xFF1FF01FL, "Ar" to 0xFF80D1E3L, "K" to 0xFF8F40D4L, "Ca" to 0xFF3DFF00L,
    )

    private val VDW = mapOf(
        "H" to 1.2, "He" to 1.4, "Li" to 1.82, "Be" to 1.53, "B" to 1.92, "C" to 1.7, "N" to 1.55, "O" to 1.52,
        "F" to 1.47, "Ne" to 1.54, "Na" to 2.27, "Mg" to 1.73, "Al" to 1.84, "Si" to 2.1, "P" to 1.8, "S" to 1.8,
        "Cl" to 1.75, "Ar" to 1.88, "K" to 2.75, "Ca" to 2.31,
    )
}
