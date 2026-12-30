"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, customersAr, daysUntil, fmt, latinDigits, localPhone, saudiMobile, timeAgoAr, type NextTenant, type Rental, type RentalPage, dateAr } from "@/lib/api";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { Maintenance } from "./Maintenance";
import { Payments } from "./Payments";

const left = (r: Rental) => {
  const n = daysUntil(r.endsOn);
  return n < 0 ? "انتهى" : n === 0 ? "ينتهي اليوم" : n === 1 ? "باقي يوم" : n === 2 ? "باقي يومين" : n <= 10 ? `باقي ${n} أيام` : `باقي ${n} يوم`;
};

/** Rent contracts, and the reminder their tenant and owner get before the end. */
export default function RentalsPage() {
  return <Suspense fallback={null}><Rentals /></Suspense>;
}

const TABS = [["contracts", "العقود"], ["payments", "الدفعات"], ["maintenance", "البلاغات"]] as const;
type Tab = (typeof TABS)[number][0];

function Rentals() {
  const asked = useSearchParams().get("tab");
  const [tab, setTab] = useState<Tab>(TABS.find(([k]) => k === asked)?.[0] ?? "contracts");
  const has = useHas("RENTALS");
  const [data, setData] = useState<RentalPage | null>(null);
  const [next, setNext] = useState<Record<string, NextTenant>>({});
  const [form, setForm] = useState<Rental | "new" | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState("");
  useEffect(() => { api<RentalPage>("/rentals").then(setData).catch(() => setError("تعذر تحميل العقود")); }, []);
  useEffect(() => { api<Record<string, NextTenant>>("/rentals/next").then(setNext).catch(() => undefined); }, []);

  async function run(id: string, path: string, method: string, json?: unknown) {
    setBusy(id);
    setError("");
    try {
      setData(await api<RentalPage>(path, { method, json }));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
      return false;
    } finally {
      setBusy("");
    }
  }

  if (form) return <RentalForm rental={form === "new" ? null : form} onDone={(d) => { if (d) setData(d); setForm(null); }} />;
  const live = data?.rentals.filter((r) => !r.ended) ?? [];
  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>عقود الإيجار</h1>
        </div>
        {has && tab === "contracts" && <button type="button" className="btn primary" onClick={() => setForm("new")}>أضف عقد</button>}
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      {!has && <Upgrade feature="RENTALS" fact={live.length ? `عندك ${live.length === 1 ? "عقد واحد" : live.length === 2 ? "عقدين" : `${live.length} عقود`} من التجربة، والتذكير متوقف` : undefined} />}
      {has && live.length > 0 && <div className="tabs" role="tablist">{TABS.map(([k, label]) => <button key={k} type="button" role="tab" className="tab" aria-selected={tab === k} onClick={() => setTab(k)}>{label}</button>)}</div>}
      {has && tab === "contracts" && data && live.length > 0 && data.templateStatus !== "APPROVED" && <p className="small" role="status">تبدأ التذكيرات بعد أن تعتمد Meta قالب «تذكير تجديد عقد الإيجار» على رقمكم</p>}
      {!data ? !error && <p className="muted">جار التحميل…</p> : has && live.length > 0 && tab === "payments" ? <Payments rentals={live} /> : has && live.length > 0 && tab === "maintenance" ? <Maintenance /> : live.length === 0 ? has && (
        <section className="card emptystate">
          <h2>أضف أول عقد</h2>
        </section>
      ) : (
        <Table head={["العقار", "المستأجر", "المالك", "نهاية العقد", "التذكير", ""]}>
              {live.map((r) => (
                <tr key={r.id}>
                  <td><b>{r.title}</b>{r.annualRent != null && <div className="small muted">{fmt(r.annualRent)} ريال بالسنة</div>}</td>
                  <td>{r.tenantName}<div className="small muted"><bdi className="mono">{localPhone(r.tenantPhone)}</bdi></div></td>
                  <td>{r.ownerPhone ? <>{r.ownerName ?? "المالك"}<div className="small muted"><bdi className="mono">{localPhone(r.ownerPhone)}</bdi></div></> : <span className="muted">{r.ownerName ?? "بدون"}</span>}</td>
                  <td>{dateAr(r.endsOn)}<br /><Status tone={daysUntil(r.endsOn) < 0 ? "bad" : daysUntil(r.endsOn) <= r.remindDays ? "warn" : "ok"}>{left(r)}</Status>
                    {r.tenantAnswer && <div><Status tone={r.tenantAnswer === "LEAVE" ? "warn" : "ok"}>{r.tenantAnswer === "RENEW" ? "المستأجر يبي يجدد" : r.advertised ? "المستأجر طالع، ونزل الإعلان" : "المستأجر طالع"}</Status></div>}
                    {!!next[r.id]?.waiting && <div>{`${customersAr(next[r.id].waiting!)} يدورون مثله`}</div>}
                  </td>
                  <td className="small">
                    {r.lastError ? <span style={{ color: "var(--bad)" }}>{r.lastError}</span>
                      : r.tenantRemindedAt ? `وصل المستأجر ${timeAgoAr(r.tenantRemindedAt)}${r.ownerRemindedAt ? " والمالك معه" : ""}` : <span className="muted">{daysUntil(r.endsOn) < 0 ? "انتهى قبل التذكير" : daysUntil(r.endsOn) <= r.remindDays ? "يوصلهم خلال ساعات، بين 10 الصباح و8 المساء" : `قبل النهاية بـ ${r.remindDays} يوم`}</span>}
                  </td>
                  <td><div className="rowbtns">
                    {next[r.id] ? <Link className="btn primary" href={`/listings?rental=${r.id}`}>جهز الإعلان</Link>
                      : <button type="button" className="btn" disabled={busy === r.id} onClick={() => void run(r.id, `/rentals/${r.id}/renew`, "POST", {})}>تجدد سنة</button>}
                    {has && <button type="button" className="btn" onClick={() => setForm(r)}>تعديل</button>}
                    <button type="button" className="btn" disabled={busy === r.id} onClick={() => void run(r.id, `/rentals/${r.id}`, "DELETE")}>انتهى</button>
                  </div></td>
                </tr>
              ))}
            </Table>
      )}
    </>
  );
}

function RentalForm({ rental, onDone }: { rental: Rental | null; onDone: (d?: RentalPage) => void }) {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget), v = (k: string) => String(f.get(k) ?? "").trim();
    const tenantPhone = saudiMobile(v("tenantPhone")), ownerPhone = v("ownerPhone") ? saudiMobile(v("ownerPhone")) : null;
    if (!tenantPhone || (v("ownerPhone") && !ownerPhone)) {
      setError(`اكتب جوال ${tenantPhone ? "المالك" : "المستأجر"} مثل 0512345678`);
      return;
    }
    const rent = latinDigits(v("annualRent")).replace(/[^\d.]/g, "");
    setBusy(true);
    setError("");
    try {
      onDone(await api<RentalPage>(rental ? `/rentals/${rental.id}` : "/rentals", { method: rental ? "PUT" : "POST", json: {
        title: v("title"), tenantName: v("tenantName"), tenantPhone, ownerName: v("ownerName") || null, ownerPhone, endsOn: v("endsOn"),
        annualRent: rent ? Number(rent) : null, remindDays: Number(v("remindDays")) || 60,
      } }));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذر الحفظ");
      setBusy(false);
    }
  }

  const days = rental?.remindDays ?? 60;
  return (
    <form className="card" onSubmit={save} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h1>{rental ? "تعديل العقد" : "عقد جديد"}</h1>
      <div className="grid3">
        <label className="f">العقار<input name="title" type="text" required maxLength={120} defaultValue={rental?.title} /></label>
        <label className="f">تاريخ نهاية العقد (ميلادي)<input name="endsOn" type="date" required defaultValue={rental?.endsOn} /></label>
        <label className="f">الإيجار السنوي<input name="annualRent" type="text" inputMode="numeric" defaultValue={rental?.annualRent ?? ""} /></label>
        <label className="f">اسم المستأجر<input name="tenantName" type="text" required maxLength={80} defaultValue={rental?.tenantName} /></label>
        <label className="f">جوال المستأجر<input name="tenantPhone" type="tel" dir="ltr" required defaultValue={localPhone(rental?.tenantPhone)} /></label>
        <label className="f">متى نذكرهم
          <select name="remindDays" defaultValue={days}>
            {[...new Set([30, 60, 90, 120, days])].sort((a, b) => a - b).map((d) => <option key={d} value={d}>{`قبل النهاية بـ ${d} يوم`}</option>)}
          </select>
        </label>
        <label className="f">اسم المالك<input name="ownerName" type="text" maxLength={80} defaultValue={rental?.ownerName ?? ""} /></label>
        <label className="f">جوال المالك<input name="ownerPhone" type="tel" dir="ltr" defaultValue={localPhone(rental?.ownerPhone)} /></label>
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      <div className="row">
        <button className="btn primary" disabled={busy}>{busy ? "جار الحفظ…" : "حفظ"}</button>
        <button type="button" className="btn" onClick={() => onDone()}>إلغاء</button>
      </div>
    </form>
  );
}
