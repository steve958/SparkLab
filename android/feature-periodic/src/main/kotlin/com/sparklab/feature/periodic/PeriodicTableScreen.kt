package com.sparklab.feature.periodic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.SparkScreen
import com.sparklab.core.ui.theme.color
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory

/**
 * All 118 elements in the standard 18-column layout, with the f-block in two
 * rows underneath. Port target: src/app/periodic-table/page.tsx (mobile grid
 * with element card art via ElementImages, discovered-element highlighting,
 * AtomDetailsModal).
 */
@Composable
fun PeriodicTableScreen(content: ContentBundle, onBack: () -> Unit) {
    var selected by remember { mutableStateOf<Element?>(null) }
    val cells = remember(content) { layout(content.elements) }

    SparkScreen(title = stringResource(R.string.periodic_table_title), onBack = onBack) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Box(Modifier.size(CELL * 18 + GAP * 17, CELL * 10 + GAP * 9 + F_BLOCK_GAP)) {
                for ((element, pos) in cells) {
                    val (col, row) = pos
                    val y = CELL * row + GAP * row + if (row >= 8) F_BLOCK_GAP else 0.dp
                    ElementCell(
                        element,
                        modifier = Modifier.offset(x = CELL * col + GAP * col, y = y),
                        onClick = { selected = element },
                    )
                }
            }
        }
    }

    selected?.let { el ->
        AlertDialog(
            onDismissRequest = { selected = null },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.common_close)) } },
            title = { Text("${el.name} (${el.symbol})") },
            text = {
                Column {
                    Text("#${el.atomicNumber} · ${el.standardAtomicWeight}")
                    Text(stringResource(R.string.atom_details_electron_shells) + ": ${el.shellOccupancy.joinToString(", ")}")
                }
            },
        )
    }
}

private val CELL = 52.dp
private val GAP = 3.dp
private val F_BLOCK_GAP = 12.dp

/** element → (column 0..17, row 0..9). Rows 8–9 hold lanthanides/actinides. */
private fun layout(elements: List<Element>): List<Pair<Element, Pair<Int, Int>>> {
    val lanthanides = elements.filter { it.category == ElementCategory.LANTHANIDE }.sortedBy { it.atomicNumber }
    val actinides = elements.filter { it.category == ElementCategory.ACTINIDE }.sortedBy { it.atomicNumber }
    return elements.map { el ->
        val group = el.group
        val pos = when {
            group != null -> (group - 1) to (el.period - 1)
            el.category == ElementCategory.LANTHANIDE -> (2 + lanthanides.indexOf(el)) to 8
            el.category == ElementCategory.ACTINIDE -> (2 + actinides.indexOf(el)) to 9
            else -> 0 to (el.period - 1)
        }
        el to pos
    }
}

@Composable
private fun ElementCell(element: Element, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(CELL)
            .background(element.category.color(), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${element.name}, ${element.atomicNumber}" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${element.atomicNumber}",
            fontSize = 9.sp,
            color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 2.dp),
        )
        Text(element.symbol, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}
