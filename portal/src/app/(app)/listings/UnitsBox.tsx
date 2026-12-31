"use client";

import { FormEvent, useEffect, useState } from "react";
import { Sure } from "@/components/Sure";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, fmt, latinDigits, type Unit } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../session";
import { t } from "@/lib/i18n";

const num = (f: FormData, k: string) => Number(latinDigits(String(f.get(k) ?? "")).replace(/[^\d.]/g, "")) || null;

/** The homes in a building sold or let under one ad. */
export function UnitsBox({ listingId }: { listingId: string }) {
  const has = useHas("UNITS"), { busy, error, act } = useAct();
  const [units, setUnits] = useState<Unit[] | null>(null);
  const [adding, setAdding] = useState(false);
  useEffect(() => { api<Unit[]>(`/listings/${listingId}/units`).then(setUnits).catch(() => undefined); }, [listingId]);
  if (!has) return <Upgrade feature="UNITS" />;
  if (!units) return null;
  const run = (path: string, method: string, json?: unknown) => act(async () => { setUnits(await api<Unit[]>(`/listings/${listingId}/units${path}`, { method, json })); });

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget), first = latinDigits(String(f.get("from"))).trim(), last = latinDigits(String(f.get("to"))).trim();
    const many = /^\d+$/.test(first) && /^\d+$/.test(last) && Number(last) > Number(first);
    const names = many ? Array.from({ length: Math.min(300, Number(last) - Number(first) + 1) }, (_, i) => String(Number(first) + i)) : [first];
    if (await run("", "POST", names.map((name) => ({ name, rooms: num(f, "rooms"), areaSqm: num(f, "area"), price: num(f, "price") })))) setAdding(false);
  }
  const free = units.filter((u) => u.status === "FREE").length;
  return (
    <section className="card" aria-labelledby="units-h" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2 id="units-h">{units.length ? t`الوحدات، المتاح ${free} من ${units.length}` : t("الوحدات")}</h2>
        {!adding && <button type="button" className="btn" onClick={() => setAdding(true)}>{t("أضف وحدات")}</button>}
      </div>
      {adding && (
        <form onSubmit={(e) => void add(e)} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
          <div className="grid3">
            <label className="f">{t("من رقم")}<input name="from" type="text" required maxLength={40} /></label>
            <label className="f">{t("إلى رقم")}<input name="to" type="text" inputMode="numeric" /></label>
            <label className="f">{t("السعر بالريال")}<input name="price" type="text" inputMode="numeric" required /></label>
            <label className="f">{t("الغرف")}<input name="rooms" type="text" inputMode="numeric" /></label>
            <label className="f">{t("المساحة (م²)")}<input name="area" type="text" inputMode="decimal" /></label>
          </div>
          <div className="row"><button className="btn primary" disabled={busy}>{t("حفظ")}</button><button type="button" className="btn" onClick={() => setAdding(false)}>{t("إلغاء")}</button></div>
        </form>
      )}
      {error && <p className="err" role="alert">{error}</p>}
      {units.length > 0 && (
        <Table head={[t("الوحدة"), t("الغرف"), t("السعر"), t("الحالة"), ""]}>
          {units.map((u) => (
            <tr key={u.id}>
              <td><b>{u.name}</b>{u.areaSqm != null && <div className="small muted">{t`${fmt(u.areaSqm)} م²`}</div>}</td>
              <td className="num">{u.rooms ?? "—"}</td>
              <td className="num">{t`${fmt(u.price)} ريال`}</td>
              <td><select aria-label={t`حالة ${u.name}`} value={u.status} disabled={busy} onChange={(e) => void run(`/${u.id}`, "PUT", { status: e.target.value })}>
                <option value="FREE">{t("متاحة")}</option><option value="HELD">{t("محجوزة")}</option><option value="TAKEN">{t("راحت")}</option></select></td>
              <td><div className="rowbtns"><Sure ask={t("تأكيد")} onSure={() => run(`/${u.id}`, "DELETE")}>{t("حذف")}</Sure></div></td>
            </tr>
          ))}
        </Table>
      )}
    </section>
  );
}
