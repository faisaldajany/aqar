"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, fmt, localPhone, timeAgoAr, type Offer } from "@/lib/api";

/** Properties owners offered on WhatsApp, waiting for the office. */
export default function OffersPage() {
  const has = useHas("OFFERS");
  const [list, setList] = useState<Offer[] | null>(null);
  const [error, setError] = useState("");
  const load = useCallback(() => api<Offer[]>("/offers").then(setList).catch(() => setError("تعذر تحميل العروض")), []);
  useEffect(() => { void load(); }, [load]);

  async function dismiss(o: Offer) {
    try {
      await api(`/offers/${o.id}/dismiss`, { method: "POST" });
      await load();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
    }
  }

  const open = list?.filter((o) => o.status === "OPEN") ?? [], done = list?.filter((o) => o.status !== "OPEN") ?? [];
  return (
    <>
      <h1>عروض الملاك</h1>
      {error && <p className="err" role="alert">{error}</p>}
      {!has && <Upgrade feature="OFFERS" />}
      {!list ? !error && <p className="muted">جار التحميل…</p> : open.length === 0 ? has && (
        <section className="card emptystate">
          <h2>ما فيه عروض تنتظرك</h2>
          <p className="muted">إذا راسلك مالك يبي يبيع أو يأجر عقاره، يسأله حداء عن التفاصيل والصور ويحطها هنا</p>
        </section>
      ) : open.map((o) => <OfferCard key={o.id} o={o} onDismiss={() => void dismiss(o)} />)}
      {done.length > 0 && (
        <section aria-labelledby="done-h">
          <h2 id="done-h">آخر 30 يوم</h2>
          <div className="tbl"><table><tbody>
            {done.map((o) => (
              <tr key={o.id}>
                <td><b>{name(o)}</b></td><td>{o.ownerName ?? "مالك"}</td>
                <td>{o.status === "ACCEPTED" ? <span className="pill p-ok">صار ضمن عقاراتك</span> : <span className="pill p-idle">ما ناسبك</span>}</td>
                <td className="small muted">{timeAgoAr(o.createdAt)}</td>
              </tr>
            ))}
          </tbody></table></div>
        </section>
      )}
    </>
  );
}

const name = (o: Offer) => [o.propertyType ?? "عقار", o.purpose === "SALE" ? "للبيع" : o.purpose === "RENT" ? "للإيجار" : null, o.district ? `في ${o.district}` : null].filter(Boolean).join(" ");

function OfferCard({ o, onDismiss }: { o: Offer; onDismiss: () => void }) {
  const facts = [o.price ? `${fmt(o.price)} ريال${o.purpose === "RENT" ? " بالسنة" : ""}` : null, o.areaSqm ? `${fmt(o.areaSqm)} م²` : null, o.rooms ? `${o.rooms} غرف` : null].filter(Boolean);
  const missing = [!o.price && "السعر", !o.areaSqm && "المساحة", o.photos.length === 0 && "الصور"].filter(Boolean);
  return (
    <article className="card offer">
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2>{name(o)}</h2>
        <span className="small muted">{timeAgoAr(o.createdAt)}</span>
      </div>
      {facts.length > 0 && <p style={{ margin: 0 }}>{facts.join("، ")}</p>}
      {o.details && <p className="muted" style={{ margin: 0 }}>{o.details}</p>}
      {o.photos.length > 0 && (
        <div className="photos">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          {o.photos.map((p) => <img key={p} src={/^\/_next\//.test(p) ? p : `/api/offers/${o.id}/photos/${p}`} alt="" loading="lazy" />)}
        </div>
      )}
      <p className="small muted" style={{ margin: 0 }}>{o.ownerName ?? "المالك"}، <bdi className="mono">{localPhone(o.ownerPhone)}</bdi>{missing.length > 0 && `، ما ذكر ${missing.join(" و")}`}</p>
      <div className="row">
        <Link className="btn primary" href={`/listings?offer=${o.id}`}>أضفه لعقاراتي</Link>
        <Link className="btn" href={`/inbox?c=${o.conversationId}`}>المحادثة</Link>
        <button type="button" className="btn" onClick={onDismiss}>ما يناسبني</button>
      </div>
      <p className="small muted" style={{ margin: 0 }}>تحتاج رقم ترخيص الإعلان لإضافته، وتنتقل معه الصور وبيانات المالك</p>
    </article>
  );
}
