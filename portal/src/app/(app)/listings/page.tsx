"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useCallback, useEffect, useState } from "react";
import { api, ApiError, customersAr, daysUntil, fmt, type AqarDraft, type Listing, type ListingForm } from "@/lib/api";
import ImportWizard from "./ImportWizard";
import ListingFormView from "./ListingFormView";
import { ErrorNote, Field, Form, Submit } from "@/components/Form";
import { Notice } from "@/lib/errors";

type Mode = { kind: "list" } | { kind: "import" } | { kind: "aqar" } | { kind: "new"; initial?: Partial<ListingForm> } | { kind: "edit"; listing: Listing };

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
  const tab = useSearchParams().get("tab");
  const [listings, setListings] = useState<Listing[]>([]);
  const [mode, setMode] = useState<Mode>({ kind: "list" });
  const [filter, setFilter] = useState<"all" | "issues" | "nocard" | "quiet">(
    tab === "issues" || tab === "nocard" || tab === "quiet" ? tab : "all");
  const [interest, setInterest] = useState<Interest | null>(null);
  const [error, setError] = useState("");
  const [waiting, setWaiting] = useState<Record<string, number>>({});

  const load = useCallback(async () => {
    try {
      setListings(await api<Listing[]>("/listings"));
    } catch {
      setError("تعذّر تحميل العقارات.");
    }
    // Customers each listing fits who have not been told about it yet.
    api<Record<string, number>>("/listings/matches").then(setWaiting).catch(() => undefined);
    api<Interest>("/listings/interest?days=30").then(setInterest).catch(() => undefined);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const back = () => {
    setMode({ kind: "list" });
    void load();
  };

  async function setStatus(l: Listing, status: Listing["status"]) {
    await api(`/listings/${l.id}/status`, { method: "POST", json: { status } });
    void load();
  }

  if (mode.kind === "import") return <ImportWizard onDone={back} />;
  if (mode.kind === "aqar") return <AqarLink onDraft={(d) => setMode({ kind: "new", initial: d })} onCancel={back} />;
  if (mode.kind === "new") return <ListingFormView initial={mode.initial} onDone={back} />;
  if (mode.kind === "edit") return <ListingFormView id={mode.listing.id} initial={mode.listing} onDone={back} />;

  const totalWaiting = Object.values(waiting).reduce((t, n) => t + n, 0);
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
        <div className="row">
          <button className="btn primary" onClick={() => setMode({ kind: "import" })}>استيراد ملف</button>
          <button className="btn" onClick={() => setMode({ kind: "aqar" })}>من إعلان على عقار</button>
          <button className="btn" onClick={() => setMode({ kind: "new" })}>إضافة يدوياً</button>
        </div>
      </div>
      {error && <p className="err">{error}</p>}
      {totalWaiting > 0 && (
        <div className="banner" role="status">
          <span><b>{customersAr(totalWaiting)}</b> {totalWaiting === 1 ? "سأل" : "سألوا"} عن عقار مثل عقاراتك ولم {totalWaiting === 1 ? "يصله" : "يصلهم"} بعد. اضغط «يطابق» بجانب العقار لترسله لهم برسالة واحدة.</span>
        </div>
      )}
      <div className="tabs" role="tablist">
        {([["all", `الكل (${listings.length})`], ["issues", "تراخيص تنتهي خلال 14 يوماً"], ["nocard", "بلا موقع أو صور"],
           ["quiet", `بلا اهتمام${quiet.size ? ` (${quiet.size})` : ""}`]] as const).map(([k, label]) => (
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
                  <td>{fmt(l.price)}{l.purpose === "RENT" && <span className="small muted"> سنوياً</span>}</td>
                  <td><span className="mono">{l.adLicense}</span><br />{licensePill(l)}</td>
                  <td className="small">{l.latitude != null ? "موقع ✓" : "بلا موقع"} · {l.uploadedPhotos + l.photoUrls.length} صور{l.videoUrl ? " · فيديو" : ""}</td>
                  <td>
                    <select aria-label={`حالة ${l.title}`} value={l.status} onChange={(e) => setStatus(l, e.target.value as Listing["status"])} style={{ width: "auto" }}>
                      <option value="ACTIVE">نشط</option><option value="HIDDEN">مخفي</option><option value="SOLD">مباع/مؤجر</option>
                    </select>
                  </td>
                  <td><button className="btn" onClick={() => setMode({ kind: "edit", listing: l })}>تعديل</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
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

function AqarLink({ onDraft, onCancel }: { onDraft: (d: Partial<ListingForm>) => void; onCancel: () => void }) {
  const [tab, setTab] = useState<"text" | "link">("text");
  const [draft, setDraft] = useState<AqarDraft | null>(null);
  const [blocked, setBlocked] = useState<Notice | null>(null);
  const [feed, setFeed] = useState(false);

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
        setBlocked(new Notice("blocked", err.message));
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
        <button type="button" role="tab" className="tab" aria-selected={tab === "link"} onClick={() => { setTab("link"); setDraft(null); setBlocked(null); }}>من رابط الإعلان</button>
      </div>

      {tab === "text" ? (
        <Form key="text" className="stack-form" onSubmit={fromText} fieldFor={{ ad_text_short: "text" }}>
          {blocked && <ErrorNote error={blocked} />}
          <Field name="text" label="نص الإعلان"
            hint="افتح إعلانك على عقار، وظلّل النص كله من العنوان إلى رقم الترخيص، ثم انسخه والصقه هنا. الصور تضيفها في الخطوة التالية.">
            <textarea rows={8} minLength={40} maxLength={30000} required data-required="الصق نص الإعلان هنا."
              placeholder={"مثال:\nشقة للإيجار في حي النرجس\nالسعر 60,000 ريال سنوياً · المساحة 150 م² · 3 غرف\nرقم ترخيص الإعلان 7200000000\nتاريخ انتهاء الترخيص 1448/10/30"} />
          </Field>
          <Submit busyLabel="جارٍ القراءة…">استخرج بيانات العقار</Submit>
        </Form>
      ) : (
        <Form key="link" className="stack-form" onSubmit={fromLink} fieldFor={{ not_aqar: "url", page_not_found: "url" }}>
          <Field name="url" label="رابط الإعلان" hint="الرابط الكامل من شريط العنوان في المتصفح. عقار يرفض أحياناً القراءة الآلية، فإن رفض الصق نص الإعلان.">
            <input type="url" dir="ltr" required placeholder="https://sa.aqar.fm/…" data-required="الصق رابط إعلانك على عقار." />
          </Field>
          <Submit busyLabel="جارٍ القراءة…">اقرأ الإعلان</Submit>
        </Form>
      )}

      {draft && (
        <div className="card" style={{ background: "var(--bg)" }}>
          <b>{draft.listing.title || "إعلان"}</b>
          <p className="small">{draft.listing.district || "—"} · {draft.listing.propertyType || "—"} · {draft.listing.price ? `${fmt(draft.listing.price)} ريال` : "السعر —"} · ترخيص <span className="mono">{draft.listing.adLicense || "—"}</span></p>
          {draft.missing.length > 0 && <p className="small err">لم نجد: {draft.missing.join("، ")}. أكملها في الخطوة التالية.</p>}
          {draft.warnings.map((w) => <p key={w} className="small" style={{ color: "var(--warn)" }}>{w}</p>)}
          <button className="btn primary" onClick={() => onDraft({ ...draft.listing, source: draft.listing.source ?? "AQAR_LINK" })}>راجع وأضف الصور واحفظ</button>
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
