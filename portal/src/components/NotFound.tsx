"use client";

import Link from "next/link";
import { useLang } from "./LangProvider";

/** A link that leads nowhere. */
export function NotFound() {
  const { t, lang } = useLang();
  return (
    <main className="auth">
      <div className="card pageerror">
        <h1>{t("الصفحة غير موجودة")}</h1>
        <Link className="btn primary" href={lang === "ar" ? "/" : "/en"}>{t("الرئيسية")}</Link>
      </div>
    </main>
  );
}
