"use client";

import { useEffect, useRef, useState } from "react";
import { api, ApiError, DAY_NAMES, type BookingSettings } from "@/lib/api";
import { Status } from "@/components/Status";
import { t } from "@/lib/i18n";

const VARS = t("{العميل} {العقار} {الحي} {اليوم} {الوقت} {من} {إلى} {الموقع} {طريقة_الدخول} {المسوق} {جوال_المسوق} {الرمز}");

export default function BookingSettingsPage() {
  const [s, setS] = useState<BookingSettings | null>(null);
  const [preview, setPreview] = useState({ rep: "", self: "" });
  const [msg, setMsg] = useState("");
  const [error, setError] = useState("");
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    api<BookingSettings>("/booking-settings").then((x) => setS({ ...x, startTime: hhmm(x.startTime), endTime: hhmm(x.endTime), selfStartTime: hhmm(x.selfStartTime), selfEndTime: hhmm(x.selfEndTime) }))
      .catch(() => setError(t("تعذر التحميل")));
  }, []);

  useEffect(() => {
    if (!s) return;
    if (timer.current) clearTimeout(timer.current);
    timer.current = setTimeout(async () => {
      try {
        const [rep, self] = await Promise.all([
          api<{ text: string }>("/booking-settings/preview", { method: "POST", json: { template: s.templateRep, mode: "WITH_MARKETER" } }),
          api<{ text: string }>("/booking-settings/preview", { method: "POST", json: { template: s.templateSelf, mode: "SELF_VISIT" } }),
        ]);
        setPreview({ rep: rep.text, self: self.text });
      } catch {
        /* preview is best effort */
      }
    }, 400);
  }, [s]);

  if (!s) return <p className="muted">{error || t("جار التحميل…")}</p>;
  const set = <K extends keyof BookingSettings>(k: K, v: BookingSettings[K]) => setS({ ...s, [k]: v });

  async function save() {
    setMsg("");
    setError("");
    try {
      await api("/booking-settings", { method: "PUT", json: s });
      setMsg(t("حفظت الإعدادات"));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    }
  }

  return (
    <>
      <h1>{t("إعداد المواعيد")}</h1>
      <div className="grid2">
        <div className="card" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2>{t("المعاينة مع مسوق")}</h2>
          <div className="row">
            {DAY_NAMES.map((d, i) => (
              <label key={d} className="check">
                <input type="checkbox" checked={s.days.includes(i)} onChange={(e) => set("days", e.target.checked ? [...s.days, i].sort() : s.days.filter((x) => x !== i))} />{d}
              </label>
            ))}
          </div>
          <div className="grid2">
            <label className="f" htmlFor="st">{t("من")}<input id="st" type="time" value={s.startTime} onChange={(e) => set("startTime", e.target.value)} /></label>
            <label className="f" htmlFor="et">{t("إلى")}<input id="et" type="time" value={s.endTime} onChange={(e) => set("endTime", e.target.value)} /></label>
            <label className="f" htmlFor="slot">{t("مدة الموعد (دقيقة)")}<input id="slot" type="number" min={15} step={15} value={s.slotMinutes} onChange={(e) => set("slotMinutes", Number(e.target.value))} /></label>
            <label className="f" htmlFor="buf">{t("فاصل بين المواعيد")}<input id="buf" type="number" min={0} step={5} value={s.bufferMinutes} onChange={(e) => set("bufferMinutes", Number(e.target.value))} /></label>
            <label className="f" htmlFor="lead">{t("أقرب موعد بعد (دقيقة)")}<input id="lead" type="number" min={0} step={15} value={s.minLeadMinutes} onChange={(e) => set("minLeadMinutes", Number(e.target.value))} /></label>
            <label className="f" htmlFor="rem">{t("التذكير قبل (دقيقة)")}<input id="rem" type="number" min={15} step={15} value={s.reminderMinutes} onChange={(e) => set("reminderMinutes", Number(e.target.value))} /></label>
          </div>
          <label className="check"><input type="checkbox" checked={s.followUpEnabled} onChange={(e) => set("followUpEnabled", e.target.checked)} />{t("سؤال العميل عن انطباعه بعد الموعد بساعة")}</label>
        </div>
        <div className="card" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2>{t("الزيارة الذاتية")}</h2>
          <label className="check"><input type="checkbox" checked={s.selfVisitEnabled} onChange={(e) => set("selfVisitEnabled", e.target.checked)} />{t("السماح بالزيارة الذاتية")}</label>
          <label className="check"><input type="checkbox" checked={s.selfVisitRequiresApproval} onChange={(e) => set("selfVisitRequiresApproval", e.target.checked)} />{t("كل زيارة تنتظر موافقتي")}</label>
          <label className="check"><input type="checkbox" checked={s.selfVacantOnly} onChange={(e) => set("selfVacantOnly", e.target.checked)} />{t("للعقارات الشاغرة فقط")}</label>
          <label className="check"><input type="checkbox" checked={s.selfQualifiedOnly} onChange={(e) => set("selfQualifiedOnly", e.target.checked)} />{t("بعد معرفة ميزانية العميل وطريقة دفعه")}</label>
          <div className="grid2">
            <label className="f" htmlFor="sst">{t("من")}<input id="sst" type="time" value={s.selfStartTime} onChange={(e) => set("selfStartTime", e.target.value)} /></label>
            <label className="f" htmlFor="set">{t("إلى")}<input id="set" type="time" value={s.selfEndTime} onChange={(e) => set("selfEndTime", e.target.value)} /></label>
            <label className="f" htmlFor="cw">{t("صلاحية رمز القفل قبل وبعد (دقيقة)")}<input id="cw" type="number" min={0} step={5} value={s.codeWindowMinutes} onChange={(e) => set("codeWindowMinutes", Number(e.target.value))} /></label>
          </div>
        </div>
      </div>
      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        <h2>{t("صيغة رسالة التأكيد")}</h2>
        <p className="small muted">{VARS}</p>
        <div className="grid2">
          <label className="f" htmlFor="trep">{t("معاينة مع مسوق")}<textarea id="trep" rows={6} value={s.templateRep} onChange={(e) => set("templateRep", e.target.value)} /></label>
          <div><span className="small muted">{t("ما يصل العميل")}</span><div className="card" style={{ whiteSpace: "pre-wrap", background: "var(--bubble-a)" }}>{preview.rep}</div></div>
          <label className="f" htmlFor="tself">{t("زيارة ذاتية")}<textarea id="tself" rows={6} value={s.templateSelf} onChange={(e) => set("templateSelf", e.target.value)} /></label>
          <div><span className="small muted">{t("ما يصل العميل")}</span><div className="card" style={{ whiteSpace: "pre-wrap", background: "var(--bubble-a)" }}>{preview.self}</div></div>
        </div>
      </div>
      <div className="row"><button className="btn primary" onClick={save}>{t("حفظ")}</button>{msg && <Status tone="ok">{msg}</Status>}{error && <span className="err">{error}</span>}</div>
    </>
  );
}

function hhmm(one: string) {
  return one.slice(0, 5);
}
