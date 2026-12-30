"use client";

import Link from "next/link";
import { FormEvent, useEffect, useState } from "react";
import { Few } from "@/components/Few";
import { Status, type Tone } from "@/components/Status";
import { Sure } from "@/components/Sure";
import { Upgrade } from "@/components/Upgrade";
import { api, customersAr, type OpenHouse } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../../../session";

const SAID: Record<OpenHouse["guests"][number]["status"], [string, Tone]> = { COMING: ["بيحضر", "ok"], INVITED: ["ما رد", "plain"], DECLINED: ["ما يقدر", "idle"], FAILED: ["ما وصلته", "bad"] };
const tomorrow = () => new Date(Date.now() + 86_400_000).toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });

/** يوم مفتوح: a few hours, and everyone waiting for one like it invited. */
export function OpenHouseBox({ listingId }: { listingId: string }) {
  const has = useHas("OPEN_HOUSES"), { busy, note, error, act } = useAct();
  const [h, setH] = useState<OpenHouse | null>(null);
  const load = () => api<OpenHouse>(`/listings/${listingId}/open-house`).then(setH);
  useEffect(() => { api<OpenHouse>(`/listings/${listingId}/open-house`).then(setH).catch(() => undefined); }, [listingId]);
  if (!has) return <Upgrade feature="OPEN_HOUSES" />;
  if (!h || (!h.when && h.canInvite === 0)) return null;

  function open(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void act(async () => { setH(await api<OpenHouse>(`/listings/${listingId}/open-house`, { method: "POST", json: { date: f.get("date"), from: f.get("from"), to: f.get("to") } })); });
  }
  const coming = h.guests.filter((g) => g.status === "COMING").length;
  return (
    <section className="card" aria-labelledby="open-h" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2 id="open-h">{h.when ? `يوم مفتوح ${h.when}` : "يوم مفتوح"}</h2>
      {h.when ? (
        <>
          <p className="small" style={{ margin: 0 }}>{`دعينا ${customersAr(h.guests.filter((g) => g.status !== "FAILED").length)}، وبيحضر ${coming}`}</p>
          <Few kind="glance">{h.guests.map((g) => (
            <div key={g.conversationId} className="row" style={{ justifyContent: "space-between" }}>
              <Link href={`/inbox?c=${g.conversationId}`}>{g.name ?? "عميل بلا اسم"}</Link>
              <Status tone={SAID[g.status][1]}>{SAID[g.status][0]}</Status>
            </div>
          ))}</Few>
          <div className="row"><Sure ask="تأكيد الإلغاء" onSure={() => act(async () => {
            const { notTold } = await api<{ notTold: number }>(`/listings/${listingId}/open-house`, { method: "DELETE" });
            await load();
            return notTold ? `انلغى، وما وصل ${customersAr(notTold)}. كلمهم بنفسك` : "انلغى، وبلغنا اللي بيحضرون";
          })}>إلغاء اليوم المفتوح</Sure></div>
        </>
      ) : (
        <form onSubmit={open} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
          <div className="grid3">
            <label className="f">اليوم<input name="date" type="date" required defaultValue={tomorrow()} min={tomorrow()} /></label>
            <label className="f">من<input name="from" type="time" required defaultValue="16:00" /></label>
            <label className="f">إلى<input name="to" type="time" required defaultValue="18:00" /></label>
          </div>
          <div className="row"><button className="btn primary" disabled={busy}>{busy ? "جار الإرسال…" : `ادع ${customersAr(h.canInvite)}`}</button><span className="small muted">رسوم الرسائل على واتساب مكتبك</span></div>
        </form>
      )}
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
    </section>
  );
}
