"use client";

import Link from "next/link";
import { FormEvent, Suspense, useCallback, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, fmt, latinDigits, type CommissionDeal, type CommissionMonth } from "@/lib/api";
import { useHas } from "../session";
import { Deposits } from "./Deposits";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { t, locale } from "@/lib/i18n";

const thisMonth = () => new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" }).slice(0, 7);
const shift = (m: string, by: number) => { const [y, mm] = m.split("-").map(Number); const d = new Date(Date.UTC(y, mm - 1 + by, 1)); return d.toISOString().slice(0, 7); };
const monthAr = (m: string) => new Date(`${m}-15T12:00:00Z`).toLocaleDateString(locale(), { month: "long", year: "numeric" });
const money = (v: number | null | undefined) => (v == null ? "—" : t`${fmt(Math.round(v))} ريال`);
const amount = (s: string) => { const d = latinDigits(s).replace(/[^\d.]/g, ""); return d ? Number(d) : null; };

/** The month's deals: what the office earned on each, the marketer's share, and who is still to be paid. */
export default function CommissionsPage() {
  const has = useHas("COMMISSIONS");
  const [month, setMonth] = useState(thisMonth);
  const [data, setData] = useState<CommissionMonth | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [rates, setRates] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback((m: string) => api<CommissionMonth>(`/commissions?month=${m}`).then((d) => { setData(d); setError(""); }).catch(() => setError(t("تعذر تحميل العمولات"))), []);
  useEffect(() => { void load(month); }, [load, month]);

  async function put(path: string, json: unknown): Promise<boolean> {
    setError("");
    try {
      setData(await api<CommissionMonth>(`/commissions/${path}?month=${month}`, { method: "PUT", json }));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
      return false;
    }
  }

  const deals = data?.deals ?? [], sum = (xs: CommissionDeal[], k: "commission" | "share") => xs.reduce((one, d) => one + (d[k] ?? 0), 0);
  const name = (id: string | null | undefined) => data?.marketers.find((m) => m.id === id)?.name;
  const per = (data?.marketers ?? []).map((m) => ({ m, mine: deals.filter((d) => d.marketerId === m.id) })).filter((x) => x.mine.length > 0);
  const pay = (d: CommissionDeal, paid: boolean) => put(d.conversationId, { marketerId: d.marketerId, commission: d.commission, share: d.share, paid });

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h1>{t("العمولات")}</h1>
        <div className="row">
          <button type="button" className="btn" onClick={() => setMonth(shift(month, -1))}>{t("الشهر السابق")}</button>
          <b>{monthAr(month)}</b>
          <button type="button" className="btn" disabled={month >= thisMonth()} onClick={() => setMonth(shift(month, 1))}>{t("التالي")}</button>
        </div>
      </div>
      {!has && <Upgrade feature="COMMISSIONS" fact={deals.length ? t`تمت لك ${deals.length === 1 ? t("صفقة") : deals.length === 2 ? t("صفقتين") : t`${deals.length} صفقات`} هذا الشهر` : undefined} />}
      {error && <p className="err" role="alert">{error}</p>}
      {!data ? !error && <p className="muted">{t("جار التحميل…")}</p> : (has || deals.some((d) => d.written)) && (
        <>
          <div className="kpis">
            <div className="kpi"><b>{money(sum(deals, "commission"))}</b><span>{t`عمولة المكتب من ${deals.length === 1 ? t("صفقة واحدة") : deals.length === 2 ? t("صفقتين") : t`${deals.length} صفقات`}`}</span></div>
            <div className="kpi"><b>{money(sum(deals, "share"))}</b><span>{t("منها للمسوقين")}</span></div>
            <div className="kpi"><b>{money(sum(deals.filter((d) => !d.paid), "share"))}</b><span>{t("باقي لهم")}</span></div>
          </div>
          {per.length > 1 && (
            <Table kind="glance" head={[t("المسوق"), t("صفقات"), t("نصيبه"), t("باقي له")]}>{per.map(({ m, mine }) => <tr key={m.id}><td><b>{m.name}</b></td><td className="num">{mine.length}</td><td className="num">{money(sum(mine, "share"))}</td><td className="num">{money(sum(mine.filter((d) => !d.paid), "share"))}</td></tr>)}</Table>
          )}
          {deals.length === 0 ? (
            <section className="card emptystate"><h2>{t("ما فيه صفقات في هذا الشهر")}</h2><Link className="btn" href="/customers">{t("العملاء")}</Link></section>
          ) : (
            <Table head={[t("الصفقة"), t("قيمتها"), t("المسوق"), t("عمولة المكتب"), t("نصيب المسوق"), has && ""]}>
                {deals.map((d) => editing === d.conversationId ? (
                  <tr key={d.conversationId}><td colSpan={6}><EditDeal d={d} marketers={data.marketers} onCancel={() => setEditing(null)}
                    onSave={async (json) => { if (await put(d.conversationId, json)) setEditing(null); }} /></td></tr>
                ) : (
                  <tr key={d.conversationId}>
                    <td><Link href={`/inbox?c=${d.conversationId}`}>{d.customer || t("عميل بلا اسم")}</Link></td>
                    <td className="num">{d.value == null ? <span className="muted">{t("ما انكتبت")}</span> : money(d.value)}</td>
                    <td>{name(d.marketerId) ?? <span className="muted">{t("بدون مسوق")}</span>}</td>
                    <td className="num">{money(d.commission)}</td>
                    <td className="num">{money(d.share)} {d.paid && <Status tone="ok">{t("انصرف")}</Status>}</td>
                    {has && <td><div className="rowbtns">
                      {d.share != null && d.marketerId && <button type="button" className="btn" onClick={() => void pay(d, !d.paid)}>{d.paid ? t("ما انصرف") : t("انصرف له")}</button>}
                      <button type="button" className="btn" onClick={() => setEditing(d.conversationId)}>{t("تعديل")}</button>
                    </div></td>}
                  </tr>
                ))}
              </Table>
          )}
          {has && (rates ? <Rates data={data} onCancel={() => setRates(false)} onSave={async (json) => { if (await put("rates", json)) setRates(false); }} /> : (
            <div className="row">
              <span className="muted">{t`عمولة المكتب ${data.officePercent}% من قيمة الصفقة`}</span>
              <button type="button" className="btn" onClick={() => setRates(true)}>{t("النسب")}</button>
            </div>
          ))}
        </>
      )}
      <Suspense fallback={null}><Deposits /></Suspense>
    </>
  );
}

function EditDeal({ d, marketers, onSave, onCancel }: { d: CommissionDeal; marketers: CommissionMonth["marketers"]; onSave: (json: unknown) => Promise<void>; onCancel: () => void }) {
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void onSave({ marketerId: String(f.get("m")) || null, commission: amount(String(f.get("c"))), share: amount(String(f.get("s"))), paid: d.paid });
  }
  return (
    <form onSubmit={save} className="grid3" style={{ alignItems: "end" }}>
      <label className="f">{t("المسوق")}<select name="m" defaultValue={d.marketerId ?? ""}><option value="">{t("بدون")}</option>{marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}</select></label>
      <label className="f">{t("عمولة المكتب بالريال")}<input name="c" type="text" inputMode="decimal" defaultValue={d.commission ?? ""} /></label>
      <label className="f">{t("نصيب المسوق بالريال")}<input name="s" type="text" inputMode="decimal" defaultValue={d.share ?? ""} /></label>
      <div className="row"><button className="btn primary">{t("حفظ")}</button><button type="button" className="btn" onClick={onCancel}>{t("إلغاء")}</button></div>
    </form>
  );
}

function Rates({ data, onSave, onCancel }: { data: CommissionMonth; onSave: (json: unknown) => Promise<void>; onCancel: () => void }) {
  const live = data.marketers.filter((m) => m.active);
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void onSave({ office: amount(String(f.get("office"))), marketers: Object.fromEntries(live.map((m) => [m.id, amount(String(f.get(m.id)))])) });
  }
  return (
    <form className="card" onSubmit={save} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>{t("النسب")}</h2>
      <div className="grid3">
        <label className="f">{t("عمولة المكتب من قيمة الصفقة %")}<input name="office" type="text" inputMode="decimal" required defaultValue={data.officePercent} /></label>
        {live.map((m) => <label key={m.id} className="f">{t`نصيب ${m.name} من العمولة %`}<input name={m.id} type="text" inputMode="decimal" defaultValue={m.percent ?? ""} /></label>)}
      </div>
      <div className="row"><button className="btn primary">{t("حفظ")}</button><button type="button" className="btn" onClick={onCancel}>{t("إلغاء")}</button></div>
    </form>
  );
}
