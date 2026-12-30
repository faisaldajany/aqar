"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Few } from "@/components/Few";
import { Status, type Tone } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, customersAr, fmt, localPhone, timeAgoAr, type Listing, type PartnerPage, type PartnerRequest, type SharedListing } from "@/lib/api";
import { priceText } from "@/lib/price";
import { useHas } from "../session";

type Run = (path: string, init: RequestInit & { json?: unknown }) => Promise<boolean>;
const STATUS: Record<PartnerRequest["status"], [string, Tone]> = { PENDING: ["ينتظر الرد", "warn"], ACCEPTED: ["متفقين", "ok"], REJECTED: ["اعتذر", "idle"], CLOSED: ["انتهى", "idle"] };
const facts = (l: SharedListing) => [priceText(l), l.areaSqm ? `${fmt(l.areaSqm)} م²` : null, l.rooms ? `${l.rooms} غرف` : null].filter(Boolean).join("، ");

/** Offices working together: one has the property, the other the customer. No customer's details are shown on either side. */
export default function PartnersPage() {
  const has = useHas("PARTNERS");
  const [d, setD] = useState<PartnerPage | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<PartnerPage>("/partners").then(setD).catch((e) => setError(e instanceof ApiError ? e.message : "تعذر التحميل")); }, []);

  const run: Run = async (path, init) => {
    setBusy(true);
    setError("");
    try {
      setD(await api<PartnerPage>(`/partners${path}`, init));
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
      return false;
    } finally {
      setBusy(false);
    }
  };

  const open = d?.requests.filter((r) => r.status === "PENDING" || r.status === "ACCEPTED") ?? [], past = d?.requests.filter((r) => r.status === "REJECTED" || r.status === "CLOSED") ?? [];
  const asked = new Set(d?.requests.filter((r) => !r.incoming && (r.status === "PENDING" || r.status === "ACCEPTED")).map((r) => r.listingId));
  return (
    <>
      <h1>التعاون بين المكاتب</h1>
      {!has && <Upgrade feature="PARTNERS" />}
      {error && <p className="err" role="alert">{error}</p>}
      {!d ? !error && <p className="muted">جار التحميل…</p> : (
        <>
          {open.length > 0 && (
            <section className="stacked" aria-labelledby="req-h">
              <h2 id="req-h">الطلبات</h2>
              <Few kind="glance" className="stacked">{open.map((r) => <Request key={r.id} r={r} busy={busy} run={run} />)}</Few>
            </section>
          )}
          {has && (
            <section className="card stacked" aria-labelledby="off-h">
              <h2 id="off-h">عقارات المكاتب الثانية</h2>
              {d.offered.length === 0 ? <p className="muted" style={{ margin: 0 }}>ما فيه مكتب شارك عقاراته لين الحين</p> : (
                <Table head={["العقار", "المكتب", "السعر", "نصيبك من العمولة", "عملاؤك له", ""]}>
                  {d.offered.map(({ listing: l, office, customers }) => (
                    <tr key={l.listingId}>
                      <td>{l.title}<div className="small muted">{l.district}</div></td><td>{office}</td><td>{facts(l)}</td><td className="num">{`${l.sharePercent}٪`}</td>
                      <td>{customers > 0 ? <Status tone="ok">{customersAr(customers)}</Status> : <span className="muted">لا أحد الحين</span>}</td>
                      <td>{asked.has(l.listingId) ? <Status>طلبته</Status> : <button type="button" className="btn" disabled={busy} onClick={() => void run("/requests", { method: "POST", json: { listingId: l.listingId } })}>عندي عميل</button>}</td>
                    </tr>
                  ))}
                </Table>
              )}
            </section>
          )}
          <section className="card stacked" aria-labelledby="mine-h">
            <h2 id="mine-h">عقاراتك المشاركة</h2>
            {d.mine.length > 0 && (
              <Table head={["العقار", "السعر", "نصيب المكتب الثاني", ""]}>
                {d.mine.map((l) => (
                  <tr key={l.listingId}>
                    <td>{l.title}<div className="small muted">{l.district}</div></td><td>{facts(l)}</td><td className="num">{`${l.sharePercent}٪`}{!l.onMarket && <> <Status tone="idle">غير معروض</Status></>}</td>
                    <td><button type="button" className="btn" disabled={busy} onClick={() => void run(`/listings/${l.listingId}`, { method: "DELETE" })}>أوقف المشاركة</button></td>
                  </tr>
                ))}
              </Table>
            )}
            {has && <Share shared={new Set(d.mine.map((l) => l.listingId))} busy={busy} run={run} />}
          </section>
          {past.length > 0 && (
            <section aria-labelledby="past-h">
              <h2 id="past-h">طلبات سابقة</h2>
              <Table head={[]} kind="glance">
                {past.map((r) => <tr key={r.id}><td>{r.title}</td><td>{r.office}</td><td><Status tone={STATUS[r.status][1]}>{r.status === "REJECTED" && r.incoming ? "اعتذرت" : STATUS[r.status][0]}</Status></td><td className="small muted">{timeAgoAr(r.createdAt)}</td></tr>)}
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
        <h3>{r.incoming ? `${r.office} عنده عميل لـ«${r.title}»` : `طلبت «${r.title}» من ${r.office}`}</h3>
        <Status tone={tone}>{r.incoming && r.status === "PENDING" ? "ينتظر ردك" : text}</Status>
      </div>
      <p className="listed" style={{ margin: 0 }}>
        <span>{r.district}</span><span>{r.incoming ? `نصيبهم ${r.sharePercent}٪ من العمولة` : `نصيبك ${r.sharePercent}٪ من العمولة`}</span>
        {r.incoming && r.customers > 0 && <span>{`يناسب ${customersAr(r.customers)} عندهم`}</span>}<span>{`رخصة فال ${r.falLicense}`}</span>
      </p>
      {r.note && <p className="muted" style={{ margin: 0 }}>{r.note}</p>}
      <div className="row">
        {r.status === "PENDING" && r.incoming && <><button type="button" className="btn primary" disabled={busy} onClick={go("accept")}>وافق وأعطهم رقمك</button><button type="button" className="btn" disabled={busy} onClick={go("reject")}>اعتذر</button></>}
        {r.status === "ACCEPTED" && (
          <>
            {r.whatsapp && <a className="btn primary" href={`https://wa.me/${r.whatsapp}`} target="_blank" rel="noopener noreferrer">راسلهم <bdi className="mono">{localPhone(r.whatsapp)}</bdi></a>}
            {r.url && <a className="btn" href={r.url} target="_blank" rel="noopener noreferrer">صفحة العقار</a>}
            <button type="button" className="btn" disabled={busy} onClick={go("close")}>انتهينا</button>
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
        <label className="f" htmlFor="sh-l">العقار<select id="sh-l" name="listing" required>{left.map((l) => <option key={l.id} value={l.id}>{`${l.title}، ${l.district}`}</option>)}</select></label>
        <label className="f" htmlFor="sh-p">نصيب المكتب اللي يجيب العميل<select id="sh-p" name="percent" defaultValue="50">{[30, 40, 50, 60, 70].map((p) => <option key={p} value={p}>{`${p}٪ من العمولة`}</option>)}</select></label>
      </div>
      <label className="check"><input type="checkbox" name="allows" required />عقدي مع المالك ما يمنع التعاون مع مكتب ثاني</label>
      <div><button className="btn primary" disabled={busy}>شارك العقار</button></div>
    </form>
  );
}
