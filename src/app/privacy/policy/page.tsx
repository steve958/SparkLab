import type { Metadata } from "next";
import PrivacyPolicy from "@/components/PrivacyPolicy";

// Static, server-rendered privacy notice: the URL to give the Play Store
// (and any other store or reviewer). Same text as /privacy → "For grown-ups".
export const metadata: Metadata = {
  title: "SparkLab privacy notice",
  description: "What SparkLab stores, where, for how long, and how parents control it.",
};

export default function PrivacyPolicyPage() {
  return (
    <main className="flex-1 px-3 sm:px-4 py-4 sm:py-6">
      <div className="w-full max-w-2xl mx-auto">
        <PrivacyPolicy />
      </div>
    </main>
  );
}
