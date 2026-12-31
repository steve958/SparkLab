package com.sparklab.feature.game.parts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.TouchTargets
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.game.MoleculeShape
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.game.PartsLayout
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.SceneState
import com.sparklab.feature.game.FeedbackToast
import com.sparklab.feature.game.GameUiState
import com.sparklab.feature.game.GameViewModel
import com.sparklab.feature.game.HintPanel
import com.sparklab.feature.game.Molecule3DDialog

/**
 * Advanced missions (Android only so far): build a structure from atoms and
 * ready-made parts, with hydrogens filling in by themselves. The rules are
 * in [PartsBuilder].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PartsScreen(state: GameUiState, mission: Mission, target: Molecule, content: ContentBundle, title: String, brief: String, onBack: () -> Unit, viewModel: GameViewModel) {
    var showBrief by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.menu_back)) }
                },
                actions = {
                    IconButton(onClick = { showBrief = !showBrief }, enabled = state.history.scene.atoms.isNotEmpty()) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.android_parts_brief))
                    }
                    IconButton(onClick = viewModel::toggleHint) {
                        BadgedBox(badge = { if (state.hintsUsed > 0) with(LocalDensity.current) { Badge { Text("${state.hintsUsed}", fontSize = 11.dp.toSp(), lineHeight = 14.dp.toSp()) } } }) {
                            Icon(
                                Icons.Filled.Lightbulb, tint = Color(0xFFA16207),
                                contentDescription = stringResource(if (state.hint != null) R.string.game_hide_hint else R.string.game_hint),
                            )
                        }
                    }
                    IconButton(onClick = viewModel::undo, enabled = state.history.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.game_undo))
                    }
                    IconButton(onClick = viewModel::reset, enabled = state.history.scene.atoms.isNotEmpty()) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.game_reset))
                    }
                },
            )
        },
    ) { padding ->
        val scene = state.history.scene
        val pieces = remember(mission) {
            // Ready-made parts first: they are what the mission starts with.
            mission.parts.orEmpty().mapNotNull(content::partById) + (mission.looseElements ?: (mission.allowedElements - "H")).map(PartsBuilder::single)
        }
        val messages: @Composable () -> Unit = {
            if (showBrief && scene.atoms.isNotEmpty()) Text(
                brief, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp),
            )
            // Each link between two sugar units let one water go.
            if (mission.condense) (scene.atoms.count { it.elementId == "C" } / 6 - MoleculeShape.pieces(scene).size).takeIf { it > 0 }?.let { waters ->
                Text(
                    stringResource(R.string.android_parts_water, waters), style = MaterialTheme.typography.titleSmall, color = Color(0xFF0369A1),
                    modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            state.hint?.let { HintPanel(it, viewModel::dismissHint, Modifier.padding(bottom = 8.dp)) }
            state.feedback?.let { FeedbackToast(it, viewModel::dismissFeedback, Modifier.fillMaxWidth().padding(bottom = 8.dp)) }
            if (state.isGuest) Text(
                stringResource(R.string.android_guest_not_saved), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        val bench: @Composable (Modifier) -> Unit = { m ->
            Box(m.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primaryContainer)) {
                PartsCanvas(
                    scene, content::elementBySymbol, state.selectedAtomId, state.selectedBondId,
                    viewModel::joinParts, viewModel::onPartsAtomTap, viewModel::onPartsBondTap, viewModel::onBackgroundTap, Modifier.fillMaxSize(),
                )
                if (scene.atoms.isEmpty()) Text(
                    brief, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(20.dp),
                )
            }
        }
        val tools: @Composable () -> Unit = { Tools(state, scene, pieces, content, mission.condense, viewModel) }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
            if (maxHeight < 480.dp && maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    bench(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp))
                    Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Formulas(scene, target)
                        messages()
                        tools()
                        Actions(state, viewModel)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Formulas(scene, target)
                    messages()
                    bench(Modifier.weight(1f).fillMaxWidth())
                    tools()
                    Actions(state, viewModel)
                }
            }
        }
    }
    if (state.viewer3dOpen) Molecule3DDialog(listOf(target), content::elementBySymbol, viewModel::closeViewer3d)
}

/** The goal next to what is on the bench now: the count to aim for, without saying how it is joined. */
@Composable
private fun Formulas(scene: SceneState, target: Molecule) {
    val goal = remember(target) { PartsBuilder.formula(target) }
    val yours = remember(scene) { PartsBuilder.formula(scene) }
    val match = goal == yours
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, formula, done) in listOf(Triple(R.string.android_parts_goal, goal, false), Triple(R.string.android_parts_yours, yours.ifEmpty { "–" }, match))) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 6.dp).semantics(mergeDescendants = true) {},
            ) {
                val ink = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = ink)
                Text(formula, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
            }
        }
    }
}

/** What can be done right now: add pieces, or change whatever is selected. */
@Composable
private fun Tools(state: GameUiState, scene: SceneState, pieces: List<MoleculePart>, content: ContentBundle, condense: Boolean, viewModel: GameViewModel) {
    val bond = scene.bonds.firstOrNull { it.id == state.selectedBondId }
    val atom = state.selectedAtomId?.let(scene::atom)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 100.dp).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            bond != null -> {
                for (type in PartsBuilder.choices(scene, bond)) {
                    FilterChip(
                        selected = type == bond.bondType,
                        onClick = { viewModel.setBond(bond.id, type) },
                        label = { Text(stringResource(type.label()), style = MaterialTheme.typography.titleSmall) },
                        modifier = Modifier.heightIn(min = TouchTargets.Min),
                    )
                }
                FilledTonalButton(onClick = { viewModel.deleteBond(bond.id) }, modifier = Modifier.heightIn(min = TouchTargets.Min)) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.android_parts_cut))
                }
            }
            atom != null -> {
                if (!condense) FilledTonalButton(onClick = { viewModel.deleteAtom(atom.id) }, modifier = Modifier.heightIn(min = TouchTargets.Min)) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.android_parts_remove))
                }
                Text(stringResource(R.string.android_parts_join_tip), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(220.dp))
            }
            else -> for (piece in pieces) PieceButton(piece, content) { viewModel.addPart(piece) }
        }
    }
}

private fun BondType.label() = when (this) {
    BondType.COVALENT_DOUBLE -> R.string.android_parts_double
    BondType.COVALENT_TRIPLE -> R.string.android_parts_triple
    else -> R.string.android_parts_single
}

/** A tray card with the piece drawn as it will appear, hydrogens included. */
@Composable
private fun PieceButton(piece: MoleculePart, content: ContentBundle, onAdd: () -> Unit) {
    val lone = piece.nodes.size == 1
    val name = if (lone) content.elementBySymbol(piece.nodes[0])?.name ?: piece.name else piece.name
    val label = stringResource(R.string.android_parts_add_aria, name)
    val measurer = rememberTextMeasurer()
    val scene = remember(piece) {
        var n = 0
        PartsBuilder.spawn(piece, { 0 }) { "p${n++}" }.let { (atoms, bonds) -> SceneState(atoms, bonds) }
    }
    Surface(
        onClick = onAdd, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(if (lone) 64.dp else 88.dp, 54.dp)) {
                val placed = PartsLayout.arrange(scene, size.width - 4f, size.height - 4f, maxScale = density * 1.05f)
                withTransform({ translate(2f, 2f); scale(placed.scale, placed.scale, Offset.Zero) }) {
                    val atoms = scene.atoms.associate { a -> a.id to placed.at.getValue(a.id).let { a.copy(x = it.x, y = it.y) } }
                    with(com.sparklab.feature.game.scene.SceneRenderer) {
                        for (b in scene.bonds) {
                            val a = atoms.getValue(b.atomAId)
                            val c = atoms.getValue(b.atomBId)
                            drawBond(b, a, c, content.elementBySymbol(a.elementId)?.tokenColor(), content.elementBySymbol(c.elementId)?.tokenColor(), selected = false)
                        }
                    }
                    for (a in atoms.values) {
                        // A lone atom shows just its letter: "CH₄" would suggest adding methane.
                        val text = if (lone) a.elementId else PartsBuilder.label(scene, a.id)
                        drawPartAtom(Offset(a.x, a.y), text, content.elementBySymbol(a.elementId)?.tokenColor() ?: GroupColor, false, measurer)
                    }
                }
            }
            Text(name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun Actions(state: GameUiState, viewModel: GameViewModel) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = viewModel::openViewer3d,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFE0F2FE), contentColor = Color(0xFF0369A1)),
            modifier = Modifier.heightIn(min = TouchTargets.Min),
        ) {
            Icon(Icons.Filled.ViewInAr, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.game_view_3d), maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = viewModel::check, enabled = state.completion == null, modifier = Modifier.heightIn(min = TouchTargets.Primary)) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.game_check), style = MaterialTheme.typography.titleMedium)
        }
    }
}
