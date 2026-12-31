import type { Metadata } from "next";
import { address } from "@/lib/seo";
import { cache } from "react";
import { LogoMark } from "@/components/Logo";
import { Viewed } from "@/components/Viewed";
import { adQuery } from "@/lib/ad";
import { readOffice } from "./data";
import { Listings } from "./Listings";
import s from "./page.module.css";

type Props = { params: Promise<{ slug: string }>; searchParams: Promise<{ s?: string }> };
const office = cache(readOffice);

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { slug } = await params, o = await office(slug.toLowerCase());
  if (!o) return { title: "الصفحة غير موجودة", robots: { index: false } };
  const description = `عقارات ${o.office} المعروضة للبيع والإيجار، رخصة فال ${o.falLicense}`, images = o.listings.map((l) => l.photo).filter((p) => p !== null).slice(0, 1);
  return { title: o.office, description, alternates: address(`/m/${slug.toLowerCase()}`, "ar", false), robots: { index: slug !== "demo" }, openGraph: { title: o.office, description, locale: "ar_SA", type: "website", images } };
}

/** Everything one office has on the market. The office is the brand here; Hidaa is a line at the end. */
export default async function OfficePage({ params, searchParams }: Props) {
  const slug = (await params).slug.toLowerCase(), o = await office(slug), ad = adQuery((await searchParams).s), demo = slug === "demo";
  if (!o) return <div className={s.ground} lang="ar" dir="rtl"><main className={s.gone}><h1>الصفحة غير موجودة</h1><p>تأكد من الرابط مع المكتب</p></main></div>;
  return (
    <div className={s.ground} lang="ar" dir="rtl"><main className={s.page}>
      {!demo && <Viewed page={`m/${slug}`} />}
      <header className={s.office}>
        <div><h1>{o.office}</h1><p>رخصة فال <bdi>{o.falLicense}</bdi></p></div>
        {o.whatsapp && (demo ? <span className={s.cta}>راسلنا على واتساب</span> : <a className={s.cta} href={`/api/public/m/${slug}/whatsapp${ad}`} rel="nofollow">راسلنا على واتساب</a>)}
      </header>
      <Listings all={o.listings} ad={ad} />
      <footer className={s.foot}><a href="https://hidaaco.com"><LogoMark size={18} />صفحة من حداء</a></footer>
    </main></div>
  );
}
