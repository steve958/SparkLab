# Shared engine golden fixtures

These JSON files are run by **both** apps against the real content in
`public/data`:

- web: `tests/unit/golden.test.ts` (Vitest)
- Android: `android/engine/src/test/kotlin/com/sparklab/engine/GoldenFixturesTest.kt` (JUnit)

If a case fails on one platform only, the two engines have drifted. Fix the
engine, not the fixture, unless the web behaviour itself changes on purpose.

## Format

Each file is an array of cases:

```json
{ "name": "water matches", "fn": "validateSceneMolecule", "input": { ... }, "expect": { ... } }
```

`expect` is a **subset** match: every key listed must equal the actual
result (arrays compare exactly, numbers numerically); unlisted keys are
ignored. Keep English explanation strings out of `expect` unless the case is
about that text.

Scenes are compact: `"atoms": [["a1", "H", x, y, "reactants"?]]` and
`"bonds": [["a1", "a2", "covalent-single"]]`. Protons and electrons default
to the element's atomic number (a neutral atom), neutrons to 0.

## Functions

| fn | input | result keys |
|---|---|---|
| `validateBond` | `a`, `b` (symbols), `existingA`, `existingB`, `includeUpgradeOnly`? | `valid`, `bondType`, `formalChargeA`, `formalChargeB`, `explanation` |
| `validateSceneMolecule` | `scene` | `matches`, `matchedMoleculeId`, `explanation` |
| `validateTargetMolecule` | `target`, `scene` | `matches`, `matchedMoleculeId`, `wrongMoleculeId` |
| `validateSceneMolecules` | `required`, `scene` | `matches`, `matchedMoleculeIds`, `missingMoleculeIds`, `unmatchedComponents` |
| `validateReactionMission` | `reactionId`, `scene`, `centerX` | `success`, `conserved`, `productsValid`, `reactantsValid`, `explanation` |
| `calculateScore` | `missionCorrect`, `hintsUsed`, `explanationCorrect`, `attempts` | `stars`, `independenceScore` |
| `buildAtom` | `protons`, `neutrons`, `electrons` | `symbol`, `charge`, `massNumber`, `isValid` |
| `analyzeAttempt` | `missionId`, `scene` | `outcome`, `detail`, `highlightAtomIds` |
| `generateAdaptiveHint` | `missionId`, `scene`, `hintsUsed`, `attempts` (outcomes) | `tier`, `action`, `text` |
| `planBond` | `a`, `b` (atom ids), `scene` | `kind` (`create`, `upgrade`, `already-strongest`, `refused`), `bondType`, `explanation` |
| `evaluateBadges` | `justCompleted`, `starsEarned`, `hintsUsed`, `matchedMoleculeId`, `progress` (`[missionId, stars]`), `alreadyEarned` | `badgeIds` |
| `checkParts` (advanced missions; hydrogens are left out of the scene) | `missionId`, `scene` | `kind` (`correct`, `empty`, `separate`, `wrong-formula`, `wrong-hydrogens`, `isomer`), `pieces`, `yours`, `target` |
| `misplaced` | `missionId`, `answers` (`[moleculeId, group number]`) | `moleculeIds` |
