# SparkLab for Android

This is the native Kotlin port of the SparkLab web app, which lives in the parent folder (the root of this repository). The plan, the reasoning behind it and the phases are in [`PORT-PLAN.md`](PORT-PLAN.md).

## Build and run

Open this folder (`android/`) in Android Studio and run the `app` configuration. To build from the command line, use Android Studio's bundled JDK:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"   # Windows Git Bash
./gradlew :engine:test          # chemistry engine, golden fixtures, real-content tests (pure JVM, fast)
./gradlew :app:assembleDebug    # debug APK → app/build/outputs/apk/debug/
./gradlew test lintDebug        # every JVM test and Android lint
./gradlew :feature-game:connectedDebugAndroidTest   # device UI tests (needs an emulator or phone, English UI)
```

`local.properties` (the SDK path) is machine-specific and git-ignored.

## The web app is the source of truth

Only the languages in `sparklab.shippedLocales` (`gradle.properties`) are built in: English and Serbian for now. The web's Spanish, French and German files stay where they are.

Android keeps **no copy** of content or translations in `src/`. Every build reads them from the web app (`sparklab.webAppDir` in `gradle.properties`):

| Web source | Android result | Done by |
|---|---|---|
| `../public/data/*.json` | assets `data/` → `ContentRepository` | `SyncWebContentTask` (`:content`) |
| `../public/elements/` (118 PNG cards + manifest) | assets `elements/` → `ElementImages` | `SyncWebContentTask` |
| `../public/locales/*/translation.json`, UI keys | `R.string.*` in `:core-ui` (`values`, `values-b+sr+Latn`) plus `locales_config.xml` and the `shipped_locales` array | `GenerateAndroidStringsTask` |
| `../public/locales/*/translation.json`, the `content.*` subtree | assets `locales/` → `ContentLocalizer` (translated mission titles and world names) | `SyncWebContentTask` |

Rules for working with this setup:
- To add a mission or element, edit the web JSON. `WebContentTest` in `:engine` fails if the Kotlin models can't read it or a reference is broken.
- Names, quizzes, badges, explanations and engine messages are translated under `content.*` in each locale file. `ContentLocalizer.localize` swaps them into the content when it loads, so screens never need to. `SerbianContentTest` fails when new content has no Serbian text.
- To add UI text, add it to the web's `en/translation.json` (and the other locales) and use `R.string.<section>_<key>` on Android. `{{name}}` placeholders become `%1$s`, `%2$s` in English order, and `_one`/`_other` keys become `<plurals>`.

## Modules

| Module | What it holds | Android deps? |
|---|---|---|
| `:engine` | Content and runtime models (port of `src/types`), content parser, validator and localizer, chemistry and game logic. See [`engine/PORTING.md`](engine/PORTING.md). | No (pure JVM) |
| `:content` | Content sync task wiring, `ContentRepository`, `ElementImages` | Yes |
| `:data` | Room DB mirroring the Dexie stores (9 tables), DAOs, mappers, `ProfileRepository` (selected profile in DataStore) | Yes |
| `:core-ui` | `SparkLabTheme` (tokens from `globals.css`), shared composables, **generated strings** | Yes |
| `:feature-game` | `SceneCanvas` + `SceneRenderer` (Compose port of the Pixi scene), `GameScreen`, sandbox | Yes |
| `:feature-progress` | Home, worlds, notebook, badges | Yes |
| `:feature-periodic` | Periodic table | Yes |
| `:feature-parent` | Settings, grown-up dashboard, privacy | Yes |
| `:app` | `MainActivity`, Hilt DI (`AppModule`), `AppViewModel`, type-safe nav graph (one route per web route) | Yes |

Hilt lives only in `:app`. Library modules take their dependencies through constructors, and feature screens are stateless composables that receive content and callbacks. When a feature gets real state, give it a `@HiltViewModel`; this needs Hilt and KSP in that module.

## What works today

- The full content pipeline: web JSON → validated `ContentBundle`, plus translated content in 5 locales.
- Generated UI strings and per-app language config.
- **Profiles and onboarding** (ports of `ProfileSelector`, `AvatarBuilder`/`AvatarBadge`, `OnboardingIntro`, `OnboardingCoachmark` and `LabHub`). Home routes to *Who is playing?*, then to the first-run intro, then to the Lab Hub (stats, current quest, latest discoveries, lab tools), as on the web. The intro's "Let's go" opens the first mission with the two-step coachmark, and finishing that mission or tapping "Skip" completes onboarding. The selected profile is restored on launch.
- **Notebook, Badges and Settings** (ports of `notebook/page.tsx`, `badges/page.tsx` + `MoleculePreview`, and `settings/page.tsx`):
  - The notebook shows each discovery newest first, with a molecule thumbnail and a localized date.
  - The badges screen shows every badge, earned or locked (content icon names map through `ContentIcons`).
  - Settings are per profile:
    - Reduced motion turns off the canvas shake and hint pulse.
    - High contrast switches the whole app to the high-contrast theme.
    - The language picker sets the per-app locale (AppCompat) and survives restarts.
    - Sound turns the sound effects on or off; reduced motion also plays them at 30% volume, as on the web.
- **World map and mission browser** (ports of `WorldMap`, `MissionBrowser` and `MasteryCheckModal`):
  - The map shows each world with theme colour, mission and star progress, "Start here", "Continue" or "Mastered", and connectors.
  - The browser shows each world's missions with locks (and visible "Complete … to unlock" text), stars, "Next up", "Replay" and molecule previews.
  - Pre and post mastery checks are saved, and each records a telemetry event.
- **Grown-up dashboard** (port of `dashboard/page.tsx` + `parent-auth.ts` + `telemetry.ts`):
  - **Account:** a parent account with PBKDF2-SHA-256 at 200k iterations. The hash is byte-identical to the web, checked against a WebCrypto vector in `ParentAuthTest`.
  - **Session:** in memory only, 30 minutes.
  - **Overview:** each profile's missions and stars, plus 7-day activity with a clear button.
  - **Data:** JSON export in the web's format (through the system "Save as" dialog). Deleting one profile, or everything, requires the password again.
- **Privacy notice** (port of `privacy/page.tsx`), with kid and grown-up views. As on the web, the wording is hand-written English. The storage passages are adapted to Android and marked `ANDROID` in the code; they need the same legal review as the web text.
- **Sandbox** (port of `sandbox/page.tsx`). Like the web, it reuses the mission screen with a synthetic mission that has every element. "Save creation" adds a notebook entry when the bench is a known molecule and records a `sandbox_save` event.
- An 18-column periodic table.
- **The game screen** (port of `game/page.tsx` + `GameHUD.tsx`) is fully playable for all four mission types. It has the element tray, tap-tap bonding with the upgrade tap, green and red connection-hint rings, bonded atoms swinging into the molecule's proper shape (bent water, straight CO₂; Android only, `SceneTidy` in `:engine`), drag-to-move for whole molecules, pan and pinch, long-press delete, undo, redo, reset, Check with localized feedback, adaptive hints including "show me", the explanation quiz, and the mission-complete overlay with the next mission. The canvas draws Lewis dots, stability rings and ionic charge pills. Zooming past 1.6× (pinch, or the mouse wheel on Chromebooks) cross-fades into the web's Bohr view: protons and neutrons in each nucleus, electrons orbiting on shells, and amber electrons shared along covalent bonds or moving across ionic ones (frozen with reduced motion). Selecting an atom shows an element button that opens the element-details sheet (port of `AtomDetailsModal`). Build-molecule missions have "View 3D": a spinning, drag-to-rotate ball-and-stick model of each target molecule, drawn on a Canvas from the web viewer's preset coordinates with 3Dmol's colours and sizes. Winning a mission fires the web's element-coloured confetti burst over the completion card (none with reduced motion). A corner card (port of `ZoomTutorialCoachmark`) teaches pinch-to-zoom until the player zooms in or dismisses it. TalkBack gets a node over every atom: double-tap acts like a tap, and the actions menu offers bond to nearest, move and delete (the web's keyboard overlay). Leaving a mission unfinished restores its autosave next time. It plays the web's sound effects at the same moments (atom spawn, bond, ionic bond, error, mission complete with a ding per star, button clicks). Progress, notebook entries, badges, telemetry and autosave are written when a profile is selected. Without one, play runs in guest mode with nothing saved.
- **The reaction chamber** (Android only; `feature-game/.../reaction/`, rules in `:engine` `ReactionChamber`). Reaction missions don't use the web's split canvas. The player taps molecule cards (or the dashed outlines that show where each molecule goes) to load the reactants, holds a button to break them (its icon and words come from the reaction's `conditionTags`), then swipes from atom to atom to build the products from the same atoms. Tapping one atom and then another also joins them (TalkBack uses this), and tapping a bond breaks it. Two rows of dots, In and Out, show every atom going in and coming out. Undo steps back one molecule, spark or swipe. Landscape phones put the controls beside the chamber.
- **The advanced worlds** (`feature-game/.../parts/`, rules in `:engine` `PartsBuilder` and `PartsLayout`, content in `../public/data/advanced.json`). The web has the same missions (`../src/components/advanced/`, `../src/engine/partsBuilder.ts` and `partsLayout.ts`); keep the two in step, and add a `checkParts` case to the shared fixtures when a rule changes. College-level molecules, open to everyone from the start, in two worlds: everyday molecules (ethanol, creatine, caffeine, starch, chlorophyll) and all 20 amino acids. Starch missions (`condense`) join sugar units by their –OH groups and release water. In chlorophyll the magnesium seats itself between the ring's four nitrogens, numbered `tags` mark positions, and `groups` let one block stand for the long tail. Two fingers zoom in. The amino acids end with a sorting mission (`feature-game/.../sort/`, objective `sort-classify`): cards are swiped into essential or nonessential, and Check sends misplaced ones back to the pile. The player adds atoms and ready-made parts and slides from atom to atom to join them; hydrogens fill in by themselves, and pieces arrange themselves to fit the screen. Tapping a bond makes it single, double or triple, or cuts it. Check compares the structure, bond orders included, and recognises isomers; the two ways of drawing a benzene ring count as the same, and `alternateBonds` lists other correct drawings (histidine, arginine). The sandbox and the other missions don't see these molecules. Geometry comes from PubChem through `tools/pubchem_molecule.py`, except chlorophyll's 3D shape, which is the Protein Data Bank's ideal CLA ligand. Profiles have a 15+ age choice, which puts this world first in the current quest.
- The Room schema for all 9 stores, with schema JSON exported to `data/schemas/`.
- **The whole chemistry engine is ported**: bonds, molecule and reaction validation, hints, badges, scoring, the bond-upgrade gesture, electron bookkeeping, mission checks and progression rules. There are 278 JVM tests, including playability checks against the real web content and 123 golden cases shared with the web's Vitest suite (`../tests/fixtures/engine/`). See [`engine/PORTING.md`](engine/PORTING.md).
- **Sound effects** (`core-ui/.../sound/SoundEffects.kt`, a SoundPool player). The WAVs in `core-ui/src/main/res/raw/` are rendered from the Web Audio recipes in `../src/lib/audio.ts` by `tools/generate_sfx.py` (needs numpy). Re-run it after changing `audio.ts`.

## Releasing

See [`RELEASE.md`](RELEASE.md): the owner decisions that block the first upload, signing (local and CI), every Play Console form, the store listing in [`store/`](store/), and the per-release checklist.

## Known differences from the web

- The sandbox toolbar keeps Undo, Redo and Delete like missions do (the web sandbox shows only Clear).

- Android lets a child switch back to *Who is playing?* from the Lab Hub (the web has no way back once a profile is chosen) and asks before deleting a profile (the web deletes on one tap). Both reuse existing web strings.
- The Lab Hub leaves out the web's `/cms` tile; content authoring stays on the web.
- The sandbox also has the element-info button (the web sandbox has no bottom bar apart from Save).
- The canvas zoom range is 0.4–4× (web 0.5–3×), so the Bohr view has more room.
- The 3D viewer is drawn on a Compose Canvas instead of 3Dmol. It uses the same coordinates, Jmol colours, 0.22 × van der Waals spheres and 0.15 Å sticks, and draws sticks from the bond graph. Both apps draw one, two or three sticks for single, double and triple bonds, and a dashed purple line for ionic ones.
- Confetti and other motion follow SparkLab's own Reduced Motion setting. The web follows that setting and the operating system's `prefers-reduced-motion`.
- There is no hover sound (`uiHover`): touch screens have no hover.

- Undo history is stored as typed `SceneCommand`s, so save slots are not byte-compatible with the web's saves.
- KSP incremental processing is turned off in `gradle.properties` because of an intermittent "Number of loaded files in snapshots differs" failure. If it ever appears anyway, run `./gradlew clean`.
- Backups are disabled (`allowBackup=false`, `data_extraction_rules.xml`) until the privacy review decides on backing up child data.
- The release `applicationId` is `io.github.steve958.sparklab` (chosen 2027-01-01). It can't change after the first Play upload. The code namespace stays `com.sparklab.app`.
