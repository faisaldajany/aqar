"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, riyadhDay, timeAgoAr, saudiMobile, type ListingOwner } from "@/lib/api";

const local = (p: string | null) => (p?.startsWith("966") ? `0${p.slice(3)}` : p ?? "");

/** The property's owner, and the weekly WhatsApp report they get about it. Saved on its own, apart from the listing. */
export function OwnerBox({ listingId }: { listingId: string }) {
  const has = useHas("OWNER_REPORTS"), asksOwner = useHas("OWNER_BIDS"), asksWhy = useHas("WHY_NOT");
  const [o, setO] = useState<ListingOwner | null>(null);
  const [page, setPage] = useState<{ url: string; lastViewedAt?: string | null } | null>(null);
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const [weekly, setWeekly] = useState(false);
  const [bids, setBids] = useState(false);
  const [reasons, setReasons] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState("");

  function show(x: ListingOwner) {
    setO(x);
    setName(x.name ?? "");
    setPhone(local(x.phone));
    setWeekly(x.weekly);
    setBids(!!x.bids);
    setReasons(!!x.reasons);
  }
  useEffect(() => { api<ListingOwner>(`/listings/${listingId}/owner`).then(show).catch(() => undefined); }, [listingId]);
  if (!o) return null;

  async function run(call: () => Promise<ListingOwner>, ok: (x: ListingOwner) => string) {
    setBusy(true);
    setError("");
    setDone("");
    try {
      const x = await call();
      show(x);
      setDone(ok(x));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
    } finally {
      setBusy(false);
    }
  }

  async function openPage(renew: boolean) {
    setError("");
    setDone("");
    try {
      setPage(await api<{ url: string; lastViewedAt?: string | null }>(`/listings/${listingId}/owner/link${renew ? "?renew=true" : ""}`, { method: "POST" }));
      if (renew) setDone("هذا رابط جديد، والقديم توقف");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر فتح الصفحة");
    }
  }

  function save(e: FormEvent) {
    e.preventDefault();
    const p = phone.trim() ? saudiMobile(phone) : null;
    if (phone.trim() && !p) {
      setError("اكتب جوال المالك مثل 0512345678");
      return;
    }
    void run(() => api<ListingOwner>(`/listings/${listingId}/owner`, { method: "PUT", json: { name, phone: p, weekly: weekly && !!p, bids: bids && !!p, reasons: reasons && !!p } }), () => "انحفظ");
  }

  const changed = name.trim() !== (o.name ?? "") || phone.trim() !== local(o.phone) || weekly !== o.weekly || bids !== !!o.bids || reasons !== !!o.reasons;
  return (
    <form className="card" onSubmit={save} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>مالك العقار</h2>
      <div className="grid2">
        <label className="f" htmlFor="oname">اسم المالك<input id="oname" type="text" maxLength={80} value={name} onChange={(e) => setName(e.target.value)} /></label>
        <label className="f" htmlFor="ophone">جوال المالك<input id="ophone" type="tel" dir="ltr" value={phone} onChange={(e) => setPhone(e.target.value)} /></label>
      </div>
      {!has && <Upgrade feature="OWNER_REPORTS" />}
      {has && <label className="check"><input type="checkbox" checked={weekly} disabled={!phone.trim()} onChange={(e) => setWeekly(e.target.checked)} />وافق المالك أن يوصله تقرير على واتساب كل أحد</label>}
      {asksOwner && <label className="check"><input type="checkbox" checked={bids} disabled={!phone.trim()} onChange={(e) => setBids(e.target.checked)} />وافق المالك أن توصله السومة على واتساب ويرد عليها</label>}
      {has && asksWhy && <label className="check"><input type="checkbox" checked={reasons} disabled={!phone.trim()} onChange={(e) => setReasons(e.target.checked)} />يشوف المالك في صفحته ليش ما كمل اللي عاينوا</label>}
      {has && o.preview && (
        <figure className="ownerreport">
          <figcaption className="small muted">{o.preview.empty ? "ما صار على العقار شي هذا الأسبوع، فما نرسل له تقرير" : "تقرير آخر 7 أيام"}</figcaption>
          {!o.preview.empty && <blockquote>{o.preview.text}</blockquote>}
        </figure>
      )}
      {o.last && <p className="small muted">{o.last.status === "SENT" ? `آخر تقرير وصله ${riyadhDay(o.last.at)}` : o.last.status === "FAILED" ? `آخر محاولة ما انرسلت: ${o.last.error}` : "جار الإرسال…"}</p>}
      {error && <p className="err" role="alert">{error}</p>}
      {done && <p className="small" role="status">{done}</p>}
      <div className="row">
        <button className="btn primary" disabled={busy || !changed}>حفظ بيانات المالك</button>
        {has && o.preview && !o.preview.empty && !changed && (
          <button type="button" className="btn" disabled={busy}
            onClick={() => void run(() => api<ListingOwner>(`/listings/${listingId}/owner/send`, { method: "POST" }), (x) => (x.sent ? "انرسل التقرير للمالك" : ""))}>أرسله الآن</button>
        )}
        {has && o.phone && !changed && !page && <button type="button" className="btn" disabled={busy} onClick={() => void openPage(false)}>صفحة المالك</button>}
      </div>
      {page && (
        <div className="pagelink">
          <p className="small muted" style={{ margin: 0 }}>{`${page.lastViewedAt ? `آخر مرة فتحها ${timeAgoAr(page.lastViewedAt)}` : "ما فتحها حتى الآن"}`}</p>
          <input readOnly dir="ltr" value={page.url} aria-label="رابط صفحة المالك" onFocus={(e) => e.target.select()} />
          <div className="row">
            <button type="button" className="btn primary" onClick={() => void navigator.clipboard.writeText(page.url).then(() => setDone("انتسخ الرابط"), () => setDone("انسخ الرابط من الخانة"))}>نسخ</button>
            <a className="btn" href={page.url} target="_blank" rel="noopener noreferrer">فتح</a>
            <button type="button" className="btn" onClick={() => void openPage(true)}>رابط جديد</button>
          </div>
        </div>
      )}
    </form>
  );
}
