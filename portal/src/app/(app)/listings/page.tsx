"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useRef, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas, useOwner } from "../session";
import { api, ApiError, customersAr, dateAr, daysUntil, fmt, type AqarDraft, type Bid, type FollowUpState, type Listing, type ListingForm, type NextTenant, type Offer, type PriceAdvice, type WhyNot } from "@/lib/api";
import { priceText } from "@/lib/price";
import { Bids } from "./Bids";
import ImportWizard from "./ImportWizard";
import ListingFormView from "./ListingFormView";
import { ErrorNote, Field, Form, Submit } from "@/components/Form";
import { Notice } from "@/lib/errors";
import { BOOKMARK_VERSION, bookmarkletHref, MAX_LISTING_PHOTOS, PENDING_AD_KEY, readFacts, takePendingPhotos, type AdPayload } from "@/lib/adImport";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { t, tx, inArabic, said } from "@/lib/i18n";
import { named } from "@/lib/names";

type Mode = { kind: "list" } | { kind: "import" } | { kind: "aqar"; pending?: AdPayload; files?: Blob[] }
  | { kind: "new"; initial?: Partial<ListingForm>; photos?: Blob[]; offer?: string; rental?: string } | { kind: "edit"; listing: Listing };

/** When the ad license ends: said in colour only when it is about to, or has. */
function LicenseEnds({ on }: { on: string }) {
  const d = daysUntil(on);
  if (d < 0) return <Status tone="bad">{t("انتهى، والوكيل ما يعرضه")}</Status>;
  if (d <= 14) return <Status tone="warn">{d === 0 ? t("ينتهي اليوم") : d === 1 ? t("ينتهي بكرة") : t`باقي ${d} يوم`}</Status>;
  return <span className="muted">{t`ينتهي ${dateAr(on)}`}</span>;
}

type Interest = {
  listings: Record<string, { shown: number; cards: number; viewings: number }>;
  attention: { noInterest: number; noInterestIds: string[]; licenceEnding: number; noCard: number };
};

export default function ListingsPage() {
  return <Suspense fallback={null}><Listings /></Suspense>;
}

function Listings() {
  const owner = useOwner(), reach = useHas("REACH_OUT"), advises = useHas("PRICE_ADVICE"), asksOwner = useHas("OWNER_BIDS"), asksWhy = useHas("WHY_NOT");
  const params = useSearchParams();
  const tab = params.get("tab"), offerId = params.get("offer"), rentalId = params.get("rental");
  const [listings, setListings] = useState<Listing[]>([]);
  const [mode, setMode] = useState<Mode>({ kind: "list" });
  const [filter, setFilter] = useState<"all" | "issues" | "nocard" | "quiet">(
    tab === "issues" || tab === "nocard" || tab === "quiet" ? tab : "all");
  const [interest, setInterest] = useState<Interest | null>(null);
  const [error, setError] = useState("");
  const [waiting, setWaiting] = useState<Record<string, number>>({});
  const [advice, setAdvice] = useState<Record<string, PriceAdvice>>({});
  const [why, setWhy] = useState<Record<string, WhyNot>>({});
  const [bids, setBids] = useState<Bid[]>([]);
  const [drops, setDrops] = useState<Record<string, { was: number; waiting: number }>>({});

  const load = useCallback(async () => {
    try {
      setListings(await api<Listing[]>("/listings"));
    } catch {
      setError(t("تعذر تحميل العقارات"));
    }
    if (!owner) return;
    // Customers each listing fits who have not been told about it yet.
    api<Record<string, number>>("/listings/matches").then(setWaiting).catch(() => undefined);
    api<Record<string, { was: number; waiting: number }>>("/listings/price-drops").then(setDrops).catch(() => undefined);
    api<Bid[]>("/bids").then(setBids).catch(() => undefined);
    api<Record<string, PriceAdvice>>("/listings/price-advice").then(setAdvice).catch(() => undefined);
    api<Record<string, WhyNot>>("/listings/why-not").then(setWhy).catch(() => undefined);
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
        title: [o.propertyType, o.rooms ? inArabic`${o.rooms} غرف` : null].filter(Boolean).join(" "), district: o.district ?? "", propertyType: o.propertyType ?? "",
        purpose: o.purpose ?? "SALE", price: o.price ?? 0, areaSqm: o.areaSqm, rooms: o.rooms, description: o.details,
        priceType: o.priceType ?? "FIXED",
      } });
    }).catch(() => undefined);
  }, [offerId, owner]);

  // From «عقود الإيجار»: the tenant is leaving, so the next ad starts from the contract.
  useEffect(() => {
    if (!rentalId || !owner) return;
    api<Record<string, NextTenant>>("/rentals/next").then((all) => {
      const n = all[rentalId];
      if (n) setMode({ kind: "new", rental: rentalId, initial: {
        title: n.title, propertyType: n.propertyType ?? "", district: n.district ?? "", purpose: "RENT", price: n.price ?? 0, vacant: false,
        description: inArabic`يفضى بعد ${dateAr(n.endsOn, "ar")}`,
      } });
    }).catch(() => undefined);
  }, [rentalId, owner]);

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
    if (offerId || rentalId) window.history.replaceState(null, "", "/listings");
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
    onCreated={mode.offer ? async (id) => { await api(`/offers/${mode.offer}/accept`, { method: "POST", json: { listingId: id } }); }
      : mode.rental ? async (id) => { await api(`/rentals/${mode.rental}/listing`, { method: "POST", json: { listingId: id } }); } : undefined} />;
  if (mode.kind === "edit") return <ListingFormView id={mode.listing.id} initial={mode.listing} onDone={back} />;

  const totalWaiting = Object.values(waiting).reduce((one, n) => one + n, 0);
  const bidsOf = new Map<string, Bid[]>();
  bids.forEach((b) => { const on = bidsOf.get(b.listingId); if (on) on.push(b); else bidsOf.set(b.listingId, [b]); });
  const mostAsked = Math.max(0, ...Object.values(advice).map((a) => a.asked));
  const seen = Object.values(interest?.listings ?? {}).reduce((one, i) => one + i.viewings, 0);
  const quiet = new Set(interest?.attention.noInterestIds ?? []);
  // Bids wait for an answer, so their properties come first: the list starts short.
  const shown = listings.filter((l) =>
    filter === "issues" ? daysUntil(l.licenseExpiry) <= 14
      : filter === "nocard" ? !(l.latitude != null) || l.uploadedPhotos + l.photoUrls.length === 0
        : filter === "quiet" ? quiet.has(l.id) : true)
    .sort((a, b) => Number(bidsOf.has(b.id)) - Number(bidsOf.has(a.id)));

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>{t("العقارات")}</h1>
        </div>
        {owner && <div className="row">
          <button className="btn primary" onClick={() => setMode({ kind: "import" })}>{t("استيراد ملف")}</button>
          <button className="btn" onClick={() => setMode({ kind: "aqar" })}>{t("من إعلان على عقار")}</button>
          <button className="btn" onClick={() => setMode({ kind: "new" })}>{t("إضافة يدويا")}</button>
        </div>}
      </div>
      {error && <p className="err">{error}</p>}
      {owner && (!reach ? <Upgrade feature="REACH_OUT" fact={totalWaiting > 0 ? t`${customersAr(totalWaiting)} ينتظرون عقار مثل اللي عندك` : undefined} />
        : <AutoListings />)}
      {owner && reach && !asksOwner && bids.length > 0 ? <Upgrade feature="OWNER_BIDS" />
        : owner && reach && !advises && mostAsked > 0 ? <Upgrade feature="PRICE_ADVICE" fact={t`${customersAr(mostAsked)} طلبوا مثل عقار واحد عندك`} />
          : owner && reach && !asksWhy && seen > 2 && <Upgrade feature="WHY_NOT" />}
      {reach && totalWaiting > 0 && (
        <div className="banner" role="status">
          <span><b>{customersAr(totalWaiting)}</b>{" "}{t("ينتظرون عقار مثل اللي عندك")}</span>
        </div>
      )}
      <div className="tabs" role="tablist">
        {(owner ? [["all", t`الكل (${listings.length})`], ["issues", t("تراخيص تنتهي خلال 14 يوما")], ["nocard", t("بلا موقع أو صور")],
           ["quiet", t`بلا اهتمام${quiet.size ? ` (${quiet.size})` : ""}`]] as const : [["all", t`الكل (${listings.length})`]] as const).map(([k, label]) => (
          <button key={k} className="tab" role="tab" aria-selected={filter === k} onClick={() => setFilter(k)}>{label}</button>
        ))}
      </div>
      {listings.length === 0 ? (
        <div className="card"><p>{t("لا توجد عقارات بعد. ابدأ باستيراد ملف Excel الذي تستخدمونه، أو الصق رابط إعلان من عقار")}</p></div>
      ) : (
        <Table head={[t("العقار"), t("السعر (ريال)"), t("العملاء آخر 30 يوم"), t("ترخيص الإعلان"), t("الحالة"), ""]}>
              {shown.map((l) => (
                <tr key={l.id} style={{ opacity: l.status === "ACTIVE" ? 1 : 0.6 }}>
                  <td>
                    <b>{named(l.title)}</b>
                    <div className="small muted">{t`${t(l.propertyType)} ${l.purpose === "SALE" ? t("للبيع") : t("للإيجار")} في ${named(l.district)}${l.areaSqm ? t`، ${fmt(l.areaSqm)} م²` : ""}${l.vacant ? "" : t("، مسكون")}`}</div>
                    {l.status === "ACTIVE" && <Missing l={l} />}
                  </td>
                  <td>{l.priceType === "BID" ? <span className="muted">{t("واصل")}{" "}</span> : l.priceType === "FINAL" && <span className="muted">{t("الحد")}{" "}</span>}<b>{fmt(l.price)}</b>{l.purpose === "RENT" && <span className="muted">{" "}{t("بالسنة")}</span>}
                    {drops[l.id] && <PriceDrop id={l.id} drop={drops[l.id]} canSend={reach} onSent={load} />}
                    {owner && l.priceType === "BID" && l.status === "ACTIVE" && <Bids l={l} bids={bidsOf.get(l.id) ?? []} onChange={load} />}
                    {advice[l.id]?.median != null && (advice[l.id].below ?? 0) > (advice[l.id].withBudget ?? 0) / 2 && <AdviceLine a={advice[l.id]} price={l.price} />}</td>
                  <td>
                    {interest && l.status === "ACTIVE" && <InterestLine i={interest.listings[l.id]} quiet={quiet.has(l.id)} />}
                    {why[l.id] && <Reasons w={why[l.id]} />}
                    {l.status === "ACTIVE" && waiting[l.id] > 0 && <Link href={`/listings/${l.id}/matches`}>{waiting[l.id] === 1 ? t("عميل واحد ينتظر مثله") : t`${customersAr(waiting[l.id])} ينتظرون مثله`}</Link>}
                  </td>
                  <td><span className="mono">{l.adLicense}</span><div className="small"><LicenseEnds on={l.licenseExpiry} /></div></td>
                  <td>
                    {!owner ? { ACTIVE: t("نشط"), HIDDEN: t("مخفي"), SOLD: t("مباع/مؤجر") }[l.status] : <select aria-label={t`حالة ${named(l.title)}`} value={l.status} onChange={(e) => setStatus(l, e.target.value as Listing["status"])} style={{ width: "auto" }}>
                      <option value="ACTIVE">{t("نشط")}</option><option value="HIDDEN">{t("مخفي")}</option><option value="SOLD">{t("مباع/مؤجر")}</option>
                    </select>}
                  </td>
                  <td><div className="rowbtns">{owner && <button className="btn" onClick={() => setMode({ kind: "edit", listing: l })}>{t("تعديل")}</button>}
                    {l.status === "ACTIVE" && daysUntil(l.licenseExpiry) >= 0 && <Link className="btn" href={`/listings/${l.id}/share`}>{t("انشر")}</Link>}</div></td>
                </tr>
              ))}
            </Table>
      )}
    </>
  );
}

/** Why those who saw it did not go ahead: the reason most of them gave. */
function Reasons({ w }: { w: WhyNot }) {
  const [n, what] = ([[w.price, t("السعر")], [w.place, t("الموقع")], [w.home, t("العقار نفسه")]] as [number, string][]).reduce((a, b) => (b[0] > a[0] ? b : a));
  return <div className="small">{w.answers < 3 ? t`ما ناسب ${customersAr(w.answers)}: ${what}` : <Status tone="warn">{t`${n} من ${w.answers} عاينوه وما ناسبهم ${what}`}</Status>}</div>;
}

/** Shown when the price is over what most customers who asked for one like it can pay. */
function AdviceLine({ a, price }: { a: PriceAdvice; price: number }) {
  const below = a.below ?? 0, all = a.withBudget ?? 0;
  return (
    <div className="small muted advice">
      {t`${below} من ${all} ميزانيتهم أقل من سعرك`}
      {a.median != null && a.median < price && <><br />{t`النص يقدر على ${fmt(a.median)}`}</>}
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
      setNote(x.sent ? t`وصل ${customersAr(x.sent)}${x.failed ? t`، وما وصل ${x.failed}` : ""}` : said(x.error ?? "") || t("ما وصل أحد"));
      await onSent();
    } catch (e) {
      setNote(e instanceof ApiError ? e.message : t("تعذر الإرسال"));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="small pricedrop">
      <span className="muted">{t("كان")}{" "}<s>{fmt(drop.was)}</s></span>
      {drop.waiting > 0 && !canSend && <span>{t`${customersAr(drop.waiting)} شافوه بالسعر القديم`}</span>}
      {canSend && drop.waiting > 0 && <button type="button" className="linkbtn" disabled={busy} onClick={() => void send()}>{busy ? t("جار الإرسال…") : t`بلغ ${customersAr(drop.waiting)} بالسعر الجديد`}</button>}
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
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }

  const waiting = [s.autoListings && s.listingTemplateStatus !== "APPROVED" && t("«عقار جديد»"), s.autoPriceDrops && s.priceTemplateStatus !== "APPROVED" && t("«نزول السعر»")].filter(Boolean);
  return (
    <section className="card" aria-labelledby="auto-h" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      <h2 id="auto-h">{t("رسائل يرسلها حداء بنفسه")}</h2>
      <label className="check"><input type="checkbox" role="switch" checked={s.autoListings} disabled={busy} onChange={(e) => void change("/customers/auto-listings", e.target.checked)} />{t("العقار الجديد، للعملاء اللي يناسب طلبهم")}</label>
      <label className="check"><input type="checkbox" role="switch" checked={s.autoPriceDrops} disabled={busy} onChange={(e) => void change("/customers/auto-price-drops", e.target.checked)} />{t("نزول السعر، للعملاء اللي شافوا العقار قبل")}</label>
      <p className="small muted" style={{ margin: 0 }}>
        {t`رسومها على واتساب مكتبك${s.listingsSentLast30Days > 0 ? t`، وانرسل منها ${s.listingsSentLast30Days} خلال 30 يوم` : ""}`}
      </p>
      {waiting.length > 0 && <p className="small" role="status">{t`توصل الآن لمن راسلكم خلال 24 ساعة فقط. والباقون بعد أن تعتمد Meta قالب ${waiting.join(t(" و"))} على رقمكم`}</p>}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

/** "عرضه الوكيل على 12 · صوره لـ5 · معاينتان" over the last 30 days. */
/** What the agent needs to show it well, named only when it is not there. */
function Missing({ l }: { l: Listing }) {
  const missing = [l.latitude == null && t("الموقع"), l.uploadedPhotos + l.photoUrls.length === 0 && t("الصور")].filter(Boolean);
  return missing.length > 0 && <div className="small"><Status tone="warn">{t`ينقصه ${missing.join(t(" و"))}`}</Status></div>;
}

function InterestLine({ i, quiet }: { i?: { shown: number; cards: number; viewings: number }; quiet: boolean }) {
  if (quiet) return <div className="small"><Status tone="warn">{t("ما انعرض على أحد من أسبوعين")}</Status></div>;
  if (!i || (i.shown === 0 && i.viewings === 0)) return <div className="small muted">{t("ما انعرض بعد")}</div>;
  const parts = [t`شافه ${i.shown}`];
  if (i.cards) parts.push(t`وصلت صوره ${i.cards}`);
  if (i.viewings) parts.push(t`عاينه ${i.viewings}`);
  return <div className="small muted">{parts.join(t("، "))}</div>;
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
        setBlocked(new Notice("blocked", t`${err.message} أو استخدم زر «أرسل إلى حداء» على الكمبيوتر`));
        setTab("text");
        return;
      }
      throw err;
    }
  }

  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>{t("إضافة عقار من إعلانكم على عقار")}</h2>
      <div className="tabs" role="tablist" aria-label={t("طريقة الإضافة")}>
        <button type="button" role="tab" className="tab" aria-selected={tab === "text"} onClick={() => { setTab("text"); setDraft(null); }}>{t("الصق نص الإعلان")}</button>
        <button type="button" role="tab" className="tab" aria-selected={tab === "button"} onClick={() => { setTab("button"); setDraft(null); setSent(null); setSentError(null); }}>{t("زر «أرسل إلى حداء»")}</button>
        <button type="button" role="tab" className="tab" aria-selected={tab === "link"} onClick={() => { setTab("link"); setDraft(null); setBlocked(null); }}>{t("من رابط الإعلان")}</button>
      </div>

      {tab === "button" ? (
        sent === "reading" ? <p className="muted" role="status">{t("نقرأ الإعلان الذي أرسلته من عقار…")}</p>
          : sentError != null ? <ErrorNote error={sentError} />
          : draft && sent === "done" ? null
          : <BookmarkButton />
      ) : tab === "text" ? (
        <Form key="text" className="stack-form" onSubmit={fromText} fieldFor={{ ad_text_short: "text" }}>
          {blocked && <ErrorNote error={blocked} />}
          <Field name="text" label={t("نص الإعلان")}>
            <textarea rows={8} minLength={40} maxLength={30000} required data-required={t("الصق نص الإعلان هنا")} />
          </Field>
          <Submit busyLabel={t("جار القراءة…")}>{t("استخرج بيانات العقار")}</Submit>
        </Form>
      ) : (
        <Form key="link" className="stack-form" onSubmit={fromLink} fieldFor={{ not_aqar: "url", page_not_found: "url" }}>
          <Field name="url" label={t("رابط الإعلان")}>
            <input type="url" dir="ltr" required data-required={t("الصق رابط إعلانك على عقار")} />
          </Field>
          <Submit busyLabel={t("جار القراءة…")}>{t("اقرأ الإعلان")}</Submit>
        </Form>
      )}

      {draft && (
        <div className="card" style={{ background: "var(--bg)" }}>
          <b>{draft.listing.title || t("إعلان")}</b>
          <p className="small">{draft.listing.district || "—"} · {t(draft.listing.propertyType || "—")} · {draft.listing.price ? priceText(draft.listing) : t("السعر —")}{" "}{t("· ترخيص")}{" "}<span className="mono">{draft.listing.adLicense || "—"}</span>{files.length ? t` · ${files.length} صور` : draft.listing.photoUrls?.length ? t` · ${draft.listing.photoUrls.length} صور` : ""}</p>
          {draft.missing.length > 0 && <p className="small err">{t`لم نجد: ${draft.missing.map((x) => said(x)).join(t("، "))}. أكملها في الخطوة التالية`}</p>}
          {pending && pending.version < BOOKMARK_VERSION && (
            <ErrorNote error={new Notice("blocked", t("زر «أرسل إلى حداء» في متصفحك نسخة قديمة لا تقرأ رقم الترخيص والموقع وكل الصور. احذفه من شريط الإشارات وأضفه من جديد من تبويب «زر أرسل إلى حداء»"))} />
          )}
          {draft.warnings.map((w) => <p key={w} className="small" style={{ color: "var(--warn)" }}>{said(w)}</p>)}
          <button className="btn primary" onClick={() => onDraft({ ...draft.listing, source: draft.listing.source ?? "AQAR_LINK", photoUrls: files.length ? [] : draft.listing.photoUrls }, files)}>{files.length || draft.listing.photoUrls?.length ? t("راجع واحفظ") : t("راجع وأضف الصور واحفظ")}</button>
        </div>
      )}

      <div className="card row" style={{ background: "var(--bg)" }}>
        <b>{t("مزامنة تلقائية لكل إعلاناتكم في عقار")}</b>
        {feed ? <Status tone="ok">{t("طلبك مسجل")}</Status> :
          <button className="btn" onClick={async () => { await api("/imports/aqar-feed", { method: "POST", json: {} }); setFeed(true); }}>{t("اطلب الربط")}</button>}
      </div>
      <div><button className="btn" onClick={onCancel}>{t("رجوع")}</button></div>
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
      <ol className="steps">
        <li>{tx("أظهر شريط الإشارات المرجعية في المتصفح: {0}، أو {1} على ماك", <bdi dir="ltr"><kbd>Ctrl</kbd> + <kbd>Shift</kbd> + <kbd>B</kbd></bdi>, <bdi dir="ltr"><kbd>⌘</kbd> + <kbd>Shift</kbd> + <kbd>B</kbd></bdi>)}</li>
        <li>
          {t("اسحب هذا الزر إلى الشريط:")}{" "}
          <a ref={ref} className="btn primary bookmarklet" draggable onClick={(e) => { e.preventDefault(); setHint(true); }}>{t("أرسل إلى حداء")}</a>
        </li>
        <li>{t("افتح إعلانك على عقار، ثم اضغط «أرسل إلى حداء» في الشريط")}</li>
      </ol>
      {hint && <ErrorNote error={new Notice("blocked", t("اسحب الزر إلى شريط الإشارات ولا تضغطه هنا. يعمل حين تضغطه وأنت في صفحة إعلانك على عقار"))} />}
    </div>
  );
}
