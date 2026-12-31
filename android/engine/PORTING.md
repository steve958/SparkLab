# :engine porting status

Port of the web app's `src/engine/` plus the pure logic that the web keeps in UI files.
Web function names are kept so the two implementations are easy to compare.

## Status: complete

| Web source | Kotlin | Tests |
|---|---|---|
| `types/index.ts` | `model/Content.kt`, `model/Scene.kt`, `model/Progress.kt` | `WebContentTest` |
| `data/loader.ts` (parse, validate, lookups, `getBondRulesForPair`) | `content/ContentParser.kt`, `ContentValidator.kt`, `ContentBundle.kt`, plus `ContentLocalizer.kt` | `WebContentTest` |
| `engine/atom.ts` | `chem/Atom.kt` | `AtomEngineTest` |
| `engine/bond.ts` | `chem/Bond.kt` (`validateBond`, `getMaxBonds`, `getBondsForAtom`, `countBondOrder`, `bondOrderOf`) | `BondEngineTest` |
| `engine/molecule.ts` **and** the copy of its graph code in `reaction.ts` | `chem/GraphMatcher.kt` (written once), `chem/Molecule.kt` | `MoleculeEngineTest` |
| `engine/reaction.ts` | `chem/Reaction.kt` | `ReactionEngineTest` |
| `engine/hints.ts` | `game/Hints.kt` (`generateHint`, `analyzeAttempt`, `generateAdaptiveHint`) | `HintsTest` |
| `engine/badges.ts` | `game/Badges.kt` | `BadgesTest` |
| `engine/scoring.ts` | `game/Scoring.kt` | `ScoringEngineTest` |
| `engine/interaction.ts` | `game/Interaction.kt` | `InteractionEngineTest` |
| `gameStore` undo/redo | `game/SceneHistory.kt` (typed commands) | `SceneHistoryTest` |
| `PixiApp.tsx` tap handler (fresh bond / upgrade gesture) | `game/BondPlanner.kt` (`planBond` → `BondPlan`) | `RealContentPlayabilityTest` |
| `PixiApp.tsx` Bohr-zoom maths (`bohrFade`, `nucleonPositions`, `drawNuclei`/`drawElectronShells`/`drawBondFlow` geometry) | `chem/Bohr.kt` (drawn by `feature-game/.../SceneRenderer.kt`) | `BohrTest` |
| `Molecule3DCanvas.tsx` preset coordinates (+ 3Dmol's rotation, Jmol colours, vdW radii) | `chem/Molecule3D.kt` (drawn by `feature-game/.../Molecule3DDialog.kt`) | `Molecule3DTest` (reads the .tsx so both tables stay identical) |
| `PixiApp.tsx` electron helpers (`computeAtomCharge`, `isAtomStable`, `effectiveShellOccupancy`, `chargeLabel`, valence-dot maths) | `chem/Electrons.kt` | `ElectronsTest` |
| `game/page.tsx` `checkMission` | `game/MissionValidator.kt` (`CheckMessage` holds localizable results) | `RealContentPlayabilityTest` |
| `game/page.tsx` `finalizeMission` merge + `progressStore.isMissionUnlocked` | `game/Progression.kt` | `ProgressionTest` |

Every Vitest case in `engine.test.ts`, `hints.test.ts`, `badges.test.ts`, `interaction.test.ts` and
`content.test.ts` has a JUnit counterpart. `RealContentPlayabilityTest` goes further: it plays the
real web content through the engine. It checks that every molecule can be built through `planBond`,
that every mission passes the validator when its target is built correctly, that mission palettes
contain the elements their targets need, and that explanation strings exist.

## Written on Android first

The advanced worlds went the other way: `game/PartsBuilder.kt` → `src/engine/partsBuilder.ts` and `game/PartsLayout.kt` → `src/engine/partsLayout.ts`. They use plain valences instead of `bond_rules.json`. The shared `checkParts` fixtures pin the rules; each app has its own test that builds every molecule in many orders and checks that the drawing stays tidy (`AdvancedContentTest`, `tests/unit/parts.test.ts`).

## Intentional differences from the web

| Area | Web | Android | Why |
|---|---|---|---|
| Bond between atoms whose element can't be found | Silently creates a single bond | `BondPlan.Refused` | Can't happen with validated content |
| Undo history | Untyped `UndoCommand` payloads, plus one undo entry per pointer move while dragging | Sealed `SceneCommand`, one undo entry per drag. Crossing the reaction midline is undoable | Type safety and a usable Undo. Save slots aren't byte-compatible with the web's |
| Reaction missions | Two hand-built sides on one split canvas | Reaction chamber (`game/ReactionChamber.kt`, `ChamberLayout.kt`): load whole molecules, spark, rebuild the same atoms. The scene still holds both sides, so `MissionValidator` and the golden fixtures are unchanged | Two half-width canvases and every atom built twice didn't work on phones |
| Where atoms rest | Exactly where they were dropped, so bonds stretch at any angle | Every bond change puts the molecule in its proper shape (`game/MoleculeShape.kt`, `SceneTidy.kt`) in the same undo step, and dragging an atom carries its molecule | Molecules look like the textbook, whatever order they were built in |
| Content validation | Fatal checks only | The same fatal checks, plus `lint()` warnings | Catches broken references, such as the `c12_carbon_chains` prerequisite bug |

## Fixed on both platforms

- Single-target build-molecule missions accepted any known molecule (CO₂ completed "Make Water"). The web now uses `validateTargetMolecule` and the new `game.wrong_molecule` string. Android uses `MissionValidator` → `CheckMessage.WrongMolecule`, which maps to the same generated string.
- Failed Checks never counted as attempts, so the many-attempts star penalty never applied. Both count them now and keep the count across Reset.
- Autosaved scenes were never restored. Both restore them on return (scene only, fresh undo history) and delete the save on completion.
- `mission_abandon` was specified but never recorded. Both record it when a started mission is left unfinished.
- Keyboard / accessibility "bond to nearest" on the web added a covalent single bond with no checks. It now goes through `planBond` (web `src/engine/bondPlanner.ts`, a port of this module), and the shared `planBond` golden fixtures keep the two identical.
- A hint on an already correct scene said the shape was wrong (or, for other mission types, "take another look" / "don't balance yet"). Both engines now check for a finished mission first and say so.
- Hints in missions with several molecules only looked at the first one, and told players to remove atoms the other molecule needs. Both now count the atoms of everything the mission asks for.

## Known gaps shared with the web

- Hint text, validator explanations and bond refusals are **English in both engines** (the golden fixtures pin the wording). The web shows them as they are. Android translates the finished sentence for display: `content/EngineMessages.kt` recognises it and `content.messages.*` in the locale file holds the translation. Rewording an engine message means updating that table; `SerbianContentTest` fails otherwise.
- Graph matching ignores bond types, so an O–O single still "matches" O₂. Bond types are enforced only when bonds are created.
- `getMaxBonds` uses the largest oxidation state, so nitrogen allows up to 5 bonds.

## Shared golden fixtures

`tests/fixtures/engine/*.json` (repo root) holds 123 engine cases (bonds, bond planning, molecules, target molecules,
multi-molecule scenes, reactions, scoring, atoms, hints and badges) that both apps run against the
real content in `public/data`:

- web: `tests/unit/golden.test.ts` (Vitest; `GOLDEN_PRINT=1` prints actual results)
- Android: `GoldenFixturesTest` (JUnit, parameterized: one test per case)

A rule change mirrored on one platform only fails the other platform's suite. The format and the
supported functions are in `tests/fixtures/engine/README.md`. To cover a new engine function,
add a `fn` case to both runners.

`validateTargetMolecule` (single-target mission check) now exists in `chem/Molecule.kt` as on the
web, and `MissionValidator` uses it.
