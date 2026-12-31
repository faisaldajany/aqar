import { ar } from "./ar";
import { en } from "./en";

/** One language: how it is called, how it is laid out, and its words. */
export type Language = {
  /** Its name in itself, on the button that switches to it. */
  name: string;
  dir: "rtl" | "ltr";
  /** For dates and times: the Gregorian calendar and Latin digits, whichever the language. */
  locale: string;
  /** The page's texts, keyed by the Arabic written in the code. {0} and {1} are what the code fills in. */
  words: Record<string, string>;
  /** Names kept in Arabic that a page shows as they are, such as the type of a property. */
  data: Record<string, string>;
  /** The same as words, for what the server sends: alerts and refusals. */
  server: Record<string, string>;
};

/**
 * The languages of the portal. To add one: copy en.ts, translate its right-hand side, and add it here. The switch in the
 * footer, the direction and the dates follow. `npm run words` lists anything a language is missing.
 */
export const LANGUAGES = { ar, en } satisfies Record<string, Language>;
