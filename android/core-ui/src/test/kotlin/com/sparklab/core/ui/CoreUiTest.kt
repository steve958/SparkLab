package com.sparklab.core.ui

import androidx.compose.ui.geometry.Offset
import com.sparklab.core.ui.components.ContentIcons
import com.sparklab.core.ui.components.MoleculeLayout
import com.sparklab.engine.model.BondGraph
import com.sparklab.engine.model.BondType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class MoleculeLayoutTest {
    private fun graph(nodes: List<String>, vararg edges: Pair<Int, Int>) =
        BondGraph(nodes.map { BondGraph.Node(it) }, edges.map { BondGraph.Edge(it.first, it.second, BondType.COVALENT_SINGLE) })

    @Test fun `diatomic sits left and right`() =
        assertEquals(listOf(Offset(22f, 50f), Offset(78f, 50f)), MoleculeLayout.layout(graph(listOf("H", "H"), 0 to 1)))

    @Test fun `two-leaf star reads left to right with the centre in the middle (water)`() {
        val p = MoleculeLayout.layout(graph(listOf("O", "H", "H"), 0 to 1, 0 to 2))
        assertEquals(listOf(Offset(50f, 50f), Offset(22f, 50f), Offset(78f, 50f)), p)
    }

    @Test fun `four-leaf star starts with a leaf straight up (methane)`() {
        val p = MoleculeLayout.layout(graph(listOf("C", "H", "H", "H", "H"), 0 to 1, 0 to 2, 0 to 3, 0 to 4))
        assertEquals(Offset(50f, 50f), p[0])
        assertEquals(50f, p[1].x, 0.01f)
        assertEquals(18f, p[1].y, 0.01f)
    }

    @Test fun `chains are laid out end to end (hydrogen peroxide)`() {
        val p = MoleculeLayout.layout(graph(listOf("H", "O", "O", "H"), 0 to 1, 1 to 2, 2 to 3))
        listOf(12f, 37.3333f, 62.6667f, 88f).zip(p.map { it.x }).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
        assertEquals(setOf(50f), p.map { it.y }.toSet())
    }
}

class ContentIconsTest {
    @Test fun `every badge icon in the web content has an Android mapping`() {
        val dir = File(System.getProperty("sparklab.webDataDir") ?: error("run via Gradle"))
        val names = Regex(""""icon"\s*:\s*"([^"]+)"""").findAll(dir.resolve("badges.json").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(emptyList(), names.filterNot(ContentIcons::isMapped), "add these Lucide names to ContentIcons")
    }
}
