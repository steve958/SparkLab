package com.sparklab.feature.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.tokenColor
import com.sparklab.engine.chem.Bohr
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory
import com.sparklab.engine.model.MatterState

/**
 * Property sheet for the selected atom's element: port of
 * components/AtomDetailsModal.tsx. It shows the numbers behind the Bohr
 * view (protons and neutrons in the nucleus, the shell occupancy) plus the
 * periodic-table properties.
 */
@Composable
fun ElementDetailsDialog(element: Element, onClose: () -> Unit) {
    val protons = element.atomicNumber
    val neutrons = Bohr.neutrons(element)
    val shells = element.shellOccupancy

    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp, modifier = Modifier.widthIn(max = 448.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).background(element.tokenColor(), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                        Text(element.symbol, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            element.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "#${element.atomicNumber} · ${stringResource(element.category.label())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close))
                    }
                }
                Spacer(Modifier.size(16.dp))

                // Nucleus + shells
                Surface(
                    color = Color(0xFFF8FAFC),
                    contentColor = Color(0xFF0F172A),
                    border = BorderStroke(1.dp, Color(0xFFF1F5F9)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        SectionLabel(stringResource(R.string.atom_details_structure))
                        Row {
                            Column(Modifier.weight(1f)) {
                                Legend(Color(0xFFEF4444), Color(0xFFB91C1C), stringResource(R.string.atom_details_protons))
                                Text("$protons", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                            }
                            Column(Modifier.weight(1f)) {
                                Legend(Color(0xFF94A3B8), Color(0xFF475569), stringResource(R.string.atom_details_neutrons))
                                Text("$neutrons", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                                Small(stringResource(R.string.atom_details_most_common_isotope))
                            }
                        }
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.atom_details_electron_shells), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF475569))
                        Text(if (shells.isNotEmpty()) shells.joinToString(" · ") else "—", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                        if (shells.isNotEmpty()) {
                            Small(pluralStringResource(R.plurals.atom_details_shells, shells.size, shells.size.toString()))
                        }
                    }
                }
                Spacer(Modifier.size(16.dp))

                // Periodic-table coordinates + bulk properties
                SectionLabel(stringResource(R.string.atom_details_properties))
                val props = listOf(
                    stringResource(R.string.atom_details_atomic_weight) to "${jsNumber(element.standardAtomicWeight)} u",
                    stringResource(R.string.atom_details_state_at_stp) to stringResource(element.stateAtStp.label()),
                    stringResource(R.string.atom_details_group) to (element.group?.toString() ?: "—"),
                    stringResource(R.string.atom_details_period) to element.period.toString(),
                    stringResource(R.string.atom_details_block) to element.block.name,
                    stringResource(R.string.atom_details_valence_electrons) to element.valenceElectronsMainGroup.toString(),
                    stringResource(R.string.atom_details_electronegativity) to (element.electronegativityPauling?.let(::jsNumber) ?: "—"),
                    stringResource(R.string.atom_details_oxidation_states) to
                        (element.commonOxidationStates.takeIf { it.isNotEmpty() }?.joinToString(", ") { if (it > 0) "+$it" else "$it" } ?: "—"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in props.chunked(2)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((label, value) in row) PropCell(label, value, Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.size(16.dp))

                // Did you know?
                Surface(
                    color = Color(0xFFF0F9FF),
                    contentColor = Color(0xFF334155),
                    border = BorderStroke(1.dp, Color(0xFFE0F2FE)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.atom_details_did_you_know), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.size(4.dp))
                        Text(elementFact(element.name, protons, neutrons, shells), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** The web's "Did you know?" sentence. */
@Composable
private fun elementFact(name: String, protons: Int, neutrons: Int, shells: List<Int>): String {
    val p = pluralStringResource(R.plurals.android_fact_protons, protons, protons)
    val nucleus = if (neutrons > 0) stringResource(R.string.android_fact_nucleus, name, p, pluralStringResource(R.plurals.android_fact_neutrons, neutrons, neutrons))
    else stringResource(R.string.android_fact_protons_only, name, p)
    return if (shells.isEmpty()) "$nucleus." else stringResource(R.string.android_fact_shells, nucleus, shells.joinToString("-"))
}

private fun MatterState.label() = when (this) {
    MatterState.SOLID -> R.string.android_state_solid
    MatterState.LIQUID -> R.string.android_state_liquid
    MatterState.GAS -> R.string.android_state_gas
}

private fun ElementCategory.label() = when (this) {
    ElementCategory.ALKALI_METAL -> R.string.android_category_alkali_metal
    ElementCategory.ALKALINE_EARTH_METAL -> R.string.android_category_alkaline_earth_metal
    ElementCategory.TRANSITION_METAL -> R.string.android_category_transition_metal
    ElementCategory.POST_TRANSITION_METAL -> R.string.android_category_post_transition_metal
    ElementCategory.METALLOID -> R.string.android_category_metalloid
    ElementCategory.NONMETAL -> R.string.android_category_nonmetal
    ElementCategory.HALOGEN -> R.string.android_category_halogen
    ElementCategory.NOBLE_GAS -> R.string.android_category_noble_gas
    ElementCategory.LANTHANIDE -> R.string.android_category_lanthanide
    ElementCategory.ACTINIDE -> R.string.android_category_actinide
    ElementCategory.UNKNOWN -> R.string.android_category_unknown
}

/** Formats a number the way JavaScript's String(n) does for these values (4.0 → "4", 1.008 → "1.008"). */
internal fun jsNumber(value: Double): String =
    if (value == Math.floor(value) && !value.isInfinite()) value.toLong().toString() else value.toString()

@Composable
private fun SectionLabel(text: String) = Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.sp,
    color = Color(0xFF475569),
    modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
)

@Composable
private fun Small(text: String) = Text(text, fontSize = 11.sp, color = Color(0xFF64748B))

@Composable
private fun Legend(fill: Color, rim: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(fill, CircleShape).border(1.dp, rim, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF475569))
    }
}

@Composable
private fun PropCell(label: String, value: String, modifier: Modifier) {
    Surface(color = Color(0xFFF8FAFC), contentColor = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = modifier.heightIn(min = 56.dp)) {
        Column(Modifier.padding(10.dp)) {
            Text(label.uppercase(), fontSize = 11.sp, letterSpacing = 0.5.sp, color = Color(0xFF475569))
            Text(value, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
