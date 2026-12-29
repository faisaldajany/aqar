"use client";

import { createContext, useCallback, useContext } from "react";
import { dirOf, localeOf, rememberLang, type Lang } from "@/lib/i18n";

const LangContext = createContext<Lang>("ar");

/** Set once in the root layout from the language cookie. */
export function LangProvider({ lang, children }: { lang: Lang; children: React.ReactNode }) {
  return <LangContext.Provider value={lang}>{children}</LangContext.Provider>;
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
