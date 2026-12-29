"use client";

import { rememberLang, type Lang } from "@/lib/i18n";
import { CompanyLine } from "./CompanyLine";
import { switchLang } from "./LangProvider";

const TEXT = {
  ar: { about: "الحداء: صوت الحادي اللي يمشي القافلة طول الليل", company: "شركة سعودية مقرها الرياض", privacy: "سياسة الخصوصية", terms: "الشروط والأحكام", refund: "الإلغاء والاسترجاع", label: "روابط حداء" },
  en: { about: "Hidaa: the song of the camel driver that keeps a caravan moving through the night", company: "A Saudi company based in Riyadh", privacy: "Privacy policy", terms: "Terms", refund: "Cancellation and refunds", label: "Hidaa links" },
};

/**
 * The footer of every page: who we are, the policies, the page's other language and the company behind Hidaa.
 * {@code other} is the same page's address in the other language, or "here" for a page that shows both at one address.
 * Leave it out on pages that are in one language only.
 */
export function SiteFooter({ lang, other }: { lang: Lang; other?: string }) {
  const t = TEXT[lang];
  const to: Lang = lang === "en" ? "ar" : "en";
  const name = to === "en" ? "English" : "العربية";
  const at = lang === "en" ? "/en" : "";
  return (
    <footer className="site-foot noprint" lang={lang} dir={lang === "en" ? "ltr" : "rtl"}>
      <div className="site-foot-row">
        <p>{t.about}<br />{t.company}{lang === "en" ? ", " : "، "}<a href="mailto:support@hidaaco.com"><bdi>support@hidaaco.com</bdi></a></p>
        <nav aria-label={t.label}>
          <a href={`${at}/privacy`}>{t.privacy}</a>
          <a href={`${at}/terms`}>{t.terms}</a>
          <a href={`${at}/refund`}>{t.refund}</a>
          {other === "here" ? <button type="button" lang={to} onClick={() => switchLang(to)}>{name}</button>
            : other ? <a href={other} hrefLang={to} lang={to} onClick={() => rememberLang(to)}>{name}</a> : null}
        </nav>
      </div>
      <CompanyLine className="site-foot-company" lang={lang} />
    </footer>
  );
}
