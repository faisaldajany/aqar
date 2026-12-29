"use client";

import { FormEvent, ReactNode, useEffect, useLayoutEffect, useRef, useState } from "react";
import { rememberLang, type Lang } from "@/lib/i18n";
import { COPY } from "./copy";
import s from "./home.module.css";

const f = (n: number) => n.toLocaleString("en-US");
const EASE = "cubic-bezier(.22,1,.36,1)";
const calm = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
const useSafeLayoutEffect = typeof window === "undefined" ? useEffect : useLayoutEffect;

/** A new property, and which earlier customers it fits: the same rule the portal uses (budget, or up to 10% over it). */
export function Matches({ lang }: { lang: Lang }) {
  const c = COPY[lang].match;
  const [at, setAt] = useState(0);
  const [price, setPrice] = useState(c.listings[0].price);
  const [sent, setSent] = useState(false);
  const list = useRef<HTMLUListElement>(null);
  const was = useRef<Map<string, number> | null>(null);

  const listing = c.listings[at];
  const rows = c.seekers.map((x) => ({ ...x, fits: x.listing === at && x.budget * 1.1 >= price }));
  const order = [...rows].sort((a, b) => Number(b.fits) - Number(a.fits));
  const count = rows.filter((r) => r.fits).length;

  const items = () => Array.from(list.current?.children ?? []) as HTMLElement[];
  /** Where the rows are on screen now, even half way through a move. */
  function mark() {
    was.current = new Map(items().map((e) => [e.dataset.name ?? "", e.getBoundingClientRect().top]));
  }
  useSafeLayoutEffect(() => {
    const from = was.current;
    was.current = null;
    if (!from || calm()) return;
    items().forEach((e) => e.getAnimations().forEach((a) => { if (a.id === "go") a.cancel(); }));
    items().forEach((e) => {
      const d = (from.get(e.dataset.name ?? "") ?? 0) - e.getBoundingClientRect().top;
      if (Math.abs(d) > 1) e.animate([{ transform: `translateY(${d}px)` }, { transform: "none" }], { id: "go", duration: 340, easing: EASE });
    });
  });

  return (
    <div className={s.try}>
      <div>
        <fieldset>
          <legend>{c.legend}</legend>
          <div className={s.pick}>
            {c.listings.map((l, i) => (
              <label key={l.kind}>
                <input type="radio" name="listing" checked={i === at} onChange={() => { mark(); setAt(i); setPrice(l.price); setSent(false); }} />{l.title}
              </label>
            ))}
          </div>
        </fieldset>
        <label className={s.rng}>
          <span>{c.price} <output>{c.sar(price)}</output></span>
          <input type="range" min={listing.min} max={listing.max} step={listing.step} value={price} aria-valuetext={c.sar(price)}
            onChange={(e) => { mark(); setPrice(Number(e.target.value)); setSent(false); }} />
        </label>
      </div>
      <div className={s.res}>
        <h3 aria-live="polite">{c.count(count)}</h3>
        <ul className={s.who} ref={list}>
          {order.map((r) => (
            <li key={r.name} data-name={r.name} className={r.fits ? `${s.y}${sent ? ` ${s.s}` : ""}` : undefined}>
              <b>{r.name}</b>
              <i>{c.budget(c.listings[r.listing].asked, r.budget)}</i>
              <i>{!r.fits ? c.ago(r.days) : sent ? `${c.sent} ✓✓` : r.budget >= price ? c.fits : c.over(Math.ceil(((price - r.budget) / r.budget) * 100))}</i>
            </li>
          ))}
        </ul>
        <div className={s.act}>
          <button type="button" className={s.btn} disabled={!count || sent} onClick={() => setSent(true)}>{sent ? c.sent : c.send(count)}</button>
          <p className={s.note} role="status">{sent ? c.after : c.before}</p>
        </div>
      </div>
    </div>
  );
}

/** The same three messages, with Hidaa and without it. */
export function Compare({ lang }: { lang: Lang }) {
  const c = COPY[lang].compare;
  const [on, setOn] = useState(true);
  const [touched, setTouched] = useState(false);
  const pick = (v: boolean) => { setOn(v); setTouched(true); };
  const swap = touched ? ` ${s.swap}` : "";
  return (
    <>
      <div className={`${s.sw}${on ? "" : ` ${s.no}`}`} role="group" aria-label={c.label}>
        <button type="button" aria-pressed={on} onClick={() => pick(true)}>{c.withIt}</button>
        <button type="button" aria-pressed={!on} onClick={() => pick(false)}>{c.without}</button>
      </div>
      <ul className={`${s.tl}${swap}`} key={`list${on}`}>
        {c.rows.map(([time, text, done]) => (
          <li key={time}><time>{time}</time><q>{text}</q><p className={on ? s.good : s.bad}>{on ? done : c.none}</p></li>
        ))}
      </ul>
      <p className={`${s.sumup}${swap}`} key={`end${on}`} aria-live="polite">{on ? c.good : c.bad}</p>
    </>
  );
}

/** The set-up steps as bars as long as their minutes, drawn once when they come into view. */
export function Minutes({ children }: { children: ReactNode }) {
  const ref = useRef<HTMLOListElement>(null);
  const [wait, setWait] = useState(false);
  useEffect(() => {
    const el = ref.current;
    if (!el || calm() || !("IntersectionObserver" in window) || el.getBoundingClientRect().top <= innerHeight) return;
    setWait(true);
    const seen = new IntersectionObserver(([x]) => { if (x.isIntersecting) { setWait(false); seen.disconnect(); } }, { threshold: 0.35 });
    seen.observe(el);
    return () => seen.disconnect();
  }, []);
  return <ol ref={ref} className={wait ? s.wait : undefined}>{children}</ol>;
}

const PLANS = [{ price: 199, chats: 100 }, { price: 499, chats: 500 }, { price: 999, chats: 2000 }];

/** The month's price for a number of conversations: the cheapest plan, with its extra conversations (the first plan sells none). */
export function Pricing({ lang }: { lang: Lang }) {
  const c = COPY[lang].pricing;
  const [n, setN] = useState(300);
  const costs = PLANS.map((p, i) => (i === 0 && n > p.chats ? Infinity : p.price + Math.max(0, n - p.chats) * 0.5));
  const cost = Math.min(...costs);
  const k = costs.indexOf(cost);
  const extra = Math.max(0, n - PLANS[k].chats);
  const [a, b, z] = c.day(Math.ceil(cost / 30));
  const cell = (i: number) => (i === k ? s.on : undefined);
  return (
    <>
      <div className={s.calc}>
        <label className={s.rng} style={{ margin: 0 }}>
          <span>{c.chats} <output>{f(n)}</output></span>
          <input type="range" min={20} max={2400} step={20} value={n} onChange={(e) => setN(Number(e.target.value))} />
          <span className={s.note} style={{ fontWeight: 400 }}>{c.perDay(Math.max(1, Math.round(n / 30)))}</span>
        </label>
        <div aria-live="polite">
          <p className={s.sum}>{f(cost)} <small>{c.month}</small></p>
          <p className={s.lead}>{c.plan(c.names[k], extra, extra * 0.5)}</p>
          <p className={s.day1}>{a}<b>{b}</b>{z}</p>
        </div>
      </div>
      <table className={s.pl}>
        <thead><tr><td />{c.names.map((x, i) => <th key={x} scope="col" className={cell(i)}>{x}</th>)}</tr></thead>
        <tbody>
          {c.rows.map(([head, ...cells]) => (
            <tr key={head}><th scope="row">{head}</th>{cells.map((x, i) => <td key={i} className={cell(i)}>{x}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </>
  );
}

/** A question to the support inbox. */
export function Talk({ lang }: { lang: Lang }) {
  const c = COPY[lang].talk;
  const [busy, setBusy] = useState(false);
  const [said, setSaid] = useState<{ text: string; ok: boolean } | null>(null);

  async function send(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget;
    const d = new FormData(form);
    const [name, contact, message] = ["name", "contact", "message"].map((k) => String(d.get(k) ?? "").trim());
    if (!name || !contact || message.length < 10) { setSaid({ text: c.incomplete, ok: false }); return; }
    const isEmail = contact.includes("@");
    setBusy(true);
    setSaid(null);
    try {
      const res = await fetch("/api/public/support", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name, email: isEmail ? contact : null, phone: isEmail ? null : contact,
          topic: "سؤال عن الخدمة", // the support inbox's own category, in Arabic either way
          message, source: "website", website: d.get("website"),
        }),
      });
      if (!res.ok) {
        // The server's messages are in Arabic: the English page shows its own.
        const data = await res.json().catch(() => ({}));
        setSaid({ text: lang === "en" ? c.failed : data.message ?? c.failed, ok: false });
        return;
      }
      form.reset();
      setSaid({ text: c.sent, ok: true });
    } catch {
      setSaid({ text: c.offline, ok: false });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className={s.form} onSubmit={send} noValidate>
      <label>{c.name}<input name="name" type="text" required maxLength={120} autoComplete="name" /></label>
      <label>{c.contact}<input name="contact" type="text" required maxLength={200} dir="ltr" /></label>
      <label className={s.all}>{c.message}<textarea name="message" required minLength={10} maxLength={2000} rows={4} /></label>
      {/* Hidden from people; bots fill it in. */}
      <input name="website" type="text" tabIndex={-1} autoComplete="off" aria-hidden="true" className={s.hp} />
      <div className={`${s.all} ${s.go}`} style={{ margin: 0 }}>
        <button type="submit" className={s.btn} disabled={busy}>{busy ? c.sending : c.send}</button>
        <p role="status" className={said ? (said.ok ? s.fine : s.bad) : undefined}>{said?.text}</p>
      </div>
    </form>
  );
}

/** The same page in the other language; the choice is remembered, so the office app opens in it too. */
export function OtherLang({ lang, children }: { lang: Lang; children: ReactNode }) {
  const to: Lang = lang === "en" ? "ar" : "en";
  return <a href={to === "en" ? "/en" : "/"} hrefLang={to} lang={to} dir={to === "en" ? "ltr" : "rtl"} onClick={() => rememberLang(to)}>{children}</a>;
}
