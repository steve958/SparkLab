# Releasing SparkLab for Android

Everything needed to get from this repository to Google Play. Work through
it top to bottom for the first release; afterwards only **Every release**
applies.

## 1. Decisions that block the first upload

These are owner decisions, not engineering ones. Each has a single place to
change in the code.

| Decision | Why it blocks | Where it goes |
|---|---|---|
| **Application id** (now the placeholder `com.sparklab.app`) | Can never change after the first upload; it is the app's identity on Play. Use a reverse domain you control, e.g. `com.yourcompany.sparklab`. | `sparklab.applicationId` in `gradle.properties` |
| **Developer account and operator** (person or company shown on Play) | Play shows it as the publisher; the privacy notice must name the operator and a contact. New *personal* accounts must run a closed test with at least 12 testers for 14 days before production; *organization* accounts skip that. | Play Console; operator/contact into the privacy notice (`src/components/PrivacyPolicy.tsx` and `PrivacyScreen.kt`) |
| **Where the web app is hosted** | Play needs a public privacy-policy URL. The web app serves it statically at `/privacy/policy`. | Deploy the web app; put `https://<host>/privacy/policy` in Play Console |
| **Backups** (now off) | Off is the most private; allowing device-to-device transfer lets progress survive a new phone. | `allowBackup` and `data_extraction_rules.xml` |
| **Account deletion web link** | Play asks apps with accounts for a deletion path. Ours: in-app **Delete all data**. Confirm with the advisor whether a web link is required for an account that never leaves the device. | Play Console → Data safety |
| **External privacy review** | The notice is a working version. | `compliance/posture.md` lists the open items |

**Decided:** the app ships **English and Serbian** only (2026-12-06). Spanish,
French and German stay in the web's `public/locales` but are not built into
the Android app until they are fully translated (about 31% today). To ship
one, add its tag to `sparklab.shippedLocales` in `gradle.properties`; the
strings, `locales_config.xml`, content locales and the Settings picker all
follow that one setting. Update the store listing's language line too.

## 2. One-time setup

### Upload key

Play App Signing keeps the real app-signing key at Google; you only hold an
**upload key**. Create it once and keep it (and its passwords) in a password
manager. If it is ever lost, Play support can reset the upload key; the app
itself is never at risk.

```bash
keytool -genkeypair -v -keystore sparklab-upload.jks -alias upload \
  -keyalg RSA -keysize 4096 -validity 9125
```

Never commit the keystore (`*.keystore`/`*.jks` are git-ignored, and keep the file
outside the repository anyway).

### Local signed builds

Either export environment variables or add them to your **user** Gradle
properties (`~/.gradle/gradle.properties`, never the project's):

```properties
SPARKLAB_UPLOAD_STORE_FILE=C:/keys/sparklab-upload.jks
SPARKLAB_UPLOAD_STORE_PASSWORD=...
SPARKLAB_UPLOAD_KEY_ALIAS=upload
SPARKLAB_UPLOAD_KEY_PASSWORD=...
```

Without these, release builds are produced **unsigned** (useful for checks,
not uploadable).

### CI signing (GitHub → Settings → Secrets and variables → Actions)

| Secret | Value |
|---|---|
| `SPARKLAB_UPLOAD_KEYSTORE_BASE64` | `base64 -w0 sparklab-upload.jks` (PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("sparklab-upload.jks"))`) |
| `SPARKLAB_UPLOAD_STORE_PASSWORD` | keystore password |
| `SPARKLAB_UPLOAD_KEY_ALIAS` | `upload` |
| `SPARKLAB_UPLOAD_KEY_PASSWORD` | key password |

With the secrets set, every CI run on `master` produces a signed
`sparklab-release-<run>` artifact (the `.aab` plus R8's `mapping.txt`). The
CI run number becomes the `versionCode`, so it always increases.

### Play Console: create the app

1. Create app → name **SparkLab: Chemistry Lab**, default language English (United States), **App**, **Free**.
2. Enrol in **Play App Signing** (default for new apps) and upload the first bundle to **Internal testing**.

### Play Console: App content (Policy → App content)

| Form | Answer | Source |
|---|---|---|
| Privacy policy | `https://<host>/privacy/policy` | decision above |
| Ads | **No, my app does not contain ads** | `compliance/posture.md` (verified) |
| App access | **All functionality is available without special access.** The grown-up dashboard asks the parent to create a local account on first use; no credentials are needed from us. | |
| Target audience | Ages **6–8, 9–12, 13–15** (made for 8–14; the advanced worlds are an extra for older players). This puts the app under the **Families Policy**. Not appealing to under-5s. Don't add 18+ unless the app is really marketed to adults too. | posture → Families checklist and *Advanced worlds* |
| Content rating (IARC) | Category *Education*; no violence, sexuality, language, gambling, user interaction, location sharing or purchases. **Read the alcohol/drugs questions closely** and answer them truthfully: the app has ethanol as a molecule to build, with no drinking. Aim: *Everyone* / PEGI 3. If the result is higher, see posture before publishing. | posture → *Advanced worlds* |
| Data safety | **No data collected, no data shared** (nothing leaves the device; no network permission). Deletion: in-app *Delete all data*. | posture → Data safety |
| Government / financial / health apps | No | |
| News app | No | |

### Store listing (Grow → Store presence → Main store listing)

Everything is in [`store/`](store/):

- Text: [`store/listing-en.md`](store/listing-en.md) (default) and [`store/listing-sr-Latn.md`](store/listing-sr-Latn.md) (add as a translation).
- App icon 512×512: `store/graphics/icon-512.png`.
- Feature graphic 1024×500: `store/graphics/feature-graphic.png`.
- Phone screenshots (1080×2160): `store/screenshots/phone/`.
- Category: **Education**; tags e.g. Science, Kids. Contact email: required, decided with the operator.

Regenerate graphics after a logo change with `python tools/generate_store_graphics.py`
(and the launcher icon with `python tools/generate_launcher_icons.py`).
Screenshots were taken from the release build on a 1080×2160 emulator display
(`adb shell wm size 1080x2160`, demo-mode status bar). Retake them when the UI
changes noticeably.

## 3. Every release

1. **Content and code are final on `master`**, and CI is green (web: typecheck, unit tests incl. the shared golden fixtures, production build; Android: JVM tests, lint, debug build, release bundle).
2. **Bump the version name** for user-visible releases: `sparklab.versionName` in `gradle.properties` (the code comes from CI's run number).
3. **Device checks** on an emulator or phone:
   - `./gradlew :feature-game:connectedDebugAndroidTest` (or run CI with *device tests* enabled);
   - install the **release** build (`./gradlew :app:assembleRelease -Psparklab.signReleaseWithDebugKey=true`) and smoke-test: Lab Hub, a mission start to finish (bond, Check, quiz, completion), View 3D, element details, Bohr zoom, sandbox save, notebook, badges, periodic table, settings, grown-up dashboard (sign-in, export), privacy notice. R8 bugs only show up in this build.
   - TalkBack on: explore the canvas, double-tap two atoms to bond, use the actions menu.
4. **Re-verify the privacy facts** in `compliance/posture.md` → *Verified technical facts* (no INTERNET permission, no new SDKs) and update the date.
5. **Upload** the CI artifact's `.aab` to **Internal testing** → install from Play on a real device → promote to **Closed testing** → **Production** (staged rollout, e.g. 20%).
6. Upload `mapping.txt` with the bundle (Play Console does it automatically for bundles built with R8; keep the CI artifact as a backup) so crash stack traces are readable.

## 4. Policy calendar

- **Target API level:** Play requires new apps and updates to target a recent API level, rising every August. The app targets **36** (`targetSdk` in `gradle/libs.versions.toml`); plan the move to 37 before Play's August 2027 deadline.
- **Families Policy:** re-read it before each major release; any new SDK must be Families self-certified (better: none).
- **US state age laws** (Texas and others): Google verifies ages and offers the Play Age Signals API, but doesn't require apps to use it. Whether a law puts duties on this app is a question for the advisor. Check [Google's page](https://support.google.com/googleplay/android-developer/answer/16569691) before each major release.
- **Data safety:** update the form whenever data handling changes (for example, if cloud sync or teacher mode ever arrive).
