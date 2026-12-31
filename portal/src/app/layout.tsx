import type { Metadata } from "next";
import { cookies } from "next/headers";
import { LangProvider } from "@/components/LangProvider";
import { dirOf, LANG_COOKIE, parseLang } from "@/lib/i18n";
import { SITE } from "@/lib/seo";
import { COLOURS } from "@/theme";
import "./font.css";
import "./theme.css";
import "./globals.css";

export const metadata: Metadata = {
  title: "حداء",
  description: "وكيل آلي على رقم واتساب مكتبك العقاري: يرد خلال ثوان، ويعرض عقاراتك المرخصة، ويحجز المعاينة.",
  metadataBase: new URL(SITE),
  openGraph: { title: "حداء — وكيل لمكاتب العقار", locale: "ar_SA", type: "website" },
};

/** src/theme.ts for the style sheets; theme.css mixes the other shades. */
const colours = { "--t-dark": COLOURS.dark, "--t-accent": COLOURS.accent, "--t-bright": COLOURS.bright, "--t-paper": COLOURS.paper } as React.CSSProperties;

export default async function RootLayout({ children }: { children: React.ReactNode }) {
  // Arabic unless the visitor chose English (the cookie), so the first render has the right language and direction.
  const lang = parseLang((await cookies()).get(LANG_COOKIE)?.value);
  return (
    <html lang={lang} dir={dirOf(lang)} data-opening={COLOURS.opening} style={colours}>
      <body><LangProvider lang={lang}>{children}</LangProvider></body>
    </html>
  );
}
