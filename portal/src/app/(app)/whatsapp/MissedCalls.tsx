"use client";

import { useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, timeAgoAr, type MissedCallState } from "@/lib/api";
import { t } from "@/lib/i18n";

/** A WhatsApp message to whoever called the office and got no answer; the office's phone reports the call to an address. */
export function MissedCalls() {
  const has = useHas("MISSED_CALLS");
  const [s, setS] = useState<MissedCallState | null>(null);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  useEffect(() => { api<MissedCallState>("/missed-calls").then(setS).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="MISSED_CALLS" />;
  if (!s) return null;

  async function run(method: "POST" | "DELETE") {
    setBusy(true);
    setError("");
    setNote("");
    try {
      setS(await api<MissedCallState>("/missed-calls/address", { method }));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }
  async function copy(url: string) {
    try {
      await navigator.clipboard.writeText(url);
      setNote(t("انتسخ العنوان"));
    } catch {
      setNote(t("انسخ العنوان من الخانة"));
    }
  }

  return (
    <section className="card" aria-labelledby="mc-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
      <div className="followups">
        <div style={{ flex: "1 1 340px" }}>
          <h2 id="mc-h">{t("المكالمات اللي ما انرد عليها")}</h2>
        </div>
        {!s.url && <button type="button" className="btn primary" disabled={busy} onClick={() => void run("POST")}>{t("شغلها")}</button>}
      </div>
      {s.url && (
        <>
          <ol className="steps">
            <li>{t("ثبت تطبيق أتمتة على جوال المكتب، مثل MacroDroid")}</li>
            <li>{t("أنشئ أمر جديد: المشغل «مكالمة فائتة»، والإجراء «طلب HTTP» من نوع POST")}</li>
            <li>
              {t("انسخ هذا العنوان في خانة الرابط")}
              <div className="row" style={{ marginTop: 6 }}>
                <input readOnly dir="ltr" className="mono" value={s.url} aria-label={t("عنوان المكالمات")} onFocus={(e) => e.target.select()} style={{ flex: "1 1 260px" }} />
                <button type="button" className="btn" onClick={() => void copy(s.url!)}>{t("نسخ")}</button>
              </div>
            </li>
            <li>{t("في محتوى الطلب اختر رقم المتصل من قائمة المتغيرات، ثم جربها من جوال ثاني")}</li>
          </ol>
          <p className="small muted" style={{ margin: 0 }}>{t("لا تشارك العنوان مع أحد، من يملكه يقدر يرسل من رقمك")}</p>
          <p className="small" role="status" style={{ margin: 0 }}>
            {s.templateStatus !== "APPROVED" ? t("تبدأ الرسائل بعد أن تعتمد Meta قالب «الرد على مكالمة ما انرد عليها» على رقمكم")
              : !s.last ? t("ما وصلتنا أي مكالمة حتى الآن") : s.last.sent ? t`آخر رسالة ${timeAgoAr(s.last.at)}، والمجموع ${s.sentLast30Days} خلال 30 يوم` : t`آخر مكالمة ما انرسلت لها رسالة: ${s.last.error}`}
          </p>
          <div className="row">
            <button type="button" className="btn" disabled={busy} onClick={() => void run("POST")}>{t("عنوان جديد")}</button>
            <button type="button" className="btn" disabled={busy} onClick={() => void run("DELETE")}>{t("إيقاف")}</button>
          </div>
        </>
      )}
      {note && <p className="small" role="status">{note}</p>}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}
