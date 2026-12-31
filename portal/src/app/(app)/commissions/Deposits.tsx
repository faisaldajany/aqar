"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, useEffect, useState } from "react";
import { Status, type Tone } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, dateAr, fmt, latinDigits, type Deposit, type Listing } from "@/lib/api";
import { useHas } from "../session";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

type Customer = { conversationId: string; name: string | null; phone: string };
const riyadhToday = () => new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });

const STATUS: Record<Deposit["status"], [string, Tone]> = {
  ASKED: [t("ما وصل"), "warn"], PAID: [t("وصل، والعقار محجوز"), "ok"], DONE: [t("تمت الصفقة"), "ok"], RETURNED: [t("رجع للعميل"), "idle"], CANCELLED: [t("ملغى"), "idle"],
};

/** العربون on each property. The money itself goes to the owner or the office, never through here. */
export function Deposits() {
  const has = useHas("DEPOSITS"), chosen = useSearchParams().get("deposit");
  const [list, setList] = useState<Deposit[] | null>(null);
  const [adding, setAdding] = useState(!!chosen);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  useEffect(() => { api<Deposit[]>("/deposits").then(setList).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="DEPOSITS" />;
  if (!list) return null;

  async function run(path: string, json: unknown, told: string): Promise<boolean> {
    setBusy(true);
    setError("");
    setNote("");
    try {
      const x = await api<{ told?: boolean; deposits: Deposit[] }>(path, { method: "POST", json });
      setList(x.deposits);
      if (x.told !== undefined) setNote(x.told ? told : t("انحفظ، وبلغ العميل بنفسك لأن الرسالة ما وصلته"));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
      return false;
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="dep-h" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2 id="dep-h">{t("العربون")}</h2>
        {!adding && <button type="button" className="btn primary" onClick={() => setAdding(true)}>{t("سجل عربون")}</button>}
      </div>
      {adding && <NewDeposit chosen={chosen} busy={busy} onCancel={() => setAdding(false)}
        onSave={async (json) => { if (await run("/deposits", json, t("وصل العميل المتفق عليه"))) setAdding(false); }} />}
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
      {list.length > 0 && (
        <Table head={[t("العميل"), t("العقار"), t("العربون"), t("الحالة"), t("يستلمه"), ""]}>
          {list.map((d) => (
            <tr key={d.id}>
              <td><Link href={`/inbox?c=${d.conversationId}`}>{d.customer || t("عميل بلا اسم")}</Link></td>
              <td>{named(d.listing)}</td>
              <td className="num">{t`${fmt(d.amount)} ريال`}</td>
              <td><Status tone={STATUS[d.status][1]}>{STATUS[d.status][0]}</Status>{d.status === "ASKED" && <div className="small muted">{t`آخر موعد ${dateAr(d.dueOn)}`}</div>}</td>
              <td>{d.holder === "OWNER" ? t("المالك") : t("المكتب")}</td>
              <td>{d.status === "ASKED" ? <div className="rowbtns">
                <button type="button" className="btn primary" disabled={busy} onClick={() => void run(`/deposits/${d.id}/paid`, {}, t("سجلناه، ووصل العميل تأكيده"))}>{t("وصل")}</button>
                <button type="button" className="btn" disabled={busy} onClick={() => void run(`/deposits/${d.id}/close`, { end: "CANCELLED" }, "")}>{t("إلغاء")}</button>
              </div> : d.status === "PAID" && <div className="rowbtns">
                <button type="button" className="btn primary" disabled={busy} onClick={() => void run(`/deposits/${d.id}/close`, { end: "DONE" }, "")}>{t("تمت الصفقة")}</button>
                <button type="button" className="btn" disabled={busy} onClick={() => void run(`/deposits/${d.id}/close`, { end: "RETURNED" }, "")}>{t("رجع للعميل")}</button>
              </div>}</td>
            </tr>
          ))}
        </Table>
      )}
    </section>
  );
}

function NewDeposit({ chosen, busy, onSave, onCancel }: { chosen: string | null; busy: boolean; onSave: (json: unknown) => Promise<void>; onCancel: () => void }) {
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [listings, setListings] = useState<Listing[]>([]);
  const [customer, setCustomer] = useState(chosen ?? "");
  const [listing, setListing] = useState("");
  useEffect(() => {
    api<{ customers: Customer[] }>("/customers").then((d) => setCustomers(d.customers)).catch(() => undefined);
    api<Listing[]>("/listings").then((all) => setListings(all.filter((l) => l.status === "ACTIVE"))).catch(() => undefined);
  }, []);
  const most = Math.floor((listings.find((l) => l.id === listing)?.price ?? 0) * 0.05);

  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void onSave({ conversationId: customer, listingId: listing, amount: Number(latinDigits(String(f.get("amount"))).replace(/[^\d.]/g, "")) || null, holder: f.get("holder"), dueOn: f.get("dueOn") });
  }
  return (
    <form className="card" onSubmit={save} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <div className="grid3">
        <label className="f">{t("العميل")}<select required value={customer} onChange={(e) => setCustomer(e.target.value)}><option value="">{t("اختر")}</option>
          {customers.map((c) => <option key={c.conversationId} value={c.conversationId}>{t`${c.name || t("عميل")}، ${c.phone}`}</option>)}</select></label>
        <label className="f">{t("العقار")}<select required value={listing} onChange={(e) => setListing(e.target.value)}><option value="">{t("اختر")}</option>
          {listings.map((l) => <option key={l.id} value={l.id}>{t`${named(l.title)} في ${named(l.district)}`}</option>)}</select></label>
        <label className="f">{most ? t`المبلغ، حتى ${fmt(most)} ريال` : t("المبلغ بالريال")}<input name="amount" type="text" inputMode="numeric" required /></label>
        <label className="f">{t("يستلمه")}<select name="holder" defaultValue="OWNER"><option value="OWNER">{t("المالك")}</option><option value="OFFICE">{t("المكتب")}</option></select></label>
        <label className="f">{t("آخر موعد")}<input name="dueOn" type="date" required min={riyadhToday()} /></label>
      </div>
      <div className="row"><button className="btn primary" disabled={busy}>{t("حفظ")}</button><button type="button" className="btn" onClick={onCancel}>{t("إلغاء")}</button></div>
    </form>
  );
}
