import { fmt, type Listing } from "@/lib/api";
import { dirOf, translate, type Lang } from "@/lib/i18n";
import { nameIn } from "@/lib/names";
import { LogoMark } from "./Logo";

/** The A4 sign that hangs on the property. Only the printer shows it (globals.css, "The sign"). */
export function SignPaper({ l, qr, office, fal, phone, lang }: { lang: Lang; l: Listing; qr: string; office: string; fal: string; phone?: string | null }) {
  const t = translate(lang);
  return (
    <div className="signpaper" aria-hidden="true" lang={lang} dir={dirOf(lang)}>
      {/* Here and not in globals.css, where the receipts' page rule would win. No margins, so the browser's date and address are off the paper too. */}
      <style>{"@page { size: A4; margin: 0; }"}</style>
      <header>
        <b>{l.purpose === "SALE" ? t("للبيع") : t("للإيجار")}</b>
        <p>{t(l.propertyType)}{l.areaSqm ? t`، ${fmt(l.areaSqm)} م²` : ""}{l.rooms ? t`، ${l.rooms} غرف` : ""}</p>
      </header>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      {qr && <img src={qr} alt="" />}
      <p className="ask">{t("صور الرمز، وشوف الصور والسعر")}</p>
      {phone && <bdi className="phone">{phone}</bdi>}
      <footer>
        <div><strong>{nameIn(lang, office)}</strong><span>{t`رخصة فال ${fal}`}</span><span>{t`ترخيص الإعلان ${l.adLicense}`}</span></div>
        <div className="by"><span><LogoMark size={22} /><strong>{t("حداء")}</strong></span><bdi>hidaaco.com</bdi></div>
      </footer>
    </div>
  );
}
