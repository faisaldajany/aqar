/**
 * The language of a page. The sign-in and sign-up pages are in Arabic and English, by the visitor's choice, which lives in
 * a cookie so the server renders the right one from the first byte. The office portal and the rest are in Arabic only.
 */
export type Lang = "ar" | "en";

export const LANG_COOKIE = "hidaa_lang";

export function parseLang(v: string | null | undefined): Lang {
  return v === "en" ? "en" : "ar";
}

export const dirOf = (l: Lang): "ltr" | "rtl" => (l === "en" ? "ltr" : "rtl");

/** The pages written in both languages at one address. */
const BOTH = /^\/(login|signup|forgot|reset|verify-email|confirm-email|contact)(\/|$)/;

/** The language a page is shown in: the visitor's choice counts only where the page has both. */
export function pageLang(path: string, chosen: Lang): Lang {
  if (/^\/en(\/|$)/.test(path)) return "en";
  return BOTH.test(path) ? chosen : "ar";
}

/** Dates and numbers: Gregorian calendar, Latin digits, in either language. */
export const localeOf = (l: Lang) => (l === "en" ? "en-GB" : "ar-SA-u-ca-gregory-nu-latn");

/** The language of the page in the browser, for code outside React such as the API helper. */
export function browserLang(): Lang {
  if (typeof document === "undefined") return "ar";
  const m = document.cookie.match(new RegExp(`(?:^|; )${LANG_COOKIE}=([^;]*)`));
  return pageLang(window.location.pathname, parseLang(m?.[1]));
}

/** Remembers the language for a year. */
export function rememberLang(l: Lang) {
  document.cookie = `${LANG_COOKIE}=${l}; path=/; max-age=31536000; samesite=lax`;
}
