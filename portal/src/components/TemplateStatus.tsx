"use client";

import { Status, type Tone } from "@/components/Status";

export type TemplateRow = { kind: "HANDOFF" | "REMINDER" | "FOLLOWUP" | "REPORT" | "NEW_LISTING" | "CHECKIN" | "OWNER_REPORT" | "PRICE_DROP" | "MISSED_CALL" | "RENEWAL"; name: string; status: string; reason?: string | null; updatedAt: string };

const KINDS: Record<TemplateRow["kind"], string> = {
  HANDOFF: "تنبيه المسوق بعميل جديد",
  REMINDER: "تذكير العميل بموعد المعاينة",
  FOLLOWUP: "سؤال العميل بعد المعاينة",
  REPORT: "التقرير اليومي على جوالك",
  NEW_LISTING: "عقار جديد يناسب طلب عميل سابق (تسويقي)",
  CHECKIN: "متابعة عميل توقف عن الرد (تسويقي)",
  OWNER_REPORT: "التقرير الأسبوعي لمالك العقار",
  PRICE_DROP: "نزول سعر عقار شافه العميل (تسويقي)",
  MISSED_CALL: "الرد على مكالمة ما انرد عليها",
  RENEWAL: "تذكير تجديد عقد الإيجار",
};

const STATUS: Record<string, [string, Tone]> = {
  APPROVED: ["معتمد", "ok"], PENDING: ["قيد مراجعة Meta", "warn"], IN_APPEAL: ["قيد الاعتراض", "warn"],
  PAUSED: ["موقوف مؤقتا", "warn"], REJECTED: ["مرفوض", "bad"], DISABLED: ["معطل", "bad"], ERROR: ["تعذر الإنشاء", "bad"],
};

/** Meta's review of the office's message templates, used for messages outside WhatsApp's 24-hour window. */
export function TemplateStatus({ rows, busy, onSync }: { rows: TemplateRow[]; busy: boolean; onSync: () => void }) {
  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      <h2>قوالب الرسائل</h2>
      {rows.length === 0 ? <p className="small muted">لم تنشأ بعد</p> : (
        <ul style={{ margin: 0, paddingInlineStart: 0, listStyle: "none", display: "flex", flexDirection: "column", gap: 6 }}>
          {rows.map((r) => {
            const [label, cls] = STATUS[r.status] ?? [r.status, "idle"];
            return (
              <li key={r.kind} className="row" style={{ justifyContent: "space-between" }}>
                <span>{KINDS[r.kind] ?? r.kind}</span>
                <Status tone={cls} title={r.reason ?? undefined}>{label}</Status>
              </li>
            );
          })}
        </ul>
      )}
      {rows.some((r) => r.reason) && <p className="small muted">{rows.filter((r) => r.reason).map((r) => `${KINDS[r.kind] ?? r.kind}: ${r.reason}`).join(" · ")}</p>}
      <div><button type="button" className="btn" disabled={busy} onClick={onSync}>{busy ? "جار التحديث…" : "تحديث"}</button></div>
    </div>
  );
}
