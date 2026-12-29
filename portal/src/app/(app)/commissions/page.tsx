"use client";

import Link from "next/link";
import { FormEvent, useCallback, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, fmt, latinDigits, type CommissionDeal, type CommissionMonth } from "@/lib/api";
import { useHas } from "../session";

const thisMonth = () => new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" }).slice(0, 7);
const shift = (m: string, by: number) => { const [y, mm] = m.split("-").map(Number); const d = new Date(Date.UTC(y, mm - 1 + by, 1)); return d.toISOString().slice(0, 7); };
const monthAr = (m: string) => new Date(`${m}-15T12:00:00Z`).toLocaleDateString("ar-SA-u-ca-gregory-nu-latn", { month: "long", year: "numeric" });
const money = (v: number | null | undefined) => (v == null ? "—" : `${fmt(Math.round(v))} ريال`);
const amount = (s: string) => { const d = latinDigits(s).replace(/[^\d.]/g, ""); return d ? Number(d) : null; };

/** The month's deals: what the office earned on each, the marketer's share, and who is still to be paid. */
export default function CommissionsPage() {
  const has = useHas("COMMISSIONS");
  const [month, setMonth] = useState(thisMonth);
  const [data, setData] = useState<CommissionMonth | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [rates, setRates] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback((m: string) => api<CommissionMonth>(`/commissions?month=${m}`).then((d) => { setData(d); setError(""); }).catch(() => setError("تعذر تحميل العمولات")), []);
  useEffect(() => { void load(month); }, [load, month]);

  async function put(path: string, json: unknown): Promise<boolean> {
    setError("");
    try {
      setData(await api<CommissionMonth>(`/commissions/${path}?month=${month}`, { method: "PUT", json }));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
      return false;
    }
  }

  const deals = data?.deals ?? [], sum = (xs: CommissionDeal[], k: "commission" | "share") => xs.reduce((t, d) => t + (d[k] ?? 0), 0);
  const name = (id: string | null | undefined) => data?.marketers.find((m) => m.id === id)?.name;
  const per = (data?.marketers ?? []).map((m) => ({ m, mine: deals.filter((d) => d.marketerId === m.id) })).filter((x) => x.mine.length > 0);
  const pay = (d: CommissionDeal, paid: boolean) => put(d.conversationId, { marketerId: d.marketerId, commission: d.commission, share: d.share, paid });

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h1>العمولات</h1>
        <div className="row">
          <button type="button" className="btn" onClick={() => setMonth(shift(month, -1))}>الشهر السابق</button>
          <b>{monthAr(month)}</b>
          <button type="button" className="btn" disabled={month >= thisMonth()} onClick={() => setMonth(shift(month, 1))}>التالي</button>
        </div>
      </div>
      {!has && <Upgrade feature="COMMISSIONS" fact={deals.length ? `تمت لك ${deals.length === 1 ? "صفقة" : deals.length === 2 ? "صفقتين" : `${deals.length} صفقات`} هذا الشهر` : undefined} />}
      {error && <p className="err" role="alert">{error}</p>}
      {!data ? !error && <p className="muted">جار التحميل…</p> : (has || deals.some((d) => d.written)) && (
        <>
          <div className="kpis">
            <div className="kpi"><b>{money(sum(deals, "commission"))}</b><span>{`عمولة المكتب من ${deals.length === 1 ? "صفقة واحدة" : deals.length === 2 ? "صفقتين" : `${deals.length} صفقات`}`}</span></div>
            <div className="kpi"><b>{money(sum(deals, "share"))}</b><span>منها للمسوقين</span></div>
            <div className="kpi"><b>{money(sum(deals.filter((d) => !d.paid), "share"))}</b><span>باقي لهم</span></div>
          </div>
          {per.length > 1 && (
            <div className="tbl"><table>
              <thead><tr><th>المسوق</th><th>صفقات</th><th>نصيبه</th><th>باقي له</th></tr></thead>
              <tbody>{per.map(({ m, mine }) => <tr key={m.id}><td><b>{m.name}</b></td><td className="num">{mine.length}</td><td className="num">{money(sum(mine, "share"))}</td><td className="num">{money(sum(mine.filter((d) => !d.paid), "share"))}</td></tr>)}</tbody>
            </table></div>
          )}
          {deals.length === 0 ? (
            <section className="card emptystate"><h2>ما فيه صفقات في هذا الشهر</h2><p className="muted">إذا علمت على عميل «تمت الصفقة» وكتبت قيمتها في <Link href="/customers">العملاء</Link>، تنحسب عمولتها هنا</p></section>
          ) : (
            <div className="tbl"><table>
              <thead><tr><th>الصفقة</th><th>قيمتها</th><th>المسوق</th><th>عمولة المكتب</th><th>نصيب المسوق</th>{has && <th></th>}</tr></thead>
              <tbody>
                {deals.map((d) => editing === d.conversationId ? (
                  <tr key={d.conversationId}><td colSpan={6}><EditDeal d={d} marketers={data.marketers} onCancel={() => setEditing(null)}
                    onSave={async (json) => { if (await put(d.conversationId, json)) setEditing(null); }} /></td></tr>
                ) : (
                  <tr key={d.conversationId}>
                    <td><Link href={`/inbox?c=${d.conversationId}`}>{d.customer || "عميل بلا اسم"}</Link></td>
                    <td className="num">{d.value == null ? <span className="muted">ما انكتبت</span> : money(d.value)}</td>
                    <td>{name(d.marketerId) ?? <span className="muted">بدون مسوق</span>}</td>
                    <td className="num">{money(d.commission)}</td>
                    <td className="num">{money(d.share)} {d.paid && <span className="pill p-ok">انصرف</span>}</td>
                    {has && <td><div className="rowbtns">
                      {d.share != null && d.marketerId && <button type="button" className="btn" onClick={() => void pay(d, !d.paid)}>{d.paid ? "ما انصرف" : "انصرف له"}</button>}
                      <button type="button" className="btn" onClick={() => setEditing(d.conversationId)}>تعديل</button>
                    </div></td>}
                  </tr>
                ))}
              </tbody>
            </table></div>
          )}
          {has && (rates ? <Rates data={data} onCancel={() => setRates(false)} onSave={async (json) => { if (await put("rates", json)) setRates(false); }} /> : (
            <div className="row">
              <span className="muted">{`عمولة المكتب ${data.officePercent}% من قيمة الصفقة`}</span>
              <button type="button" className="btn" onClick={() => setRates(true)}>النسب</button>
            </div>
          ))}
        </>
      )}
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
      <label className="f">المسوق<select name="m" defaultValue={d.marketerId ?? ""}><option value="">بدون</option>{marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}</select></label>
      <label className="f">عمولة المكتب بالريال<input name="c" type="text" inputMode="decimal" defaultValue={d.commission ?? ""} /></label>
      <label className="f">نصيب المسوق بالريال<input name="s" type="text" inputMode="decimal" defaultValue={d.share ?? ""} /></label>
      <div className="row"><button className="btn primary">حفظ</button><button type="button" className="btn" onClick={onCancel}>إلغاء</button></div>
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
      <h2>النسب</h2>
      <div className="grid3">
        <label className="f">عمولة المكتب من قيمة الصفقة %<input name="office" type="text" inputMode="decimal" required defaultValue={data.officePercent} /></label>
        {live.map((m) => <label key={m.id} className="f">{`نصيب ${m.name} من العمولة %`}<input name={m.id} type="text" inputMode="decimal" defaultValue={m.percent ?? ""} /></label>)}
      </div>
      <p className="small muted" style={{ margin: 0 }}>المبالغ اللي عدلتها بنفسك أو صرفتها ما تتغير</p>
      <div className="row"><button className="btn primary">حفظ</button><button type="button" className="btn" onClick={onCancel}>إلغاء</button></div>
    </form>
  );
}
