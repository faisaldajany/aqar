import type { AdSource, Analytics, CustomerImportPreview, Funnel, Marketer, OfficePageInfo, PartnerPage, SharedListing, Wanted } from "./api";
import { ApiError, type Listing } from "./api";

/** The demo's marketing, partner offices, old customers and marketer assistant. Every office and number is invented. */
type Call = { id: string; b: Record<string, unknown>; form: FormData | null };
export type Around = {
  listings: () => Listing[]; marketers: () => Marketer[]; gaps: () => Analytics["gaps"]; office: () => { name: string; falLicense: string };
  waiting: (type: string, purpose: string, district: string, price: number) => number; nextId: () => string;
};

const HOUR = 3_600_000, ago = (h: number) => new Date(Date.now() - h * HOUR).toISOString();
const funnel = (customers: number, serious: number, viewings: number, deals: number, value: number): Funnel => ({ customers, serious, viewings, deals, value });

function build() {
  const theirs = (listingId: string, title: string, district: string, propertyType: string, purpose: "SALE" | "RENT", price: number, areaSqm: number, rooms: number | null, sharePercent: number): SharedListing =>
    ({ listingId, officeId: "x", sharePercent, title, district, propertyType, purpose, price, priceType: null, areaSqm, rooms, onMarket: true });
  return {
    slug: "alofuq",
    sources: [
      { id: "ad1", name: "سناب، شهر ديسمبر", opens: "WHATSAPP", url: "https://hidaaco.com/s/k7p2qx", cost: 1500, clicks: 412, createdAt: ago(700), funnel: funnel(63, 21, 9, 2, 2_010_000) },
      { id: "ad2", name: "إعلان إكس", opens: "PAGE", url: "https://hidaaco.com/s/m4w9tb", cost: 2000, clicks: 655, createdAt: ago(690), funnel: funnel(18, 4, 1, 0, 0) },
      { id: "ad3", name: "قوقل ماب", opens: "PAGE", url: "https://hidaaco.com/s/h3r8vn", cost: null, clicks: 97, createdAt: ago(1500), funnel: funnel(26, 11, 6, 1, 58_000) },
    ] as AdSource[],
    offered: [
      { office: "مكتب دار الشمال", l: theirs("p1", "فيلا جديدة بمصعد", "العارض", "فيلا", "SALE", 1_620_000, 312, 5, 50) },
      { office: "بيوت الرياض العقارية", l: theirs("p2", "شقة بروف خاص", "الياسمين", "شقة", "RENT", 62_000, 165, 3, 40) },
      { office: "مكتب دار الشمال", l: theirs("p3", "دور علوي بمدخل مستقل", "المونسية", "دور", "RENT", 45_000, 220, 4, 50) },
    ],
    mine: [] as SharedListing[],
    requests: [
      { id: "q1", incoming: true, office: "بيوت الرياض العقارية", falLicense: "1200000077", whatsapp: null, url: null, listingId: "4", title: "فيلا دوبلكس زاوية", district: "الياسمين", sharePercent: 50, customers: 2,
        note: "العميل كاش وجاهز يعاين هالأسبوع", status: "PENDING", createdAt: ago(3) },
    ] as PartnerPage["requests"],
  };
}
let S: ReturnType<typeof build> | null = null;
const state = () => (S ??= build());
export function resetGrowth() { S = null; }

const share = (l: Listing, sharePercent: number): SharedListing =>
  ({ listingId: l.id, officeId: "demo", sharePercent, title: l.title, district: l.district, propertyType: l.propertyType, purpose: l.purpose, price: l.price, priceType: l.priceType ?? null, areaSqm: l.areaSqm, rooms: l.rooms, onMarket: l.status === "ACTIVE" });

export function growthRoutes(a: Around): [string, RegExp, (c: Call) => unknown][] {
  const page = (): OfficePageInfo => ({ slug: state().slug, url: `${window.location.origin}/m/demo`, views: 1240, clicks: 186, listings: a.listings().filter((l) => l.status === "ACTIVE").length });
  const partners = (): PartnerPage => {
    const s = state();
    if (s.mine.length === 0 && s.requests.some((r) => r.id === "q1")) s.mine.push(...a.listings().filter((l) => l.id === "4").map((l) => share(l, 50)));
    return { mine: s.mine, requests: s.requests, offered: s.offered.map(({ office, l }) => ({ office, listing: l, customers: a.waiting(l.propertyType, l.purpose, l.district, l.price) })).sort((x, y) => y.customers - x.customers) };
  };
  const answer = (id: string, status: PartnerPage["requests"][number]["status"]) => {
    const r = state().requests.find((x) => x.id === id);
    if (r) Object.assign(r, { status, whatsapp: status === "ACCEPTED" ? "966500000188" : null, url: status === "ACCEPTED" ? `${window.location.origin}/p/demo` : null });
    return partners();
  };
  return [
    ["GET", /^\/office-page$/, page],
    ["PUT", /^\/office-page$/, ({ b }) => { state().slug = String(b.slug).toLowerCase(); return page(); }],
    ["GET", /^\/sources$/, () => state().sources],
    ["POST", /^\/sources$/, ({ b }) => {
      const s = state();
      s.sources.unshift({ id: a.nextId(), name: String(b.name), opens: b.opens as AdSource["opens"], cost: b.cost as number | null, url: "https://hidaaco.com/s/t6y2cd", clicks: 0, createdAt: ago(0), funnel: funnel(0, 0, 0, 0, 0) });
      return s.sources;
    }],
    ["DELETE", /^\/sources\/([^/]+)$/, ({ id }) => { const s = state(); return (s.sources = s.sources.filter((x) => x.id !== id)); }],
    ["GET", /^\/wanted$/, (): Wanted => { const wanted = a.gaps(), o = a.office(); return { days: 60, customers: wanted.reduce((t, g) => t + g.customers, 0), wanted, office: o.name, falLicense: o.falLicense, whatsapp: "966500000100" }; }],
    ["GET", /^\/partners$/, partners],
    ["PUT", /^\/partners\/listings\/([^/]+)$/, ({ id, b }) => {
      const s = state(), l = a.listings().find((x) => x.id === id);
      if (l) s.mine = [share(l, Number(b.percent)), ...s.mine.filter((x) => x.listingId !== id)];
      return partners();
    }],
    ["DELETE", /^\/partners\/listings\/([^/]+)$/, ({ id }) => { const s = state(); s.mine = s.mine.filter((x) => x.listingId !== id); return partners(); }],
    ["POST", /^\/partners\/requests$/, ({ b }) => {
      const s = state(), o = s.offered.find((x) => x.l.listingId === b.listingId);
      if (o) s.requests.unshift({ id: a.nextId(), incoming: false, office: o.office, falLicense: "1200000066", whatsapp: null, url: null, listingId: o.l.listingId, title: o.l.title, district: o.l.district, sharePercent: o.l.sharePercent, customers: 1, note: null, status: "PENDING", createdAt: ago(0) });
      return partners();
    }],
    ["POST", /^\/partners\/requests\/([^/]+)\/accept$/, ({ id }) => answer(id, "ACCEPTED")],
    ["POST", /^\/partners\/requests\/([^/]+)\/reject$/, ({ id }) => answer(id, "REJECTED")],
    ["POST", /^\/partners\/requests\/([^/]+)\/close$/, ({ id }) => answer(id, "CLOSED")],
    ["PUT", /^\/marketers\/([^/]+)\/assistant$/, ({ id, b }) => { const m = a.marketers().find((x) => x.id === id); if (m) m.assistant = b.on === true; return a.marketers(); }],
    // The visitor's own file is never read here: whatever they pick, they see the same made-up list.
    ["POST", /^\/customer-imports\/preview$/, (): CustomerImportPreview => ({
      headers: ["الاسم", "رقم الجوال", "الطلب", "الميزانية"], total: 48, ready: 47, matchable: 39, invalid: 1,
      fields: [["PHONE", "الجوال", 1], ["NAME", "الاسم", 0], ["TYPE", "نوع العقار", null], ["PURPOSE", "شراء أو إيجار", null], ["DISTRICT", "الحي", null], ["BUDGET", "الميزانية", 3], ["NOTES", "الطلب أو الملاحظات", 2], ["AGREED", "وافق على الرسائل", null]]
        .map(([field, label, column]) => ({ field: String(field), label: String(label), required: field === "PHONE", column: column as number | null })),
      rows: [
        { row: 2, name: "أبو مشاري", phone: "0500000611", need: "فيلا للشراء في النرجس حتى 2,000,000 ريال", problem: null },
        { row: 3, name: "هيفاء", phone: "0500000612", need: "شقة للإيجار في الياسمين حتى 60,000 ريال", problem: null },
        { row: 4, name: "سامي", phone: "0500000613", need: "فيلا حتى 1,700,000 ريال", problem: "ينقصه شراء أو إيجار، الحي" },
        { row: 5, name: "أبو طلال", phone: null, need: "أرض للشراء في القيروان", problem: "رقم الجوال غير صحيح" },
      ],
    })],
    ["POST", /^\/customer-imports$/, () => { throw new ApiError(409, "demo", "إضافة عملائك في حسابك، مو في التجربة. سجل مكتبك وارفع ملفك"); }],
    ["POST", /^\/customers\/([^/]+)\/agreed$/, () => ({ agreed: true })],
  ];
}
