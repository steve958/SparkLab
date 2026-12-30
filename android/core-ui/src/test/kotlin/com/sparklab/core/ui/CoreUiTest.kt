package com.sparklab.core.ui

import com.sparklab.core.ui.components.ContentIcons
import com.sparklab.core.ui.components.MoleculeLayout
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoleculeLayoutTest {
    private fun graph(nodes: List<String>, vararg edges: Pair<Int, Int>) =
        BondGraph(nodes.map { BondGraph.Node(it) }, edges.map { BondGraph.Edge(it.first, it.second, BondType.COVALENT_SINGLE) })

    @Test fun `diatomic sits left and right`() {
        val p = MoleculeLayout.of(graph(listOf("H", "H"), 0 to 1)).positions
        assertEquals(p[0].y, p[1].y, 0.01f)
        assertEquals(100f, p[0].x + p[1].x, 0.01f)
    }

    @Test fun `water bends with its hydrogens below`() {
        val (o, h1, h2) = MoleculeLayout.of(graph(listOf("O", "H", "H"), 0 to 1, 0 to 2)).positions
        assertTrue(h1.y > o.y && h2.y > o.y)
        assertTrue(h1.x < o.x && o.x < h2.x)
    }

    @Test fun `everything fits the box without touching`() {
        val graphs = listOf(
            graph(listOf("C", "H", "H", "H", "H"), 0 to 1, 0 to 2, 0 to 3, 0 to 4),
            graph(listOf("H", "O", "O", "H"), 0 to 1, 1 to 2, 2 to 3),
            graph(listOf("C", "C", "H", "H", "H", "H", "H", "H"), 0 to 1, 0 to 2, 0 to 3, 0 to 4, 1 to 5, 1 to 6, 1 to 7),
        )
        for (g in graphs) {
            val l = MoleculeLayout.of(g)
            for (p in l.positions) assertTrue(p.x - l.atomRadius >= 1.9f && p.x + l.atomRadius <= 98.1f && p.y - l.atomRadius >= 1.9f && p.y + l.atomRadius <= 98.1f, "$p")
            for (i in l.positions.indices) for (j in 0 until i) assertTrue((l.positions[i] - l.positions[j]).getDistance() > 2 * l.atomRadius, "$i/$j")
        }
    }
}

class ContentIconsTest {
    @Test fun `every badge icon in the web content has an Android mapping`() {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        val names = Regex(""""icon"\s*:\s*"([^"]+)"""").findAll(dir.resolve("badges.json").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(emptyList(), names.filterNot(ContentIcons::isMapped), "add these Lucide names to ContentIcons")
    }
}
