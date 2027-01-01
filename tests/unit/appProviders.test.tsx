import { describe, expect, it, vi } from "vitest";
import { renderToString } from "react-dom/server";
import AppProviders from "@/components/AppProviders";
import PrivacyPolicyPage from "@/app/privacy/policy/page";

const path = vi.hoisted(() => ({ current: "/" }));
vi.mock("next/navigation", () => ({ usePathname: () => path.current }));

const serverHtml = (pathname: string) => {
  path.current = pathname;
  return renderToString(<AppProviders><PrivacyPolicyPage /></AppProviders>);
};

describe("AppProviders", () => {
  it("puts the privacy notice in the server HTML, so it reads without JavaScript", () => {
    expect(serverHtml("/privacy/policy")).toContain("What SparkLab is");
  });

  it("keeps the loading gate on app pages", () => {
    expect(serverHtml("/worlds")).not.toContain("What SparkLab is");
  });
});
