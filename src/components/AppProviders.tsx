"use client";

import { usePathname } from "next/navigation";
import I18nProvider from "./I18nProvider";
import ProfileBootstrap from "./ProfileBootstrap";

// Pages that must be readable in the server's HTML, without JavaScript: app
// stores check the privacy notice automatically. They can't use translations
// or the current profile, because the providers below show a spinner until the
// browser has loaded both.
const STATIC_PAGES = ["/privacy/policy"];

export default function AppProviders({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  if (STATIC_PAGES.includes(pathname)) return <>{children}</>;

  return (
    <I18nProvider>
      <ProfileBootstrap>{children}</ProfileBootstrap>
    </I18nProvider>
  );
}
