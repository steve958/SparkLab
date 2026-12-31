package com.sparklab.engine.content

/**
 * Port of `validateBundle` in src/data/loader.ts.
 *
 * [validate] runs exactly the web's checks; failures are fatal on both
 * platforms. [lint] adds Android-side reference checks the web doesn't do
 * yet; they are warnings at runtime (so a content typo can't stop the app
 * from loading) but WebContentTest requires zero, so CI catches them.
 * The web should adopt the lint checks too.
 */
object ContentValidator {

    fun validate(bundle: ContentBundle): List<String> {
        val errors = mutableListOf<String>()

        val elementSymbols = HashSet<String>()
        for (el in bundle.elements) {
            if (!elementSymbols.add(el.symbol)) errors += "Duplicate element symbol: ${el.symbol}"
        }

        val moleculeIds = HashSet<String>()
        for (mol in bundle.molecules + bundle.advancedMolecules) {
            if (!moleculeIds.add(mol.moleculeId)) errors += "Duplicate molecule ID: ${mol.moleculeId}"
        }

        for (rule in bundle.bondRules) {
            if (rule.atomA !in elementSymbols) errors += "Bond rule ${rule.ruleId} references unknown element ${rule.atomA}"
            if (rule.atomB !in elementSymbols) errors += "Bond rule ${rule.ruleId} references unknown element ${rule.atomB}"
        }

        val worldIds = bundle.worlds.map { it.worldId }.toSet()
        for (mission in bundle.missions) {
            if (mission.worldId !in worldIds) errors += "Mission ${mission.missionId} references unknown world ${mission.worldId}"
            for (molId in mission.allowedMolecules) {
                if (molId !in moleculeIds) errors += "Mission ${mission.missionId} references unknown molecule $molId"
            }
            for (molId in mission.bins.flatMap { it.moleculeIds }) {
                if (molId !in moleculeIds) errors += "Mission ${mission.missionId} sorts unknown molecule $molId"
            }
            for (part in mission.parts.orEmpty()) {
                if (bundle.partById(part) == null) errors += "Mission ${mission.missionId} references unknown part $part"
            }
        }

        for (reaction in bundle.reactions) {
            for (rp in reaction.reactants + reaction.products) {
                if (rp.moleculeId !in moleculeIds) errors += "Reaction ${reaction.reactionId} references unknown molecule ${rp.moleculeId}"
            }
        }

        return errors
    }

    fun lint(bundle: ContentBundle): List<String> {
        val warnings = mutableListOf<String>()
        val elementSymbols = bundle.elements.map { it.symbol }.toSet()
        val missionIds = bundle.missions.map { it.missionId }.toSet()

        for (world in bundle.worlds) {
            for (id in world.missionIds) {
                if (id !in missionIds) warnings += "World ${world.worldId} lists unknown mission $id"
            }
        }
        for (mission in bundle.missions) {
            for (pre in mission.prerequisites) {
                // An unknown prerequisite makes the mission impossible to unlock.
                if (pre !in missionIds) warnings += "Mission ${mission.missionId} has unknown prerequisite $pre"
            }
            for (sym in mission.allowedElements) {
                if (sym !in elementSymbols) warnings += "Mission ${mission.missionId} allows unknown element $sym"
            }
        }
        for (mol in bundle.molecules + bundle.advancedMolecules) {
            val n = mol.allowedBondGraph.nodes.size
            for (e in mol.allowedBondGraph.edges) {
                if (e.from !in 0 until n || e.to !in 0 until n) {
                    warnings += "Molecule ${mol.moleculeId} has an edge outside its $n nodes"
                }
            }
        }
        return warnings
    }
}
