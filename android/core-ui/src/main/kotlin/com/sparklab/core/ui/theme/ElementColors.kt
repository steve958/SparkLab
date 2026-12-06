package com.sparklab.core.ui.theme

import androidx.compose.ui.graphics.Color
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.ElementCategory

/** Category colours from globals.css (--element-*), used by the periodic table. */
fun ElementCategory.color(): Color = when (this) {
    ElementCategory.ALKALI_METAL -> Color(0xFFEF4444)
    ElementCategory.ALKALINE_EARTH_METAL -> Color(0xFFF97316)
    ElementCategory.TRANSITION_METAL -> Color(0xFFF59E0B)
    ElementCategory.POST_TRANSITION_METAL -> Color(0xFF84CC16)
    ElementCategory.METALLOID -> Color(0xFF14B8A6)
    ElementCategory.NONMETAL -> Color(0xFF3B82F6)
    ElementCategory.HALOGEN -> Color(0xFF8B5CF6)
    ElementCategory.NOBLE_GAS -> Color(0xFF06B6D4)
    ElementCategory.LANTHANIDE, ElementCategory.ACTINIDE, ElementCategory.UNKNOWN -> Color(0xFF94A3B8)
}

/** The element's own colour token from elements.json (used for atom bodies). */
fun Element.tokenColor(): Color = parseHexColor(colorToken) ?: category.color()

fun parseHexColor(hex: String): Color? {
    val h = hex.removePrefix("#")
    val value = h.toLongOrNull(16) ?: return null
    return when (h.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> null
    }
}
