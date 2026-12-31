"use client";

import { usePathname } from "next/navigation";
import { createContext, useCallback, useContext } from "react";
import { dirOf, localeOf, pageLang, rememberLang, type Lang } from "@/lib/i18n";

const LangContext = createContext<Lang>("ar");

/** Gives every page its language and direction. {@code chosen} is the visitor's language cookie, read in the root layout. */
export function LangProvider({ chosen, children }: { chosen: Lang; children: React.ReactNode }) {
  const lang = pageLang(usePathname(), chosen);
  return (
    <LangContext.Provider value={lang}>
      <div lang={lang} dir={dirOf(lang)} style={{ display: "contents" }}>{children}</div>
    </LangContext.Provider>
  );
}

/**
 * The page's language. {@code t(ar, en)} picks the text for it, keeping both versions next to each other in the code;
 * it works for strings and for JSX.
 */
export function useLang() {
  const lang = useContext(LangContext);
  const t = useCallback(<T,>(ar: T, en: T): T => (lang === "en" ? en : ar), [lang]);
  return { lang, en: lang === "en", t, dir: dirOf(lang), locale: localeOf(lang) };
}

/** Switches the language and reloads, so the whole page (and its direction) changes. */
export function switchLang(to: Lang) {
  rememberLang(to);
  window.location.reload();
}
