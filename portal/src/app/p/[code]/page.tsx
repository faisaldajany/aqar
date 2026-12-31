import type { Metadata } from "next";
import { cache } from "react";
import { LogoMark } from "@/components/Logo";
import { priceText } from "@/lib/price";
import { LANGUAGES } from "@/lang";
import { dirOf, parseLang, translate, txIn, type Lang } from "@/lib/i18n";
import { adQuery } from "@/lib/ad";
import { readGone, readListing } from "./data";
import { Gallery } from "./Gallery";
import { Viewed } from "@/components/Viewed";
import s from "./page.module.css";

type Props = { params: Promise<{ code: string }>; searchParams: Promise<{ s?: string; l?: string }> };
const listing = cache(readListing);
/** A district the office has no words of its own for, in the names we know. */
const nameThere = (lang: Lang, district: string) => (LANGUAGES[lang].data as Record<string, string>)[district] ?? district;
const n = (x: number) => Number(x).toLocaleString("en-US");

export async function generateMetadata({ params, searchParams }: Props): Promise<Metadata> {
  const lang = parseLang((await searchParams).l), t = translate(lang), l = await listing((await params).code, lang);
  if (!l) return { title: t("العقار لم يعد معروضا"), robots: { index: false } };
  const title = t`${l.title} في ${nameThere(lang, l.district)}`, description = t`${priceText(l, t)}، ${l.office}`;
  return {
    title, description, robots: { index: false },
    openGraph: { title, description, locale: lang === "ar" ? "ar_SA" : lang, type: "website", images: l.photos.slice(0, 1) },
    twitter: { card: l.photos.length ? "summary_large_image" : "summary", title, description, images: l.photos.slice(0, 1) },
  };
}

/** One listing, for whoever the office shares its link with. The office is the brand here; Hidaa is a line at the end. */
export default async function ListingPage({ params, searchParams }: Props) {
  const { code } = await params, { s: from, l: asked } = await searchParams, ad = adQuery(from), lang = parseLang(asked), t = translate(lang), dir = dirOf(lang);
  const l = await listing(code, lang);
  if (!l) {
    const was = await readGone(code);
    if (was) {
      return (
        <div className={s.ground} lang={lang} dir={dir}><main className={s.gone}>
          <h1>{t`${was.title} في ${nameThere(lang, was.district)} لم يعد معروضا`}</h1>
          <p>{t`راسل ${was.office}، وإذا توفر عندهم مثله يبلغونك على واتساب`}</p>
          <a className={s.cta} href={`/api/public/p/${code}/similar`} rel="nofollow">{t("بلغني إذا توفر مثله")}</a>
        </main></div>
      );
    }
    return (
      <div className={s.ground} lang={lang} dir={dir}><main className={s.gone}>
        <h1>{t("هذا العقار لم يعد معروضا")}</h1>
        <p>{t("يمكن انباع أو تأجر. ارجع للمكتب اللي أرسل لك الرابط واسأله عن عقار مثله")}</p>
      </main></div>
    );
  }
  const district = nameThere(lang, l.district), others = ["ar", ...(l.languages ?? [])].map(parseLang).filter((x, i, all) => x !== lang && all.indexOf(x) === i);
  const facts: [string, string][] = [[t("الحي"), district], [t("النوع"), t(l.propertyType)]];
  if (l.areaSqm) facts.push([t("المساحة"), t`${n(l.areaSqm)} م²`]);
  if (l.rooms) facts.push([t("الغرف"), String(l.rooms)]);
  const demo = code === "demo";
  return (
    <div className={s.ground} lang={lang} dir={dir}><main className={s.page}>
      {!demo && <Viewed page={`p/${code}`} />}
      <header className={s.office}><b>{l.office}</b><span>{t`رخصة فال ${l.falLicense}`}</span>
        {others.map((x) => <a key={x} className={s.other} lang={x} hrefLang={x} href={`/p/${code}${ad}${x === "ar" ? "" : `${ad ? "&" : "?"}l=${x}`}`}>{LANGUAGES[x].name}</a>)}
      </header>
      <Gallery photos={l.photos} lang={lang} alt={t`${l.title} في ${district}`} />
      <div className={s.body}>
        <div className={s.about}>
          <p className={s.kind}>{t`${l.purpose === "SALE" ? t("للبيع") : t("للإيجار")} في ${district}`}</p>
          <h1>{l.title}</h1>
          <dl className={s.facts}>{facts.map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>
          {!!l.units?.length && <div className={s.units}><h2>{t`الوحدات المتاحة (${l.units.length})`}</h2><ul>{l.units.map((u) => <li key={u.id}><b>{u.name}</b><span>{[u.rooms ? t`${u.rooms} غرف` : null, u.areaSqm ? t`${n(u.areaSqm)} م²` : null].filter(Boolean).join(t("، "))}</span><span>{t`${n(u.price)} ريال`}</span></li>)}</ul></div>}
          {l.description && <p className={s.text}>{l.description}</p>}
          <p className={s.links}>
            {l.latitude != null && l.longitude != null && <a href={`https://maps.google.com/?q=${l.latitude},${l.longitude}`} target="_blank" rel="noopener noreferrer">{t("الموقع على الخريطة")}</a>}
            {l.videoUrl && <a href={l.videoUrl} target="_blank" rel="noopener noreferrer">{t("فيديو العقار")}</a>}
          </p>
        </div>
        <aside className={s.ask}>
          <p className={s.price}>{priceText(l, t)}</p>
          {l.previousPrice != null && <p className={s.was}>{txIn(lang, "كان {0}", <s>{n(l.previousPrice)}</s>)}</p>}
          {l.whatsapp && (demo ? <span className={s.cta}>{t("اسأل عنه على واتساب")}</span>
            : <a className={s.cta} href={`/api/public/p/${code}/whatsapp${ad}${lang === "ar" ? "" : `${ad ? "&" : "?"}lang=${lang}`}`} rel="nofollow">{t("اسأل عنه على واتساب")}</a>)}
          <p className={s.small}>{txIn(lang, "ترخيص الإعلان {0}، ينتهي {1}", <bdi>{l.adLicense}</bdi>, <bdi>{l.licenseExpiry}</bdi>)}</p>
        </aside>
      </div>
      <footer className={s.foot}><a href="https://hidaaco.com"><LogoMark size={18} />{t("صفحة من حداء")}</a></footer>
    </main></div>
  );
}
