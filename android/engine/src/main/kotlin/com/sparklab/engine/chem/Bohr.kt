package com.sparklab.engine.chem

import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Element
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry of the Bohr-zoom view ("look inside the atom"): the nucleus,
 * electron shells and the electrons travelling along bonds. Port of the
 * maths in src/game/PixiApp.tsx (bohrFade, nucleonPositions, drawNuclei,
 * drawElectronShells, drawBondFlow). Pure, so it's unit-tested on the JVM;
 * the Android canvas only does the drawing.
 *
 * Coordinates are scene units relative to the atom centre (or absolute for
 * bond flow), as on the web.
 */
object Bohr {
    /** Below this zoom the Bohr layers are hidden. */
    const val FADE_START = 1.6f

    /** At or above this zoom they're fully shown; in between they cross-fade. */
    const val THRESHOLD = 1.8f

    data class Point(val x: Float, val y: Float)

    /** Layer opacity for a zoom level (web bohrFade). */
    fun fade(zoom: Float): Float = when {
        zoom <= FADE_START -> 0f
        zoom >= THRESHOLD -> 1f
        else -> (zoom - FADE_START) / (THRESHOLD - FADE_START)
    }

    /** Neutrons of the most common isotope: round(atomic weight) − Z, never negative. */
    fun neutrons(element: Element): Int = max(0, element.standardAtomicWeight.roundToInt() - element.atomicNumber)

    /** Nucleus radius: 42% of the atom, at least 12 so period-1 atoms stay readable. */
    fun nucleusRadius(atomRadius: Float): Float = max(atomRadius * 0.42f, 12f)

    /**
     * Protons-then-neutrons packed on a sunflower (Vogel) spiral inside the
     * nucleus. A single nucleon sits dead centre.
     */
    fun nucleonPositions(count: Int, radius: Float): List<Point> {
        if (count <= 0) return emptyList()
        if (count == 1) return listOf(Point(0f, 0f))
        val golden = PI * (3 - sqrt(5.0))
        return List(count) { i ->
            val angle = i * golden
            val r = radius * 0.85 * sqrt((i + 0.5) / count)
            Point((cos(angle) * r).toFloat(), (sin(angle) * r).toFloat())
        }
    }

    /** Bigger dots when there are few nucleons, smaller when many; never below 1.4. */
    fun nucleonDotRadius(total: Int, nucleusRadius: Float): Float =
        max(1.4f, nucleusRadius / sqrt(total + 1f) * 0.85f)

    /** Shell ring radii, spread evenly between the nucleus edge and 93% of the atom radius. */
    fun shellRadii(shellCount: Int, atomRadius: Float): List<Float> {
        val inner = nucleusRadius(atomRadius) + 4f
        val span = max(0f, atomRadius * 0.93f - inner)
        return List(shellCount) { s -> inner + span * ((s + 0.5f) / shellCount) }
    }

    /**
     * Electron positions on shell [shell] (of [shellCount]) at [timeSec].
     * Inner shells turn a little faster; reduced motion stops the rotation.
     */
    fun shellElectrons(electrons: Int, shell: Int, shellCount: Int, shellRadius: Float, timeSec: Float, reducedMotion: Boolean): List<Point> {
        if (electrons <= 0) return emptyList()
        val omega = if (reducedMotion) 0.0 else 0.35 * (1 + (shellCount - 1 - shell) * 0.25)
        val base = timeSec * omega + shell * 0.7
        return List(electrons) { i ->
            val angle = i.toDouble() / electrons * 2 * PI + base
            Point((cos(angle) * shellRadius).toFloat(), (sin(angle) * shellRadius).toFloat())
        }
    }

    /** True when atom A gives its electron away in an ionic A–B bond (its rule side has a positive charge delta). */
    fun ionicDonorIsA(rules: List<BondRule>, elementA: String, elementB: String): Boolean {
        val rule = rules.firstOrNull {
            it.bondType == BondType.IONIC &&
                ((it.atomA == elementA && it.atomB == elementB) || (it.atomB == elementA && it.atomA == elementB))
        } ?: return true
        return (if (rule.atomA == elementA) rule.formalChargeDeltaA else rule.formalChargeDeltaB) > 0
    }

    /** One electron drawn on a bond. [ionic] ones are drawn slightly larger, like the web. */
    data class FlowElectron(val x: Float, val y: Float, val ionic: Boolean)

    /**
     * Electrons on the bond between atom centres A and B with radii rA, rB.
     * Covalent: one pair per bond order on parallel lanes, the two electrons
     * of a pair swinging back and forth half a cycle apart (sharing).
     * Ionic: one electron moving from donor to acceptor (transfer).
     * Empty when the visible bond is shorter than 16 units.
     */
    fun bondFlow(
        ax: Float, ay: Float, rA: Float,
        bx: Float, by: Float, rB: Float,
        type: BondType,
        donorIsA: Boolean,
        timeSec: Float,
        reducedMotion: Boolean,
    ): List<FlowElectron> {
        val dx = bx - ax
        val dy = by - ay
        val dist = sqrt(dx * dx + dy * dy)
        if (dist == 0f || dist - rA - rB < 16f) return emptyList()
        val ux = dx / dist
        val uy = dy / dist
        val px = -uy
        val py = ux
        val sx = ax + ux * rA
        val sy = ay + uy * rA
        val ex = bx - ux * rB
        val ey = by - uy * rB

        if (type == BondType.IONIC) {
            val t = if (reducedMotion) 0.5f else (timeSec / 1.6f) % 1f
            val (fx, fy, tx, ty) = if (donorIsA) listOf(sx, sy, ex, ey) else listOf(ex, ey, sx, sy)
            return listOf(FlowElectron(fx + (tx - fx) * t, fy + (ty - fy) * t, ionic = true))
        }

        val pairs = type.order
        val spacing = when (pairs) { 3 -> 7f; 2 -> 5f; else -> 0f }
        val rate = 2 * PI / 2.0
        val out = ArrayList<FlowElectron>(pairs * 2)
        for (p in 0 until pairs) {
            val lane = if (pairs == 1) 0f else p - (pairs - 1) / 2f
            val ox = px * spacing * lane
            val oy = py * spacing * lane
            val phase = if (reducedMotion) 0.0 else timeSec * rate + p * 0.7
            for (d in 0 until 2) {
                val ep = phase + if (d == 1) PI else 0.0
                val t = if (reducedMotion) 0.5f else ((1 + cos(ep)) / 2).toFloat()
                val wobble = if (reducedMotion) 0f else (sin(ep * 2) * 1.2).toFloat()
                out += FlowElectron(sx + (ex - sx) * t + ox + px * wobble, sy + (ey - sy) * t + oy + py * wobble, ionic = false)
            }
        }
        return out
    }
}
