"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useRef, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas, useOwner } from "../session";
import { api, ApiError, customersAr, daysUntil, fmt, type AqarDraft, type FollowUpState, type Listing, type ListingForm, type Offer, type PriceAdvice } from "@/lib/api";
import ImportWizard from "./ImportWizard";
import ListingFormView from "./ListingFormView";
import { ErrorNote, Field, Form, Submit } from "@/components/Form";
import { Notice } from "@/lib/errors";
import { BOOKMARK_VERSION, bookmarkletHref, MAX_LISTING_PHOTOS, PENDING_AD_KEY, readFacts, takePendingPhotos, type AdPayload } from "@/lib/adImport";

type Mode = { kind: "list" } | { kind: "import" } | { kind: "aqar"; pending?: AdPayload; files?: Blob[] }
  | { kind: "new"; initial?: Partial<ListingForm>; photos?: Blob[]; offer?: string } | { kind: "edit"; listing: Listing };

function licensePill(l: Listing) {
  const d = daysUntil(l.licenseExpiry);
  if (d < 0) return <span className="pill p-bad">منتهٍ · مخفي عن الوكيل</span>;
  if (d <= 7) return <span className="pill p-warn">ينتهي خلال {d} يوم</span>;
  return <span className="pill p-ok">ساري حتى {l.licenseExpiry}</span>;
}

type Interest = {
  listings: Record<string, { shown: number; cards: number; viewings: number }>;
  attention: { noInterest: number; noInterestIds: string[]; licenceEnding: number; noCard: number };
};

export default function ListingsPage() {
  return <Suspense fallback={null}><Listings /></Suspense>;
}

function Listings() {
  const owner = useOwner(), reach = useHas("REACH_OUT"), advises = useHas("PRICE_ADVICE");
  const params = useSearchParams();
  const tab = params.get("tab"), offerId = params.get("offer");
  const [listings, setListings] = useState<Listing[]>([]);
  const [mode, setMode] = useState<Mode>({ kind: "list" });
  const [filter, setFilter] = useState<"all" | "issues" | "nocard" | "quiet">(
    tab === "issues" || tab === "nocard" || tab === "quiet" ? tab : "all");
  const [interest, setInterest] = useState<Interest | null>(null);
  const [error, setError] = useState("");
  const [waiting, setWaiting] = useState<Record<string, number>>({});
  const [advice, setAdvice] = useState<Record<string, PriceAdvice>>({});
  const [drops, setDrops] = useState<Record<string, { was: number; waiting: number }>>({});

  const load = useCallback(async () => {
    try {
      setListings(await api<Listing[]>("/listings"));
    } catch {
      setError("تعذّر تحميل العقارات.");
    }
    if (!owner) return;
    // Customers each listing fits who have not been told about it yet.
    api<Record<string, number>>("/listings/matches").then(setWaiting).catch(() => undefined);
    api<Record<string, { was: number; waiting: number }>>("/listings/price-drops").then(setDrops).catch(() => undefined);
    api<Record<string, PriceAdvice>>("/listings/price-advice").then(setAdvice).catch(() => undefined);
    api<Interest>("/listings/interest?days=30").then(setInterest).catch(() => undefined);
  }, [owner]);

  useEffect(() => {
    void load();
  }, [load]);

  // From «عروض الملاك»: the form filled with what the owner told the agent.
  useEffect(() => {
    if (!offerId || !owner) return;
    api<Offer[]>("/offers").then((all) => {
      const o = all.find((x) => x.id === offerId && x.status === "OPEN");
      if (!o) return;
      setMode({ kind: "new", offer: o.id, initial: {
        title: [o.propertyType, o.rooms ? `${o.rooms} غرف` : null].filter(Boolean).join(" "), district: o.district ?? "", propertyType: o.propertyType ?? "",
        purpose: o.purpose ?? "SALE", price: o.price ?? 0, areaSqm: o.areaSqm, rooms: o.rooms, description: o.details,
      } });
    }).catch(() => undefined);
  }, [offerId, owner]);

  // An ad sent by «أرسل إلى حداء» (kept by /import-ad for this tab): open it straight away.
  useEffect(() => {
    let pending: AdPayload | null = null;
    try {
      const raw = sessionStorage.getItem(PENDING_AD_KEY);
      if (raw) {
        sessionStorage.removeItem(PENDING_AD_KEY);
        const p = JSON.parse(raw) as AdPayload;
        pending = { ...p, facts: readFacts(p.facts), version: typeof p.version === "number" ? p.version : 1 };
      }
    } catch {
      pending = null;
    }
    if (pending) setMode({ kind: "aqar", pending, files: takePendingPhotos() });
  }, []);

  const back = () => {
    if (offerId) window.history.replaceState(null, "", "/listings");
    setMode({ kind: "list" });
    void load();
  };

  async function setStatus(l: Listing, status: Listing["status"]) {
    await api(`/listings/${l.id}/status`, { method: "POST", json: { status } });
    void load();
  }

  if (mode.kind === "import") return <ImportWizard onDone={back} />;
  if (mode.kind === "aqar") return <AqarLink pending={mode.pending} files={mode.files} onDraft={(d, photos) => setMode({ kind: "new", initial: d, photos })} onCancel={back} />;
  if (mode.kind === "new") return <ListingFormView initial={mode.initial} pendingPhotos={mode.photos} onDone={back}
    onCreated={mode.offer ? async (id) => { await api(`/offers/${mode.offer}/accept`, { method: "POST", json: { listingId: id } }); } : undefined} />;
  if (mode.kind === "edit") return <ListingFormView id={mode.listing.id} initial={mode.listing} onDone={back} />;

  const totalWaiting = Object.values(waiting).reduce((t, n) => t + n, 0);
  const mostAsked = Math.max(0, ...Object.values(advice).map((a) => a.asked));
  const quiet = new Set(interest?.attention.noInterestIds ?? []);
  const shown = listings.filter((l) =>
    filter === "issues" ? daysUntil(l.licenseExpiry) <= 14
      : filter === "nocard" ? !(l.latitude != null) || l.uploadedPhotos + l.photoUrls.length === 0
        : filter === "quiet" ? quiet.has(l.id) : true);

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>العقارات</h1>
          <p className="small muted">الوكيل يعرض العقارات النشطة ذات الترخيص الساري فقط، مع رقم الترخيص وتاريخ انتهائه.</p>
        </div>
        {owner && <div className="row">
          <button className="btn primary" onClick={() => setMode({ kind: "import" })}>استيراد ملف</button>
          <button className="btn" onClick={() => setMode({ kind: "aqar" })}>من إعلان على عقار</button>
          <button className="btn" onClick={() => setMode({ kind: "new" })}>إضافة يدوياً</button>
        </div>}
      </div>
      {error && <p className="err">{error}</p>}
      {owner && (!reach ? <Upgrade feature="REACH_OUT" fact={totalWaiting > 0 ? `${customersAr(totalWaiting)} ينتظرون عقار مثل اللي عندك` : undefined} />
        : <AutoListings />)}
      {owner && reach && !advises && mostAsked > 0 && <Upgrade feature="PRICE_ADVICE" fact={`${customersAr(mostAsked)} طلبوا مثل عقار واحد عندك`} />}
      {reach && totalWaiting > 0 && (
        <div className="banner" role="status">
          <span><b>{customersAr(totalWaiting)}</b> {totalWaiting === 1 ? "سأل" : "سألوا"} عن عقار مثل عقاراتك ولم {totalWaiting === 1 ? "يصله" : "يصلهم"} بعد. اضغط «يطابق» بجانب العقار لترسله لهم برسالة واحدة.</span>
        </div>
      )}
      <div className="tabs" role="tablist">
        {(owner ? [["all", `الكل (${listings.length})`], ["issues", "تراخيص تنتهي خلال 14 يوماً"], ["nocard", "بلا موقع أو صور"],
           ["quiet", `بلا اهتمام${quiet.size ? ` (${quiet.size})` : ""}`]] as const : [["all", `الكل (${listings.length})`]] as const).map(([k, label]) => (
          <button key={k} className="tab" role="tab" aria-selected={filter === k} onClick={() => setFilter(k)}>{label}</button>
        ))}
      </div>
      {listings.length === 0 ? (
        <div className="card"><p>لا توجد عقارات بعد. ابدأ باستيراد ملف Excel الذي تستخدمونه، أو الصق رابط إعلان من عقار.</p></div>
      ) : (
        <div className="tbl">
          <table>
            <thead><tr><th>العقار</th><th>الغرض</th><th>السعر (ريال)</th><th>ترخيص الإعلان</th><th>بطاقة العقار</th><th>الحالة</th><th></th></tr></thead>
            <tbody>
              {shown.map((l) => (
                <tr key={l.id} style={{ opacity: l.status === "ACTIVE" ? 1 : 0.6 }}>
                  <td>
                    <b>{l.title}</b><div className="small muted">{l.district} · {l.propertyType}{l.areaSqm ? ` · ${fmt(l.areaSqm)} م²` : ""}{l.vacant ? "" : " · مسكون"}</div>
                    {interest && l.status === "ACTIVE" && <InterestLine i={interest.listings[l.id]} quiet={quiet.has(l.id)} />}
                    {l.status === "ACTIVE" && waiting[l.id] > 0 && (
                      <Link href={`/listings/${l.id}/matches`} className="pill p-acc" style={{ marginTop: 4 }}>يطابق {customersAr(waiting[l.id])}</Link>
                    )}
                  </td>
                  <td>{l.purpose === "SALE" ? "بيع" : "إيجار"}</td>
                  <td>{fmt(l.price)}{l.purpose === "RENT" && <span className="small muted"> سنوياً</span>}
                    {drops[l.id] && <PriceDrop id={l.id} drop={drops[l.id]} canSend={reach} onSent={load} />}
                    {advice[l.id]?.median != null && <AdviceLine a={advice[l.id]} price={l.price} />}</td>
                  <td><span className="mono">{l.adLicense}</span><br />{licensePill(l)}</td>
                  <td className="small">{l.latitude != null ? "موقع ✓" : "بلا موقع"} · {l.uploadedPhotos + l.photoUrls.length} صور{l.videoUrl ? " · فيديو" : ""}</td>
                  <td>
                    {!owner ? { ACTIVE: "نشط", HIDDEN: "مخفي", SOLD: "مباع/مؤجر" }[l.status] : <select aria-label={`حالة ${l.title}`} value={l.status} onChange={(e) => setStatus(l, e.target.value as Listing["status"])} style={{ width: "auto" }}>
                      <option value="ACTIVE">نشط</option><option value="HIDDEN">مخفي</option><option value="SOLD">مباع/مؤجر</option>
                    </select>}
                  </td>
                  <td><div className="rowbtns">{owner && <button className="btn" onClick={() => setMode({ kind: "edit", listing: l })}>تعديل</button>}
                    {l.status === "ACTIVE" && daysUntil(l.licenseExpiry) >= 0 && <Link className="btn" href={`/listings/${l.id}/share`}>انشر</Link>}</div></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}

/** The price against the budgets of customers who asked for one like it. */
function AdviceLine({ a, price }: { a: PriceAdvice; price: number }) {
  const below = a.below ?? 0, all = a.withBudget ?? 0;
  return (
    <div className="small muted advice">
      {below === 0 ? `كل اللي ذكروا ميزانيتهم (${all}) يقدرون عليه` : `${below} من ${all} ميزانيتهم أقل من سعرك`}
      {below > all / 2 && a.median != null && a.median < price && <><br />{`النص يقدر على ${fmt(a.median)}`}</>}
    </div>
  );
}

/** The price went down: tell the customers who saw it at the old one. */
function PriceDrop({ id, drop, canSend, onSent }: { id: string; drop: { was: number; waiting: number }; canSend: boolean; onSent: () => Promise<void> }) {
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState("");

  async function send() {
    setBusy(true);
    try {
      const x = await api<{ sent: number; failed: number; error: string | null }>(`/listings/${id}/price-drop/send`, { method: "POST" });
      setNote(x.sent ? `وصل ${customersAr(x.sent)}${x.failed ? `، وما وصل ${x.failed}` : ""}` : x.error ?? "ما وصل أحد");
      await onSent();
    } catch (e) {
      setNote(e instanceof ApiError ? e.message : "تعذر الإرسال");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="small pricedrop">
      <span className="muted">كان <s>{fmt(drop.was)}</s></span>
      {drop.waiting > 0 && !canSend && <span>{`${customersAr(drop.waiting)} شافوه بالسعر القديم`}</span>}
      {canSend && drop.waiting > 0 && <button type="button" className="linkbtn" disabled={busy} onClick={() => void send()}>{busy ? "جار الإرسال…" : `بلغ ${customersAr(drop.waiting)} بالسعر الجديد`}</button>}
      {note && <span role="status">{note}</span>}
    </div>
  );
}

/** Messages to customers that go out without anyone pressing send. */
function AutoListings() {
  const [s, setS] = useState<FollowUpState | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<FollowUpState>("/customers/followups").then(setS).catch(() => undefined); }, []);
  if (!s) return null;

  async function change(path: string, on: boolean) {
    setBusy(true);
    setError("");
    try {
      setS(await api<FollowUpState>(path, { method: "PUT", json: { on } }));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
    } finally {
      setBusy(false);
    }
  }

  const waiting = [s.autoListings && s.listingTemplateStatus !== "APPROVED" && "«عقار جديد»", s.autoPriceDrops && s.priceTemplateStatus !== "APPROVED" && "«نزول السعر»"].filter(Boolean);
  return (
    <section className="card" aria-labelledby="auto-h" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      <h2 id="auto-h">رسائل يرسلها حداء بنفسه</h2>
      <label className="check"><input type="checkbox" role="switch" checked={s.autoListings} disabled={busy} onChange={(e) => void change("/customers/auto-listings", e.target.checked)} />العقار الجديد، للعملاء اللي يناسب طلبهم</label>
      <label className="check"><input type="checkbox" role="switch" checked={s.autoPriceDrops} disabled={busy} onChange={(e) => void change("/customers/auto-price-drops", e.target.checked)} />نزول السعر، للعملاء اللي شافوا العقار قبل</label>
      <p className="small muted" style={{ margin: 0 }}>
        {`بين 10 الصباح و8 المساء، والعميل توصله رسالة وحدة كل 3 أيام بالكثير. ميتا تحسبها رسائل تسويقية${s.listingsSentLast30Days > 0 ? `، وانرسل منها ${s.listingsSentLast30Days} خلال 30 يوم` : ""}`}
      </p>
      {waiting.length > 0 && <p className="small" role="status">توصل الآن لمن راسلكم خلال 24 ساعة فقط. والباقون بعد أن تعتمد Meta قالب {waiting.join(" و")} على رقمكم</p>}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

/** "عرضه الوكيل على 12 · صوره لـ5 · معاينتان" over the last 30 days. */
function InterestLine({ i, quiet }: { i?: { shown: number; cards: number; viewings: number }; quiet: boolean }) {
  if (quiet) return <div className="small" style={{ color: "var(--warn)" }}>لم يعرضه الوكيل على أحد منذ أسبوعين: راجع السعر أو الوصف أو الصور</div>;
  if (!i || (i.shown === 0 && i.viewings === 0)) return <div className="small muted">لم يُعرض بعد (30 يوماً)</div>;
  const parts = [`عرضه الوكيل على ${i.shown}`];
  if (i.cards) parts.push(`صوره لـ${i.cards}`);
  if (i.viewings) parts.push(i.viewings === 1 ? "معاينة" : i.viewings === 2 ? "معاينتان" : `${i.viewings} معاينات`);
  return <div className="small muted">{parts.join(" · ")} <span>(30 يوماً)</span></div>;
}

function AqarLink({ pending, files = [], onDraft, onCancel }: {
  pending?: AdPayload; files?: Blob[]; onDraft: (d: Partial<ListingForm>, photos?: Blob[]) => void; onCancel: () => void;
}) {
  const [tab, setTab] = useState<"text" | "link" | "button">(pending ? "button" : "text");
  const [draft, setDraft] = useState<AqarDraft | null>(null);
  const [blocked, setBlocked] = useState<Notice | null>(null);
  const [feed, setFeed] = useState(false);
  const [sent, setSent] = useState<"reading" | "done" | null>(pending ? "reading" : null);
  const [sentError, setSentError] = useState<unknown>(null);

  // The ad «أرسل إلى حداء» brought from the open Aqar page: read it once.
  useEffect(() => {
    if (!pending) return;
    api<AqarDraft>("/imports/ad-text", { method: "POST", json: { text: pending.text, url: pending.url, photos: pending.photos, facts: pending.facts } })
      .then((d) => setDraft(d))
      .catch(setSentError)
      .finally(() => setSent("done"));
  }, [pending]);

  async function fromText(f: FormData) {
    setDraft(await api<AqarDraft>("/imports/ad-text", { method: "POST", json: { text: f.get("text") } }));
    setBlocked(null);
  }

  async function fromLink(f: FormData) {
    try {
      setDraft(await api<AqarDraft>("/imports/aqar-link", { method: "POST", json: { url: String(f.get("url") ?? "").trim() } }));
    } catch (err) {
      // Aqar refuses automated reads: take the office straight to pasting, with the reason.
      if (err instanceof ApiError && err.code === "page_blocked") {
        setBlocked(new Notice("blocked", `${err.message} أو استخدم زر «أرسل إلى حداء» على الكمبيوتر.`));
        setTab("text");
        return;
      }
      throw err;
    }
  }

  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>إضافة عقار من إعلانكم على عقار</h2>
      <div className="tabs" role="tablist" aria-label="طريقة الإضافة">
        <button type="button" role="tab" className="tab" aria-selected={tab === "text"} onClick={() => { setTab("text"); setDraft(null); }}>الصق نص الإعلان</button>
        <button type="button" role="tab" className="tab" aria-selected={tab === "button"} onClick={() => { setTab("button"); setDraft(null); setSent(null); setSentError(null); }}>زر «أرسل إلى حداء»</button>
        <button type="button" role="tab" className="tab" aria-selected={tab === "link"} onClick={() => { setTab("link"); setDraft(null); setBlocked(null); }}>من رابط الإعلان</button>
      </div>

      {tab === "button" ? (
        sent === "reading" ? <p className="muted" role="status">نقرأ الإعلان الذي أرسلته من عقار…</p>
          : sentError != null ? <ErrorNote error={sentError} />
          : draft && sent === "done" ? null
          : <BookmarkButton />
      ) : tab === "text" ? (
        <Form key="text" className="stack-form" onSubmit={fromText} fieldFor={{ ad_text_short: "text" }}>
          {blocked && <ErrorNote error={blocked} />}
          <Field name="text" label="نص الإعلان">
            <textarea rows={8} minLength={40} maxLength={30000} required data-required="الصق نص الإعلان هنا."
              placeholder={"مثال:\nشقة للإيجار في حي النرجس\nالسعر 60,000 ريال سنوياً · المساحة 150 م² · 3 غرف\nرقم ترخيص الإعلان 7200000000\nتاريخ انتهاء الترخيص 1448/10/30"} />
          </Field>
          <Submit busyLabel="جارٍ القراءة…">استخرج بيانات العقار</Submit>
        </Form>
      ) : (
        <Form key="link" className="stack-form" onSubmit={fromLink} fieldFor={{ not_aqar: "url", page_not_found: "url" }}>
          <Field name="url" label="رابط الإعلان">
            <input type="url" dir="ltr" required placeholder="https://sa.aqar.fm/…" data-required="الصق رابط إعلانك على عقار." />
          </Field>
          <Submit busyLabel="جارٍ القراءة…">اقرأ الإعلان</Submit>
        </Form>
      )}

      {draft && (
        <div className="card" style={{ background: "var(--bg)" }}>
          <b>{draft.listing.title || "إعلان"}</b>
          <p className="small">{draft.listing.district || "—"} · {draft.listing.propertyType || "—"} · {draft.listing.price ? `${fmt(draft.listing.price)} ريال` : "السعر —"} · ترخيص <span className="mono">{draft.listing.adLicense || "—"}</span>{files.length ? ` · ${files.length} صور` : draft.listing.photoUrls?.length ? ` · ${draft.listing.photoUrls.length} صور` : ""}</p>
          {draft.missing.length > 0 && <p className="small err">لم نجد: {draft.missing.join("، ")}. أكملها في الخطوة التالية.</p>}
          {pending && pending.version < BOOKMARK_VERSION && (
            <ErrorNote error={new Notice("blocked", "زر «أرسل إلى حداء» في متصفحك نسخة قديمة لا تقرأ رقم الترخيص والموقع وكل الصور. احذفه من شريط الإشارات وأضفه من جديد من تبويب «زر أرسل إلى حداء».")} />
          )}
          {draft.warnings.map((w) => <p key={w} className="small" style={{ color: "var(--warn)" }}>{w}</p>)}
          <button className="btn primary" onClick={() => onDraft({ ...draft.listing, source: draft.listing.source ?? "AQAR_LINK", photoUrls: files.length ? [] : draft.listing.photoUrls }, files)}>{files.length || draft.listing.photoUrls?.length ? "راجع واحفظ" : "راجع وأضف الصور واحفظ"}</button>
        </div>
      )}

      <div className="card" style={{ background: "var(--bg)" }}>
        <b>مزامنة تلقائية لكل إعلاناتكم في عقار</b>
        <p className="small muted">لا يوجد ربط رسمي متاح حالياً. سجّل اهتمامك ونبلغك عند توفره.</p>
        {feed ? <span className="pill p-ok">طلبك مسجّل</span> :
          <button className="btn" onClick={async () => { await api("/imports/aqar-feed", { method: "POST", json: {} }); setFeed(true); }}>اطلب الربط</button>}
      </div>
      <div><button className="btn" onClick={onCancel}>رجوع</button></div>
    </div>
  );
}

/**
 * The «أرسل إلى حداء» bookmark to drag to the bookmarks bar. Its address is set after render: React refuses
 * javascript: links in markup. Clicking it here does nothing; it only works from an Aqar ad page.
 */
function BookmarkButton() {
  const ref = useRef<HTMLAnchorElement>(null);
  const [hint, setHint] = useState(false);
  useEffect(() => {
    ref.current?.setAttribute("href", bookmarkletHref(window.location.origin));
  }, []);
  return (
    <div className="stack-form">
      <p>زر تضيفه لمتصفحك على الكمبيوتر مرة واحدة. بعدها افتح أي إعلان لكم على عقار واضغطه: يفتح حداء والإعلان جاهز للمراجعة، برقم الترخيص وتاريخ انتهائه وموقعه على الخريطة وصوره (حتى {MAX_LISTING_PHOTOS} صورة).</p>
      <ol className="steps">
        <li>أظهر شريط الإشارات المرجعية في المتصفح: <bdi dir="ltr"><kbd>Ctrl</kbd> + <kbd>Shift</kbd> + <kbd>B</kbd></bdi>، أو <bdi dir="ltr"><kbd>⌘</kbd> + <kbd>Shift</kbd> + <kbd>B</kbd></bdi> على ماك.</li>
        <li>
          اسحب هذا الزر إلى الشريط:{" "}
          <a ref={ref} className="btn primary bookmarklet" draggable onClick={(e) => { e.preventDefault(); setHint(true); }}>أرسل إلى حداء</a>
        </li>
        <li>افتح إعلانك على عقار، ثم اضغط «أرسل إلى حداء» في الشريط.</li>
      </ol>
      {hint && <ErrorNote error={new Notice("blocked", "اسحب الزر إلى شريط الإشارات ولا تضغطه هنا. يعمل حين تضغطه وأنت في صفحة إعلانك على عقار.")} />}
      <p className="small muted">يعمل على الكمبيوتر في Chrome وEdge وSafari وFirefox. الزر يقرأ الصفحة المفتوحة أمامك فقط، ولا يرسل شيئاً حتى تضغطه. على الجوال استخدم «الصق نص الإعلان».</p>
    </div>
  );
}
