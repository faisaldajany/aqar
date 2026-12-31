import type { AfterDealState, Listing, MaintenanceReport, MediationState, OpenHouse, Rental, RentPayment, Shortlist, Unit } from "./api";
import { ApiError } from "./api";

/** The demo's units, contracts with owners, open houses, rent payments and maintenance. Everything is invented. */
type Call = { id: string; id2: string; b: Record<string, unknown> };
export type HomesAround = {
  listing: (id: string) => Listing; rentals: () => Rental[]; waiting: (l: Listing) => { conversationId: string; name: string | null }[]; people: () => { conversationId: string; name: string | null }[]; nextId: () => string;
};

const DAY = 86_400_000;
const date = (t: number) => new Date(t).toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });
const iso = (t: number) => new Date(t).toISOString();

function build() {
  const now = Date.now();
  return {
    units: new Map<string, Unit[]>(), mediation: new Map<string, MediationState>([["1", { endsOn: date(now + 12 * DAY), askedAt: null, answer: null, preview: null }]]),
    houses: new Map<string, OpenHouse>(), after: { url: "https://g.page/r/demo/review", templateStatus: "APPROVED", sent: 6 } as AfterDealState,
    payments: [
      { id: "p1", rentalId: "r2", title: "دور أرضي في حطين", tenant: "هدى", dueOn: date(now - 4 * DAY), amount: 23_750, reminded: true, claimed: true, paid: false },
      { id: "p2", rentalId: "r2", title: "دور أرضي في حطين", tenant: "هدى", dueOn: date(now + 87 * DAY), amount: 23_750, reminded: false, claimed: false, paid: false },
    ] as RentPayment[],
    reports: [
      { id: "x1", conversationId: "", title: "شقة 12 في الياسمين", tenant: "ماجد", details: "المكيف حق غرفة النوم ما يبرد من أمس", urgent: true, status: "OPEN", ownerTold: false, hasOwner: true, at: iso(now - 3 * 3_600_000) },
      { id: "x2", conversationId: "", title: "مكتب في العليا", tenant: "شركة رواد", details: "باب المدخل ما يقفل", urgent: false, status: "WORKING", ownerTold: true, hasOwner: true, at: iso(now - 2 * DAY) },
    ] as MaintenanceReport[],
  };
}
let S: ReturnType<typeof build> | null = null;
const state = () => (S ??= build());
export function resetHomes() { S = null; }

const found = <T,>(x: T | undefined): T => { if (!x) throw new ApiError(404, "not_found", "غير موجود"); return x; };
const dayAr = (d: string) => new Date(`${d}T12:00:00Z`).toLocaleDateString("ar-SA-u-ca-gregory-nu-latn", { weekday: "long", day: "numeric", month: "numeric" });
const timeAr = (t: string) => { const [h, m] = t.split(":").map(Number); return `${h % 12 || 12}:${String(m).padStart(2, "0")} ${h < 12 ? "ص" : "م"}`; };

export function homeRoutes(a: HomesAround): [string, RegExp, (c: Call) => unknown][] {
  const contract = (id: string): MediationState => {
    const m = state().mediation.get(id) ?? { endsOn: null, askedAt: null, answer: null, preview: null }, l = a.listing(id);
    const day = m.endsOn && new Date(`${m.endsOn}T12:00:00Z`).toLocaleDateString("ar-SA-u-ca-gregory-nu-latn", { day: "numeric", month: "long", year: "numeric" });
    return { ...m, preview: day ? `أهلا أبو سعد، عقد الوساطة على ${l.title} في ${l.district} ينتهي ${day}. خلاله: عرضناه على 41 عميل، وصلت صوره وموقعه 26، المعاينات 8. ودنا نكمل معك، وش رأيك؟` : null };
  };
  const house = (id: string): OpenHouse => state().houses.get(id) ?? { when: null, canInvite: a.waiting(a.listing(id)).length, guests: [] };
  const units = (id: string) => { const u = state().units; if (!u.has(id)) u.set(id, []); return u.get(id)!; };
  const reports = () => state().reports.map((r) => ({ ...r, conversationId: r.conversationId || a.people()[0].conversationId }));
  return [
    ["GET", /^\/listings\/([^/]+)\/units$/, ({ id }) => units(id)],
    ["POST", /^\/listings\/([^/]+)\/units$/, ({ id, b }) => {
      const now = units(id);
      for (const u of b as unknown as Unit[]) {
        const same = now.find((x) => x.name === u.name);
        if (same) Object.assign(same, { rooms: u.rooms, areaSqm: u.areaSqm, price: u.price }); else now.push({ ...u, id: a.nextId(), status: "FREE" });
      }
      return [...now];
    }],
    ["PUT", /^\/listings\/([^/]+)\/units\/([^/]+)$/, ({ id, id2, b }) => { found(units(id).find((u) => u.id === id2)).status = b.status as Unit["status"]; return units(id); }],
    ["DELETE", /^\/listings\/([^/]+)\/units\/([^/]+)$/, ({ id, id2 }) => { state().units.set(id, units(id).filter((u) => u.id !== id2)); return units(id); }],
    ["GET", /^\/listings\/([^/]+)\/mediation$/, ({ id }) => contract(id)],
    ["PUT", /^\/listings\/([^/]+)\/mediation$/, ({ id, b }) => { state().mediation.set(id, { endsOn: (b.endsOn as string | null) ?? null, askedAt: null, answer: null, preview: null }); return contract(id); }],
    ["POST", /^\/listings\/([^/]+)\/mediation\/ask$/, ({ id }) => { state().mediation.set(id, { ...contract(id), askedAt: iso(Date.now()) }); return contract(id); }],
    ["GET", /^\/listings\/([^/]+)\/open-house$/, ({ id }) => house(id)],
    ["POST", /^\/listings\/([^/]+)\/open-house$/, ({ id, b }) => {
      const guests = a.waiting(a.listing(id));
      state().houses.set(id, { when: `${dayAr(String(b.date))} من ${timeAr(String(b.from))} إلى ${timeAr(String(b.to))}`, canInvite: guests.length,
        guests: guests.map((g, i) => ({ conversationId: g.conversationId, name: g.name, status: i % 3 === 0 ? "COMING" : "INVITED" })) });
      return house(id);
    }],
    ["DELETE", /^\/listings\/([^/]+)\/open-house$/, ({ id }) => { state().houses.delete(id); return { notTold: 0 }; }],
    ["GET", /^\/after-deal$/, () => state().after],
    ["PUT", /^\/after-deal$/, ({ b }) => {
      if (!/^https:\/\/(g\.page|maps\.app\.goo\.gl|goo\.gl|search\.google\.com|(www\.)?google\.com|maps\.google\.com|share\.google)\//.test(String(b.url))) throw new ApiError(400, "bad_link", "الصق رابط تقييم مكتبك من خرائط Google");
      return (state().after = { ...state().after, url: String(b.url) });
    }],
    ["DELETE", /^\/after-deal$/, () => (state().after = { ...state().after, url: null })],
    ["GET", /^\/conversations\/([^/]+)\/shortlist$/, ({ id }): Shortlist => id !== a.people()[0].conversationId ? { url: null, items: [] } : { url: `${window.location.origin}/l/demo`, items: [
      { listingId: "1", listing: "فيلا 5 غرف بفناء داخلي في النرجس", liked: "أم سعد، سعد", disliked: "" }, { listingId: "4", listing: "فيلا دوبلكس زاوية في الياسمين", liked: "سعد", disliked: "أم سعد" }] }],
    ["GET", /^\/rent-payments$/, () => [...state().payments]],
    ["PUT", /^\/rentals\/([^/]+)\/payments$/, ({ id, b }) => {
      const s = state(), r = found(a.rentals().find((x) => x.id === id)), n = b.perYear as number | null;
      r.paymentsPerYear = n;
      s.payments = s.payments.filter((p) => p.rentalId !== id || p.paid);
      const start = new Date(`${r.endsOn}T12:00:00Z`);
      start.setUTCFullYear(start.getUTCFullYear() - 1);
      start.setUTCDate(start.getUTCDate() + 1);
      for (let i = 0; n && i < n; i++) {
        const d = new Date(start);
        d.setUTCMonth(d.getUTCMonth() + (i * 12) / n);
        if (d.getTime() > Date.now()) s.payments.push({ id: a.nextId(), rentalId: id, title: r.title, tenant: r.tenantName, dueOn: date(d.getTime()), amount: (r.annualRent ?? 0) / n, reminded: false, claimed: false, paid: false });
      }
      return [...s.payments].sort((x, y) => Number(x.paid) - Number(y.paid) || x.dueOn.localeCompare(y.dueOn));
    }],
    ["POST", /^\/rent-payments\/([^/]+)\/paid$/, ({ id }) => {
      const p = found(state().payments.find((x) => x.id === id)), owner = a.rentals().find((r) => r.id === p.rentalId)?.ownerPhone;
      p.paid = true;
      return { ownerTold: owner ? true : null, payments: [...state().payments] };
    }],
    ["POST", /^\/rent-payments\/([^/]+)\/remind$/, ({ id }) => { found(state().payments.find((x) => x.id === id)).reminded = true; return { payments: [...state().payments] }; }],
    ["GET", /^\/maintenance$/, reports],
    ["POST", /^\/maintenance\/([^/]+)\/status$/, ({ id, b }) => { found(state().reports.find((x) => x.id === id)).status = b.status as MaintenanceReport["status"]; return { told: true, reports: reports() }; }],
    ["POST", /^\/maintenance\/([^/]+)\/owner$/, ({ id }) => { found(state().reports.find((x) => x.id === id)).ownerTold = true; return { told: true, reports: reports() }; }],
  ];
}
