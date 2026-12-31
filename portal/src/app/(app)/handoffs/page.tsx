"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, useRef } from "react";
import { usePoll } from "@/lib/usePoll";
import { api, timeAr, type Handoff } from "@/lib/api";
import { Few } from "@/components/Few";
import { t } from "@/lib/i18n";

const TABS = [["OPEN", t("جديدة")], ["CLAIMED", t("مع مسوق")], ["CLOSED", t("مغلقة")]] as const;

/** Every customer the agent handed over, with the 3-line summary the marketer got on WhatsApp. */
export default function HandoffsPage() {
  const [tab, setTab] = useState<(typeof TABS)[number][0]>("OPEN");
  const [list, setList] = useState<Handoff[]>([]);
  const [error, setError] = useState("");

  const shown = useRef(tab); // an answer for a tab no longer open came too late
  const load = useCallback(() => api<Handoff[]>(`/handoffs?status=${tab}`).then((l) => { if (shown.current === tab) setList(l); }).catch(() => setError(t("تعذر التحميل"))), [tab]);
  useEffect(() => { shown.current = tab; void load(); }, [load, tab]);
  usePoll(load, 20000);

  async function act(h: Handoff, action: "claim" | "close") {
    await api(`/handoffs/${h.id}/${action}`, { method: "POST" });
    void load();
  }

  return (
    <>
      <h1>{t("التحويلات للمسوقين")}</h1>
      <div className="row" role="tablist">
        {TABS.map(([k, label]) => (
          <button key={k} role="tab" aria-selected={tab === k} className={`btn${tab === k ? " primary" : ""}`} onClick={() => setTab(k)}>{label}</button>
        ))}
      </div>
      {error && <p className="err">{error}</p>}
      <div className="card">
        {list.length === 0 ? <p className="muted small">{t("لا شيء هنا")}</p> : <Few key={tab} kind="list">{list.map((h) => (
          <div key={h.id} className="row" style={{ justifyContent: "space-between", alignItems: "flex-start", borderBottom: "1px solid var(--line)", padding: "10px 0" }}>
            <div style={{ minWidth: 0 }}>
              <b>{h.customer}</b> <span className="small muted">· {timeAr(h.createdAt)}{h.marketer ? ` · ${h.marketer}` : ""}</span>
              <div className="small" style={{ whiteSpace: "pre-wrap", marginTop: 4 }}>{h.summary}</div>
            </div>
            <span className="row">
              <Link className="btn" href={`/inbox?c=${h.conversationId}`}>{t("المحادثة")}</Link>
              {h.status === "OPEN" && <button className="btn" onClick={() => act(h, "claim")}>{t("استلمها مسوق")}</button>}
              {h.status !== "CLOSED" && <button className="btn" onClick={() => act(h, "close")}>{t("أغلق")}</button>}
            </span>
          </div>
        ))}</Few>}
      </div>
    </>
  );
}
