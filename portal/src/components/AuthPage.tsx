"use client";

import Link from "next/link";
import { ReactNode, useEffect } from "react";
import villa from "@/assets/villa.jpg";
import { stopDemo } from "@/lib/demo";
import { useLang } from "./LangProvider";
import { Logo } from "./Logo";
import { SiteFooter } from "./SiteFooter";

/**
 * Sign-in, sign-up and the other pages outside the portal: one wide card on the dark ground, with the page's form beside
 * a glimpse of Hidaa at work.
 */
export function AuthPage({ children, langs = true, home = "/" }: {
  children: ReactNode;
  /** Whether the page is in both languages. */
  langs?: boolean;
  home?: string;
}) {
  const { t, lang } = useLang();
  // Signing up or in from the demo: from here on it is the person's own office.
  useEffect(stopDemo, []);
  return (
    <div className="auth">
      <header className="authtop">
        <Link href={lang !== "ar" && home === "/" ? "/en" : home} aria-label={t("حداء، الصفحة الرئيسية")}><Logo size={28} inverted /></Link>
      </header>
      <div className="authcard">
        <main className="authbody">{children}</main>
        <div className="authview" aria-hidden="true" style={{ backgroundImage: `url(${villa.src})` }}>
          <p className="them">{t("عندكم فيلا بالنرجس حدود 2 مليون؟")}</p>
          <p className="us">{t("عندنا فيلا 5 غرف بـ 1,950,000 ريال. أحجز لك معاينة بكرة 4:30 العصر؟")}</p>
        </div>
      </div>
      <SiteFooter lang={langs ? lang : "ar"} other={langs ? "here" : undefined} />
    </div>
  );
}
