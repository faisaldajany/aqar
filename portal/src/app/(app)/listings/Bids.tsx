"use client";

import Link from "next/link";
import { FormEvent, useState } from "react";
import { api, ApiError, fmt, latinDigits, type Bid, type Listing } from "@/lib/api";
import { Few } from "@/components/Few";
import { Status } from "@/components/Status";

/** The bids customers made on a listing that is على السوم, and one the office got itself. An accepted bid is the listing's price from then on. */
export function Bids({ l, bids, onChange }: { l: Listing; bids: Bid[]; onChange: () => Promise<void> }) {
  const [busy, setBusy] = useState(false);
  const [adding, setAdding] = useState(false);
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");

  async function run(call: () => Promise<string>) {
    setBusy(true);
    setNote("");
    try {
      setNote(await call());
      await onChange();
      return true;
    } catch (e) {
      setNote(e instanceof ApiError ? e.message : "تعذر الحفظ");
      return false;
    } finally {
      setBusy(false);
    }
  }
  const accept = (b: Bid) => run(async () => {
    const x = await api<{ told: boolean }>(`/bids/${b.id}/accept`, { method: "POST" });
    return x.told ? "اعتمدتها وبلغنا العميل" : "اعتمدتها، وبلغ العميل بنفسك لأن آخر رسالة منه قبل أكثر من 24 ساعة";
  });
  const reject = (b: Bid) => run(async () => { await api(`/bids/${b.id}/reject`, { method: "POST" }); return ""; });
  async function add(e: FormEvent) {
    e.preventDefault();
    const x = Number(latinDigits(amount).replace(/[^\d.]/g, ""));
    if (await run(async () => { await api(`/listings/${l.id}/bid`, { method: "POST", json: { amount: x } }); return ""; })) {
      setAdding(false);
      setAmount("");
    }
  }

  return (
    <div className="bids small">
      <Few kind="aside" className="bids">{bids.map((b) => (
        <div key={b.id} className="bid">
          <span><Link href={`/inbox?c=${b.conversationId}`}>{b.customer ?? "عميل"}</Link> سامها <b>{fmt(b.amount)}</b>{b.reachesLimit && <Status tone="ok">، ووصلت الحد</Status>}</span>
          <span className="rowbtns">
            <button type="button" className="btn primary" disabled={busy} onClick={() => void accept(b)}>اعتمد</button>
            <button type="button" className="btn" disabled={busy} onClick={() => void reject(b)}>ارفض</button>
          </span>
        </div>
      ))}</Few>
      {adding ? (
        <form className="bid" onSubmit={add}>
          <input type="text" inputMode="numeric" aria-label="مبلغ السومة" autoFocus required value={amount} onChange={(e) => setAmount(e.target.value)} />
          <span className="rowbtns"><button className="btn primary" disabled={busy}>حفظ</button><button type="button" className="btn" onClick={() => setAdding(false)}>إلغاء</button></span>
        </form>
      ) : <button type="button" className="linkbtn" onClick={() => setAdding(true)}>حدث السومة</button>}
      {note && <span role="status">{note}</span>}
    </div>
  );
}
