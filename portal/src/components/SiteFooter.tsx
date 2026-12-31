"use client";

import { LANGUAGES } from "@/lang";
import { dirOf, rememberLang, translate, type Lang } from "@/lib/i18n";
import { CompanyLine } from "./CompanyLine";
import { switchLang } from "./LangProvider";

const OTHERS = (lang: Lang) => (Object.keys(LANGUAGES) as Lang[]).filter((l) => l !== lang);

/**
 * The footer of every page: who we are, the policies, the page's other languages and the company behind Hidaa.
 * {@code other} is "here" for a page that shows every language at one address, or the address of the same page in the
 * other language, for the website, which is in Arabic and English. Leave it out on pages in one language only.
 */
export function SiteFooter({ lang, other }: { lang: Lang; other?: string }) {
  const t = translate(lang), at = lang === "ar" ? "" : "/en", to: Lang = lang === "ar" ? "en" : "ar";
  return (
    <footer className="site-foot noprint" lang={lang} dir={dirOf(lang)}>
      <div className="site-foot-row">
        <p>{t("الحداء: صوت الحادي اللي يمشي القافلة طول الليل")}<br />{t("شركة سعودية مقرها الرياض، ")}<a href="mailto:support@hidaaco.com"><bdi>support@hidaaco.com</bdi></a></p>
        <nav aria-label={t("روابط حداء")}>
          <a href={`${at}/privacy`}>{t("سياسة الخصوصية")}</a>
          <a href={`${at}/terms`}>{t("الشروط والأحكام")}</a>
          <a href={`${at}/refund`}>{t("الإلغاء والاسترجاع")}</a>
          {other === "here" ? OTHERS(lang).map((l) => <button key={l} type="button" lang={l} onClick={() => switchLang(l)}>{LANGUAGES[l].name}</button>)
            : other && <a href={other} hrefLang={to} lang={to} onClick={() => rememberLang(to)}>{LANGUAGES[to].name}</a>}
        </nav>
      </div>
      <CompanyLine className="site-foot-company" lang={lang === "ar" ? "ar" : "en"} />
    </footer>
  );
}
