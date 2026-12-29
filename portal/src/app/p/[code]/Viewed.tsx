"use client";

import { useEffect } from "react";

/** Counts the visit once per tab, so a refresh or a link preview is not a visitor. */
export function Viewed({ code }: { code: string }) {
  useEffect(() => {
    const key = `seen-${code}`;
    try {
      if (sessionStorage.getItem(key)) return;
      sessionStorage.setItem(key, "1");
    } catch { /* counted again on reload; the server limits repeats */ }
    void fetch(`/api/public/p/${code}/view${new URLSearchParams(location.search).get("from") === "sign" ? "?from=sign" : ""}`, { method: "POST", keepalive: true }).catch(() => undefined);
  }, [code]);
  return null;
}
