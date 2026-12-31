"use client";

import { usePathname } from "next/navigation";
import { createContext, useContext, useMemo, type ReactNode } from "react";
import { Guard } from "./Guard";
import { dirOf, localeOf, pageLang, rememberLang, translate, txIn, type Lang } from "@/lib/i18n";

const LangContext = createContext<Lang>("ar");

/** Gives every page its language and direction. {@code chosen} is the visitor's language cookie, read in the root layout. */
export function LangProvider({ chosen, children }: { chosen: Lang; children: React.ReactNode }) {
  const path = usePathname();
  const lang = pageLang(path, chosen);
  return (
    <LangContext.Provider value={lang}>
      <div lang={lang} dir={dirOf(lang)} style={{ display: "contents" }}><Guard path={path ?? ""} full>{children}</Guard></div>
    </LangContext.Provider>
  );
}

/** The page's language, its direction, and {@code t} and {@code tx} for it; see lib/i18n.ts. */
export function useLang() {
  const lang = useContext(LangContext);
  return useMemo(() => ({ lang, t: translate(lang), tx: (key: string, ...values: ReactNode[]) => txIn(lang, key, ...values), dir: dirOf(lang), locale: localeOf(lang) }), [lang]);
}

/** Switches the language and reloads, so the whole page (and its direction) changes. */
export function switchLang(to: Lang) {
  rememberLang(to);
  window.location.reload();
}
