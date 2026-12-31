"use client";

import Link from "next/link";
import { FormEvent, useState } from "react";
import { api, ApiError, fmt, latinDigits, timeAgoAr, type Bid, type Listing } from "@/lib/api";
import { useHas } from "../session";
import { Few } from "@/components/Few";
import { Status } from "@/components/Status";
import { t } from "@/lib/i18n";

/** The owner has it and may still answer. */
const waiting = (b: Bid) => !!b.ownerAskedAt && (!b.ownerAnswer || b.ownerAnswer === "ASKED_PRICE");

function ownerSaid(b: Bid): string {
  switch (b.ownerAnswer) {
    case "PRICE": return t`يناسب المالك ${fmt(b.ownerPrice ?? 0)}`;
    case "YES": return t("المالك موافق");
    case "NO": return t("المالك ما وافق");
    case "OTHER": return t("المالك رد عليك في المحادثات");
    default: return t`عند المالك ${timeAgoAr(b.ownerAskedAt!)}`;
  }
}

/** The bids customers made on a listing that is على السوم, and one the office got itself. An accepted bid is the listing's price from then on. */
export function Bids({ l, bids, onChange }: { l: Listing; bids: Bid[]; onChange: () => Promise<void> }) {
  const asks = useHas("OWNER_BIDS");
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
      setNote(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
      return false;
    } finally {
      setBusy(false);
    }
  }
  const accept = (b: Bid) => run(async () => {
    const x = await api<{ told: boolean }>(`/bids/${b.id}/accept`, { method: "POST" });
    return x.told ? t("اعتمدتها وبلغنا العميل") : t("اعتمدتها، وبلغ العميل بنفسك لأن آخر رسالة منه قبل أكثر من 24 ساعة");
  });
  const reject = (b: Bid) => run(async () => { await api(`/bids/${b.id}/reject`, { method: "POST" }); return ""; });
  const ask = (b: Bid) => run(async () => { await api(`/bids/${b.id}/ask-owner`, { method: "POST" }); return t("وصلت المالك"); });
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
          <span><Link href={`/inbox?c=${b.conversationId}`}>{b.customer ?? t("عميل")}</Link>{" "}{t("سامها")}{" "}<b>{fmt(b.amount)}</b>{b.reachesLimit && <Status tone="ok">{t("، ووصلت الحد")}</Status>}</span>
          <span className="rowbtns">
            <button type="button" className="btn primary" disabled={busy} onClick={() => void accept(b)}>{t("اعتمد")}</button>
            <button type="button" className="btn" disabled={busy} onClick={() => void reject(b)}>{t("ارفض")}</button>
          </span>
          {asks && b.hasOwner && !waiting(b) && <button type="button" className="btn" disabled={busy} onClick={() => void ask(b)}>{t("اسأل المالك")}</button>}
          {b.ownerAskedAt && <Status tone={b.ownerAnswer === "PRICE" ? "ok" : "warn"}>{ownerSaid(b)}</Status>}
        </div>
      ))}</Few>
      {adding ? (
        <form className="bid" onSubmit={add}>
          <input type="text" inputMode="numeric" aria-label={t("مبلغ السومة")} autoFocus required value={amount} onChange={(e) => setAmount(e.target.value)} />
          <span className="rowbtns"><button className="btn primary" disabled={busy}>{t("حفظ")}</button><button type="button" className="btn" onClick={() => setAdding(false)}>{t("إلغاء")}</button></span>
        </form>
      ) : <button type="button" className="linkbtn" onClick={() => setAdding(true)}>{t("حدث السومة")}</button>}
      {note && <span role="status">{note}</span>}
    </div>
  );
}
