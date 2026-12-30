import type { Metadata } from "next";
import { cache } from "react";
import { LogoMark } from "@/components/Logo";
import { priceText } from "@/lib/price";
import { adQuery } from "@/lib/ad";
import { readGone, readListing } from "./data";
import { Gallery } from "./Gallery";
import { Viewed } from "@/components/Viewed";
import s from "./page.module.css";

type Props = { params: Promise<{ code: string }>; searchParams: Promise<{ s?: string }> };
const listing = cache(readListing);
const n = (x: number) => Number(x).toLocaleString("en-US");

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const l = await listing((await params).code);
  if (!l) return { title: "العقار لم يعد معروضا", robots: { index: false } };
  const title = `${l.title} في ${l.district}`, description = `${priceText(l)}، ${l.office}`;
  return {
    title, description, robots: { index: false },
    openGraph: { title, description, locale: "ar_SA", type: "website", images: l.photos.slice(0, 1) },
    twitter: { card: l.photos.length ? "summary_large_image" : "summary", title, description, images: l.photos.slice(0, 1) },
  };
}

/** One listing, for whoever the office shares its link with. The office is the brand here; Hidaa is a line at the end. */
export default async function ListingPage({ params, searchParams }: Props) {
  const { code } = await params, ad = adQuery((await searchParams).s);
  const l = await listing(code);
  if (!l) {
    const was = await readGone(code);
    if (was) {
      return (
        <div className={s.ground} lang="ar" dir="rtl"><main className={s.gone}>
          <h1>{`${was.title} في ${was.district} لم يعد معروضا`}</h1>
          <p>{`راسل ${was.office}، وإذا توفر عندهم مثله يبلغونك على واتساب`}</p>
          <a className={s.cta} href={`/api/public/p/${code}/similar`} rel="nofollow">بلغني إذا توفر مثله</a>
        </main></div>
      );
    }
    return (
      <div className={s.ground} lang="ar" dir="rtl"><main className={s.gone}>
        <h1>هذا العقار لم يعد معروضا</h1>
        <p>يمكن انباع أو تأجر. ارجع للمكتب اللي أرسل لك الرابط واسأله عن عقار مثله</p>
      </main></div>
    );
  }
  const facts: [string, string][] = [["الحي", l.district], ["النوع", l.propertyType]];
  if (l.areaSqm) facts.push(["المساحة", `${n(l.areaSqm)} م²`]);
  if (l.rooms) facts.push(["الغرف", String(l.rooms)]);
  const demo = code === "demo";
  return (
    <div className={s.ground} lang="ar" dir="rtl"><main className={s.page}>
      {!demo && <Viewed page={`p/${code}`} />}
      <header className={s.office}><b>{l.office}</b><span>رخصة فال <bdi>{l.falLicense}</bdi></span></header>
      <Gallery photos={l.photos} alt={`${l.title} في ${l.district}`} />
      <div className={s.body}>
        <div className={s.about}>
          <p className={s.kind}>{l.purpose === "SALE" ? "للبيع" : "للإيجار"} في {l.district}</p>
          <h1>{l.title}</h1>
          <dl className={s.facts}>{facts.map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>
          {!!l.units?.length && <div className={s.units}><h2>{`الوحدات المتاحة (${l.units.length})`}</h2><ul>{l.units.map((u) => <li key={u.id}><b>{u.name}</b><span>{[u.rooms ? `${u.rooms} غرف` : null, u.areaSqm ? `${n(u.areaSqm)} م²` : null].filter(Boolean).join("، ")}</span><span>{n(u.price)} ريال</span></li>)}</ul></div>}
          {l.description && <p className={s.text}>{l.description}</p>}
          <p className={s.links}>
            {l.latitude != null && l.longitude != null && <a href={`https://maps.google.com/?q=${l.latitude},${l.longitude}`} target="_blank" rel="noopener noreferrer">الموقع على الخريطة</a>}
            {l.videoUrl && <a href={l.videoUrl} target="_blank" rel="noopener noreferrer">فيديو العقار</a>}
          </p>
        </div>
        <aside className={s.ask}>
          <p className={s.price}>{priceText(l)}</p>
          {l.previousPrice != null && <p className={s.was}>كان <s>{n(l.previousPrice)}</s></p>}
          {l.whatsapp && (demo ? <span className={s.cta}>اسأل عنه على واتساب</span>
            : <a className={s.cta} href={`/api/public/p/${code}/whatsapp${ad}`} rel="nofollow">اسأل عنه على واتساب</a>)}
          <p className={s.small}>ترخيص الإعلان <bdi>{l.adLicense}</bdi>، ينتهي <bdi>{l.licenseExpiry}</bdi></p>
        </aside>
      </div>
      <footer className={s.foot}><a href="https://hidaaco.com"><LogoMark size={18} />صفحة من حداء</a></footer>
    </main></div>
  );
}
