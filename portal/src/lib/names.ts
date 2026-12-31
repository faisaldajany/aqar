import { LANGUAGES } from "@/lang";
import { api } from "./api";
import { browserLang, t, type Lang } from "./i18n";

/** What the office wrote about its properties, in the other languages: names, districts, descriptions, and its own name. */
type Known = { words: Record<string, string>; missing: number };
const known: Partial<Record<Lang, Record<string, string>>> = {};

/** One of those texts in a language; as the office wrote it where there is no other. The office's words come before ours. */
export function nameIn(lang: Lang, text: string): string {
  if (lang === "ar" || !text) return text;
  const key = text.trim(), ours: Record<string, string> = LANGUAGES[lang].data;
  return known[lang]?.[key] ?? ours[key] ?? text;
}

/** The same in the page's language. */
export const named = (text: string | null | undefined) => nameIn(browserLang(), text ?? "");

/** Several of them in one text, as «النرجس، الملقا». */
export const namedList = (list: string) => list.split(/[,،]\s*/).map(named).join(t("، "));

/** Reads what is known already. Returns how many are still in Arabic. */
export async function readNames(lang: Lang): Promise<number> {
  if (lang === "ar") return 0;
  return keep(lang, await api<Known>(`/names/${lang}`));
}

/** Has the rest translated, a few at a time, until none is left or no more come. */
export async function translateNames(lang: Lang, missing: number): Promise<void> {
  for (let left = missing; left > 0;) {
    const now = keep(lang, await api<Known>(`/names/${lang}`, { method: "POST" }));
    if (now >= left) return;
    left = now;
  }
}

/** The office's own words for one of its texts. */
export async function correctName(lang: Lang, source: string, words: string): Promise<void> {
  keep(lang, await api<Known>(`/names/${lang}`, { method: "PUT", json: { source, words } }));
}

function keep(lang: Lang, k: Known): number {
  known[lang] = k.words;
  return k.missing;
}
