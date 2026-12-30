"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, timeAgoAr, type MediationState } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../session";

/** The brokerage contract with the owner: when it ends, and asking them to go on. */
export function MediationBox({ listingId }: { listingId: string }) {
  const has = useHas("MEDIATION"), { busy, note, error, act } = useAct();
  const [m, setM] = useState<MediationState | null>(null);
  const [ends, setEnds] = useState("");
  const show = (x: MediationState) => { setM(x); setEnds(x.endsOn ?? ""); };
  useEffect(() => { api<MediationState>(`/listings/${listingId}/mediation`).then(show).catch(() => undefined); }, [listingId]);
  if (!has) return <Upgrade feature="MEDIATION" />;
  if (!m) return null;

  const changed = ends !== (m.endsOn ?? "");
  function save(e: FormEvent) {
    e.preventDefault();
    void act(async () => { show(await api<MediationState>(`/listings/${listingId}/mediation`, { method: "PUT", json: { endsOn: ends || null } })); return "انحفظ"; });
  }
  return (
    <form className="card" onSubmit={save} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>عقد الوساطة</h2>
      <div className="grid2"><label className="f">نهاية العقد (ميلادي)<input type="date" value={ends} onChange={(e) => setEnds(e.target.value)} /></label></div>
      {m.preview && !changed && <figure className="ownerreport"><figcaption className="small muted">رسالة المالك</figcaption><blockquote>{m.preview}</blockquote></figure>}
      {m.askedAt && <p className="small" role="status">{m.answer === "RENEW" ? "المالك يبي يجدد" : m.answer === "STOP" ? "المالك ما يبي يجدد" : `وصلت المالك ${timeAgoAr(m.askedAt)}، وننتظر رده`}</p>}
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
      <div className="row">
        <button className="btn primary" disabled={busy || !changed}>حفظ</button>
        {m.preview && !changed && !m.askedAt && <button type="button" className="btn" disabled={busy}
          onClick={() => void act(async () => { show(await api<MediationState>(`/listings/${listingId}/mediation/ask`, { method: "POST" })); })}>أرسلها للمالك</button>}
      </div>
    </form>
  );
}
