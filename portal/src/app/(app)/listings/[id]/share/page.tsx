"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, type Listing, type ListingLink } from "@/lib/api";
import { priceText } from "@/lib/price";
import { useHas, useOwner, useSession } from "../../../session";
import { Shot } from "@/components/Shot";
import { SignPaper } from "@/components/SignPaper";
import { qrImage } from "@/lib/qr";
import { drawPost, FORMATS, type PostFormat } from "@/lib/post";
import { t, translate } from "@/lib/i18n";
import { nameIn, named } from "@/lib/names";
import { NamesBox } from "@/components/NamesBox";
import { PickLang, useWrittenIn } from "@/components/PickLang";

/** Everything to put a listing in front of people: its page, the code for the sign, and pictures ready to post. */
export default function SharePage() {
  const { id } = useParams<{ id: string }>();
  const { me } = useSession();
  const posts = useHas("POSTS"), owner = useOwner();
  const [l, setL] = useState<Listing | null>(null);
  const [link, setLink] = useState<ListingLink | null>(null);
  const [photos, setPhotos] = useState<string[]>([]);
  const [photo, setPhoto] = useState(0);
  const [qr, setQr] = useState("");
  const { lang, setLang, ready, version, again } = useWrittenIn();
  const [note, setNote] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    let stale = false;
    (async () => {
      const x = await api<Listing>(`/listings/${id}`);
      const k = await api<ListingLink>(`/listings/${id}/link`, { method: "POST" });
      const p = await api<{ id: string; url: string }[]>(`/listings/${id}/photos`);
      if (stale) return;
      setL(x);
      setLink(k);
      // Photos linked from other sites cannot be drawn on: only the listing's own.
      setPhotos(p.map((y) => (/^(blob:|\/_next\/)/.test(y.url) ? y.url : `/api${y.url.replace(/^\/api/, "")}`)));
    })().catch((e) => { if (!stale) setError(e instanceof ApiError ? e.message : t("تعذر تحميل العقار")); });
    return () => { stale = true; };
  }, [id]);

  const chosen = photos[photo], office = me.office.name, fal = me.office.falLicense;
  // The page opens in the language of the picture or the sign that led to it.
  const url = link && (lang === "ar" ? link.url : `${link.url}?l=${lang}`);
  useEffect(() => {
    let stale = false;
    if (url) void qrImage(`${url}${url.includes("?") ? "&" : "?"}from=sign`).then((x) => { if (!stale) setQr(x); });
    return () => { stale = true; };
  }, [url]);
  const draw = useCallback((canvas: HTMLCanvasElement, f: PostFormat) => drawPost(canvas, f, { l: l!, photo: chosen, url: url!, office, fal, lang }),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- version: a corrected name is drawn again
    [l, chosen, url, office, fal, lang, version]);

  const back = <Link className="btn" href="/listings">{t("رجوع للعقارات")}</Link>;
  if (!l || !link || !url) return <><p className={error ? "err" : "muted"} role={error ? "alert" : "status"}>{error || t("جار التحميل…")}</p>{error && <div>{back}</div>}</>;

  const say = translate(lang);
  async function copy() {
    try {
      await navigator.clipboard.writeText(url!);
      setNote(t("انتسخ الرابط"));
    } catch {
      setNote(t("انسخ الرابط من الخانة"));
    }
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h1>{t`انشر ${named(l.title)}`}</h1>
        <div className="row"><PickLang lang={lang} onPick={setLang} />{back}</div>
      </div>
      <div className="share">
        <section className="card" aria-labelledby="ln-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2 id="ln-h">{t("رابط الصفحة")}</h2>
          <input readOnly dir="ltr" value={url} aria-label={t("رابط صفحة العقار")} onFocus={(e) => e.target.select()} />
          <div className="row">
            <button type="button" className="btn primary" onClick={() => void copy()}>{t("نسخ")}</button>
            <a className="btn" href={url} target="_blank" rel="noopener noreferrer">{t("فتح")}</a>
          </div>
          <p className="small muted" style={{ margin: 0 }}>{t`انفتحت ${link.views} مرة، منها ${link.scans} من اللوحة، وراسلك منها ${link.clicks} على واتساب`}</p>
          {note && <p className="small" role="status" style={{ margin: 0 }}>{note}</p>}
        </section>
        <section className="card" aria-labelledby="qr-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <h2 id="qr-h">{t("رمز لوحة العقار")}</h2>
          <div className="signcode">
            {/* eslint-disable-next-line @next/next/no-img-element */}
            {qr && <img src={qr} alt={t("رمز QR لصفحة العقار")} />}
            <div>
              <button type="button" className="btn primary" onClick={() => window.print()}>{t("اطبع اللوحة")}</button>
              <a className="btn" href={qr} download={`hidaa-qr-${l.adLicense}.png`}>{t("نزل الرمز")}</a>
            </div>
          </div>
        </section>
        <section className="card wide" aria-labelledby="ps-h" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
          <h2 id="ps-h">{t("صور جاهزة للنشر")}</h2>
          {!posts ? <Upgrade feature="POSTS" /> : photos.length === 0 ? (
            <p className="muted" style={{ margin: 0 }}>{t("ارفع صورة للعقار أولا")}{owner && <>{t("، من زر «تعديل» في")}{" "}<Link href="/listings">{t("العقارات")}</Link></>}</p>
          ) : (
            <>
              {photos.length > 1 && (
                <div className="pickphoto" role="group" aria-label={t("اختر الصورة")}>
                  {photos.map((p, i) => (
                    <button key={p} type="button" aria-pressed={i === photo} aria-label={t`صورة ${i + 1}`} onClick={() => setPhoto(i)}>
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img src={p} alt="" />
                    </button>
                  ))}
                </div>
              )}
              {!ready ? <p className="muted" role="status">{t("نترجم الأسماء…")}</p> : <div className="shots">
                {FORMATS.map((f) => <Shot key={f.id} f={f} draw={draw} name={l.adLicense} alt={named(l.title)} words={say`${nameIn(lang, l.title)} في ${nameIn(lang, l.district)}، ${priceText(l, say)}`} url={url} />)}
              </div>}
            </>
          )}
        </section>
        {lang !== "ar" && ready && owner && (
          <NamesBox lang={lang} onSaved={again} texts={[{ label: t("الوصف المختصر"), source: l.title }, { label: t("الحي"), source: l.district }, { label: t("اسم المكتب"), source: office },
            ...(l.description ? [{ label: t("وصف إضافي"), source: l.description, long: true }] : [])]} />
        )}
      </div>
      <SignPaper lang={lang} l={l} qr={qr} office={office} fal={fal} phone={me.whatsapp.displayPhone} />
    </>
  );
}
