"use client";

import { useEffect, useState } from "react";
import { LANGUAGES } from "@/lang";
import { browserLang, t, type Lang } from "@/lib/i18n";
import { readNames, translateNames } from "@/lib/names";

/**
 * The language of something made for customers: the portal's to start with. {@code ready} turns true once the property names
 * are known in it, and {@code again} draws anew after one was corrected.
 */
export function useWrittenIn() {
  const [lang, setLang] = useState<Lang>(browserLang);
  const [ready, setReady] = useState(browserLang() === "ar" ? 1 : 0);
  useEffect(() => {
    let stale = false;
    setReady(lang === "ar" ? 1 : 0);
    if (lang !== "ar") {
      readNames(lang).then((missing) => translateNames(lang, missing)).catch(() => undefined).finally(() => { if (!stale) setReady(1); });
    }
    return () => { stale = true; };
  }, [lang]);
  return { lang, setLang, ready: ready > 0, version: ready, again: () => setReady((x) => x + 1) };
}

export function PickLang({ lang, onPick }: { lang: Lang; onPick: (l: Lang) => void }) {
  return (
    <div className="periods" role="group" aria-label={t("لغة الصور والصفحة")}>
      {(Object.keys(LANGUAGES) as Lang[]).map((l) => (
        <button key={l} type="button" lang={l} aria-pressed={l === lang} onClick={() => onPick(l)}>{LANGUAGES[l].name}</button>
      ))}
    </div>
  );
}
