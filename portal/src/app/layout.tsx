import type { Metadata } from "next";
import { cookies } from "next/headers";
import { LangProvider } from "@/components/LangProvider";
import { dirOf, LANG_COOKIE, parseLang } from "@/lib/i18n";
import { THEME } from "@/theme";
import "./font.css";
import "./theme.css";
import "./globals.css";

export const metadata: Metadata = {
  title: "حداء",
  description: "وكيل آلي على رقم واتساب مكتبك العقاري: يرد خلال ثوانٍ، ويعرض عقاراتك المرخّصة، ويحجز المعاينة.",
  metadataBase: new URL("https://hidaaco.com"),
  openGraph: { title: "حداء — وكيل لمكاتب العقار", locale: "ar_SA", type: "website" },
};

export default async function RootLayout({ children }: { children: React.ReactNode }) {
  // Arabic unless the visitor chose English (the cookie), so the first render has the right language and direction.
  const lang = parseLang((await cookies()).get(LANG_COOKIE)?.value);
  return (
    <html lang={lang} dir={dirOf(lang)} data-theme={THEME}>
      <body><LangProvider lang={lang}>{children}</LangProvider></body>
    </html>
  );
}
