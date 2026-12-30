"use client";

import { useEffect } from "react";

/** Counts the visit once per tab, so a refresh or a link preview is not a visitor. {@code page} is its public address: "p/…" or "m/…". */
export function Viewed({ page }: { page: string }) {
  useEffect(() => {
    const key = `seen-${page}`;
    try {
      if (sessionStorage.getItem(key)) return;
      sessionStorage.setItem(key, "1");
    } catch { /* counted again on reload; the server limits repeats */ }
    void fetch(`/api/public/${page}/view${new URLSearchParams(location.search).get("from") === "sign" ? "?from=sign" : ""}`, { method: "POST", keepalive: true }).catch(() => undefined);
  }, [page]);
  return null;
}
