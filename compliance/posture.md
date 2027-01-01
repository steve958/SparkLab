# SparkLab privacy & safety posture

> Working document for the engineering team. Not a substitute for a real legal review. Phase 3 of the [v2 roadmap](../../roadmap.v2.md) ships the technical surfaces this document specifies; an actual privacy/legal advisor signs off before any field pilot or marketing.

## Scope of this document

- **In scope:** behavior of the SparkLab client apps: the PWA at `app/`, and the native Android app at `android/` (see [Android app](#android-app-android) for what differs).
- **In scope:** local-only persistence (IndexedDB / localStorage). Cloud sync, teacher class-code mode, ad SDKs — all deferred and out of scope here.
- **Out of scope:** marketing surfaces, store listings, parent/teacher dashboards on a future server backend.

## Frameworks we design against

1. **U.S. COPPA** — Children's Online Privacy Protection Act. Applies to operators that knowingly collect personal information (PI) from children under 13. SparkLab's audience and content make it COPPA-relevant.
2. **UK Children's Code** (ICO Age-Appropriate Design Code) — high-privacy defaults, transparency, no nudge patterns.
3. **U.S. FERPA** — relevant only if SparkLab handles school-managed student data. Out of scope until teacher mode + cloud sync ships.
4. **WCAG 2.2 AA** — accessibility (separately tracked in [phase1-a11y-audit.md](../docs/phase1-a11y-audit.md)).

## Core posture

### Principles

1. **Local-first by default.** No data leaves the device unless a parent explicitly opts in to a feature that needs it (e.g. future cloud sync).
2. **No third-party advertising or analytics SDKs.** Ever, in this product, on child-facing surfaces. This is a hard rule, not a default.
3. **Pseudonymous child accounts.** Players pick a display name (free-form, but parent-warned not to use real names). No email, phone, or birth-date collected from children.
4. **Parent gate** for any settings/data action and for any future feature that crosses the local/cloud boundary.
5. **Plain-language disclosures.** The privacy notice is age-appropriate for kids and plain-English for parents. Both versions ship in-product.
6. **Explicit, granular consent** for any new data flow added in future phases (telemetry cloud sync, leaderboards, etc.). Defaults stay off.

### What we collect

| Item | Where stored | Why |
|---|---|---|
| Child display name | IndexedDB (local) | Required to render the "Welcome back, X" UI |
| Avatar color + accessory | IndexedDB | Customization |
| Age band (8–10 / 11–14 / 15+) | IndexedDB | Picks the right curriculum band and the suggested mission |
| Mission progress (stars, attempts, completion timestamps) | IndexedDB | Resumes play, surfaces next quest |
| Discoveries (notebook entries) | IndexedDB | Powers `/notebook` |
| Badges earned | IndexedDB | Powers `/badges` |
| Mastery check answers (correct counts only) | IndexedDB | Pre/post score gap |
| Parent email + password hash *(Phase 3 in progress)* | IndexedDB | Parent gate authentication |
| Telemetry events *(Phase 3 in progress)* | IndexedDB | Powers parent-dashboard analytics |

### What we do NOT collect

- Real names, birthdates, addresses, phone numbers (children).
- Free-text notes from children (avoids accidentally storing PI).
- Any identifier from third-party trackers, ad networks, or analytics SDKs.
- Anything from a child profile that crosses the local-device boundary.
- Voice recordings, photos, video.

### Telemetry (Phase 3)

All event types are predefined; no free-text fields. Events stored locally only. Schema:

| Event | Fields | Purpose |
|---|---|---|
| `mission_start` | `missionId`, `worldId`, `ageBand`, `timestamp` | Engagement / drop-off |
| `mission_complete` | `missionId`, `worldId`, `ageBand`, `stars`, `hintsUsed`, `attempts`, `durationMs` | Mastery + difficulty |
| `mission_abandon` (both apps; visits under 2 s ignored, `lastError` is an attempt-outcome enum) | `missionId`, `worldId`, `ageBand`, `attempts`, `lastError`, `durationMs` | Churn-point analysis |
| `hint_used` | `missionId`, `tier`, `outcome` | Hint effectiveness |
| `mastery_check` | `worldId`, `phase`, `correctCount`, `totalCount` | Pre/post lift |
| `sandbox_save` | `moleculeId` (or null), `atomCount` | Sandbox engagement |

Profile id is included internally to scope events; no derived identifiers outside the device.

### Retention

- **Profile data:** kept until the parent triggers Delete from the parent dashboard.
- **Telemetry events:** rolling 90-day window, oldest first. Parent can clear immediately at any time.
- **Saved scenes (autosave):** one per unfinished mission; restored when the child returns, deleted when the mission is completed.
- **Server-side:** none until cloud sync ships.

### Parent controls (Phase 3 surface)

The parent dashboard (formerly PIN-gated, now email/password-gated) exposes:

- **Profile list** — view and delete each child profile.
- **Per-profile data view** — progress, discoveries, badges, mastery results.
- **Telemetry view** — summary of recent events, retention setting.
- **Export all data** — JSON download, all tables for the parent's profiles.
- **Delete all data** — wipes IndexedDB completely; confirms with the parent's password.

### Child-facing privacy notice

A short, age-appropriate page accessible from the home/lab hub. Tone: "Here's what SparkLab knows about you." Highlights:

- We remember your name, your avatar, and which missions you've finished — only on your device.
- We don't show ads, ever.
- We don't share what you do with anyone outside this device unless a grown-up turns that on.
- A grown-up can delete everything any time.

### Parent-facing privacy notice

A more detailed page at `/dashboard/privacy` (linked from settings). Covers:

- What COPPA-relevant data we do and don't collect (per the table above).
- Where it's stored and how long.
- How to export and delete.
- How to contact the operator (placeholder until distribution decisions are made).
- Effective date and version.

## Decisions still pending external review

These need real legal/privacy advisor sign-off before pilot:

1. **Operator entity** (who owns the data legally; affects which jurisdiction's law applies).
2. **Distribution surface** (web only? PWA installable from app stores? COPPA "directed-to-children" determination depends on this).
3. **School / FERPA path** when teacher mode lands (vendor or "school official" framing).
4. **Cloud sync vendor** (Supabase / Firebase / self-hosted) and its sub-processor list.
5. **Final retention windows** for telemetry — 90 days is a defensible default; some advisors prefer 30 or 14.
6. **Children's notice copy** — should be reviewed by a learning designer for age-appropriate reading level.

## Implementation status

- ✅ No third-party trackers / ad SDKs (verified by manual audit + bundle inspection)
- ✅ Pseudonymous child profiles
- ✅ Local-first IndexedDB persistence
- ✅ Export-all-data + delete-all-data flows in dashboard
- ✅ A11y posture independently verified ([phase1-a11y-audit.md](../docs/phase1-a11y-audit.md))
- 🔄 Real parent gate (Phase 3 in progress)
- 🔄 Telemetry schema + local buffer (Phase 3 in progress)
- 🔄 Plain-language notices (Phase 3 in progress)
- ⏸ Cloud sync vendor decision
- ⏸ Teacher class-code mode
- ⏸ External legal review

---

## Android app (`android/`)

> Added 2026-12-05 for the native Kotlin app. Everything above still applies, because the Android app
> implements the same posture. This section records only what is Android-specific, how each claim was
> verified, and what Google Play additionally requires. It is not legal advice and needs the same
> external review as the rest of this document.

### What is the same as the web

- The same data items (table above), the same telemetry schema (five implemented event kinds), the same
  90-day rolling retention with a throttled prune, and the same parent controls.
- **Parent passwords:** PBKDF2-HMAC-SHA-256, 200 000 iterations, 16-byte salt, 256-bit output. The
  Android hash is byte-identical to the web's: `ParentAuthTest` checks it against a WebCrypto/Node vector
  with a non-ASCII password. Comparison is constant-time. The adult session is held in memory only and
  expires after 30 minutes.
- **Export:** the export file uses the web's JSON shape (same keys, field names and enum spellings).
  Parent accounts and telemetry are excluded, as on the web.
- **Delete all data** wipes every table, including parent accounts and telemetry, after re-entering the
  password. Deleting one profile cascades to all of that profile's rows.

### Where data lives on Android

| Item | Location | Notes |
|---|---|---|
| Profiles, progress, saves, settings, discoveries, badges, mastery results, parent accounts, telemetry | Room database `sparklab.db` in the app's private storage | Same nine stores as the web's IndexedDB (`android/data/.../SparkLabDatabase.kt`) |
| Selected player | Preferences DataStore `sparklab_session` (app-private) | Replaces the web's `localStorage` key |
| App language | Per-app locale (Android 13+ system setting; AppCompat's private store below 13) | App-wide, not per child, as on the web |
| Export file | Wherever the parent saves it, through the system "Save as" dialog | **Leaves the app sandbox by the parent's choice.** It contains children's display names and progress. |

Uninstalling the app, or clearing its storage in Android Settings, deletes all of the above (except an
exported file).

### Verified technical facts (re-check before each release)

| Claim | How to verify | Result (last checked 2026-12-06, release build 1.0.0) |
|---|---|---|
| No network access | The merged manifest has no `android.permission.INTERNET` (`app/build/intermediates/merged_manifest/.../AndroidManifest.xml`) | ✅ The only permission is `com.sparklab.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which AndroidX adds and which is private to the app |
| No third-party analytics, ads, crash or network SDKs | `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`, then search for firebase/analytics/crashlytics/gms/ads/okhttp/ktor | ✅ Only AndroidX, Kotlin/kotlinx, Dagger/Hilt, Okio (used by DataStore) and Guava's `listenablefuture` |
| No device identifiers, location or advertising ID | Search the source for `ANDROID_ID`, `Settings.Secure`, `AdvertisingId`, `TelephonyManager`, `LocationManager`, network classes | ✅ No matches |
| No cloud backup or device transfer of child data | `allowBackup="false"`, `fullBackupContent="false"`, and `data_extraction_rules.xml` excludes every domain | ✅ Pending the backup decision below |
| Child-facing screens have no external links, purchases or chat | Code review of the navigation graph | ✅ The only off-app action is the parent's export, which is behind the parent gate |

### Google Play requirements

**Target audience and content.** The target age groups must be declared. SparkLab's 8–14 range spans
Play's *6–8*, *9–12* and *13–15* groups. Including any group under 13 puts the app under Play's
**Families Policy**.

**Families Policy checklist**

| Requirement | Status |
|---|---|
| No ads, or only ads from Families-certified ad SDKs | ✅ No ads and no ad SDKs (verified above) |
| Only Families self-certified SDKs, if an SDK handles data | ✅ No third-party SDKs that handle user data |
| No transmission of device identifiers (Android ID, AAID, IMEI) from children | ✅ None accessed (verified above) |
| No precise location | ✅ Not requested |
| Content appropriate for children; no sharing or chat | ✅ No user-generated content shared, no chat (a permanent out-of-scope rule in the roadmap) |
| Neutral age screen for a mixed audience | ⏳ Confirm. See *Advanced worlds* below. Nothing in the app depends on age (no ads, no data sent, nothing locked), so there is nothing for a screen to protect. |
| Privacy policy **URL** on the store listing | ⏳ The web app now serves the full notice, including an "If you use the Android app" section, as static HTML at **`/privacy/policy`**. Once the web app is deployed, that URL is the one to give Play. Depends on the operator/hosting decision. |

**Advanced worlds (checked against the live policy pages on 2026-12-31).** Two extra-hard worlds were
added, open to everyone, including a mission that builds ethanol. Their descriptions speak of difficulty, not
age, so they don't suggest content unsuitable for children.

- *Ethanol is allowed.* The [Families Policy](https://support.google.com/googleplay/android-developer/answer/9893335) bans apps that "glamorize the use of alcohol, tobacco or controlled substances", and
  [Inappropriate Content](https://support.google.com/googleplay/android-developer/answer/9878810) bans "depicting or encouraging the use or sale of alcohol or tobacco to minors". The mission shows a structure
  and names hand sanitiser and fuel. **Rule for content: never mention drinking, drinks or being drunk.**
- *Everything a child can open must suit children.* The advanced worlds are open to all, so all their texts
  must stay suitable for the youngest players. They are today; difficulty is the only difference.
- *The rating is the open risk.* [PEGI](https://pegi.info/what-do-the-labels-mean) gives games that refer to or depict the **use** of illegal drugs, alcohol or
  tobacco PEGI 16 or 18. We have a molecule, not use, but no page says how a neutral mention is treated, and
  the questionnaire's wording was not seen. Fill it in early, on the internal test track. If ethanol raises the
  rating, replace that one mission rather than answer inaccurately.
- *Resolved 2027-01-01: ethanol stays.* The questionnaire was answered as *Game*, with "alcohol: references only, rarely"
  (Google counts [any text about alcohol](https://support.google.com/googleplay/android-developer/answer/528) as a reference) and "No" to everything else. Result: PEGI 3, USK all ages, ESRB Everyone,
  3+ in the rest of the world; 12+ in Saudi Arabia, 13+ in Indonesia, 15+ in South Korea and Taiwan. Redo it if content changes.
- *Store listing and declared audience must agree.* Google [may review and correct the declared audience](https://support.google.com/googleplay/android-developer/answer/9867159). Present
  the app as made for 8–14 with extra-hard missions, not as an app for students and adults.
- *Neutral age screen.* The Families Policy says mixed-audience apps "must include a neutral age screen to
  ensure children only see non-personalized ads"; the reason given is ads, which we don't have, but no page
  states an exemption. Ask Play support if older groups are ever added to the declaration.
- *US state age laws.* Google "doesn't mandate" its Age Signals API and leaves it to developers to decide
  whether the laws apply. Question for the legal review.

**All-ages positioning (decided 2027-01-01).** The owner wants the app presented for all ages, and plans
harder sections (e.g. quantum mechanics). The store text, graphics, world descriptions and web metadata now say
"all ages". This replaces the advice above to present it as made for 8–14. Still open, for the advisor or Play support:

- The **privacy notice** (web and Android) was rewritten on 2027-01-01: all ages with child-level protections for every
  player, Stefan Miljevic as the operator with a contact email, the grown-up account data, and the web host's visit logs.
  The "pending review" wording was removed from the notice itself, but **no legal review has happened yet**. Ask the
  reviewer about a postal address and GDPR rights wording too.
- The **target audience** declaration must match the listing. Children under 13 still play, so the Families Policy still applies.
- The **neutral age screen** is not needed while every player gets the child-level protections: the Play Console target
  audience form (read 2027-01-01) lets a mixed-audience app either make the whole app follow the family rules or add a screen.

**Data safety form (proposed answers, to be confirmed by the advisor)**

- *Does the app collect or share user data?* **No.** Play's definitions only count data transmitted off
  the device as "collected", and SparkLab cannot transmit (no network permission). Data processed only on
  the device, including the parent email and password hash, is not "collected" in this sense.
- *Is data encrypted in transit?* Not applicable (nothing is transmitted).
- *Can users request deletion?* In the app: the grown-up dashboard's **Delete all data**, plus per-profile
  delete. See the account-deletion question below.

**Content rating (IARC questionnaire).** No violence, no user-to-user interaction, no sharing of
location or personal information, no purchases, no gambling. The expected outcome is the lowest rating
band ("Everyone" / PEGI 3), to be confirmed when the questionnaire is filled in; ethanol is the one thing that could change it (see *Advanced worlds*).

**Optional: Teacher Approved.** Play's teacher-review programme for kids' apps fits the product. Apply
once the app is in production with a hosted privacy policy.

### Android-specific notice text

The in-app privacy notice is hand-written English on both platforms (the wording is the legal artifact).
The child view is identical to the web. The grown-up view is identical except three passages marked
`ANDROID` in `android/feature-parent/.../PrivacyScreen.kt`:

1. **Where it's stored:** app-private storage, no internet permission, backups off, uninstall or "clear storage" deletes data.
2. **Export:** the file is saved wherever the parent chooses.
3. **Changes:** new wording arrives with an app update.

All three need advisor review. (The notice used to promise that parents can "rename" a child
profile, which neither app supports; the claim was removed on both platforms on 2026-12-06.)

### Decisions pending (Android-specific)

1. **Decided 2027-01-01:** the operator is an individual (Stefan Miljevic, contact in the notice), the application id is `io.github.steve958.sparklab`, and the policy URL is `https://spark-lab-jade.vercel.app/privacy/policy`.
2. **Android backup:** keep backups off (current, most private), or allow encrypted device-to-device transfer so a child's progress survives a new phone. Needs a privacy call; the setting is in `data_extraction_rules.xml`.
3. **Play's account-deletion requirement:** apps that create accounts must offer in-app deletion (✅ Delete all data) and usually a web link for deletion requests. Confirm with the advisor whether the web-link part applies to a parent account that never leaves the device.
4. **Export warning:** should the export flow warn the parent that the file contains children's names and leaves the app? Currently only the notice mentions it.

### Implementation status (Android)

- ✅ No network permission, no third-party trackers or ad SDKs, no device identifiers
- ✅ Pseudonymous child profiles; local-only Room/DataStore persistence
- ✅ Parent account gate (byte-compatible with the web), 30-minute session, password-confirmed deletes
- ✅ Export (web JSON shape) and delete-all flows
- ✅ Telemetry with the same schema and 90-day retention; per-profile clear
- ✅ Child and grown-up privacy notice in the app (Android-adapted passages pending review)
- ✅ Backups and device transfer disabled
- ❌ Hosted privacy-policy URL (blocked on the operator decision)
- ⏸ Data safety form, content rating questionnaire and target-audience declaration (filled in at Play Console setup)
- ⏸ External legal review (shared with the web)
