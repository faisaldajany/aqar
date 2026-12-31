"use client";

import { FormEvent, useEffect, useRef, useState } from "react";
import { ACCESS_LABELS, api, ApiError, parseLocation, type Listing, type ListingForm, type Marketer } from "@/lib/api";
import { MAX_LISTING_PHOTOS } from "@/lib/adImport";
import { PRICE_TYPES, type PriceType } from "@/lib/price";
import { MediationBox } from "./MediationBox";
import { OwnerBox } from "./OwnerBox";
import { UnitsBox } from "./UnitsBox";

const EMPTY: ListingForm = {
  title: "", district: "", propertyType: "", purpose: "SALE", price: 0, areaSqm: null, rooms: null,
  adLicense: "", licenseExpiry: "", vacant: true, marketerId: null, latitude: null, longitude: null,
  videoUrl: null, photoUrls: [], description: null, sourceUrl: null, priceType: "FIXED", limitPrice: null,
};

/**
 * Create or edit one listing. Photos are uploaded once the listing exists; photos brought by «أرسل إلى حداء»
 * (pendingPhotos) are shown before saving and uploaded right after the listing is created.
 */
export default function ListingFormView({ id, initial, pendingPhotos, onCreated, onDone }: {
  id?: string; initial?: Partial<ListingForm>; pendingPhotos?: Blob[]; onDone: () => void;
  /** Runs once a new listing is saved, before the form closes. */
  onCreated?: (id: string) => Promise<void>;
}) {
  const [f, setF] = useState<ListingForm>({ ...EMPTY, ...initial });
  const [loc, setLoc] = useState(initial?.latitude != null ? `${initial.latitude}, ${initial.longitude}` : "");
  const [marketers, setMarketers] = useState<Marketer[]>([]);
  const [photos, setPhotos] = useState<{ id: string; url: string }[]>([]);
  const [queued, setQueued] = useState<{ blob: Blob; url: string }[]>(() =>
    (pendingPhotos ?? []).slice(0, MAX_LISTING_PHOTOS).map((blob) => ({ blob, url: URL.createObjectURL(blob) })));
  const [progress, setProgress] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  // A new listing whose license another listing already has: saving updates that one. Asked once, then saved.
  const [sameLicense, setSameLicense] = useState<{ license: string; title: string } | null>(null);
  const [access, setAccess] = useState({
    methods: (initial?.selfVisitAccess ?? []) as string[],
    lockNote: initial?.accessLockNote ?? "", guard: initial?.accessGuard ?? "", keyPoint: initial?.accessKeyPoint ?? "",
  });

  // Free the photo previews when the form closes (not when one is removed: the rest are still shown).
  const previews = useRef(queued.map((q) => q.url));
  useEffect(() => () => previews.current.forEach((u) => URL.revokeObjectURL(u)), []);

  useEffect(() => {
    api<Marketer[]>("/marketers").then(setMarketers).catch(() => undefined);
    if (id) api<{ id: string; url: string }[]>(`/listings/${id}/photos`).then(setPhotos).catch(() => undefined);
  }, [id]);

  const set = <K extends keyof ListingForm>(k: K, v: ListingForm[K]) => setF((x) => ({ ...x, [k]: v }));

  const type: PriceType = f.purpose === "RENT" ? "FIXED" : f.priceType ?? "FIXED";

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError("");
    const p = loc.trim() ? parseLocation(loc) : null;
    if (loc.trim() && !p) {
      setError("الموقع: الصق رابط قوقل ماب أو إحداثيات مثل 24.85, 46.64");
      return;
    }
    setBusy(true);
    try {
      if (!id && sameLicense?.license !== f.adLicense) {
        const other = (await api<Listing[]>("/listings")).find((l) => l.adLicense === f.adLicense);
        if (other) {
          setSameLicense({ license: f.adLicense, title: other.title });
          setBusy(false);
          return;
        }
      }
      const body = { ...f, priceType: type, limitPrice: type === "BID" ? f.limitPrice : null, latitude: p?.lat ?? null, longitude: p?.lng ?? null, videoUrl: f.videoUrl || null };
      if (id) {
        await api(`/listings/${id}`, { method: "PUT", json: body });
        await api(`/listings/${id}/access`, { method: "PUT", json: access });
      }
      else {
        const created = await api<{ id: string }>("/listings", { method: "POST", json: body });
        await onCreated?.(created.id);
        // The listing exists now: upload the photos the bookmark brought from Aqar. The first refusal says why.
        let failed = 0;
        let reason = "";
        for (let i = 0; i < queued.length; i++) {
          setProgress(`جار رفع الصور ${i + 1}/${queued.length}…`);
          const form = new FormData();
          form.append("file", queued[i].blob, `aqar-${i + 1}.jpg`);
          try {
            await api(`/listings/${created.id}/photos`, { method: "POST", body: form });
          } catch (err) {
            failed++;
            if (!reason) reason = err instanceof ApiError ? err.message : "انقطع الاتصال أثناء الرفع";
          }
        }
        setProgress("");
        if (failed > 0) {
          setError(`حفظ العقار، وتعذر رفع ${failed} من ${queued.length} صور: ${reason} تقدر ترفعها من زر التعديل`);
          setBusy(false);
          return;
        }
      }
      onDone();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذر الحفظ");
    } finally {
      setBusy(false);
    }
  }

  async function upload(file: File) {
    if (!id) return;
    const form = new FormData();
    form.append("file", file);
    try {
      await api(`/listings/${id}/photos`, { method: "POST", body: form });
      setPhotos(await api(`/listings/${id}/photos`));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذر رفع الصورة");
    }
  }

  async function removePhoto(pid: string) {
    await api(`/listings/${id}/photos/${pid}`, { method: "DELETE" });
    setPhotos((x) => x.filter((p) => p.id !== pid));
  }

  return (
    <>
    <form className="card" onSubmit={submit} autoComplete="off" style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>{id ? "تعديل العقار" : "عقار جديد"}</h2>
      <div className="grid3">
        <label className="f" htmlFor="title">الوصف المختصر<input id="title" type="text" required value={f.title} onChange={(e) => set("title", e.target.value)} /></label>
        <label className="f" htmlFor="district">الحي<input id="district" type="text" required value={f.district} onChange={(e) => set("district", e.target.value)} /></label>
        <label className="f" htmlFor="ptype">نوع العقار<input id="ptype" type="text" required value={f.propertyType} onChange={(e) => set("propertyType", e.target.value)} /></label>
        <label className="f" htmlFor="purpose">الغرض
          <select id="purpose" value={f.purpose} onChange={(e) => set("purpose", e.target.value as "SALE" | "RENT")}><option value="SALE">بيع</option><option value="RENT">إيجار</option></select></label>
        {f.purpose === "SALE" && <label className="f" htmlFor="pricetype">نوع السعر
          <select id="pricetype" value={type} onChange={(e) => set("priceType", e.target.value as PriceType)}>
            {PRICE_TYPES.map(([k, label]) => <option key={k} value={k}>{label}</option>)}</select></label>}
        <label className="f" htmlFor="price">{type === "BID" ? "السوم الحالي (ريال)" : type === "FINAL" ? "الحد (ريال)" : `السعر (ريال${f.purpose === "RENT" ? " سنويا" : ""})`}<input id="price" type="number" min={1} required value={f.price || ""} onChange={(e) => set("price", Number(e.target.value))} /></label>
        {type === "BID" && <label className="f" htmlFor="limit">حد المالك، لك أنت فقط (ريال)<input id="limit" type="number" min={1} value={f.limitPrice ?? ""} onChange={(e) => set("limitPrice", e.target.value ? Number(e.target.value) : null)} /></label>}
        <label className="f" htmlFor="area">المساحة (م²)<input id="area" type="number" min={1} value={f.areaSqm ?? ""} onChange={(e) => set("areaSqm", e.target.value ? Number(e.target.value) : null)} /></label>
        <label className="f" htmlFor="rooms">الغرف<input id="rooms" type="number" min={0} value={f.rooms ?? ""} onChange={(e) => set("rooms", e.target.value ? Number(e.target.value) : null)} /></label>
        <label className="f" htmlFor="license">رقم ترخيص الإعلان<input id="license" type="text" className="mono" required pattern="7\d{9}" inputMode="numeric" autoComplete="off" value={f.adLicense} disabled={!!id} onChange={(e) => { set("adLicense", e.target.value.replace(/\D/g, "")); setSameLicense(null); }} /></label>
        <label className="f" htmlFor="expiry">تاريخ انتهاء الترخيص (ميلادي)<input id="expiry" type="date" required value={f.licenseExpiry} onChange={(e) => set("licenseExpiry", e.target.value)} /></label>
        <label className="f" htmlFor="marketer">المسوق المسؤول
          <select id="marketer" value={f.marketerId ?? ""} onChange={(e) => set("marketerId", e.target.value || null)}>
            <option value="">حسب الحي</option>
            {marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
          </select></label>
        <label className="f" htmlFor="vacant">الحالة
          <select id="vacant" value={f.vacant ? "1" : "0"} onChange={(e) => set("vacant", e.target.value === "1")}><option value="1">شاغر</option><option value="0">مسكون</option></select></label>
      </div>
      <div className="grid2">
        <label className="f" htmlFor="loc">رابط الموقع
          <input id="loc" type="text" dir="ltr" value={loc} onChange={(e) => setLoc(e.target.value)} /></label>
        <label className="f" htmlFor="video">رابط فيديو أو جولة افتراضية<input id="video" type="url" dir="ltr" value={f.videoUrl ?? ""} onChange={(e) => set("videoUrl", e.target.value)} /></label>
      </div>
      <label className="f" htmlFor="desc">وصف إضافي<textarea id="desc" rows={3} value={f.description ?? ""} onChange={(e) => set("description", e.target.value)} /></label>
      {id && (
        <div>
          <span className="f">الزيارة الذاتية</span>
          <div className="grid3" style={{ marginTop: 6 }}>
            {(["LOCK", "GUARD", "KEY"] as const).map((m) => (
              <div key={m}>
                <label className="check"><input type="checkbox" checked={access.methods.includes(m)}
                  onChange={(e) => setAccess({ ...access, methods: e.target.checked ? [...access.methods, m] : access.methods.filter((x) => x !== m) })} />{ACCESS_LABELS[m]}</label>
                <input type="text" aria-label={`تفاصيل ${ACCESS_LABELS[m]}`}
                  placeholder={m === "LOCK" ? "مكان القفل" : m === "GUARD" ? "اسم الحارس أو المالك ورقمه" : "مكان استلام المفتاح"}
                  value={m === "LOCK" ? access.lockNote : m === "GUARD" ? access.guard : access.keyPoint}
                  onChange={(e) => setAccess({ ...access, ...(m === "LOCK" ? { lockNote: e.target.value } : m === "GUARD" ? { guard: e.target.value } : { keyPoint: e.target.value }) })} />
              </div>
            ))}
          </div>
        </div>
      )}
      {id ? (
        <div>
          <span className="f">الصور ({photos.length}/{MAX_LISTING_PHOTOS})</span>
          <div className="photos" style={{ marginTop: 6 }}>
            {photos.map((p) => (
              <span key={p.id} style={{ position: "relative" }}>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={/^(blob:|\/_next\/)/.test(p.url) ? p.url : `/api${p.url.replace(/^\/api/, "")}`} alt="" />
                <button type="button" className="btn" style={{ position: "absolute", top: 2, left: 2, padding: "0 6px" }} onClick={() => removePhoto(p.id)} aria-label="حذف الصورة">×</button>
              </span>
            ))}
          </div>
          {photos.length < MAX_LISTING_PHOTOS && <input type="file" accept="image/jpeg,image/png,image/webp" onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} style={{ marginTop: 8 }} aria-label="رفع صورة" />}
        </div>
      ) : queued.length > 0 || f.photoUrls.length > 0 ? (
        <div>
          <span className="f">صور الإعلان ({queued.length || f.photoUrls.length})</span>
          <div className="photos" style={{ marginTop: 6 }}>
            {queued.length > 0 ? queued.map((q, i) => (
              <span key={q.url} style={{ position: "relative" }}>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={q.url} alt={`صورة ${i + 1}`} />
                <button type="button" className="btn" style={{ position: "absolute", top: 2, left: 2, padding: "0 6px" }}
                  onClick={() => setQueued((x) => x.filter((y) => y !== q))} aria-label="حذف الصورة">×</button>
              </span>
            )) : f.photoUrls.map((u, i) => (
              <span key={u} style={{ position: "relative" }}>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={u} alt={`صورة ${i + 1}`} referrerPolicy="no-referrer" />
                <button type="button" className="btn" style={{ position: "absolute", top: 2, left: 2, padding: "0 6px" }}
                  onClick={() => set("photoUrls", f.photoUrls.filter((x) => x !== u))} aria-label="حذف الصورة">×</button>
              </span>
            ))}
          </div>
        </div>
      ) : (
        <p className="small muted">الصور تنضاف بعد الحفظ</p>
      )}
      {error && <p className="err" role="alert">{error}</p>}
      {sameLicense && (
        <p className="note note-warn" role="alert">
          رقم الترخيص <bdi className="mono">{sameLicense.license}</bdi> مسجل لعقار عندكم: «{sameLicense.title}». الحفظ يحدث ذاك العقار بدل إضافة عقار جديد.
          تأكد من الرقم في إعلانك، أو اضغط «حفظ وتحديث العقار» إن كان هو نفسه.
        </p>
      )}
      <div className="row">
        <button className="btn primary" disabled={busy}>{busy ? progress || "جار الحفظ…" : sameLicense ? "حفظ وتحديث العقار" : "حفظ"}</button>
        <button type="button" className="btn" onClick={onDone}>إلغاء</button>
      </div>
    </form>
    {id && <><UnitsBox listingId={id} /><OwnerBox listingId={id} /><MediationBox listingId={id} /></>}
    </>
  );
}
