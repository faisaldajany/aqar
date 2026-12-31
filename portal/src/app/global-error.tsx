"use client";

import { LangProvider } from "@/components/LangProvider";
import { PageError } from "@/components/PageError";
import { browserLang } from "@/lib/i18n";
import { COLOURS } from "@/theme";
import "./font.css";
import "./theme.css";
import "./globals.css";

/** When the root layout itself broke; this stands in for it. */
export default function GlobalError({ error }: { error: Error }) {
  const colours = { "--t-dark": COLOURS.dark, "--t-accent": COLOURS.accent, "--t-bright": COLOURS.bright, "--t-paper": COLOURS.paper } as React.CSSProperties;
  return (
    <html lang="ar" dir="rtl" style={colours}>
      <body><LangProvider chosen={browserLang()}><main className="auth"><PageError error={error} /></main></LangProvider></body>
    </html>
  );
}
