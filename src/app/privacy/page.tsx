"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { goBackOr } from "@/lib/navigation";
import PrivacyPolicy from "@/components/PrivacyPolicy";
import { ArrowLeft, ShieldCheck, User, Sparkles } from "lucide-react";

// Privacy notice — two views on one route. Default is the kid view
// (short, age-appropriate). A "For grown-ups" toggle flips to the
// parent view with the detailed disclosures.
//
// Both views are intentionally hand-written (not loaded from i18n)
// because the wording is the legally meaningful artifact. When the
// privacy advisor signs off in Phase 3+, those exact strings replace
// what's here. Strings are NOT placeholders — they're the current best
// description of actual data handling, but external review is pending
// per [compliance/posture.md](../../compliance/posture.md).

type View = "kid" | "parent";

export default function PrivacyPage() {
  const router = useRouter();
  const [view, setView] = useState<View>("kid");

  return (
    <main className="flex-1 px-3 sm:px-4 py-4 sm:py-6 overflow-y-auto">
      <div className="w-full max-w-2xl mx-auto">
        <button
          onClick={() => goBackOr(router, "/")}
          className="flex items-center gap-2 text-slate-500 hover:text-foreground mb-4 sm:mb-6 touch-target"
        >
          <ArrowLeft className="w-5 h-5" />
          Back
        </button>

        {/* View toggle */}
        <div className="flex items-center gap-2 mb-6 p-1 rounded-xl bg-slate-100 w-fit">
          <button
            onClick={() => setView("kid")}
            aria-pressed={view === "kid"}
            className={`flex items-center gap-2 px-3 py-2 rounded-lg text-sm font-semibold transition-colors ${
              view === "kid" ? "bg-white text-foreground shadow-sm" : "text-slate-600"
            }`}
          >
            <Sparkles className="w-4 h-4" />
            For kids
          </button>
          <button
            onClick={() => setView("parent")}
            aria-pressed={view === "parent"}
            className={`flex items-center gap-2 px-3 py-2 rounded-lg text-sm font-semibold transition-colors ${
              view === "parent" ? "bg-white text-foreground shadow-sm" : "text-slate-600"
            }`}
          >
            <User className="w-4 h-4" />
            For grown-ups
          </button>
        </div>

        {view === "kid" ? <KidView /> : <PrivacyPolicy />}
      </div>
    </main>
  );
}

function KidView() {
  return (
    <article className="max-w-none [&_h2]:text-lg [&_h2]:font-bold [&_h2]:text-foreground [&_h2]:mt-6 [&_h2]:mb-2 [&_p]:text-sm [&_p]:sm:text-base [&_p]:text-slate-700 [&_p]:leading-relaxed [&_p]:mb-3 [&_ul]:list-disc [&_ul]:pl-6 [&_ul]:text-sm [&_ul]:sm:text-base [&_ul]:text-slate-700 [&_ul]:space-y-1.5 [&_ul]:mb-4 [&_li]:leading-relaxed [&_strong]:text-foreground">
      <div className="flex items-center gap-3 mb-2">
        <ShieldCheck className="w-7 h-7 text-primary" />
        <h1 className="text-2xl sm:text-3xl font-extrabold m-0">
          What SparkLab knows about you
        </h1>
      </div>
      <p className="text-base sm:text-lg text-slate-700 mt-4 leading-relaxed">
        Hi! Here&apos;s the deal — SparkLab only remembers things that help
        you keep playing. Nothing fancy.
      </p>

      <ul className="list-none p-0 mt-6 space-y-3">
        <KidPoint
          title="Your name and your lab badge"
          body="The name you typed in and the color and accessory you picked. Just so we can say hi when you come back."
        />
        <KidPoint
          title="Which missions you finished"
          body="So you don't have to start over every time."
        />
        <KidPoint
          title="What you discovered"
          body="Every molecule you build shows up in your notebook."
        />
        <KidPoint
          title="That's it. Really."
          body="No ads. No tracking. We never share what you do."
        />
      </ul>

      <p className="mt-8 p-4 rounded-xl bg-sky-50 border border-sky-200 text-sm text-sky-900">
        <strong>A grown-up can delete everything any time.</strong> If you
        want to wipe your stuff and start fresh, ask a parent — they have
        a button for that.
      </p>
    </article>
  );
}

function KidPoint({ title, body }: { title: string; body: string }) {
  return (
    <li className="flex gap-3 items-start p-3 rounded-xl border border-slate-200 bg-white list-none">
      <Sparkles className="w-5 h-5 text-primary shrink-0 mt-0.5" />
      <div>
        <p className="font-bold text-foreground m-0">{title}</p>
        <p className="text-sm text-slate-700 mt-0.5 m-0">{body}</p>
      </div>
    </li>
  );
}
