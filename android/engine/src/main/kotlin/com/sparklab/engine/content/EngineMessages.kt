package com.sparklab.engine.content

/**
 * The engine's English messages (bond refusals, checks, hints), by key.
 *
 * The engine writes plain English because its wording is pinned to the web
 * by the shared golden fixtures. Android recognises the finished sentence
 * here and looks the key up in the locale file (`content.messages.<key>`),
 * where {0}, {1}… stand for the same parts. Adding or rewording an engine
 * message means updating this table; `SerbianContentTest` fails otherwise.
 */
object EngineMessages {
    private val ENGLISH: List<Pair<String, String>> = listOf(
        // chem/Bond.kt
        "bond_none" to "{0} and {1} do not form a bond in this lesson.",
        "bond_full" to "{0} cannot make any more bonds right now. It has used all its valence electrons.",
        // chem/Molecule.kt
        "molecule_empty" to "No atoms in the scene.",
        "molecule_built" to "You built {0}!",
        "molecule_disconnected" to "Your atoms are not all connected. Try linking them with bonds.",
        "molecule_unknown" to "This structure does not match a known molecule. Check your bonds and atom counts.",
        "multi_empty" to "No atoms in the scene yet. Build the molecules listed in the mission.",
        "multi_missing" to "Still need: {0}.",
        "multi_leftover" to "Looks like you also have some leftover atoms. The required molecules are built — you can clean up the extras or keep going.",
        "multi_done" to "You built every required molecule!",
        // chem/Reaction.kt
        "reaction_unbalanced" to "The atom counts do not match. Remember: atoms cannot be created or destroyed in a chemical reaction.",
        "reaction_products" to "The atoms on the product side do not form the correct molecules. Check your bonds and atom counts on the right side.",
        "reaction_reactants" to "Atoms are conserved, but the reactant molecules do not look right. Check the left side.",
        "reaction_done" to "Excellent! You correctly showed {0}. Atoms are conserved!",
        // game/Hints.kt
        "hint_no_atoms" to "Start by adding an atom from the tray below.",
        "hint_wrong_element" to "This mission needs a {0} atom — try removing what's there and adding the right one.",
        // Missions with several molecules; before the general forms, which would also match.
        "hint_several_missing" to "This mission needs {0} {1} atom(s) — add one to your bench.",
        "hint_several_too_many" to "You have {0} {1} atoms, but this mission only needs {2}. Try removing {3}.",
        "hint_several_too_few" to "You have {0} {1} atom(s), but this mission needs {2}. Add {3} more.",
        "hint_several_extra" to "{0} isn't part of this mission. Try removing it and using only the elements in the tray.",
        "hint_several_shape" to "Some atoms are bonded to the wrong partners. Still to build: {0}.",
        "hint_missing" to "{0} needs {1} {2} atom(s) — add one to your bench.",
        "hint_too_many" to "You have {0} {1} atoms, but {2} only needs {3}. Try removing {4}.",
        "hint_too_few" to "You have {0} {1} atom(s), but {2} needs {3}. Add {4} more.",
        "hint_extra" to "{0} isn't part of {1}. Try removing it and using only the elements in the tray.",
        "hint_unbonded_0" to "Look for atoms that aren't linked to anything else.",
        "hint_unbonded_1" to "Some atoms aren't connected yet. Click two atoms in a row to bond them together.",
        "hint_unbonded_2" to "Watch — these atoms need to connect. Click them in the order shown to bond them.",
        "hint_valence_0" to "Check that each atom has the right number of bonds for its element.",
        "hint_valence_1" to "Some atoms still need more bonds. Carbon wants 4 bonds, oxygen wants 2, hydrogen wants 1.",
        "hint_valence_2" to "Watch — the highlighted atoms still need more bonds. Each element wants a specific number of connections.",
        "hint_shape" to "The atoms are connected, but the shape doesn't match {0} yet. Try a different bond pattern.",
        "hint_shape_show" to "Watch the target shape — try to match the way {0}'s atoms connect.",
        "hint_unbalanced" to "The reactants and products don't balance yet — every atom on the left needs to appear on the right.",
        "hint_success" to "That looks right! Press Check to finish.",
        "hint_other" to "Take another look at your scene. What does the mission ask for?",
    )

    val keys: List<String> get() = ENGLISH.map { it.first }

    private val PLACEHOLDER = Regex("""\{(\d)\}""")

    private val patterns: List<Pair<String, Regex>> by lazy {
        // Fixed sentences first: "You built every required molecule!" is not "You built {0}!".
        ENGLISH.sortedBy { '{' in it.second }.map { (key, text) ->
            val pattern = text.split(PLACEHOLDER).joinToString("(.+?)") { part -> Regex.escape(part).replace("(s)", """\Es?\Q""") }
            key to Regex(pattern)
        }
    }

    /** The key and the filled-in parts of an English engine message, or null if it isn't one. */
    fun parse(english: String): Pair<String, List<String>>? = patterns.firstNotNullOfOrNull { (key, regex) ->
        regex.matchEntire(english)?.let { key to it.groupValues.drop(1) }
    }

    fun fill(template: String, parts: List<String>): String =
        PLACEHOLDER.replace(template) { m -> parts.getOrElse(m.groupValues[1].toInt()) { "" } }
}
