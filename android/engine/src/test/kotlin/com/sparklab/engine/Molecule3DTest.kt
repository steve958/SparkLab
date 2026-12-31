package com.sparklab.engine

import com.sparklab.engine.chem.Molecule3D
import com.sparklab.engine.content.ContentParser
import com.sparklab.engine.model.BondType
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 3D viewer geometry (port of Molecule3DCanvas.tsx). */
class Molecule3DTest {
    private val webApp = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle")).parentFile.parentFile
    private val content by lazy {
        val dir = webApp.resolve("public/data")
        ContentParser.parse(readFile = { dir.resolve(it).readText() })
    }

    /** Parses PRESET_COORDS out of the web component so both tables stay identical. */
    private fun webPresets(): Map<String, List<List<Double>>> {
        val src = webApp.resolve("src/components/Molecule3DCanvas.tsx").readText()
        val block = src.substringAfter("PRESET_COORDS").substringAfter("= {").substringBefore("\n};")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val entry = Regex("""(\w+):\s*\[((?:\s*\[[^\]]*\],?)+)\s*\]""")
        val triple = Regex("""\[([^\]]*)\]""")
        return entry.findAll(block).associate { m ->
            m.groupValues[1] to triple.findAll(m.groupValues[2]).map { t -> t.groupValues[1].split(",").map { it.trim().toDouble() } }.toList()
        }
    }

    @Test fun `preset table matches the web exactly`() {
        val web = webPresets()
        assertTrue(web.size >= 14, "parsed ${web.size} web presets")
        val kotlin = Molecule3D.PRESET_COORDS.mapValues { (_, l) -> l.map { listOf(it.first, it.second, it.third) } }
        assertEquals(web, kotlin)
    }

    @Test fun `every content molecule has a preset with one point per node`() {
        for (m in content.molecules) {
            val preset = Molecule3D.PRESET_COORDS[m.moleculeId]
            assertTrue(preset != null, "no 3D preset for ${m.moleculeId}")
            assertEquals(m.allowedBondGraph.nodes.size, preset.size, m.moleculeId)
        }
    }

    @Test fun `bonded atoms sit at chemically plausible distances`() {
        for (m in content.molecules) {
            val atoms = Molecule3D.atoms(m)
            for (e in m.allowedBondGraph.edges) {
                val a = atoms[e.from]
                val b = atoms[e.to]
                val d = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))
                assertTrue(d in 0.7..2.5, "${m.moleculeId} edge ${e.from}-${e.to} is $d Å")
            }
        }
    }

    @Test fun `a bond has one stick per shared pair, and ionic bonds have none`() {
        fun sticksOf(id: String) = content.moleculeById(id)!!.allowedBondGraph.edges.map { Molecule3D.sticks(it.type).size }
        assertEquals(listOf(1, 1), sticksOf("water"))
        assertEquals(listOf(2, 2), sticksOf("carbon_dioxide"))
        assertEquals(listOf(3), sticksOf("nitrogen_gas"))
        assertEquals(listOf(0), sticksOf("sodium_chloride"))
        // Neighbouring sticks must leave a visible gap, or a double bond reads as a single one.
        for (type in BondType.entries) {
            Molecule3D.sticks(type).zipWithNext { a, b -> assertTrue(b.offset - a.offset > a.radius + b.radius + 0.05, "$type") }
        }
    }

    @Test fun `the camera stays well in front of every molecule`() {
        for (m in content.molecules + content.advancedMolecules) {
            val reach = Molecule3D.boundingRadius(Molecule3D.atoms(m))
            assertTrue(Molecule3D.cameraDistance(reach) > 2.5 * reach, "${m.moleculeId} reaches $reach Å")
        }
        assertEquals(12.0, Molecule3D.cameraDistance(1.0))
    }

    @Test fun `atoms are centred and rotation keeps distances`() {
        val water = content.moleculeById("water")!!
        val atoms = Molecule3D.atoms(water)
        assertTrue(abs(atoms.sumOf { it.x }) < 1e-9 && abs(atoms.sumOf { it.y }) < 1e-9)
        for (a in atoms) {
            val r = Molecule3D.rotate(a, 0.9, -0.4)
            assertEquals(a.x * a.x + a.y * a.y + a.z * a.z, r.x * r.x + r.y * r.y + r.z * r.z, 1e-9)
        }
        assertEquals(0.0, Molecule3D.rotate(atoms[0], 0.0, 0.0).let { it.x - atoms[0].x }, 1e-12)
    }
}
