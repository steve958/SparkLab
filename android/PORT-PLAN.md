# SparkLab for Android (Kotlin): port plan

> Goal: a native Kotlin Android app with the same features as the web build in the repository root ([../](../)), so Android can be developed further alongside the web app.
> Written 2026-12-05 from the web codebase at commit `f9b44be` (post Phase 3).

---

## 1. What the web app is today

About 16k lines of TypeScript. It has five layers, and each one maps cleanly to an Android equivalent.

| Layer | Web implementation | Size | Notes for the port |
|---|---|---|---|
| Chemistry engine | [engine/](../src/engine/): `atom`, `bond`, `molecule`, `reaction`, `scoring`, `hints`, `badges`, `interaction` | ~1.6k LOC | Pure functions with no framework code. Port 1:1. |
| Game scene | [game/PixiApp.tsx](../src/game/PixiApp.tsx) (2.5k LOC), `atom-sprite`, `bond-graphics`, `effects`, `animations` | ~3.4k LOC | The largest and riskiest part of the port. |
| UI shell | 10 routes and 25 React components (HUD alone is 1k LOC) | ~7k LOC | Rewrite in Jetpack Compose. |
| State | Zustand: [gameStore.ts](../src/store/gameStore.ts) (scene, undo/redo, hints, score), [progressStore.ts](../src/store/progressStore.ts) (profiles, progress, badges, notebook, mastery) | ~0.8k LOC | Becomes ViewModels plus `StateFlow`. |
| Persistence | Dexie/IndexedDB, 9 tables, schema v5 ([lib/db.ts](../src/lib/db.ts)) | ~0.2k LOC | Becomes Room, with the same tables. |
| Content | [public/data/*.json](../public/data/): 118 elements, 14 molecules, 16 bond rules, 8 reactions, 30 missions, 3 worlds, 16 badges, 1 mastery check | — | **Reuse unchanged.** The web JSON stays the single source of truth. |
| Localization | i18next, 5 locales (en 318 keys, sr-Latn 386, de/es/fr ~101 each) | — | Generate Android resources from the same JSON. |

### Feature inventory (parity checklist)

**Core play**
- Mission types: `build-atom` (5), `build-molecule` (14, including multiple-molecule targets), `run-reaction` (10, with reactant and product sides and atom conservation), `count-atoms` (1)
- Canvas gestures:
  - drag an atom
  - drag from one atom to another to bond, with a preview line and snap
  - tap one atom, then tap another, to bond
  - tap an already-bonded pair to upgrade the bond (single → double → triple, e.g. C≡O)
  - one-finger pan on empty space, pinch to zoom (wheel zoom on desktop)
- Zoomed-in views: nucleus (protons and neutrons, from 1.8×), Bohr shells, valence and Lewis dots, formal charge labels, shared electrons moving along covalent bonds, ionic electron transfer animation, a stability pulse when an atom has a full shell
- Feedback: particle burst, shake when a bond is invalid, tooltips, confetti, synthesized sound effects (Web Audio)
- HUD: element palette (side-aware palettes in reaction missions), undo/redo, delete atom or bond, reset, hint, 3D view, element details, atom ledger
- Hints: 3 tiers plus adaptive hints driven by attempt history (`analyzeAttempt` → `generateAdaptiveHint`), including "show me" highlights
- Scoring: 0–3 stars from correctness, hints used, the explanation quiz and attempts. Stars never drop on replay.
- Explanation quiz after a mission, 3D molecule viewer (3Dmol.js with preset coordinates and molecule tabs), autosave to save slots

**Progression and identity (Phase 2)**
- Profile selector, onboarding intro with coachmarks and a zoom tutorial, avatar builder (colour plus accessory)
- Lab hub, world map (schematic), mission browser with prerequisites and unlocks
- Notebook (discoveries), 16 badges, per-world pre and post mastery checks, sandbox with "save creation"
- Periodic table with all 118 element card PNGs and an atom details modal

**Trust surfaces (Phase 3)**
- Parent account (email and PBKDF2 password), parent gate, dashboard with progress and analytics, data export and delete
- Local telemetry (5 event kinds, 90-day retention, no free text), privacy page
- Settings: reduced motion, sound, high contrast, language

**Web-only items that do not carry over:** service worker, PWA manifest, Next.js routing, and the DOM accessibility overlay (replaced by Compose semantics). The `/cms` page is a desktop authoring tool that still uses the legacy PIN, so keep authoring on the web.

---

## 2. Recommended Android architecture

### Stack

| Concern | Choice | Why |
|---|---|---|
| Language and UI | Kotlin, **Jetpack Compose**, Material 3 | One toolkit for menus, HUD and game canvas. Matches React's component model closely. |
| Game rendering | **Compose `Canvas`** driven by `withFrameNanos` | The scene needs about 30 atoms, 20 bonds, particles, lines and text at 60 fps, with no physics ([ARCHITECTURE.md](../ARCHITECTURE.md) rules physics out). Compose Canvas handles that easily. A game engine (libGDX, KorGE) would add a second UI system and make accessibility harder. |
| Gestures | `pointerInput` with `detectTransformGestures` plus custom tap and drag detectors | Port `isTapGesture`, the snap radius and the pan/pinch mode switch directly from PixiApp. |
| State | `ViewModel` + `StateFlow`, immutable `data class` scene | Like Zustand: the scene is a value, so undo/redo is a stack of values or commands. |
| DI | Hilt (or Koin if the team prefers lighter) | |
| Persistence | **Room** (9 entities, same keys as Dexie) + **DataStore** for the selected profile (was `localStorage`) | The schema maps 1:1, including the composite keys `[profileId+missionId]`. |
| JSON | `kotlinx.serialization` | Sealed classes with `@JsonClassDiscriminator("type")` for `SuccessCondition` and `("kind")` for `BadgeTrigger`, `TelemetryEvent`. |
| Navigation | Navigation Compose with type-safe routes | One destination per web route. |
| Audio | Pre-render the 8–10 synthesized SFX to `.ogg` and play them with **SoundPool** | Lowest latency and least code. Do not port the Web Audio oscillators. |
| 3D viewer | Compose Canvas pseudo-3D ball-and-stick (spheres sorted by depth, drag to rotate, auto-rotate) using the existing `PRESET_COORDS` | 14 small molecules don't need Filament or SceneView. Fallback: a WebView that hosts 3Dmol. |
| Crypto | `SecretKeyFactory("PBKDF2WithHmacSHA256")` with the **same salt, iteration and base64 format** | Parent accounts and exports stay compatible with the web. Optionally add BiometricPrompt as a parent-gate shortcut. |
| Background | WorkManager: daily 90-day telemetry prune | |
| Min / target / compile SDK | 26 / 36 / 37.2 | Current AndroidX/Compose releases require compileSdk ≥ 37.1 |

### Module layout

```
SparkLab/
  app/                      ← existing web app (unchanged)
    public/data/*.json      ← SINGLE source of content
    public/locales/*/translation.json
  android/
    engine/                 ← pure Kotlin/JVM module, no Android deps
      model/                (Element, Molecule, BondRule, Mission, SceneAtom, ...)
      chem/                 (AtomBuilder, BondValidator, GraphMatcher, ReactionValidator)
      game/                 (Scoring, Hints, Badges, Interaction)
    content/                ← loads + validates JSON (port of data/loader.ts)
    data/                   ← Room DB, DAOs, repositories, DataStore, telemetry
    feature-game/           ← scene canvas, gestures, HUD, mission flow
    feature-progress/       ← lab hub, world map, notebook, badges, mastery, sandbox
    feature-periodic/       ← periodic table + element details
    feature-parent/         ← parent gate, dashboard, privacy, export/delete
    app/                    ← MainActivity, nav graph, theme, DI
```

A Gradle task copies `../public/data/*.json` into `android/content/src/main/assets/data/` at build time. It also converts `translation.json` into `values*/strings.xml`: i18next `{{name}}` becomes `%1$s`, and `sr-Latn` goes in `values-b+sr+Latn`. Content and translations then never fork. Per-app language uses `AppCompatDelegate.setApplicationLocales` and `locales_config.xml`.

### Web → Android mapping

| Web | Android |
|---|---|
| `engine/*.ts` | `:engine` (same function names, e.g. `validateBond`, `validateSceneMolecules`, `validateReactionMission`, `analyzeAttempt`, `calculateScore`, `evaluateBadges`) |
| `gameStore` (Zustand) | `GameViewModel` with `GameUiState`. Undo/redo stacks keep the same `UndoCommand` semantics. |
| `progressStore` | `ProgressRepository` + `ProfileViewModel` (scoped to the activity) |
| `lib/db.ts` (Dexie v1–v5) | `SparkLabDatabase` (Room v1). Entities: Profile, MissionProgress, SaveSlot, Settings, Discovery, BadgeAward, MasteryResult, ParentAccount, TelemetryEvent |
| `PixiApp.tsx` layers | `SceneRenderer` with one `DrawScope` function per layer: bonds, shared-electron flow, atom bodies, nucleus, Bohr shells, valence dots, charge pills, highlights, preview line, particles |
| `atom-sprite.ts`, `bond-graphics.ts` | `drawAtom()`, `drawBond()` (single, double, triple, ionic dashed) |
| `effects.ts`, `animations.ts` | Compose `Animatable` + a small particle system updated per frame |
| `GameHUD.tsx`, modals | Composables: `ElementPalette`, `HudToolbar`, `HintBubble`, `AtomLedger`, `ExplanationQuizDialog`, `MissionCompleteSheet` |
| `CanvasAccessibilityOverlay` | Invisible semantics nodes placed at each atom (`contentDescription`, custom actions "Bond with…", "Delete"), plus `liveRegion` announcements for TalkBack |
| Keyboard alternatives | `onKeyEvent` (arrow nudge via `nudgePosition`, Enter to select or bond) for Chromebooks and hardware keyboards |
| `prefers-reduced-motion` | In-app setting combined with the system `ANIMATOR_DURATION_SCALE` |
| Rotate-phone nudge for reaction missions | `WindowSizeClass`: two-sided layout on wide screens, nudge or locked landscape on compact screens |
| `/` `/worlds` `/game` `/sandbox` `/periodic-table` `/notebook` `/badges` `/settings` `/dashboard` `/privacy` | One nav destination each. `/cms` is not ported. |
| Element PNGs (118 × 512px) | Convert to WebP and ship in assets (~5 MB → ~1.5 MB) |

---

## 3. Keeping both apps in step

The two apps will drift unless something enforces parity. Three rules:

1. **Content is shared, never copied by hand.** Android reads the web's JSON at build time, so a new mission ships on both platforms from one edit.
2. **Shared golden test fixtures for the engine.** Add `app/tests/fixtures/engine/*.json`. Each case has an input (elements, rules, scene atoms and bonds, mission) and an expected output (valid?, bondType, matched molecules, stars, hint outcome). Vitest runs every fixture against the TS engine and JUnit runs the same files against the Kotlin engine. A rule change that isn't mirrored fails CI on the other side. Seed the fixtures from the existing [tests/unit/engine.test.ts](../tests/unit/engine.test.ts), `hints.test.ts`, `badges.test.ts`, `interaction.test.ts` and `content.test.ts`.
3. **Compatible export format.** The Android data export uses the same JSON shape as `exportAllData()`. A future cloud sync or "move to another device" then works across platforms.

A later option is Kotlin Multiplatform: compile `:engine` to JS and replace the TS engine. That gives one engine for both apps, but it changes the web stack. Revisit it once both apps are stable, not before.

---

## 4. Delivery phases (1–2 Android engineers)

| Phase | Scope | Exit criteria | Est. |
|---|---|---|---|
| **A. Foundation** | Gradle modules, JSON copy and strings generation tasks, content models, loader with validation, full `:engine` port, golden fixtures green | All engine fixtures pass in JUnit and Vitest | 2 wks |
| **B. Core game** | Scene canvas and render layers, all gestures (drag, drag-to-bond with snap, tap-bond, upgrade, pan, pinch), HUD, all 4 mission types end to end, undo/redo, hints (adaptive), scoring, explanation quiz, save slots, SFX | All 30 missions completable on a phone and a tablet. 60 fps at 30 atoms / 20 bonds on a low-end device. | 4–5 wks |
| **C. Progression** | Profiles, onboarding and coachmarks, avatar, lab hub, world map, mission browser and unlocks, notebook, badges, mastery checks, sandbox, periodic table and details, 3D viewer | Feature checklist in section 1 complete for Phase 2 items | 3 wks |
| **D. Trust and polish** | Parent account and gate, dashboard, export/delete, telemetry with prune, privacy screen, settings, 5 locales, TalkBack and keyboard pass, Play Families compliance | Internal-testing track release. Accessibility checklist passes. | 2–3 wks |

**Total: about 11–13 weeks** to reach parity. Treat this as a rough estimate. Phase B carries most of the risk because PixiApp holds a lot of tuned visual detail.

---

## 5. Google Play specifics (ages 8–14)

The app is aimed at children, so Google Play's **Families Policy** applies. The web app's privacy posture already fits it well; the remaining steps are paperwork and checks.

- Target audience includes under-13 → no ads SDKs, no Firebase Analytics or Crashlytics with identifiers, and only Families-certified SDKs if any third-party SDK is added.
- Complete the Data safety form: data stays on the device, telemetry is local only, export and delete are available.
- Parent gate in front of the dashboard, external links and settings that change data (already designed).
- Add an Android section to [app/compliance/posture.md](../compliance/posture.md). Consider applying to the "Teacher Approved" programme.
- Back up child data with Android Auto Backup only if the privacy review signs off. Otherwise exclude the database in `data_extraction_rules.xml`.

---

## 6. Web-app issues to fix during the port

- Graph isomorphism and component finding are duplicated between `molecule.ts` and `reaction.ts`. Implement them once in Kotlin (`GraphMatcher`), and consider deduplicating the web version too.
- `/cms` still uses the legacy PIN instead of the parent account. Leave it web-only and do not port it.
- Translations are incomplete: de, es and fr have about 101 keys against 318 in en. Android inherits these gaps through the generated strings, so fallback to English must work.
- Only 1 world has a mastery check authored. The README still says "12 starter elements", but `elements.json` has 118.

---

## 7. Status

**2026-12-05: scaffold done.** The project is in [android/]() and builds, and its tests pass. [android/README.md](README.md) covers what works and what comes next. The scaffold differs from the plan above in three ways:
- Translated *content* (mission titles, world names, mastery questions under `content.*` in the locale files) is not turned into `strings.xml`. It ships as an asset and is read by `ContentLocalizer`, which mirrors the web's `t("content.missions.<id>.title", { defaultValue })`.
- Android-side content lint found a real web bug: `c12_carbon_chains` listed the prerequisite `f03_methane`, so the mission could never unlock. It is fixed in `app/public/data/missions.json`.
- Hilt lives in `:app` only for now, and feature screens are stateless.

## 8. Immediate next steps

1. Agree on the repo layout: `SparkLab/android/` next to `app/`, sharing content as in section 2.
2. Create the golden fixture format and seed it from the existing Vitest engine tests. This is web-side work and can start now.
3. Scaffold the Android project and port `:engine` first, then build the scene canvas against hard-coded scenes before wiring the HUD.
4. Spike the riskiest piece in week 1: drag-to-bond with snap plus pinch-zoom with Bohr fade on a low-end device.
