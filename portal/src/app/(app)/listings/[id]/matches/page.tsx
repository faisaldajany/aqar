"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../../../session";
import { api, ApiError, customersAr, fmt, TEMP_LABELS } from "@/lib/api";
import { priceText, type PriceType } from "@/lib/price";
import { Status } from "@/components/Status";
import { OpenHouseBox } from "./OpenHouseBox";
import { t, said } from "@/lib/i18n";
import { named } from "@/lib/names";

type Match = {
  conversationId: string; name: string | null; phone: string | null; need: string; budgetMax: number | null;
  temperature: "HOT" | "WARM" | "COLD"; why: string[]; alreadySent: boolean; lastAlertAt: string | null;
  windowOpen: boolean; suggested: boolean; mayWrite?: boolean;
};
type Data = {
  listing: { id: string; title: string; district: string; propertyType: string; purpose: "SALE" | "RENT"; price: number; priceType?: PriceType | null; status: string };
  matches: Match[];
};
type Result = { conversationId: string; sent: boolean; via: "TEXT" | "TEMPLATE" | null; error: string | null };


/** Customers a listing fits, picked and messaged in one go. */
export default function ListingMatches() {
  const { id } = useParams<{ id: string }>();
  const reach = useHas("REACH_OUT");
  const [data, setData] = useState<Data | null>(null);
  const [picked, setPicked] = useState<Set<string>>(new Set());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [results, setResults] = useState<Record<string, Result>>({});
  const [summary, setSummary] = useState("");

  useEffect(() => {
    api<Data>(`/listings/${id}/matches`).then((d) => {
      setData(d);
      setPicked(new Set(d.matches.filter((m) => m.suggested).map((m) => m.conversationId)));
    }).catch((e) => setError(e instanceof ApiError ? e.message : t("تعذر التحميل")));
  }, [id]);

  function toggle(cid: string) {
    setPicked((p) => {
      const n = new Set(p);
      if (n.has(cid)) n.delete(cid); else n.add(cid);
      return n;
    });
  }

  async function agree(cid: string) {
    setError("");
    try {
      await api(`/customers/${cid}/agreed`, { method: "POST" });
      setData((d) => d && { ...d, matches: d.matches.map((m) => (m.conversationId === cid ? { ...m, mayWrite: true } : m)) });
      setPicked((was) => new Set(was).add(cid));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    }
  }

  async function send() {
    setBusy(true);
    setError("");
    setSummary("");
    try {
      const r = await api<{ sent: number; results: Result[]; matches: Match[] }>(`/listings/${id}/matches/send`, {
        method: "POST", json: { conversationIds: [...picked] },
      });
      setResults(Object.fromEntries(r.results.map((x) => [x.conversationId, x])));
      setData((d) => d && { ...d, matches: r.matches });
      setPicked(new Set(r.results.filter((x) => !x.sent && !x.error?.includes("من قبل")).map((x) => x.conversationId)));
      const failed = r.results.length - r.sent;
      setSummary(t`أرسل إلى ${customersAr(r.sent)}${failed ? t`، وتعذر ${failed} (السبب بجانب كل عميل)` : ""}. الردود تصل إلى المحادثات، ويكمل الوكيل معهم`);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الإرسال"));
    } finally {
      setBusy(false);
    }
  }

  if (!data) return <p className="muted">{error || t("جار التحميل…")}</p>;
  const l = data.listing;
  const outside = data.matches.filter((m) => picked.has(m.conversationId) && !m.windowOpen).length;

  return (
    <>
      <p className="small"><Link href="/listings">{t("العقارات")}</Link> ←</p>
      <h1>{t("عملاء ينتظرون عقارا مثل هذا")}</h1>
      <div className="card">
        <b>{named(l.title)}</b>
        <div className="small muted">{t(l.propertyType)} {l.purpose === "SALE" ? t("للبيع") : t("للإيجار")} · {named(l.district)} · {priceText(l)}</div>
      </div>

      <OpenHouseBox listingId={id} />
      {data.matches.length === 0 ? (
        <section className="card emptystate">
          <h2>{t("لا عملاء مطابقون الآن")}</h2>
        </section>
      ) : (
        <>
          <ul className="matchlist">
            {data.matches.map((m) => {
              const r = results[m.conversationId];
              const [one, tc] = TEMP_LABELS[m.temperature];
              return (
                <li key={m.conversationId} className={m.alreadySent ? "sent" : ""}>
                  <label className="check">
                    <input type="checkbox" checked={picked.has(m.conversationId)} disabled={m.alreadySent || busy || m.mayWrite === false}
                           onChange={() => toggle(m.conversationId)} aria-label={t`اختر ${m.name ?? t("العميل")}`} />
                    <span className="who">
                      <Link href={`/inbox?c=${m.conversationId}`}><b>{m.name ?? t("عميل بلا اسم")}</b></Link>
                      {m.phone && <bdi className="mono small muted">{m.phone}</bdi>}
                    </span>
                  </label>
                  <div className="small">
                    <Status tone={tc}>{one}</Status> {m.why.join(" · ")}
                  </div>
                  <div className="small muted">
                    {m.alreadySent ? t("وصله هذا العقار") : m.mayWrite === false ? <>{t("من ملفك، وما أكدت موافقته على رسائلك")}{" "}<button type="button" className="linkbtn" onClick={() => void agree(m.conversationId)}>{t("وافق")}</button></> : m.windowOpen ? t("يرسل كرسالة عادية (راسلنا خلال 24 ساعة)") : t("يرسل بقالب «عقار جديد»")}
                    {!m.alreadySent && m.lastAlertAt && t(" · وصله عقار آخر قبل أيام")}
                  </div>
                  {r && <div className={r.sent ? "small ok" : "small err"} role="status">{r.sent ? t("أرسل ✓") : said(r.error ?? "")}</div>}
                </li>
              );
            })}
          </ul>
          {!reach ? <Upgrade feature="REACH_OUT" fact={t`${customersAr(data.matches.length)} طلبوا مثل هذا العقار`} /> : <div className="card" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
            <div className="row">
              <button className="btn primary" disabled={busy || picked.size === 0} onClick={() => void send()}>
                {busy ? t("جار الإرسال…") : t`أرسل إلى ${customersAr(picked.size)}`}
              </button>
              {summary && <span className="small" role="status">{summary}</span>}
            </div>
            <p className="small muted">
              {outside > 0 ? t`${outside} منهم رسالة تسويقية، رسومها على واتساب مكتبك` : ""}
            </p>
            {error && <p className="err" role="alert">{error}</p>}
          </div>}
        </>
      )}
    </>
  );
}
