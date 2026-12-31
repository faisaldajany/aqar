"use client";

import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import { ApiError, LOADING } from "@/lib/api";
import { t } from "@/lib/i18n";

/**
 * Says so when something failed and its page did not. A press that quietly does nothing looks like it worked: a viewing
 * thought cancelled, a chat thought taken over. A part that did not load looks empty: an office with no customers.
 */
export function Failures() {
  const path = usePathname();
  const [message, setMessage] = useState("");
  const [missing, setMissing] = useState<string[]>([]);
  useEffect(() => {
    const failed = (e: PromiseRejectionEvent) => {
      if (e.reason instanceof ApiError && e.reason.status !== 401) setMessage(e.reason.message);
    };
    const loading = (e: Event) => {
      const { path: what, ok } = (e as CustomEvent<{ path: string; ok: boolean }>).detail;
      setMissing((all) => (all.includes(what) === !ok ? all : ok ? all.filter((x) => x !== what) : [...all, what]));
    };
    window.addEventListener("unhandledrejection", failed);
    window.addEventListener(LOADING, loading);
    return () => { window.removeEventListener("unhandledrejection", failed); window.removeEventListener(LOADING, loading); };
  }, []);
  useEffect(() => setMissing([]), [path]);
  useEffect(() => {
    if (!message) return;
    const one = setTimeout(() => setMessage(""), 10_000);
    return () => clearTimeout(one);
  }, [message]);
  if (message) return <div className="failure" role="alert"><span>{message}</span><button type="button" className="btn" onClick={() => setMessage("")}>{t("تم")}</button></div>;
  if (missing.length > 0) return <div className="failure" role="alert"><span>{t("جزء من الصفحة ما تحمل")}</span><button type="button" className="btn" onClick={() => location.reload()}>{t("حدث الصفحة")}</button></div>;
  return null;
}
