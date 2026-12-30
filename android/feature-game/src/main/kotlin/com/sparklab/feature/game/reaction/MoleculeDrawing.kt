package com.sparklab.feature.game.reaction

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.rememberTextMeasurer
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.game.MoleculeShape
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.feature.game.scene.SceneRenderer
import com.sparklab.feature.game.scene.SceneRenderer.drawAtom
import com.sparklab.feature.game.scene.SceneRenderer.drawBond

/** A molecule exactly as it looks in the chamber, scaled to fit. Decorative: the card around it has the words. */
@Composable
internal fun MoleculeDrawing(molecule: Molecule, elementFor: (String) -> Element?, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val nodes = molecule.allowedBondGraph.nodes
    fun radius(symbol: String) = SceneRenderer.atomRadius(elementFor(symbol))
    val atoms = remember(molecule) {
        MoleculeShape.of(molecule.allowedBondGraph, ::radius).mapIndexed { i, p -> SceneAtom("$i", nodes[i].elementId, p.x, p.y, 0, 0, 0) }
    }
    Canvas(modifier) {
        val halfW = atoms.maxOf { it.x + radius(it.elementId) } + 2f
        val halfH = atoms.maxOf { it.y + radius(it.elementId) } + 2f
        // Never larger than in the chamber, so small molecules don't look bigger than big ones.
        val fit = minOf(size.width / (2 * halfW), size.height / (2 * halfH), density)
        withTransform({ translate(size.width / 2, size.height / 2); scale(fit, fit, Offset.Zero) }) {
            for (e in molecule.allowedBondGraph.edges) {
                val a = atoms[e.from]
                val b = atoms[e.to]
                drawBond(SceneBond("", a.id, b.id, e.type), a, b, elementFor(a.elementId)?.tokenColor(), elementFor(b.elementId)?.tokenColor(), selected = false)
            }
            for (a in atoms) drawAtom(a, elementFor(a.elementId), selected = false, textMeasurer = measurer)
        }
    }
}
