"use client";

import { FormEvent, useEffect, useState } from "react";
import { api, ApiError, type DailyReportRow, type OfficeSettings } from "@/lib/api";
import { AfterDeal } from "./AfterDeal";
import { Installments } from "./Installments";
import { Status, type Tone } from "@/components/Status";
import { t } from "@/lib/i18n";

const FAL: Record<OfficeSettings["falStatus"], [string, Tone]> = {
  PENDING_REVIEW: [t("قيد التحقق"), "warn"], VERIFIED: [t("موثقة"), "ok"], REJECTED: [t("لم نتمكن من التحقق"), "bad"],
};

export default function SettingsPage() {
  const [s, setS] = useState<OfficeSettings | null>(null);
  const [reports, setReports] = useState<DailyReportRow[]>([]);
  const [today, setToday] = useState("");
  const [recap, setRecap] = useState<boolean | null>(null);
  const [msg, setMsg] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    api<OfficeSettings>("/office").then(setS).catch(() => setError(t("تعذر التحميل")));
    api<{ enabled: boolean }>("/recap").then((r) => setRecap(r.enabled)).catch(() => undefined);
    api<DailyReportRow[]>("/reports").then(setReports).catch(() => undefined);
    api<{ body: string }>("/reports/today").then((r) => setToday(r.body)).catch(() => undefined);
  }, []);

  if (!s) return <p className="muted">{error || t("جار التحميل…")}</p>;
  const set = <K extends keyof OfficeSettings>(k: K, v: OfficeSettings[K]) => setS({ ...s, [k]: v });

  async function save(e: FormEvent) {
    e.preventDefault();
    setMsg("");
    setError("");
    try {
      setS(await api<OfficeSettings>("/office", { method: "PUT", json: s }));
      setMsg(t("حفظت الإعدادات"));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذر الحفظ"));
    }
  }

  async function sendNow() {
    setMsg("");
    await api("/reports/send-now", { method: "POST" }).catch(() => undefined);
    setReports(await api<DailyReportRow[]>("/reports"));
  }

  return (
    <>
      <h1>{t("الإعدادات")}</h1>
      <form className="card" onSubmit={save} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
        <h2>{t("المكتب")}</h2>
        <div className="grid2">
          <label className="f" htmlFor="name">{t("اسم المكتب كما يظهر للعملاء")}<input id="name" type="text" required value={s.name} onChange={(e) => set("name", e.target.value)} /></label>
          <label className="f" htmlFor="fal"><span className="lbl">{t("رقم رخصة فال")}{" "}<Status tone={FAL[s.falStatus][1]}>{FAL[s.falStatus][0]}</Status></span>
            <input id="fal" type="text" inputMode="numeric" className="mono" required value={s.falLicense} onChange={(e) => set("falLicense", e.target.value)} /></label>
        </div>
        {s.falStatus === "REJECTED" && s.falNote && <p className="err small">{s.falNote}</p>}
        <h2>{t("التقرير اليومي للمدير")}</h2>
        <div className="grid3">
          <label className="f" htmlFor="phone">{t("جوال المدير")}<input id="phone" type="tel" dir="ltr" value={s.ownerPhone ?? ""} onChange={(e) => set("ownerPhone", e.target.value)} /></label>
          <label className="f" htmlFor="hour">{t("وقت الإرسال")}
            <select id="hour" value={s.reportHour} onChange={(e) => set("reportHour", Number(e.target.value))}>
              {Array.from({ length: 24 }, (_, h) => <option key={h} value={h}>{`${String(h).padStart(2, "0")}:00`}</option>)}
            </select></label>
          <label className="check"><input type="checkbox" checked={s.reportEnabled} onChange={(e) => set("reportEnabled", e.target.checked)} />{t("أرسل التقرير يوميا")}</label>
        </div>
        <div className="row">
          <button className="btn primary">{t("حفظ")}</button>
          {msg && <Status tone="ok">{msg}</Status>}
          {error && <span className="err">{error}</span>}
        </div>
      </form>
      <Installments />
      <AfterDeal />
      {recap !== null && (
        <div className="card">
          <label className="check"><input type="checkbox" checked={recap}
            onChange={(e) => { const on = e.target.checked; setRecap(on); api("/recap", { method: "PUT", json: { enabled: on } }).catch(() => setRecap(!on)); }} />{t("أرسل لبريدي كل أحد وش سوى حداء للمكتب")}</label>
        </div>
      )}
      <div className="grid2">
        <div className="card">
          <div className="row" style={{ justifyContent: "space-between" }}><h2>{t("تقرير اليوم حتى الآن")}</h2><button className="btn" onClick={sendNow}>{t("أرسله الآن")}</button></div>
          <div style={{ whiteSpace: "pre-wrap" }} className="small">{today}</div>
        </div>
        <div className="card">
          <h2>{t("التقارير السابقة")}</h2>
          {reports.length === 0 ? <p className="small muted">{t("لا تقارير بعد")}</p> : reports.map((r) => (
            <details key={r.date} style={{ borderBottom: "1px solid var(--line)", padding: "6px 0" }}>
              <summary className="small">{r.date} · {r.sentTo ? <Status tone="ok">{t("وصل جوالك")}</Status> : <Status tone="idle">{t("في البوابة فقط")}</Status>}</summary>
              <div className="small" style={{ whiteSpace: "pre-wrap", marginTop: 6 }}>{r.body}</div>
            </details>
          ))}
        </div>
      </div>
    </>
  );
}
