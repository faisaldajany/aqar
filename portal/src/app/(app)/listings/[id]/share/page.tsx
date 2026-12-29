"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, fmt, type Listing, type ListingLink } from "@/lib/api";
import { useHas, useOwner, useSession } from "../../../session";
import { drawPost, FORMATS, qrImage, type PostFormat } from "./post";

/** Everything to put a listing in front of people: its page, the code for the sign, and pictures ready to post. */
export default function SharePage() {
  const { id } = useParams<{ id: string }>();
  const { me } = useSession();
  const posts = useHas("POSTS"), waits = useHas("WAITLIST"), owner = useOwner();
  const [l, setL] = useState<Listing | null>(null);
  const [link, setLink] = useState<ListingLink | null>(null);
  const [photos, setPhotos] = useState<string[]>([]);
  const [photo, setPhoto] = useState(0);
  const [qr, setQr] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    let stale = false;
    (async () => {
      const x = await api<Listing>(`/listings/${id}`);
      const k = await api<ListingLink>(`/listings/${id}/link`, { method: "POST" });
      const p = await api<{ id: string; url: string }[]>(`/listings/${id}/photos`);
      const code = await qrImage(`${k.url}?from=sign`);
      if (stale) return;
      setL(x);
      setLink(k);
      // Photos linked from other sites cannot be drawn on: only the listing's own.
      setPhotos(p.map((y) => (/^(blob:|\/_next\/)/.test(y.url) ? y.url : `/api${y.url.replace(/^\/api/, "")}`)));
      setQr(code);
    })().catch((e) => { if (!stale) setError(e instanceof ApiError ? e.message : "تعذر تحميل العقار"); });
    return () => { stale = true; };
  }, [id]);

  const back = <Link className="btn" href="/listings">رجوع للعقارات</Link>;
  if (!l || !link) return <><p className={error ? "err" : "muted"} role={error ? "alert" : "status"}>{error || "جار التحميل…"}</p>{error && <div>{back}</div>}</>;

  async function copy() {
    try {
      await navigator.clipboard.writeText(link!.url);
      setNote("انتسخ الرابط");
    } catch {
      setNote("انسخ الرابط من الخانة");
    }
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h1>{`انشر ${l.title}`}</h1>
        {back}
      </div>
      <div className="share">
        <section className="card" aria-labelledby="ln-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2 id="ln-h">رابط الصفحة</h2>
          <input readOnly dir="ltr" value={link.url} aria-label="رابط صفحة العقار" onFocus={(e) => e.target.select()} />
          <div className="row">
            <button type="button" className="btn primary" onClick={() => void copy()}>نسخ</button>
            <a className="btn" href={link.url} target="_blank" rel="noopener noreferrer">فتح</a>
          </div>
          <p className="small muted" style={{ margin: 0 }}>{`انفتحت ${link.views} مرة، منها ${link.scans} من اللوحة، وراسلك منها ${link.clicks} على واتساب`}</p>
          {note && <p className="small" role="status" style={{ margin: 0 }}>{note}</p>}
          {waits ? <p className="small muted" style={{ margin: 0 }}>إذا انباع العقار، يطلع لمن يفتح الرابط زر «بلغني إذا توفر مثله»</p> : null}
        </section>
        <section className="card" aria-labelledby="qr-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2 id="qr-h">رمز لوحة العقار</h2>
          <div className="row" style={{ alignItems: "flex-start", flexWrap: "nowrap" }}>
            {/* eslint-disable-next-line @next/next/no-img-element */}
            {qr && <img src={qr} alt="رمز QR لصفحة العقار" width={116} height={116} style={{ borderRadius: 8, flex: "none" }} />}
            <p className="muted" style={{ margin: 0 }}>اللي يمر على اللوحة يصور الرمز، وتفتح له صور العقار وسعره وواتساب مكتبك</p>
          </div>
          <div className="row">
            <button type="button" className="btn primary" onClick={() => window.print()}>اطبع اللوحة</button>
            <a className="btn" href={qr} download={`hidaa-qr-${l.adLicense}.png`}>نزل الرمز</a>
          </div>
        </section>
        <section className="card wide" aria-labelledby="ps-h" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
          <h2 id="ps-h">صور جاهزة للنشر</h2>
          {!posts ? <Upgrade feature="POSTS" /> : photos.length === 0 ? (
            <p className="muted" style={{ margin: 0 }}>ارفع صورة للعقار أولا{owner && <>، من زر «تعديل» في <Link href="/listings">العقارات</Link></>}</p>
          ) : (
            <>
              {photos.length > 1 && (
                <div className="pickphoto" role="group" aria-label="اختر الصورة">
                  {photos.map((p, i) => (
                    <button key={p} type="button" aria-pressed={i === photo} aria-label={`صورة ${i + 1}`} onClick={() => setPhoto(i)}>
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img src={p} alt="" />
                    </button>
                  ))}
                </div>
              )}
              <div className="shots">
                {FORMATS.map((f) => <Shot key={f.id} f={f} l={l} photo={photos[photo]} url={link.url} office={me.office.name} fal={me.office.falLicense} />)}
              </div>
            </>
          )}
        </section>
      </div>
      <div className="signpaper" aria-hidden="true">
        <b>{l.purpose === "SALE" ? "للبيع" : "للإيجار"}</b>
        <p>{l.propertyType}{l.areaSqm ? `، ${fmt(l.areaSqm)} م²` : ""}</p>
        {/* eslint-disable-next-line @next/next/no-img-element */}
        {qr && <img src={qr} alt="" />}
        <p>صور الرمز، وشوف الصور والسعر</p>
        <p>{me.office.name}{me.whatsapp.displayPhone && <> <bdi>{me.whatsapp.displayPhone}</bdi></>}</p>
        <small>{`رخصة فال ${me.office.falLicense}، ترخيص الإعلان ${l.adLicense}`}</small>
      </div>
    </>
  );
}

function Shot({ f, ...d }: { f: PostFormat; l: Listing; photo: string; url: string; office: string; fal: string }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const [state, setState] = useState<"drawing" | "ready" | "failed">("drawing");
  const { l, photo, url, office, fal } = d;
  useEffect(() => {
    let stale = false;
    setState("drawing");
    if (ref.current) drawPost(ref.current, f, { l, photo, url, office, fal }).then(() => { if (!stale) setState("ready"); }, () => { if (!stale) setState("failed"); });
    return () => { stale = true; };
  }, [f, l, photo, url, office, fal]);

  function save() {
    ref.current?.toBlob((b) => {
      if (!b) return;
      const a = document.createElement("a");
      a.href = URL.createObjectURL(b);
      a.download = `hidaa-${f.id}-${l.adLicense}.jpg`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 1000);
    }, "image/jpeg", 0.92);
  }

  return (
    <figure>
      <canvas ref={ref} width={f.w} height={f.h} role="img" aria-label={`صورة ${f.name}: ${l.title}`} />
      <button type="button" className="btn" disabled={state !== "ready"} onClick={save}>{state === "failed" ? "تعذر رسم الصورة" : `نزل ${f.name}`}</button>
    </figure>
  );
}
