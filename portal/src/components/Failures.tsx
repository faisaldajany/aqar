"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { t } from "@/lib/i18n";

/**
 * Says so when an action failed and its page did not. A press that quietly does nothing looks like it worked: a viewing
 * thought cancelled, a chat thought taken over. Pages that show their own message are not affected.
 */
export function Failures() {
  const [message, setMessage] = useState("");
  useEffect(() => {
    const failed = (e: PromiseRejectionEvent) => {
      if (e.reason instanceof ApiError && e.reason.status !== 401) setMessage(e.reason.message);
    };
    window.addEventListener("unhandledrejection", failed);
    return () => window.removeEventListener("unhandledrejection", failed);
  }, []);
  useEffect(() => {
    if (!message) return;
    const one = setTimeout(() => setMessage(""), 10_000);
    return () => clearTimeout(one);
  }, [message]);
  if (!message) return null;
  return <div className="failure" role="alert"><span>{message}</span><button type="button" className="btn" onClick={() => setMessage("")}>{t("تم")}</button></div>;
}
