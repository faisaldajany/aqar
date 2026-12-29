import { Fragment } from "react";
import villa from "@/assets/villa.jpg";
import { CompanyLine } from "@/components/CompanyLine";
import type { Lang } from "@/lib/i18n";
import { COPY } from "./copy";
import s from "./home.module.css";
import { Compare, Matches, Minutes, OtherLang, Pricing, Talk } from "./parts";

const them = s.i, us = s.o;
/** How wide each set-up bar is on a phone, and when it is drawn. */
const BARS = [["22px", ".18s", "0s"], ["44px", ".4s", ".18s"], ["110px", "1.1s", ".58s"], ["44px", ".4s", "1.68s"]];

/** The home page, in Arabic at / and in English at /en. Its words are in copy.ts and its colours in app/theme.css. */
export function HomePage({ lang }: { lang: Lang }) {
  const c = COPY[lang];
  const photo = <img src={villa.src} width={villa.width} height={villa.height} alt={c.villa} />;
  const start = <a className={s.btn} href="/signup">{c.cta}</a>;
  return (
    <>
      <div id="home" className={s.root} lang={lang} dir={lang === "en" ? "ltr" : "rtl"}>
        <header className={s.open}>
          <div className={s.wrap}>
            <div className={s.bar}>
              <a className={s.logo} href="#home">
                <svg aria-hidden="true" width="30" height="30" viewBox="0 0 64 64">
                  <circle cx="12" cy="44" r="8" fill="currentColor" /><circle cx="32" cy="44" r="8" fill="currentColor" /><circle cx="52" cy="24" r="9" fill="var(--t-bright)" />
                </svg>{c.brand}
              </a>
              <nav aria-label={c.nav.label}>
                <a className={s.m} href="#try">{c.nav.features}</a><a className={s.m} href="#pricing">{c.nav.pricing}</a><a className={s.m} href="#faq">{c.nav.faq}</a>
                <OtherLang lang={lang}>{c.close.other}</OtherLang><a href="/login">{c.nav.login}</a>
              </nav>
            </div>
            <h1>
              {c.hero.before}{" "}
              <span className={s.ask}>{c.hero.waits.map((w, i) => <span key={w} aria-hidden={i < 2 ? true : undefined}>{w}</span>)}</span>
            </h1>
            <div className={s.under}>
              <div>
                <p className={s.say}>{c.hero.say}</p>
                <div className={s.go}>{start}<small>{c.trial}</small></div>
              </div>
              <div>
                <div className={s.wa}>
                  <p className={us}>{c.hero.chat[0]}</p><p className={them}>{c.hero.chat[1]}</p>
                  <p className={`${us} ${s.pic}`}>{photo}<span>{c.hero.chat[2]}</span></p>
                </div>
                <small>{c.hero.note}</small>
              </div>
            </div>
          </div>
        </header>

        <main>
          <section id="try"><div className={s.wrap}>
            <h2>{c.match.title}</h2>
            <p className={s.lead} style={{ marginTop: 16 }}>{c.match.lead}</p>
            <Matches lang={lang} />
          </div></section>

          <section className={s.chat}><div className={`${s.wrap} ${s.g}`}>
            <div>
              <h2>{c.chat.title}</h2>
              <ul className={s.steps}>{c.chat.steps.map(([a, b]) => <li key={a}><b>{a}</b><span>{b}</span></li>)}</ul>
            </div>
            <div>
              <div className={s.ph}>
                <header><b>{c.chat.office}</b><span>{c.chat.by}</span></header>
                <div className={s.wa}>
                  <p className={them}>{c.chat.ask}</p>
                  <p className={`${us} ${s.pic}`}>{photo}<span>{c.chat.villa[0]}<br />{c.chat.villa[1]}</span></p>
                  <p className={us}>{c.chat.rest[0]}</p><p className={them}>{c.chat.rest[1]}</p><p className={us}>{c.chat.rest[2]}</p>
                </div>
              </div>
              <p className={s.note} style={{ color: "var(--t-mist)", marginTop: 12 }}>{c.example}</p>
            </div>
          </div></section>

          <section><div className={s.wrap}>
            <h2>{c.compare.title}</h2>
            <Compare lang={lang} />
            <p className={s.note} style={{ marginTop: 12 }}>{c.example}</p>
          </div></section>

          <section className={s.day}><div className={s.wrap}>
            <h2>{c.day.title}</h2>
            <div className={s.win}>
              <header>{c.day.head} <span>{c.day.sample}</span></header>
              <div className={s.cols}>
                <div><h3>{c.day.viewings}</h3>{c.day.viewingRows.map(([a, b, x]) => <div key={a} className={s.rw}><time>{a}</time><span>{b}</span><em>{x}</em></div>)}</div>
                <div><h3>{c.day.needs}</h3>{c.day.needRows.map(([a, b]) => <div key={a} className={s.rw}><time>{a}</time><span>{b}</span></div>)}</div>
              </div>
            </div>
            <div className={s.why}>{c.day.why.map(([a, b]) => <div key={a}><b>{a}</b><p>{b}</p></div>)}</div>
          </div></section>

          <section><div className={`${s.wrap} ${s.lim}`}>
            <h2>{c.limits.title}</h2>
            <div>
              {c.limits.items.map(([a, q, r]) => (
                <div key={a} className={s.qa}><h3>{a}</h3><div className={s.wa}><p className={them}>{q}</p><p className={us}>{r}</p></div></div>
              ))}
            </div>
          </div></section>

          <section className={s.set}><div className={s.wrap}>
            <h2>{c.setup.title}</h2>
            <Minutes>
              {c.setup.steps.map(([a, b, x], i) => (
                <li key={a} style={{ "--w": BARS[i][0], "--t": BARS[i][1], "--at": BARS[i][2] } as React.CSSProperties}><b>{a}</b><span>{b}</span><span>{x}</span></li>
              ))}
            </Minutes>
          </div></section>

          <section id="pricing"><div className={s.wrap}>
            <h2>{c.pricing.title}</h2>
            <Pricing lang={lang} />
            <div style={{ marginTop: 30 }}>{start}</div>
            <div className={`${s.terms} ${s.note}`}>{c.pricing.terms.map((x) => <p key={x}>{x}</p>)}</div>
          </div></section>

          <section id="faq" className={s.faq} style={{ paddingTop: 0 }}><div className={`${s.wrap} ${s.lim}`}>
            <h2>{c.faq.title}</h2>
            <div>{c.faq.items.map(([q, a]) => <details key={q}><summary>{q}</summary><p>{a}</p></details>)}</div>
          </div></section>

          <section id="contact" className={s.talk}><div className={`${s.wrap} ${s.lim}`}>
            <h2>{c.talk.title}</h2>
            <Talk lang={lang} />
          </div></section>
        </main>

        <section className={s.end} style={{ paddingBottom: 36 }}><div className={s.wrap}>
          <h2>{c.close.title}</h2>
          <div className={s.go}>{start}<small style={{ color: "var(--t-mist)" }}>{c.trial}</small></div>
          <footer className={s.foot}>
            <p>{c.close.about.map((x, i) => <Fragment key={x}>{i > 0 && <br />}{x}</Fragment>)}</p>
            {(["privacy", "terms", "refund"] as const).map((k) => <a key={k} href={`${lang === "en" ? "/en" : ""}/${k}`}>{c.close[k]}</a>)}
            <OtherLang lang={lang}>{c.close.other}</OtherLang>
          </footer>
        </div></section>
      </div>
      <div className="company-bar" lang={lang} dir={lang === "en" ? "ltr" : "rtl"}><CompanyLine lang={lang} /></div>
    </>
  );
}
