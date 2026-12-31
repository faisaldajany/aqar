"use client";

import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { Shot } from "@/components/Shot";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, customersAr, fmt, latinDigits, type AdSource, type OfficePageInfo, type Wanted, type WantedItem } from "@/lib/api";
import { drawWanted, FORMATS, ownerLink, wantedWords, type PostFormat } from "@/lib/post";
import { useHas } from "../session";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";
import { PickLang, useWrittenIn } from "@/components/PickLang";

const failed = (e: unknown) => (e instanceof ApiError ? e.message : t("تعذر الحفظ"));

/** What brings customers and properties: the office's page, a link for each ad, and posts for what customers want. */
export default function MarketingPage() {
  return <><h1>{t("التسويق")}</h1><OfficePageCard /><Ads /><WantedPosts /></>;
}

/** Copies, and says so on the button itself. */
function Copy({ text, label = t("انسخ الرابط"), primary = false }: { text: string; label?: string; primary?: boolean }) {
  const [copied, setCopied] = useState(false);
  return (
    <button type="button" className={primary ? "btn primary" : "btn"} onClick={() => navigator.clipboard.writeText(text).then(() => { setCopied(true); setTimeout(() => setCopied(false), 2000); }, () => window.prompt(t("انسخه من هنا"), text))}>
      <span aria-live="polite">{copied ? t("انتسخ") : label}</span>
    </button>
  );
}

function OfficePageCard() {
  const [p, setP] = useState<OfficePageInfo | null>(null);
  const [editing, setEditing] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<OfficePageInfo>("/office-page").then(setP).catch((e) => setError(e instanceof ApiError ? e.message : t("تعذر التحميل"))); }, []);

  async function rename(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError("");
    try {
      setP(await api<OfficePageInfo>("/office-page", { method: "PUT", json: { slug: String(new FormData(e.currentTarget).get("slug") ?? "") } }));
      setEditing(false);
    } catch (x) {
      setError(failed(x));
    }
  }

  return (
    <section className="card stacked" aria-labelledby="page-h">
      <h2 id="page-h">{t("كل عقاراتك في رابط واحد")}</h2>
      {p && (editing ? (
        <form className="row" onSubmit={(e) => void rename(e)}>
          <bdi className="muted">{`${p.url.slice(0, p.url.lastIndexOf("/") + 1).replace(/^https?:\/\//, "")}`}</bdi>
          <input name="slug" type="text" dir="ltr" defaultValue={p.slug} required minLength={3} maxLength={30} pattern="[A-Za-z0-9][A-Za-z0-9\-]{2,29}" autoFocus aria-label={t("اسم الرابط بالإنجليزي")} style={{ flex: "0 1 220px" }} />
          <button className="btn primary">{t("حفظ")}</button>
          <button type="button" className="btn" onClick={() => { setEditing(false); setError(""); }}>{t("إلغاء")}</button>
        </form>
      ) : (
        <div className="row">
          <input readOnly dir="ltr" value={p.url} aria-label={t("رابط صفحة المكتب")} onFocus={(e) => e.target.select()} style={{ flex: "1 1 260px" }} />
          <Copy text={p.url} primary />
          <a className="btn" href={p.url} target="_blank" rel="noopener noreferrer">{t("فتح")}</a>
          <button type="button" className="btn" onClick={() => setEditing(true)}>{t("غير الاسم")}</button>
        </div>
      ))}
      {p && <p className="muted" style={{ margin: 0 }}>{t`${p.listings} عقار معروض فيها، وانفتحت ${fmt(p.views)} مرة، وراسلك منها ${fmt(p.clicks)}`}</p>}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

function Ads() {
  const has = useHas("SOURCES");
  const [list, setList] = useState<AdSource[] | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  useEffect(() => { api<AdSource[]>("/sources").then(setList).catch((e) => setError(e instanceof ApiError ? e.message : t("تعذر التحميل"))); }, []);

  async function run(path: string, init: RequestInit & { json?: unknown }): Promise<boolean> {
    setBusy(true);
    setError("");
    try {
      setList(await api<AdSource[]>(path, init));
      return true;
    } catch (e) {
      setError(failed(e));
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget, f = new FormData(form), cost = latinDigits(String(f.get("cost") ?? "")).replace(/[^\d.]/g, "");
    if (await run("/sources", { method: "POST", json: { name: f.get("name"), opens: f.get("opens"), cost: cost ? Number(cost) : null } })) form.reset();
  }

  return (
    <section className="card stacked" aria-labelledby="ads-h">
      <h2 id="ads-h">{t("من وين يجي العميل")}</h2>
      {!has && <Upgrade feature="SOURCES" />}
      {list && list.length > 0 && (
        <Table head={[t("الإعلان"), t("راسلوك"), t("صفقات"), t("كلفك العميل"), t("عاينوا"), t("ضغطوا"), t("دفعت"), ""]}>
          {list.map((a) => (
            <tr key={a.id}>
              <td>{a.name}</td><td className="num">{fmt(a.funnel.customers)}</td><td className="num"><b>{fmt(a.funnel.deals)}</b></td>
              <td className="num">{a.cost && a.funnel.customers ? t`${fmt(Math.round(a.cost / a.funnel.customers))} ريال` : "—"}</td><td className="num">{fmt(a.funnel.viewings)}</td>
              <td className="num">{fmt(a.clicks)}</td><td className="num">{a.cost == null ? "—" : t`${fmt(a.cost)} ريال`}</td>
              <td><span className="rowbtns"><Copy text={a.url} /><button type="button" className="btn" disabled={busy} onClick={() => void run(`/sources/${a.id}`, { method: "DELETE" })}>{t("حذف")}</button></span></td>
            </tr>
          ))}
        </Table>
      )}
      {has && (
        <form className="adform" onSubmit={(e) => void add(e)}>
          <label className="f" htmlFor="ad-name">{t("الإعلان")}<input id="ad-name" name="name" type="text" required maxLength={60} placeholder={t("سناب، شهر يناير")} /></label>
          <label className="f" htmlFor="ad-opens">{t("يفتح")}<select id="ad-opens" name="opens" defaultValue="WHATSAPP"><option value="WHATSAPP">{t("واتساب المكتب")}</option><option value="PAGE">{t("صفحة عقاراتك")}</option></select></label>
          <label className="f" htmlFor="ad-cost">{t("كم دفعت عليه")}<input id="ad-cost" name="cost" type="text" inputMode="numeric" placeholder={t("ريال")} /></label>
          <button className="btn primary" disabled={busy}>{t("سو الرابط")}</button>
        </form>
      )}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

const kind = (w: WantedItem) => t`${t(w.type)} ${w.purpose === "SALE" ? t("للشراء") : t("للإيجار")} في ${named(w.district)}`;

function WantedPosts() {
  const has = useHas("WANTED");
  const [d, setD] = useState<Wanted | null>(null);
  const [at, setAt] = useState(0);
  useEffect(() => { api<Wanted>("/wanted").then(setD).catch(() => undefined); }, []);
  if (!d) return null;
  return (
    <section className="card stacked" aria-labelledby="wanted-h">
      <h2 id="wanted-h">{t("مطلوب")}</h2>
      {!has ? <Upgrade feature="WANTED" fact={d.customers > 0 ? t`${customersAr(d.customers)} يطلبون عقار ما عندك` : undefined} />
        : d.wanted.length === 0 ? <p className="muted" style={{ margin: 0 }}>{t("عندك عقار لكل طلب وصلك آخر شهرين")}</p> : (
          <>
            <label className="f" htmlFor="want">{t("وش تبي تطلب من الملاك")}
              <select id="want" value={at} onChange={(e) => setAt(Number(e.target.value))}>
                {d.wanted.map((w, i) => <option key={i} value={i}>{t`${kind(w)}، ${customersAr(w.customers)}`}</option>)}
              </select>
            </label>
            {d.whatsapp ? <WantedPost w={d.wanted[at]} d={d} whatsapp={d.whatsapp} /> : <p className="muted">{t("اربط رقم واتساب أول، عشان يراسلك الملاك عليه")}</p>}
          </>
        )}
    </section>
  );
}

function WantedPost({ w, d, whatsapp }: { w: WantedItem; d: Wanted; whatsapp: string }) {
  const { lang, setLang, ready } = useWrittenIn();
  const url = useMemo(() => ownerLink(w, whatsapp, lang), [w, whatsapp, lang]), words = wantedWords(w, d.office, d.falLicense, url, lang);
  const draw = useCallback((canvas: HTMLCanvasElement, f: PostFormat) => drawWanted(canvas, f, { w, url, office: d.office, fal: d.falLicense, lang }), [w, url, d.office, d.falLicense, lang]);
  if (!ready) return <p className="muted" role="status">{t("نترجم الأسماء…")}</p>;
  return (
    <>
      <div><PickLang lang={lang} onPick={setLang} /></div>
      <div className="shots">{FORMATS.map((f) => <Shot key={f.id} f={f} draw={draw} name="wanted" alt={t`مطلوب ${kind(w)}`} words={words.split("\n").slice(0, 3).join("\n")} url={url} />)}</div>
      <div><Copy text={words} label={t("انسخ النص")} /></div>
    </>
  );
}
