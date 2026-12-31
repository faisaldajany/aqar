"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Few } from "@/components/Few";
import { Status, type Tone } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, customersAr, fmt, localPhone, timeAgoAr, type Listing, type PartnerPage, type PartnerRequest, type SharedListing } from "@/lib/api";
import { priceText } from "@/lib/price";
import { useHas } from "../session";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

type Run = (path: string, init: RequestInit & { json?: unknown }) => Promise<boolean>;
const STATUS: Record<PartnerRequest["status"], [string, Tone]> = { PENDING: [t("ينتظر الرد"), "warn"], ACCEPTED: [t("متفقين"), "ok"], REJECTED: [t("اعتذر"), "idle"], CLOSED: [t("انتهى"), "idle"] };
const facts = (l: SharedListing) => [priceText(l), l.areaSqm ? t`${fmt(l.areaSqm)} م²` : null, l.rooms ? t`${l.rooms} غرف` : null].filter(Boolean).join(t("، "));

/** Offices working together: one has the property, the other the customer. No customer's details are shown on either side. */
export default function PartnersPage() {
  const has = useHas("PARTNERS");
  const [d, setD] = useState<PartnerPage | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<PartnerPage>("/partners").then(setD).catch((e) => setError(e instanceof ApiError ? e.message : t("تعذر التحميل"))); }, []);

  const run: Run = async (path, init) => {
    setBusy(true);
    setError("");
    try {
      setD(await api<PartnerPage>(`/partners${path}`, init));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const open = d?.requests.filter((r) => r.status === "PENDING" || r.status === "ACCEPTED") ?? [], past = d?.requests.filter((r) => r.status === "REJECTED" || r.status === "CLOSED") ?? [];
  const asked = new Set(d?.requests.filter((r) => !r.incoming && (r.status === "PENDING" || r.status === "ACCEPTED")).map((r) => r.listingId));
  return (
    <>
      <h1>{t("التعاون بين المكاتب")}</h1>
      {!has && <Upgrade feature="PARTNERS" />}
      {error && <p className="err" role="alert">{error}</p>}
      {!d ? !error && <p className="muted">{t("جار التحميل…")}</p> : (
        <>
          {open.length > 0 && (
            <section className="stacked" aria-labelledby="req-h">
              <h2 id="req-h">{t("الطلبات")}</h2>
              <Few kind="glance" className="stacked">{open.map((r) => <Request key={r.id} r={r} busy={busy} run={run} />)}</Few>
            </section>
          )}
          {has && (
            <section className="card stacked" aria-labelledby="off-h">
              <h2 id="off-h">{t("عقارات المكاتب الثانية")}</h2>
              {d.offered.length === 0 ? <p className="muted" style={{ margin: 0 }}>{t("ما فيه مكتب شارك عقاراته لين الحين")}</p> : (
                <Table head={[t("العقار"), t("السعر"), t("عملاؤك له"), t("نصيبك من العمولة"), t("المكتب"), ""]}>
                  {d.offered.map(({ listing: l, office, customers }) => (
                    <tr key={l.listingId}>
                      <td>{named(l.title)}<div className="small muted">{named(l.district)}</div></td><td>{facts(l)}</td>
                      <td>{customers > 0 ? <Status tone="ok">{customersAr(customers)}</Status> : <span className="muted">{t("لا أحد الحين")}</span>}</td><td className="num">{t`${l.sharePercent}٪`}</td><td>{office}</td>
                      <td>{asked.has(l.listingId) ? <Status>{t("طلبته")}</Status> : <button type="button" className="btn" disabled={busy} onClick={() => void run("/requests", { method: "POST", json: { listingId: l.listingId } })}>{t("عندي عميل")}</button>}</td>
                    </tr>
                  ))}
                </Table>
              )}
            </section>
          )}
          <section className="card stacked" aria-labelledby="mine-h">
            <h2 id="mine-h">{t("عقاراتك المشاركة")}</h2>
            {d.mine.length > 0 && (
              <Table head={[t("العقار"), t("السعر"), t("نصيب المكتب الثاني"), ""]}>
                {d.mine.map((l) => (
                  <tr key={l.listingId}>
                    <td>{named(l.title)}<div className="small muted">{named(l.district)}</div></td><td>{facts(l)}</td><td className="num">{t`${l.sharePercent}٪`}{!l.onMarket && <> <Status tone="idle">{t("غير معروض")}</Status></>}</td>
                    <td><button type="button" className="btn" disabled={busy} onClick={() => void run(`/listings/${l.listingId}`, { method: "DELETE" })}>{t("أوقف المشاركة")}</button></td>
                  </tr>
                ))}
              </Table>
            )}
            {has && <Share shared={new Set(d.mine.map((l) => l.listingId))} busy={busy} run={run} />}
          </section>
          {past.length > 0 && (
            <section aria-labelledby="past-h">
              <h2 id="past-h">{t("طلبات سابقة")}</h2>
              <Table head={[]} kind="glance">
                {past.map((r) => <tr key={r.id}><td>{named(r.title)}</td><td>{r.office}</td><td><Status tone={STATUS[r.status][1]}>{r.status === "REJECTED" && r.incoming ? t("اعتذرت") : STATUS[r.status][0]}</Status></td><td className="small muted">{timeAgoAr(r.createdAt)}</td></tr>)}
              </Table>
            </section>
          )}
        </>
      )}
    </>
  );
}

function Request({ r, busy, run }: { r: PartnerRequest; busy: boolean; run: Run }) {
  const go = (what: string) => () => void run(`/requests/${r.id}/${what}`, { method: "POST" });
  const [text, tone] = STATUS[r.status];
  return (
    <article className="card offer">
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h3>{r.incoming ? t`${r.office} عنده عميل لـ«${named(r.title)}»` : t`طلبت «${named(r.title)}» من ${r.office}`}</h3>
        <Status tone={tone}>{r.incoming && r.status === "PENDING" ? t("ينتظر ردك") : text}</Status>
      </div>
      <p className="listed" style={{ margin: 0 }}>
        <span>{named(r.district)}</span><span>{r.incoming ? t`نصيبهم ${r.sharePercent}٪ من العمولة` : t`نصيبك ${r.sharePercent}٪ من العمولة`}</span>
        {r.incoming && r.customers > 0 && <span>{t`له ${customersAr(r.customers)} عندهم`}</span>}<span>{t`رخصة فال ${r.falLicense}`}</span>
      </p>
      {r.note && <p className="muted" style={{ margin: 0 }}>{r.note}</p>}
      <div className="row">
        {r.status === "PENDING" && r.incoming && <><button type="button" className="btn primary" disabled={busy} onClick={go("accept")}>{t("وافق وأعطهم رقمك")}</button><button type="button" className="btn" disabled={busy} onClick={go("reject")}>{t("اعتذر")}</button></>}
        {r.status === "ACCEPTED" && (
          <>
            {r.whatsapp && <a className="btn primary" href={`https://wa.me/${r.whatsapp}`} target="_blank" rel="noopener noreferrer">{t("راسلهم")}{" "}<bdi className="mono">{localPhone(r.whatsapp)}</bdi></a>}
            {r.url && <a className="btn" href={r.url} target="_blank" rel="noopener noreferrer">{t("صفحة العقار")}</a>}
            <button type="button" className="btn" disabled={busy} onClick={go("close")}>{t("انتهينا")}</button>
          </>
        )}
      </div>
    </article>
  );
}

function Share({ shared, busy, run }: { shared: Set<string>; busy: boolean; run: Run }) {
  const [all, setAll] = useState<Listing[]>([]);
  useEffect(() => { api<Listing[]>("/listings").then(setAll).catch(() => undefined); }, []);
  const left = all.filter((l) => l.status === "ACTIVE" && !shared.has(l.id));
  if (left.length === 0) return null;

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget, f = new FormData(form);
    if (await run(`/listings/${String(f.get("listing"))}`, { method: "PUT", json: { percent: Number(f.get("percent")), ownerAllows: f.get("allows") === "on" } })) form.reset();
  }

  return (
    <form className="stacked" onSubmit={(e) => void submit(e)}>
      <div className="grid2">
        <label className="f" htmlFor="sh-l">{t("العقار")}<select id="sh-l" name="listing" required>{left.map((l) => <option key={l.id} value={l.id}>{t`${named(l.title)}، ${named(l.district)}`}</option>)}</select></label>
        <label className="f" htmlFor="sh-p">{t("نصيب المكتب اللي يجيب العميل")}<select id="sh-p" name="percent" defaultValue="50">{[30, 40, 50, 60, 70].map((p) => <option key={p} value={p}>{t`${p}٪ من العمولة`}</option>)}</select></label>
      </div>
      <label className="check"><input type="checkbox" name="allows" required />{t("عقدي مع المالك ما يمنع التعاون مع مكتب ثاني")}</label>
      <div><button className="btn primary" disabled={busy}>{t("شارك العقار")}</button></div>
    </form>
  );
}
