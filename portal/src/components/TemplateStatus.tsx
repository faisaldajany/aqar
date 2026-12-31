"use client";

import { Status, type Tone } from "@/components/Status";
import { said, t } from "@/lib/i18n";

export type TemplateRow = { kind: string; name: string; status: string; reason?: string | null; updatedAt: string };

/** Every kind of WaTemplates.Kind on the server. */
const KINDS: Record<string, string> = {
  HANDOFF: t("تنبيه المسوق بعميل جديد"),
  REMINDER: t("تذكير العميل بموعد المعاينة"),
  FOLLOWUP: t("سؤال العميل بعد المعاينة"),
  REPORT: t("التقرير اليومي على جوالك"),
  NEW_LISTING: t("عقار جديد يناسب طلب عميل سابق (تسويقي)"),
  CHECKIN: t("متابعة عميل توقف عن الرد (تسويقي)"),
  OWNER_REPORT: t("التقرير الأسبوعي لمالك العقار"),
  PRICE_DROP: t("نزول سعر عقار شافه العميل (تسويقي)"),
  MISSED_CALL: t("الرد على مكالمة ما انرد عليها"),
  RENEWAL: t("تذكير تجديد عقد الإيجار"),
  OWNER_BID: t("سومة جديدة لمالك العقار"),
  WHY_NOT: t("سؤال اللي عاين وما كمل عن السبب"),
  MARKETER_DAY: t("معاينات اليوم للمسوق"),
  NO_SHOW: t("موعد ثاني للي ما حضر"),
  AFTER_DEAL: t("شكر وتقييم بعد الصفقة (تسويقي)"),
  OPEN_HOUSE: t("دعوة ليوم مفتوح (تسويقي)"),
  MEDIATION: t("تجديد عقد الوساطة للمالك"),
  RENT_DUE: t("تذكير المستأجر بدفعة الإيجار"),
  RENT_PAID: t("وصول دفعة الإيجار للمالك"),
  MAINTENANCE: t("تحديث بلاغ الصيانة"),
};

const STATUS: Record<string, [string, Tone]> = {
  APPROVED: [t("معتمد"), "ok"], PENDING: [t("قيد مراجعة Meta"), "warn"], IN_APPEAL: [t("قيد الاعتراض"), "warn"],
  PAUSED: [t("موقوف مؤقتا"), "warn"], REJECTED: [t("مرفوض"), "bad"], DISABLED: [t("معطل"), "bad"], ERROR: [t("تعذر الإنشاء"), "bad"],
};

/** Each reason once, with what it stopped. One that stopped everything is about the number, not the templates. */
function reasons(rows: TemplateRow[]): string[] {
  const by = new Map<string, string[]>();
  for (const r of rows) if (r.reason) by.set(r.reason, [...(by.get(r.reason) ?? []), KINDS[r.kind] ?? r.name]);
  return [...by].map(([reason, kinds]) => (kinds.length > 3 ? said(reason) : `${kinds.join(t("، "))}: ${said(reason)}`));
}

/** Meta's review of the office's message templates, used for messages outside WhatsApp's 24-hour window. */
export function TemplateStatus({ rows, busy, onSync }: { rows: TemplateRow[]; busy: boolean; onSync: () => void }) {
  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      <h2>{t("قوالب الرسائل")}</h2>
      {rows.length === 0 ? <p className="small muted">{t("لم تنشأ بعد")}</p> : (
        <ul style={{ margin: 0, paddingInlineStart: 0, listStyle: "none", display: "flex", flexDirection: "column", gap: 6 }}>
          {rows.map((r) => {
            const [label, cls] = STATUS[r.status] ?? [r.status, "idle"];
            return (
              <li key={r.kind} className="row" style={{ justifyContent: "space-between" }}>
                <span>{KINDS[r.kind] ?? r.name}</span>
                <Status tone={cls} title={r.reason ?? undefined}>{label}</Status>
              </li>
            );
          })}
        </ul>
      )}
      {reasons(rows).map((r) => <p key={r} className="small" role="status" style={{ margin: 0, overflowWrap: "anywhere" }}>{r}</p>)}
      <div><button type="button" className="btn" disabled={busy} onClick={onSync}>{busy ? t("جار التحديث…") : t("تحديث")}</button></div>
    </div>
  );
}
