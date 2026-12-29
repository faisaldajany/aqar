"use client";

import { useLang } from "./LangProvider";
import type { Lang } from "@/lib/i18n";

/** Hidaa mark: two messages, and the reply rising from them. */
export function LogoMark({ size = 28, inverted = false }: { size?: number; inverted?: boolean }) {
  const dot = inverted ? "#fff" : "var(--ink)";
  const reply = inverted ? "var(--t-bright)" : "var(--reply)";
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" aria-hidden="true" focusable="false">
      <circle cx="12" cy="44" r="8" fill={dot} />
      <circle cx="32" cy="44" r="8" fill={dot} />
      <circle cx="52" cy="24" r="9" fill={reply} />
    </svg>
  );
}

/** Mark + name, for headers: «حداء» in Arabic, "Hidaa" in English (the page's language unless {@code lang} says). */
export function Logo({ size = 28, inverted = false, lang }: { size?: number; inverted?: boolean; lang?: Lang }) {
  const page = useLang().lang;
  return (
    <span className={inverted ? "logo inverted" : "logo"} style={{ fontSize: size * 0.95 }}>
      <LogoMark size={size} inverted={inverted} />
      <span className="logo-word">{(lang ?? page) === "en" ? "Hidaa" : "حداء"}</span>
    </span>
  );
}
