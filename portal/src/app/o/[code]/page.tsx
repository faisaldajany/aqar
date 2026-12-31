import type { Metadata } from "next";
import { LogoMark } from "@/components/Logo";
import { apiOrigin } from "@/lib/api-origin";
import { priceText, type PriceType } from "@/lib/price";
import s from "./page.module.css";

export const metadata: Metadata = { title: "عقاراتك", robots: { index: false, follow: false }, referrer: "no-referrer" };

type Counts = { customers: number; cards: number; viewings: number };
type Property = {
  title: string; district: string; purpose: "SALE" | "RENT"; price: number; priceType?: PriceType | null; sold: boolean; since: string; licenseExpiry: string; week: Counts; month: Counts;
  viewings: { at: string; done: boolean }[];
  whyNot?: { answers: number; price: number; place: number; home: number } | null;
};
type OwnerPage = { office: string; name?: string | null; properties: Property[] };

const n = (x: number) => Number(x).toLocaleString("en-US");
const at = (iso: string) => new Date(iso).toLocaleString("ar-SA-u-ca-gregory-nu-latn", { weekday: "long", day: "numeric", month: "long", hour: "numeric", minute: "2-digit", timeZone: "Asia/Riyadh" });
const day = (iso: string) => new Date(iso).toLocaleDateString("ar-SA-u-ca-gregory-nu-latn", { day: "numeric", month: "long", year: "numeric", timeZone: "Asia/Riyadh" });

/** /o/demo: an invented owner, for visitors of the demo. */
function sample(): OwnerPage {
  const t = (d: number, h: number) => new Date(new Date(Date.now() + d * 86_400_000).setUTCHours(h, 0, 0, 0)).toISOString();
  return { office: "مكتب الأفق العقاري", name: "أبو سعد", properties: [
    { title: "فيلا 5 غرف بفناء داخلي", district: "النرجس", purpose: "SALE", price: 1_950_000, sold: false, since: t(-21, 9), licenseExpiry: "2027-04-04", whyNot: { answers: 6, price: 4, place: 1, home: 1 }, week: { customers: 14, cards: 9, viewings: 3 }, month: { customers: 41, cards: 26, viewings: 8 },
      viewings: [{ at: t(1, 15), done: false }, { at: t(-1, 14), done: true }, { at: t(-3, 16), done: true }] },
  ] };
}

async function read(code: string): Promise<OwnerPage | null> {
  if (code === "demo") return sample();
  if (!/^[a-z0-9]{24}$/.test(code)) return null;
  const res = await fetch(`${apiOrigin()}/api/public/o/${code}`, { cache: "no-store" });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Owner page: ${res.status}`);
  return res.json();
}

/** What is happening with an owner's properties. Never who the customers are. */
export default async function OwnerPageView({ params }: { params: Promise<{ code: string }> }) {
  const d = await read((await params).code);
  if (!d) {
    return <div className={s.ground} lang="ar" dir="rtl"><main className={s.gone}><h1>هذه الصفحة لم تعد متاحة</h1><p>اطلب من المكتب رابط جديد</p></main></div>;
  }
  return (
    <div className={s.ground} lang="ar" dir="rtl">
      <main className={s.page}>
        <header>
          <p>{d.office}</p>
          <h1>{`أهلا ${d.name ?? "بك"}، هذا اللي صار على ${d.properties.length === 1 ? "عقارك" : "عقاراتك"}`}</h1>
        </header>
        {d.properties.map((p, i) => <PropertyView key={i} p={p} />)}
        <footer><a href="https://hidaaco.com"><LogoMark size={18} />صفحة من حداء</a></footer>
      </main>
    </div>
  );
}

function PropertyView({ p }: { p: Property }) {
  const next = p.viewings.filter((v) => !v.done && new Date(v.at) > new Date()).reverse(), done = p.viewings.filter((v) => v.done || new Date(v.at) <= new Date());
  const rows: [string, keyof Counts][] = [["عملاء انعرض عليهم", "customers"], ["وصلتهم الصور والموقع", "cards"], ["معاينات انحجزت", "viewings"]];
  return (
    <section className={s.property}>
      <h2>{p.title} <span>في {p.district}</span></h2>
      <p className={s.meta}>{p.sold ? (p.purpose === "SALE" ? "انباع" : "تأجر") : `معروض ${p.purpose === "SALE" ? "للبيع" : "للإيجار"}${p.priceType === "BID" ? " " : p.priceType === "FINAL" ? "، " : " بـ "}${priceText({ price: p.price, priceType: p.priceType })} من ${day(p.since)}`}</p>
      <table>
        <thead><tr><td /><th scope="col">آخر 7 أيام</th><th scope="col">آخر 30 يوم</th></tr></thead>
        <tbody>{rows.map(([label, k]) => <tr key={k}><th scope="row">{label}</th><td>{n(p.week[k])}</td><td>{n(p.month[k])}</td></tr>)}</tbody>
      </table>
      {p.whyNot && <><h3>{`رأي ${p.whyNot.answers} عاينوه وما كملوا`}</h3><ul>{([["السعر", p.whyNot.price], ["الموقع", p.whyNot.place], ["العقار نفسه", p.whyNot.home]] as [string, number][]).filter(([, x]) => x > 0).map(([k, x]) => <li key={k}>{`${k}: ${x} من ${p.whyNot!.answers}`}</li>)}</ul></>}
      {next.length > 0 && <><h3>المعاينات الجاية</h3><ul>{next.map((v) => <li key={v.at}>{at(v.at)}</li>)}</ul></>}
      {done.length > 0 && <><h3>المعاينات السابقة</h3><ul className={s.past}>{done.map((v) => <li key={v.at}>{at(v.at)}</li>)}</ul></>}
    </section>
  );
}
