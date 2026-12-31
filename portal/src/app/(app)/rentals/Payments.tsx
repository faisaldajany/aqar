"use client";

import { useEffect, useState } from "react";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, dateAr, daysUntil, fmt, type Rental, type RentPayment } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../session";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

function State({ p }: { p: RentPayment }) {
  const d = daysUntil(p.dueOn);
  if (p.paid) return <Status tone="ok">{t("وصلت")}</Status>;
  if (p.claimed) return <Status tone="warn">{t("المستأجر يقول دفع")}</Status>;
  if (d < 0) return <Status tone="bad">{t`متأخرة ${-d} يوم`}</Status>;
  return <Status tone="plain">{p.reminded ? t("ذكرناه") : d === 0 ? t("اليوم") : t`بعد ${d} يوم`}</Status>;
}

/** Rent, payment by payment. The money goes the way the contract says, never through here. */
export function Payments({ rentals }: { rentals: Rental[] }) {
  const has = useHas("RENT_PAYMENTS"), { busy, note, error, act } = useAct();
  const [list, setList] = useState<RentPayment[] | null>(null);
  const [per, setPer] = useState<Record<string, number | null>>(() => Object.fromEntries(rentals.map((r) => [r.id, r.paymentsPerYear ?? null])));
  useEffect(() => { api<RentPayment[]>("/rent-payments").then(setList).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="RENT_PAYMENTS" />;
  if (!list) return null;

  const plan = (r: Rental, v: string) => act(async () => {
    const perYear = v ? Number(v) : null;
    setList(await api<RentPayment[]>(`/rentals/${r.id}/payments`, { method: "PUT", json: { perYear } }));
    setPer((was) => ({ ...was, [r.id]: perYear }));
  });
  const paid = (p: RentPayment) => act(async () => {
    const x = await api<{ ownerTold: boolean | null; payments: RentPayment[] }>(`/rent-payments/${p.id}/paid`, { method: "POST" });
    setList(x.payments);
    return x.ownerTold === null ? t("سجلناها") : x.ownerTold ? t("سجلناها وبلغنا المالك") : t("سجلناها، وما وصل المالك. بلغه بنفسك");
  });
  const remind = (p: RentPayment) => act(async () => { setList((await api<{ payments: RentPayment[] }>(`/rent-payments/${p.id}/remind`, { method: "POST" })).payments); return t("وصل المستأجر التذكير"); });
  return (
    <>
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
      {list.length > 0 && (
        <Table head={[t("العقار"), t("الموعد"), t("المبلغ"), t("الحالة"), ""]}>
          {list.map((p) => (
            <tr key={p.id}>
              <td><b>{named(p.title)}</b><div className="small muted">{p.tenant}</div></td>
              <td>{dateAr(p.dueOn)}</td>
              <td className="num">{t`${fmt(p.amount)} ريال`}</td>
              <td><State p={p} /></td>
              <td>{!p.paid && <div className="rowbtns">
                <button type="button" className="btn primary" disabled={busy} onClick={() => void paid(p)}>{t("وصلت")}</button>
                <button type="button" className="btn" disabled={busy} onClick={() => void remind(p)}>{t("ذكره")}</button>
              </div>}</td>
            </tr>
          ))}
        </Table>
      )}
      <Table head={[t("العقد"), t("الإيجار السنوي"), t("الدفعات بالسنة")]}>
        {rentals.map((r) => (
          <tr key={r.id}>
            <td><b>{named(r.title)}</b><div className="small muted">{r.tenantName}</div></td>
            <td className="num">{r.annualRent == null ? <span className="muted">{t("ما انكتب")}</span> : t`${fmt(r.annualRent)} ريال`}</td>
            <td><select aria-label={t`دفعات ${named(r.title)}`} value={per[r.id] ?? ""} disabled={busy || r.annualRent == null} onChange={(e) => void plan(r, e.target.value)}>
              <option value="">{t("ما نتابعها")}</option><option value="1">{t("دفعة")}</option><option value="2">{t("دفعتين")}</option><option value="4">{t("4 دفعات")}</option><option value="12">{t("كل شهر")}</option></select></td>
          </tr>
        ))}
      </Table>
    </>
  );
}
