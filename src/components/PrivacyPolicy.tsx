import { ShieldCheck } from "lucide-react";

// The full (grown-up) privacy notice. Shared by the /privacy page's
// "For grown-ups" view and the static /privacy/policy page, which is the
// URL to give app stores (it renders the whole notice without JavaScript).
//
// Hand-written on purpose (not i18n): the wording is the legally
// meaningful artifact, pending external review per compliance/posture.md.
// The Android app shows the same notice in its PrivacyScreen.kt; keep the
// two in step.

export default function PrivacyPolicy() {
  return (
    <article className="max-w-none [&_h2]:text-lg [&_h2]:font-bold [&_h2]:text-foreground [&_h2]:mt-6 [&_h2]:mb-2 [&_p]:text-sm [&_p]:sm:text-base [&_p]:text-slate-700 [&_p]:leading-relaxed [&_p]:mb-3 [&_ul]:list-disc [&_ul]:pl-6 [&_ul]:text-sm [&_ul]:sm:text-base [&_ul]:text-slate-700 [&_ul]:space-y-1.5 [&_ul]:mb-4 [&_li]:leading-relaxed [&_strong]:text-foreground">
      <div className="flex items-center gap-3 mb-2">
        <ShieldCheck className="w-7 h-7 text-primary" />
        <h1 className="text-2xl sm:text-3xl font-extrabold m-0">
          Privacy notice
        </h1>
      </div>
      <p className="text-sm text-slate-500 mt-1">
        Working version — pending external legal review. Last updated 2026-12-06.
      </p>

      <h2 className="mt-6">What SparkLab is</h2>
      <p>
        SparkLab is an interactive chemistry learning game intended for
        children ages 8–14. We treat it as a service directed to children
        and design accordingly under U.S. COPPA and the UK Children&apos;s
        Code.
      </p>

      <h2 className="mt-6">What we collect from a child</h2>
      <ul>
        <li>
          <strong>Display name</strong> (free-form text the child enters at
          profile creation). Stored locally only. We recommend not entering
          a real name.
        </li>
        <li><strong>Avatar customization</strong> (color + accessory choice).</li>
        <li><strong>Age band</strong> (8–10 or 11–14) to select the right curriculum.</li>
        <li><strong>Mission progress</strong> — stars, attempt counts, completion timestamps, hint usage, mastery quiz answers.</li>
        <li><strong>Discoveries</strong> — labels of molecules and atoms the child has built.</li>
        <li><strong>Telemetry events</strong> — predefined event types (mission start/complete, leaving a mission unfinished, hint use, mastery checks). No free-text. Stored locally only.</li>
      </ul>

      <h2 className="mt-6">What we do not collect</h2>
      <ul>
        <li>Real names, birthdates, addresses, phone numbers, photos, or voice from a child.</li>
        <li>Any identifier from third-party advertising or analytics SDKs — we don&apos;t use any.</li>
        <li>Anything from a child profile that crosses the local-device boundary. There is no cloud sync in this version.</li>
      </ul>

      <h2 className="mt-6">Where it&apos;s stored</h2>
      <p>
        On the child&apos;s device, in IndexedDB and localStorage. Clearing
        the browser&apos;s site data also clears SparkLab data. The
        <em> Delete all data </em> button in the parent dashboard removes
        everything immediately.
      </p>

      <h2 className="mt-6">How long we keep it</h2>
      <ul>
        <li><strong>Profile + progress data:</strong> until you delete it.</li>
        <li><strong>Telemetry events:</strong> rolling 90-day window. Oldest events are dropped automatically. You can clear immediately.</li>
        <li><strong>Saved scenes (autosave):</strong> one per unfinished mission, restored when the child returns and deleted when the mission is completed.</li>
      </ul>

      <h2 className="mt-6">Parent controls</h2>
      <ul>
        <li>The parent dashboard requires email + password to enter (replaces the previous PIN).</li>
        <li>You can view or delete any child profile.</li>
        <li>You can export all data as a JSON file.</li>
        <li>You can delete all data (irreversibly) with a password challenge.</li>
      </ul>

      <h2 className="mt-6">No advertising or behavioral tracking</h2>
      <p>
        SparkLab does not show ads, run advertising SDKs, or share data
        with advertising networks. This is a hard rule in the codebase, not
        a default that could change silently.
      </p>

      <h2 id="android" className="mt-6">If you use the Android app</h2>
      <p>
        The Android app collects and keeps exactly the information listed
        above, on the device only. These points differ from the web version:
      </p>
      <ul>
        <li>
          <strong>Where it&apos;s stored:</strong> in SparkLab&apos;s private
          app storage, which other apps cannot read. The app does not request
          internet access, and Android cloud backup and device-to-device
          transfer of SparkLab data are turned off. Uninstalling SparkLab, or
          clearing its storage in Android Settings, also clears SparkLab data.
        </li>
        <li>
          <strong>Export:</strong> the JSON file is saved wherever you choose
          in Android&apos;s &ldquo;Save as&rdquo; dialog. It contains your
          children&apos;s display names and progress, so keep it private.
        </li>
        <li>
          <strong>Changes:</strong> new wording arrives with an app update.
        </li>
      </ul>

      <h2 className="mt-6">Pending external review</h2>
      <p>
        This document and the related controls are a working baseline.
        Items pending an external privacy/legal advisor sign-off:
        operator entity and contact information, final retention windows,
        the precise child-facing copy reading level, and any future cloud
        sync or teacher-mode features. Until that review concludes, the
        local-only architecture above is the practical privacy guarantee.
      </p>

      <h2 className="mt-6">Changes</h2>
      <p>
        When we change this notice, we update the date at the top and bump
        the version. There&apos;s no remote update mechanism — you&apos;ll
        see new wording the next time the app loads.
      </p>
    </article>
  );
}
