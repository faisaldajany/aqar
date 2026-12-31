"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, fmt, localPhone, timeAgoAr, type Offer } from "@/lib/api";
import { priceText } from "@/lib/price";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { Few } from "@/components/Few";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

/** Properties owners offered on WhatsApp, waiting for the office. */
export default function OffersPage() {
  const has = useHas("OFFERS");
  const [list, setList] = useState<Offer[] | null>(null);
  const [error, setError] = useState("");
  const load = useCallback(() => api<Offer[]>("/offers").then(setList).catch(() => setError(t("تعذر تحميل العروض"))), []);
  useEffect(() => { void load(); }, [load]);

  async function dismiss(o: Offer) {
    try {
      await api(`/offers/${o.id}/dismiss`, { method: "POST" });
      await load();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    }
  }

  const open = list?.filter((o) => o.status === "OPEN") ?? [], done = list?.filter((o) => o.status !== "OPEN") ?? [];
  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}><h1>{t("عروض الملاك")}</h1><Link className="btn" href="/marketing">{t("انشر «مطلوب»")}</Link></div>
      {error && <p className="err" role="alert">{error}</p>}
      {!has && <Upgrade feature="OFFERS" />}
      {!list ? !error && <p className="muted">{t("جار التحميل…")}</p> : open.length === 0 ? has && (
        <section className="card emptystate">
          <h2>{t("ما فيه عروض تنتظرك")}</h2>
        </section>
      ) : <Few kind="list" className="stacked">{open.map((o) => <OfferCard key={o.id} o={o} onDismiss={() => void dismiss(o)} />)}</Few>}
      {done.length > 0 && (
        <section aria-labelledby="done-h">
          <h2 id="done-h">{t("آخر 30 يوم")}</h2>
          <Table head={[]}>
            {done.map((o) => (
              <tr key={o.id}>
                <td><b>{name(o)}</b></td><td>{o.ownerName ?? t("مالك")}</td>
                <td>{o.status === "ACCEPTED" ? <Status tone="ok">{t("صار ضمن عقاراتك")}</Status> : <Status tone="idle">{t("ما ناسبك")}</Status>}</td>
                <td className="small muted">{timeAgoAr(o.createdAt)}</td>
              </tr>
            ))}
          </Table>
        </section>
      )}
    </>
  );
}

const name = (o: Offer) => [t(o.propertyType ?? "عقار"), o.purpose === "SALE" ? t("للبيع") : o.purpose === "RENT" ? t("للإيجار") : null, o.district ? t`في ${named(o.district)}` : null].filter(Boolean).join(" ");

function OfferCard({ o, onDismiss }: { o: Offer; onDismiss: () => void }) {
  const facts = [o.price ? priceText({ ...o, price: o.price }) : o.priceType === "BID" ? t("على السوم") : null, o.areaSqm ? t`${fmt(o.areaSqm)} م²` : null, o.rooms ? t`${o.rooms} غرف` : null].filter(Boolean);
  const missing = [!o.price && t("السعر"), !o.areaSqm && t("المساحة"), o.photos.length === 0 && t("الصور")].filter(Boolean);
  return (
    <article className="card offer">
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2>{name(o)}</h2>
        <span className="small muted">{timeAgoAr(o.createdAt)}</span>
      </div>
      {facts.length > 0 && <p style={{ margin: 0 }}>{facts.join(t("، "))}</p>}
      {o.details && <p className="muted" style={{ margin: 0 }}>{o.details}</p>}
      {o.photos.length > 0 && (
        <div className="photos">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          {o.photos.map((p) => <img key={p} src={/^\/_next\//.test(p) ? p : `/api/offers/${o.id}/photos/${p}`} alt="" loading="lazy" />)}
        </div>
      )}
      <p className="small muted" style={{ margin: 0 }}>{o.ownerName ?? t("المالك")}{t("،")}{" "}<bdi className="mono">{localPhone(o.ownerPhone)}</bdi>{missing.length > 0 && t`، ما ذكر ${missing.join(t(" و"))}`}</p>
      <div className="row">
        <Link className="btn primary" href={`/listings?offer=${o.id}`}>{t("أضفه لعقاراتي")}</Link>
        <Link className="btn" href={`/inbox?c=${o.conversationId}`}>{t("المحادثة")}</Link>
        <button type="button" className="btn" onClick={onDismiss}>{t("ما يناسبني")}</button>
      </div>
    </article>
  );
}
