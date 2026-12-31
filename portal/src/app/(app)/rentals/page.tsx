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
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

const left = (r: Rental) => {
  const n = daysUntil(r.endsOn);
  return n < 0 ? t("انتهى") : n === 0 ? t("ينتهي اليوم") : n === 1 ? t("باقي يوم") : n === 2 ? t("باقي يومين") : n <= 10 ? t`باقي ${n} أيام` : t`باقي ${n} يوم`;
};

/** Rent contracts, and the reminder their tenant and owner get before the end. */
export default function RentalsPage() {
  return <Suspense fallback={null}><Rentals /></Suspense>;
}

const TABS = [["contracts", t("العقود")], ["payments", t("الدفعات")], ["maintenance", t("البلاغات")]] as const;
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
  useEffect(() => { api<RentalPage>("/rentals").then(setData).catch(() => setError(t("تعذر تحميل العقود"))); }, []);
  useEffect(() => { api<Record<string, NextTenant>>("/rentals/next").then(setNext).catch(() => undefined); }, []);

  async function run(id: string, path: string, method: string, json?: unknown) {
    setBusy(id);
    setError("");
    try {
      setData(await api<RentalPage>(path, { method, json }));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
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
          <h1>{t("عقود الإيجار")}</h1>
        </div>
        {has && tab === "contracts" && <button type="button" className="btn primary" onClick={() => setForm("new")}>{t("أضف عقد")}</button>}
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      {!has && <Upgrade feature="RENTALS" fact={live.length ? t`عندك ${live.length === 1 ? t("عقد واحد") : live.length === 2 ? t("عقدين") : t`${live.length} عقود`} من التجربة، والتذكير متوقف` : undefined} />}
      {has && live.length > 0 && <div className="tabs" role="tablist">{TABS.map(([k, label]) => <button key={k} type="button" role="tab" className="tab" aria-selected={tab === k} onClick={() => setTab(k)}>{label}</button>)}</div>}
      {has && tab === "contracts" && data && live.length > 0 && data.templateStatus !== "APPROVED" && <p className="small" role="status">{t("تبدأ التذكيرات بعد أن تعتمد Meta قالب «تذكير تجديد عقد الإيجار» على رقمكم")}</p>}
      {!data ? !error && <p className="muted">{t("جار التحميل…")}</p> : has && live.length > 0 && tab === "payments" ? <Payments rentals={live} /> : has && live.length > 0 && tab === "maintenance" ? <Maintenance /> : live.length === 0 ? has && (
        <section className="card emptystate">
          <h2>{t("أضف أول عقد")}</h2>
        </section>
      ) : (
        <Table head={[t("العقار"), t("المستأجر"), t("المالك"), t("نهاية العقد"), t("التذكير"), ""]}>
              {live.map((r) => (
                <tr key={r.id}>
                  <td><b>{named(r.title)}</b>{r.annualRent != null && <div className="small muted">{t`${fmt(r.annualRent)} ريال بالسنة`}</div>}</td>
                  <td>{r.tenantName}<div className="small muted"><bdi className="mono">{localPhone(r.tenantPhone)}</bdi></div></td>
                  <td>{r.ownerPhone ? <>{r.ownerName ?? t("المالك")}<div className="small muted"><bdi className="mono">{localPhone(r.ownerPhone)}</bdi></div></> : <span className="muted">{r.ownerName ?? t("بدون")}</span>}</td>
                  <td>{dateAr(r.endsOn)}<br /><Status tone={daysUntil(r.endsOn) < 0 ? "bad" : daysUntil(r.endsOn) <= r.remindDays ? "warn" : "ok"}>{left(r)}</Status>
                    {r.tenantAnswer && <div><Status tone={r.tenantAnswer === "LEAVE" ? "warn" : "ok"}>{r.tenantAnswer === "RENEW" ? t("المستأجر يبي يجدد") : r.advertised ? t("المستأجر طالع، ونزل الإعلان") : t("المستأجر طالع")}</Status></div>}
                    {!!next[r.id]?.waiting && <div>{t`${customersAr(next[r.id].waiting!)} يدورون مثله`}</div>}
                  </td>
                  <td className="small">
                    {r.lastError ? <span style={{ color: "var(--bad)" }}>{r.lastError}</span>
                      : r.tenantRemindedAt ? t`وصل المستأجر ${timeAgoAr(r.tenantRemindedAt)}${r.ownerRemindedAt ? t(" والمالك معه") : ""}` : <span className="muted">{daysUntil(r.endsOn) < 0 ? t("انتهى قبل التذكير") : daysUntil(r.endsOn) <= r.remindDays ? t("يوصلهم خلال ساعات، بين 10 الصباح و8 المساء") : t`قبل النهاية بـ ${r.remindDays} يوم`}</span>}
                  </td>
                  <td><div className="rowbtns">
                    {next[r.id] ? <Link className="btn primary" href={`/listings?rental=${r.id}`}>{t("جهز الإعلان")}</Link>
                      : <button type="button" className="btn" disabled={busy === r.id} onClick={() => void run(r.id, `/rentals/${r.id}/renew`, "POST", {})}>{t("تجدد سنة")}</button>}
                    {has && <button type="button" className="btn" onClick={() => setForm(r)}>{t("تعديل")}</button>}
                    <button type="button" className="btn" disabled={busy === r.id} onClick={() => void run(r.id, `/rentals/${r.id}`, "DELETE")}>{t("انتهى")}</button>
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
      setError(t`اكتب جوال ${tenantPhone ? t("المالك") : t("المستأجر")} مثل 0512345678`);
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
      setError(err instanceof ApiError ? err.message : t("تعذر الحفظ"));
      setBusy(false);
    }
  }

  const days = rental?.remindDays ?? 60;
  return (
    <form className="card" onSubmit={save} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h1>{rental ? t("تعديل العقد") : t("عقد جديد")}</h1>
      <div className="grid3">
        <label className="f">{t("العقار")}<input name="title" type="text" required maxLength={120} defaultValue={rental?.title} /></label>
        <label className="f">{t("تاريخ نهاية العقد (ميلادي)")}<input name="endsOn" type="date" required defaultValue={rental?.endsOn} /></label>
        <label className="f">{t("الإيجار السنوي")}<input name="annualRent" type="text" inputMode="numeric" defaultValue={rental?.annualRent ?? ""} /></label>
        <label className="f">{t("اسم المستأجر")}<input name="tenantName" type="text" required maxLength={80} defaultValue={rental?.tenantName} /></label>
        <label className="f">{t("جوال المستأجر")}<input name="tenantPhone" type="tel" dir="ltr" required defaultValue={localPhone(rental?.tenantPhone)} /></label>
        <label className="f">{t("متى نذكرهم")}
          <select name="remindDays" defaultValue={days}>
            {[...new Set([30, 60, 90, 120, days])].sort((a, b) => a - b).map((d) => <option key={d} value={d}>{t`قبل النهاية بـ ${d} يوم`}</option>)}
          </select>
        </label>
        <label className="f">{t("اسم المالك")}<input name="ownerName" type="text" maxLength={80} defaultValue={rental?.ownerName ?? ""} /></label>
        <label className="f">{t("جوال المالك")}<input name="ownerPhone" type="tel" dir="ltr" defaultValue={localPhone(rental?.ownerPhone)} /></label>
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      <div className="row">
        <button className="btn primary" disabled={busy}>{busy ? t("جار الحفظ…") : t("حفظ")}</button>
        <button type="button" className="btn" onClick={() => onDone()}>{t("إلغاء")}</button>
      </div>
    </form>
  );
}
