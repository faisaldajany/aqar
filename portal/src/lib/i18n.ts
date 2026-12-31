import { createElement, Fragment, type ReactNode } from "react";
import { LANGUAGES, type Language } from "@/lang";

/** A language the portal is in; the languages and their words are in src/lang. The choice lives in a cookie. */
export type Lang = keyof typeof LANGUAGES;

/** The website is written page by page in these two. */
export type SiteLang = "ar" | "en";

export const LANG_COOKIE = "hidaa_lang";

export const parseLang = (v: string | null | undefined): Lang => (v && Object.hasOwn(LANGUAGES, v) ? v as Lang : "ar");
export const dirOf = (l: Lang) => LANGUAGES[l].dir;
export const localeOf = (l: Lang) => LANGUAGES[l].locale;

/** Pages in one language: the website's (its English pages are under /en), those customers open, and our own consoles. */
const ARABIC = /^\/($|(privacy|terms|refund|receipt|ops|partner|m|p|l|o)(\/|$))/;

/** The language a page is shown in: the visitor's choice counts only where the page has it. */
export function pageLang(path: string, chosen: Lang): Lang {
  return /^\/en(\/|$)/.test(path) ? "en" : ARABIC.test(path) ? "ar" : chosen;
}

/** The language of the page in the browser. On the server it is Arabic; what is drawn there takes its language from useLang. */
export function browserLang(): Lang {
  if (typeof document === "undefined") return "ar";
  const m = document.cookie.match(new RegExp(`(?:^|; )${LANG_COOKIE}=([^;]*)`));
  return pageLang(window.location.pathname, parseLang(m?.[1]));
}

/** How the page writes dates and times. */
export const locale = () => localeOf(browserLang());

/** Remembers the language for a year. */
export function rememberLang(l: Lang) {
  document.cookie = `${LANG_COOKIE}=${l}; path=/; max-age=31536000; samesite=lax`;
}

type Text = string | TemplateStringsArray;
export type Translate = (text: Text, ...values: unknown[]) => string;

const keyOf = (text: Text) => (typeof text === "string" ? text : text.reduce((all, part, i) => `${all}{${i - 1}}${part}`));

/** The words of {@code key} in a language, or the Arabic itself where they are missing. Spaces around it are kept. */
function wordsFor(lang: Lang, key: string): string {
  const inner = key.trim();
  const { words: texts, data }: Language = LANGUAGES[lang];
  const words = texts[inner] ?? data[inner];
  return words === undefined ? key : key.replace(inner, () => words);
}

/** Nothing for a value that is not there; an Arabic name in a left-to-right sentence keeps its own direction. */
const shown = (v: unknown, ltr: boolean) => (v == null || v === false ? "" : ltr && /[\u0600-\u06FF]/.test(String(v)) ? `\u2068${v}\u2069` : String(v));
const fill = (lang: Lang, words: string, values: unknown[]) =>
  words.replace(/\{(\d)\}/g, (all, i) => (Number(i) < values.length ? shown(values[Number(i)], dirOf(lang) === "ltr") : all));

/** {@code t("حفظ")} and {@code t`باقي ${n} يوم`} in one given language. */
export const translate = (lang: Lang): Translate => (text, ...values) => fill(lang, wordsFor(lang, keyOf(text)), values);

/** For what customers read (a post, a saved ad), whatever language the office works in. */
export const inArabic = translate("ar");

/** The same in the page's language. For what is drawn in the browser; a page the server draws uses useLang().t. */
export const t: Translate = (text, ...values) => translate(browserLang())(text, ...values);

/** A sentence with elements inside it: {@code tx("تكلم {0} من {1}", <b>…</b>, x)}. */
export function txIn(lang: Lang, key: string, ...values: ReactNode[]): ReactNode {
  const parts = wordsFor(lang, key).split(/\{(\d)\}/).map((part, i) => (i % 2 ? values[Number(part)] : part));
  return createElement(Fragment, null, ...parts);
}
export const tx = (key: string, ...values: ReactNode[]) => txIn(browserLang(), key, ...values);

let patterns: { lang: Lang; list: [RegExp, string][] } | null = null;

/**
 * What the server said, in the page's language. Sentences with a name or number in them are matched around it;
 * {@code naming} puts the property names among them in that language too.
 */
export function said(text: string, naming: (name: string) => string = (name) => name): string {
  const lang = browserLang(), known: Record<string, string> = LANGUAGES[lang].server, plain = text.replace(/[\u064B-\u0652\u2068\u2069]/g, "").trim().replace(/\.$/, "");
  if (lang === "ar" || !plain) return text;
  if (known[plain]) return known[plain];
  if (patterns?.lang !== lang) {
    patterns = { lang, list: Object.entries(known).filter(([k]) => k.includes("{0}")).sort(([a], [b]) => b.length - a.length)
      .map(([k, v]) => [new RegExp(`^${k.replace(/[.*+?^$()|[\]\\]/g, "\\$&").replace(/\{\d\}/g, "(.*?)")}$`, "s"), v]) };
  }
  for (const [pattern, words] of patterns.list) {
    const m = plain.match(pattern);
    if (m) return fill(lang, words, m.slice(1).map((v) => known[v] ?? naming(v).replace(/^([\d.,]+) ريال$/, (_, sar) => t`${sar} ريال`)));
  }
  return text;
}
