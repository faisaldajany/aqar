import front from "@/assets/demo-front.jpg";
import gate from "@/assets/demo-gate.jpg";
import street from "@/assets/demo-street.jpg";
import { PICTURES, type PropertyType } from "@/lib/property-pictures";
import {
  ApiError, latinDigits, saudiMobile, type Alert, type Bid, type Billing, type Deposit, type InstallmentTerms, type Booking, type BookingSettings, type Conversation, type Handoff,
  type Insights, type Listing, type ListingForm, type WaNumber, type Analytics, type Funnel, type Marketer, type MarketerLogin, type ListingOwner, type FollowUpState, type Offer, type Rental, type RentalPage, type MissedCallState, type CommissionMonth, type Feature, type Me, type Message, type OfficeSettings, type Plan,
} from "./api";
import { growthRoutes, resetGrowth } from "./demo-growth";
import { homeRoutes, resetHomes } from "./demo-homes";
import { priceText } from "./price";
import { inArabic } from "@/lib/i18n";
import { NAMES } from "./demo-names";

/**
 * A made-up office for the public demo. It lives in this tab's memory: what the visitor changes stays while they look
 * around, and a reload starts it over. Nothing here is sent anywhere. Names, numbers and licences are invented.
 */

type Stage = "NEW" | "CONTACTED" | "VIEWING" | "WON" | "LOST";
type Temperature = "HOT" | "WARM" | "COLD";
type Customer = {
  conversationId: string; name: string; phone: string; purpose: "SALE" | "RENT"; propertyType: string; districts: string;
  budgetMin: number | null; budgetMax: number; payment: string | null; timeline: string | null; notes: string | null;
  temperature: Temperature; stage: Stage; stageAuto: boolean; stageAt: string; dealValue: number | null; lostReason: string | null;
  marketerId: string | null; marketer: string | null; createdAt: string; lastMessageAt: string; bookings: number; numberId: string;
};
type Fact = { id: string; question: string; answer: string; createdAt: string };
type Body = Record<string, unknown>;

const DAY = 86_400_000, HOUR = 3_600_000, MIN = 60_000;
const iso = (t: number) => new Date(t).toISOString();
const riyadhDate = (t: number) => new Date(t).toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });
const riyadhHour = (t: number) => Number(new Date(t).toLocaleString("en-US", { hour: "numeric", hourCycle: "h23", timeZone: "Asia/Riyadh" }));
/** A time of day in Riyadh, {@code days} from today. */
const at = (days: number, time: string) => new Date(`${riyadhDate(Date.now() + days * DAY)}T${time}:00+03:00`).getTime();
const f = (n: number) => n.toLocaleString("en-US");

const notHere = (what: string) => new ApiError(409, "demo", `${what} في حسابك، مو في التجربة. سجل مكتبك وجربها على بياناتك`);

function build() {
  const now = Date.now();
  // The same office for every visitor: a fixed sequence instead of Math.random.
  let seed = 20261229;
  const rnd = () => {
    seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  const pick = <T,>(xs: readonly T[]) => xs[Math.floor(rnd() * xs.length)];

  const marketers: Marketer[] = [
    { id: "m1", name: "خالد", waPhone: "966500000101", districts: ["النرجس", "القيروان", "العارض"], active: true, assistant: true },
    { id: "m2", name: "سارة", waPhone: "966500000102", districts: ["الياسمين", "الصحافة"], active: true },
    { id: "m3", name: "عبدالعزيز", waPhone: "966500000103", districts: ["الملقا", "حطين", "العليا"], active: true },
  ];
  const marketerFor = (district: string) => marketers.find((m) => m.districts.includes(district)) ?? marketers[0];

  const L = (id: string, title: string, district: string, propertyType: string, purpose: "SALE" | "RENT", price: number, areaSqm: number,
    rooms: number | null, expires: number, more: Partial<Listing> = {}): Listing => ({
    id, title, district, propertyType, purpose, price, areaSqm, rooms, adLicense: `72000${id.padStart(5, "0")}`,
    licenseExpiry: riyadhDate(now + expires * DAY), vacant: true, status: "ACTIVE", marketerId: marketerFor(district).id,
    latitude: 24.8 + Number(id) / 200, longitude: 46.62 + Number(id) / 300, videoUrl: null, photoUrls: [], uploadedPhotos: 3,
    description: null, source: "MANUAL", sourceUrl: null, selfVisitAccess: ["LOCK"], accessLockNote: "قفل على الباب الرئيسي", ...more,
  });
  const listings: Listing[] = [
    L("1", "فيلا 5 غرف بفناء داخلي", "النرجس", "فيلا", "SALE", 1_950_000, 375, 5, 96, { uploadedPhotos: 4, description: "درج داخلي، مجلس خارجي، موقف سيارتين" }),
    L("2", "شقة 3 غرف دور أول", "الياسمين", "شقة", "RENT", 60_000, 150, 3, 210),
    L("3", "شقة بمدخل خاص", "الملقا", "شقة", "SALE", 950_000, 140, 3, 74),
    L("4", "فيلا دوبلكس زاوية", "الياسمين", "فيلا", "SALE", 2_350_000, 320, 5, 143, { vacant: false }),
    L("5", "شقة عائلية قريبة من المدارس", "النرجس", "شقة", "RENT", 52_000, 135, 3, 188),
    L("6", "فيلا مودرن درج صالة", "القيروان", "فيلا", "SALE", 1_780_000, 300, 4, 7),
    L("7", "دور علوي بمدخل مستقل", "حطين", "دور", "RENT", 95_000, 260, 4, 120),
    L("8", "شقة غرفتين وصالة", "الصحافة", "شقة", "RENT", 48_000, 110, 2, 61),
    L("9", "أرض سكنية على شارع 15", "القيروان", "أرض", "SALE", 1_250_000, 400, null, 166, { uploadedPhotos: 1, priceType: "BID", limitPrice: 1_350_000 }),
    L("10", "مكتب بإطلالة على الشارع", "العليا", "مكتب", "RENT", 120_000, 180, null, 230, { uploadedPhotos: 0 }),
    L("11", "فيلا واسعة بملحق", "الملقا", "فيلا", "SALE", 3_100_000, 450, 6, 12, { priceType: "FINAL" }),
    L("12", "شقة مؤثثة", "الملقا", "شقة", "RENT", 78_000, 120, 2, 90, { status: "SOLD" }),
  ];

  const wants: [string, string, "SALE" | "RENT", number, number][] = [ // district, type, purpose, budget, weight
    ["النرجس", "فيلا", "SALE", 1_950_000, 9], ["الياسمين", "شقة", "RENT", 60_000, 9], ["الملقا", "شقة", "SALE", 980_000, 6],
    ["الياسمين", "فيلا", "SALE", 2_300_000, 4], ["النرجس", "شقة", "RENT", 52_000, 7], ["القيروان", "فيلا", "SALE", 1_750_000, 5],
    ["حطين", "دور", "RENT", 92_000, 3], ["الصحافة", "شقة", "RENT", 48_000, 5], ["العارض", "فيلا", "SALE", 1_600_000, 6],
    ["القيروان", "أرض", "SALE", 1_250_000, 2], ["العليا", "مكتب", "RENT", 120_000, 2], ["الملقا", "فيلا", "SALE", 3_000_000, 2],
  ];
  const wheel = wants.flatMap((w) => Array.from({ length: w[4] }, () => w));
  const NAMES = ["محمد", "نورة", "عبدالله", "سلطان", "ريم", "فيصل", "هند", "تركي", "لطيفة", "بدر", "منيرة", "سعود", "أمل", "ماجد", "الجوهرة", "عمر", "شهد", "يزيد", "مها", "راكان"];
  const KUNYA = ["أبو سلمان", "أم خالد", "أبو تركي", "أم عبدالله", "أبو نواف", "أم ريان", "أبو يوسف", "أبو ريان", "أم فهد", "أبو عمر"];
  const FAMILY = ["الشهري", "القحطاني", "الدوسري", "الحربي", "الزهراني", "المطيري", "الغامدي", "السبيعي"];
  const LOST = ["اشترى من مكتب ثاني", "أجل الشراء", "الميزانية أقل من المعروض", "ما رد بعد المعاينة"];

  const customer = (i: number, x: Partial<Customer>): Customer => {
    const [district, type, purpose, base] = pick(wheel);
    const age = 0.2 + 180 * Math.pow(rnd(), 1.35);
    const r = rnd(), old = age > 30;
    const stage: Stage = old ? (r < 0.06 ? "NEW" : r < 0.32 ? "CONTACTED" : r < 0.5 ? "VIEWING" : r < 0.62 ? "WON" : "LOST")
      : r < 0.44 ? "NEW" : r < 0.72 ? "CONTACTED" : r < 0.9 ? "VIEWING" : r < 0.95 ? "WON" : "LOST";
    const step = base >= 500_000 ? 50_000 : 1_000;
    const budgetMax = Math.round((base * (0.86 + rnd() * 0.36)) / step) * step;
    const created = now - age * DAY;
    const temperature: Temperature = stage === "VIEWING" || stage === "WON" ? "HOT" : pick(["HOT", "WARM", "WARM", "COLD"] as const);
    const m = temperature === "COLD" ? null : marketerFor(district);
    return {
      conversationId: `c${i}`, name: rnd() < 0.35 ? pick(KUNYA) : `${pick(NAMES)} ${pick(FAMILY)}`, phone: `0500000${String(200 + i).padStart(3, "0")}`,
      purpose, propertyType: type, districts: district, budgetMin: null, budgetMax, payment: purpose === "SALE" ? pick(["CASH", "FINANCE", "FINANCE"]) : null,
      timeline: pick(["خلال شهر", "خلال أسبوعين", "نهاية العقد الحالي", null]), notes: null, temperature, stage, stageAuto: rnd() < 0.7,
      stageAt: iso(created), dealValue: stage === "WON" ? Math.round((budgetMax * 0.97) / step) * step : null, lostReason: stage === "LOST" ? pick(LOST) : null,
      marketerId: m?.id ?? null, marketer: m?.name ?? null, createdAt: iso(created),
      lastMessageAt: iso(Math.min(now - 3 * HOUR, created + rnd() * 3 * DAY)), bookings: stage === "VIEWING" || stage === "WON" ? 1 : 0,
      numberId: m?.id === "m1" && rnd() < 0.6 ? "n2" : rnd() < 0.3 ? "n3" : "n1", ...x,
    };
  };
  const recent = (days: number, minutes: number) => ({ createdAt: iso(now - days * DAY - minutes * MIN), lastMessageAt: iso(now - minutes * MIN), stageAt: iso(now - minutes * MIN) });
  const k = (id: string) => { const m = marketers.find((x) => x.id === id)!; return { marketerId: m.id, marketer: m.name }; };
  const people: Customer[] = [
    customer(1, { name: "أبو فهد", purpose: "SALE", propertyType: "فيلا", districts: "النرجس", budgetMax: 2_000_000, payment: "CASH", timeline: "خلال شهر", temperature: "HOT", stage: "VIEWING", dealValue: null, lostReason: null, bookings: 1, ...k("m1"), ...recent(0, 6) }),
    customer(2, { name: "ناصر", purpose: "SALE", propertyType: "شقة", districts: "الملقا", budgetMax: 900_000, payment: "FINANCE", timeline: "خلال أسبوعين", notes: "يسأل عن آخر سعر", temperature: "HOT", stage: "CONTACTED", dealValue: null, lostReason: null, bookings: 0, ...k("m3"), ...recent(0, 14) }),
    customer(3, { name: "أم سعود", purpose: "RENT", propertyType: "شقة", districts: "الياسمين", budgetMax: 65_000, payment: null, timeline: "نهاية العقد الحالي", temperature: "WARM", stage: "NEW", dealValue: null, lostReason: null, bookings: 0, ...k("m2"), ...recent(0, 27) }),
    customer(4, { name: "سلطان", purpose: "SALE", propertyType: "فيلا", districts: "القيروان", budgetMax: 1_800_000, payment: "CASH", timeline: "خلال شهر", temperature: "HOT", stage: "VIEWING", dealValue: null, lostReason: null, bookings: 1, ...k("m1"), ...recent(1, 41) }),
    customer(5, { name: "نورة", purpose: "SALE", propertyType: "فيلا", districts: "العارض", budgetMax: 1_600_000, payment: "FINANCE", timeline: null, notes: "تبي تكلم أحد من المكتب", temperature: "WARM", stage: "NEW", dealValue: null, lostReason: null, bookings: 0, ...k("m1"), ...recent(0, 58) }),
    customer(6, { name: "James", purpose: "RENT", propertyType: "دور", districts: "حطين", budgetMax: 100_000, payment: null, timeline: "خلال أسبوعين", temperature: "HOT", stage: "VIEWING", dealValue: null, lostReason: null, bookings: 1, ...k("m3"), ...recent(1, 95) }),
    ...Array.from({ length: 294 }, (_, i) => customer(i + 7, {})),
  ];

  const numbers: Omit<WaNumber, "customers30d" | "marketer">[] = [
    { id: "n1", displayPhone: "+966 50 000 0100", verifiedName: "مكتب الأفق العقاري", label: "رقم المكتب", marketerId: null, main: true, coexistence: true, connectedAt: iso(now - 190 * DAY), templatesApproved: 10, lastMessageAt: iso(now - 6 * MIN) },
    { id: "n2", displayPhone: "+966 50 000 0101", verifiedName: "مكتب الأفق العقاري", label: "جوال خالد", marketerId: "m1", main: false, coexistence: true, connectedAt: iso(now - 185 * DAY), templatesApproved: 10, lastMessageAt: iso(now - 14 * MIN) },
    { id: "n3", displayPhone: "+966 50 000 0110", verifiedName: "الأفق فرع الشمال", label: "فرع الشمال", marketerId: null, main: false, coexistence: true, connectedAt: iso(now - 182 * DAY), templatesApproved: 10, lastMessageAt: iso(now - 58 * MIN) },
  ];

  let n = 0;
  const msg = (sender: Message["sender"], body: string, when: number, media?: { type: string; mediaId: string }): Message => ({
    id: `x${++n}`, direction: sender === "CUSTOMER" ? "IN" : "OUT", sender, type: media?.type ?? "text", body, mediaId: media?.mediaId ?? null,
    status: sender === "CUSTOMER" ? null : "READ", createdAt: iso(when),
  });
  const card = (l: Listing) => `${l.title} في ${l.district}${l.rooms ? `، ${l.rooms} غرف` : ""}، ${l.areaSqm} م²\n${priceText(l, inArabic)}\nرقم ترخيص الإعلان ${l.adLicense}`;
  const showing = (l: Listing, when: number): Message[] => [
    l.uploadedPhotos ? msg("AGENT", card(l), when, { type: "image", mediaId: photosOf(l)[0].url }) : msg("AGENT", card(l), when),
    msg("AGENT", `موقع ${l.title}`, when + 1000, { type: "location", mediaId: `geo:${l.latitude},${l.longitude}` }),
  ];

  const threads = new Map<string, Message[]>();
  const thread = (id: string, lines: [Message["sender"], string | Listing][]) => {
    const c = people.find((x) => x.conversationId === id)!, end = new Date(c.lastMessageAt).getTime();
    threads.set(id, lines.flatMap(([who, x], i) => {
      const when = end - (lines.length - 1 - i) * 70_000;
      return typeof x === "string" ? [msg(who, x, when)] : showing(x, when);
    }));
  };
  thread("c1", [["CUSTOMER", "السلام عليكم، عندكم فيلا بالنرجس حدود 2 مليون كاش؟"], ["AGENT", "وعليكم السلام، حياك الله. عندنا فيلا تناسب طلبك"], ["AGENT", listings[0]],
    ["AGENT", "أحجز لك معاينة؟ عندنا اليوم 4:30 العصر أو بكرة 6:00 المغرب"], ["CUSTOMER", "بكرة 6"], ["AGENT", "تم، موعدك بكرة 6:00 المغرب مع خالد. يذكرك قبلها بساعتين"], ["CUSTOMER", "ممتاز، يعطيك العافية"]]);
  thread("c2", [["CUSTOMER", "أبي شقة تمليك بالملقا"], ["AGENT", "أبشر، كم ميزانيتك تقريبا؟ والدفع كاش أو تمويل؟"], ["CUSTOMER", "900 ألف تمويل"], ["AGENT", listings[2]],
    ["CUSTOMER", "حلوة. كم آخر سعر؟ تنزل لـ 880؟"], ["AGENT", "السعر يحدده المكتب، وحولت طلبك لعبدالعزيز يكلمك بخصوصه"], ["CUSTOMER", "تمام أنتظره"]]);
  thread("c3", [["CUSTOMER", "كم إيجار الشقة اللي بالياسمين؟"], ["AGENT", listings[1]], ["CUSTOMER", "فيها موقف خاص؟"], ["AGENT", "ما عندي معلومة مؤكدة عن الموقف، أسأل لك المكتب وأرد عليك. تحبين أحجز لك معاينة؟"], ["CUSTOMER", "أشوف مع زوجي وأرجع لكم"]]);
  thread("c4", [["CUSTOMER", "أبي أشوف فيلا القيروان بنفسي بدون مسوق، ينفع؟"], ["AGENT", "ينفع، الفيلا شاغرة. أي وقت يناسبك بكرة بين 9 الصباح و8 المساء؟"], ["CUSTOMER", "5 العصر"], ["AGENT", "رفعت طلبك للمكتب، وأول ما يوافقون يوصلك الموقع ورمز الدخول هنا"]]);
  thread("c5", [["CUSTOMER", "عندكم فلل بالعارض؟"], ["AGENT", "حاليا ما عندنا بالعارض. أقرب شي عندنا فيلا في القيروان بـ 1,780,000 ريال، أرسلها لك؟"], ["CUSTOMER", "لا أبي العارض. أقدر أكلم أحد من المكتب؟"], ["AGENT", "أكيد، حولتك لخالد ومعه تفاصيل طلبك. وإذا توفر عقار بالعارض نرسله لك"]]);
  // Noura spoke instead of typing.
  threads.get("c5")![0].type = "audio";
  thread("c6", [["CUSTOMER", "Hi, I'm looking for an upper floor to rent in Hittin, up to 100k"], ["AGENT", "Hello! We have an upper floor with its own entrance in Hittin, 260 m², at SAR 95,000 a year"], ["AGENT", listings[6]],
    ["CUSTOMER", "Looks good, can I see it tomorrow?"], ["AGENT", "You're booked for tomorrow at 4:30 pm with Abdulaziz"], ["HUMAN", "Hi James, Abdulaziz here. I'll meet you at the gate"], ["CUSTOMER", "Great, thank you"]]);

  const booking = (id: string, c: string, l: string, when: number, status: Booking["status"], mode: Booking["mode"] = "WITH_MARKETER"): Booking => {
    const who = people.find((x) => x.conversationId === c)!, listing = listings.find((x) => x.id === l)!;
    const m = mode === "SELF_VISIT" ? null : marketerFor(listing.district);
    return {
      id, conversationId: c, listingId: l, marketerId: m?.id ?? null, mode, startsAt: iso(when), endsAt: iso(when + 45 * MIN), status,
      accessMethod: null, accessCode: null, customerName: who.name, note: null, confirmation: null, listingTitle: listing.title, listingDistrict: listing.district,
      customerWaId: `966${who.phone.slice(1)}`, marketerName: m?.name ?? null,
    };
  };
  const someone = (type: string, district: string) => people.find((x, i) => i > 5 && x.propertyType === type && x.districts === district)!.conversationId;
  const bookings: Booking[] = [
    booking("b1", someone("شقة", "الياسمين"), "2", at(0, "16:30"), "CONFIRMED"), booking("b2", someone("فيلا", "النرجس"), "1", at(0, "18:00"), "CONFIRMED"),
    booking("b3", someone("شقة", "الملقا"), "3", at(0, "19:30"), "CONFIRMED"), booking("b4", "c4", "6", at(1, "17:00"), "PENDING_APPROVAL", "SELF_VISIT"),
    booking("b5", "c1", "1", at(1, "18:00"), "CONFIRMED"), booking("b6", "c6", "7", at(1, "16:30"), "CONFIRMED"),
    booking("b7", someone("شقة", "الصحافة"), "8", at(2, "17:15"), "CONFIRMED"), booking("b8", someone("شقة", "النرجس"), "5", at(3, "19:00"), "CONFIRMED"),
  ];

  bookings[0].comingAt = iso(now - 2 * HOUR);
  bookings[1].comingAt = iso(now - HOUR);
  bookings[2].changeAskedAt = iso(now - 25 * MIN);
  bookings.push({ ...booking("b9", someone("فيلا", "الياسمين"), "4", at(-1, "18:00"), "DONE"), rating: 5, ratingNote: "العقار نفس الصور والمسوق محترم" },
    { ...booking("b10", someone("شقة", "الملقا"), "3", at(-1, "19:30"), "DONE"), rating: 2, ratingNote: "تأخر علي ربع ساعة" });

  const handoff = (id: string, c: string, reason: string, summary: string, status: Handoff["status"], ago: number): Handoff => {
    const who = people.find((x) => x.conversationId === c)!;
    return { id, conversationId: c, reason, summary, status, createdAt: iso(now - ago * MIN), marketer: who.marketer, customer: who.name };
  };
  const old = people.filter((x, i) => i > 5 && x.temperature === "HOT").slice(0, 5);
  const about = (c: Customer) => `${c.propertyType} ${c.purpose === "SALE" ? "للشراء" : "للإيجار"} في ${c.districts}، حتى ${f(c.budgetMax)} ريال`;
  const handoffs: Handoff[] = [
    handoff("h1", "c2", "NEGOTIATION", "شقة للشراء في الملقا، حتى 900,000 ريال تمويل\nأعجبته الشقة بمدخل خاص (950,000)\nيسأل عن آخر سعر ويعرض 880,000", "OPEN", 13),
    handoff("h2", "c5", "ASKED_HUMAN", "فيلا للشراء في العارض، حتى 1,600,000 ريال تمويل\nما عندنا عقار في الحي\nطلبت تكلم أحد من المكتب", "OPEN", 57),
    ...old.map((c, i) => handoff(`h${i + 3}`, c.conversationId, "QUALIFIED", `${about(c)}\n${c.payment === "CASH" ? "الدفع كاش" : c.payment === "FINANCE" ? "الدفع تمويل" : "جاهز للاستئجار"}\nعميل جاد ينتظر اتصالا`, i < 3 ? "CLAIMED" : "CLOSED", 300 + i * 700)),
  ];

  const buyers = people.filter((x, i) => i > 5 && x.purpose === "SALE" && x.stage !== "LOST" && x.stage !== "WON").slice(0, 2);
  const bids: Bid[] = [1_360_000, 1_300_000].map((amount, i) => ({
    id: `s${i + 1}`, listingId: "9", conversationId: buyers[i].conversationId, customer: buyers[i].name, amount, at: iso(now - (52 + i * 190) * MIN), reachesLimit: i === 0,
    hasOwner: true, ownerAskedAt: i === 0 ? null : iso(now - 180 * MIN), ownerAnswer: i === 0 ? null : "PRICE", ownerPrice: i === 0 ? null : 1_375_000,
  }));

  const alerts: Alert[] = [
    { id: "a1", kind: "SELF_VISIT_REQUEST", subjectId: "b4", message: "طلب زيارة ذاتية لـفيلا مودرن درج صالة في القيروان — بكرة. راجع الطلب ووافق أو اعتذر", read: false, createdAt: iso(now - 40 * MIN) },
    { id: "a2", kind: "HANDOFF_WAITING", subjectId: "h1", message: "لم يرد أي مسوق على العميل ناصر حتى الآن. افتح التحويلات وتابعه بنفسك", read: false, createdAt: iso(now - 13 * MIN) },
    { id: "a4", kind: "BID", subjectId: "9", message: `سومة جديدة على «أرض سكنية على شارع 15»: 1,360,000 ريال من ${bids[0].customer}، ووصلت الحد`, read: false, createdAt: iso(now - 52 * MIN) },
    { id: "a3", kind: "LICENSE_EXPIRING", subjectId: "6", message: "ترخيص إعلان فيلا مودرن درج صالة ينتهي خلال 7 يوم", read: false, createdAt: iso(now - 5 * HOUR) },
  ];
  const facts: Fact[] = [
    { id: "f1", question: "كم العمولة؟", answer: "2.5% من قيمة البيع، وفي الإيجار 2.5% من قيمة العقد السنوي", createdAt: iso(now - 20 * DAY) },
    { id: "f2", question: "متى دوام المكتب؟", answer: "كل يوم من 9 الصباح إلى 9 المساء، والجمعة من بعد العصر", createdAt: iso(now - 20 * DAY) },
    { id: "f3", question: "تساعدون في التمويل العقاري؟", answer: "إيه، ننسق لك مع البنك ونجهز أوراق العقار", createdAt: iso(now - 11 * DAY) },
  ];
  const gaps = [
    { conversationId: "c3", at: iso(now - 30 * MIN), kind: "HANDOFF" as const, summary: null, question: "فيها موقف خاص؟", customer: "أم سعود" },
    { conversationId: old[0].conversationId, at: iso(now - 2 * DAY), kind: "HANDOFF" as const, summary: null, question: "تقبلون الدفع على دفعتين؟", customer: old[0].name },
  ];

  const plans: Plan[] = ([["STARTER", "البداية", 199, 1990, 100, 1, null], ["BASIC", "الأساسي", 499, 4990, 500, 1, 0.5], ["GROWTH", "النمو", 999, 9990, 2000, 5, 0.5]] as const)
    .map(([id, name, monthlySar, annualSar, includedConversations, m, overageSar]) => ({ id, name, monthlySar, annualSar, includedConversations, marketers: m, whatsappNumbers: id === "GROWTH" ? 5 : 1, overageSar, discountedMonthlySar: null, discountedAnnualSar: null }));

  return {
    now, marketers, numbers, listings, people, threads, bookings, handoffs, alerts, bids, facts, gaps, msg, showing, plans,
    photos: new Map<string, { id: string; url: string }[]>(), sent: new Set<string>(), paused: new Set<string>(["c6"]), erased: new Set<string>(),
    routing: 30 as number | null, followUp: 3 as number | null, autoListings: true, autoPriceDrops: true, next: 1000,
    drops: new Map<string, { was: number; told: boolean }>([["1", { was: 2_100_000, told: false }], ["3", { was: 1_000_000, told: true }]]),
    offers: [
      { id: "o1", conversationId: "c5", ownerName: "أم عبدالله", ownerPhone: "966500000410", purpose: "SALE", propertyType: "فيلا", district: "العارض", price: 1_650_000, areaSqm: 312, rooms: 5,
        details: "عمرها سنتين، مصعد ومسبح صغير، تبي البيع خلال شهرين", status: "OPEN", listingId: null, createdAt: iso(now - 3 * HOUR), photos: [front.src, gate.src] },
      { id: "o2", conversationId: "c3", ownerName: "بندر", ownerPhone: "966500000411", purpose: "RENT", propertyType: "شقة", district: "الملقا", price: 70_000, areaSqm: null, rooms: 3,
        details: null, status: "OPEN", listingId: null, createdAt: iso(now - 26 * HOUR), photos: [] },
      { id: "o3", conversationId: "c1", ownerName: "أبو سعد", ownerPhone: "966500000301", purpose: "SALE", propertyType: "فيلا", district: "النرجس", price: 2_100_000, areaSqm: 375, rooms: 5,
        details: null, status: "ACCEPTED", listingId: "1", createdAt: iso(now - 21 * DAY), photos: [] },
    ] as Offer[],
    rentals: [
      { id: "r1", title: "شقة 12 في الياسمين", tenantName: "ماجد", tenantPhone: "966500000501", ownerName: "أبو فهد", ownerPhone: "966500000502", endsOn: riyadhDate(now + 41 * DAY), annualRent: 60_000, remindDays: 60,
        tenantRemindedAt: iso(now - 19 * DAY), ownerRemindedAt: iso(now - 19 * DAY), lastError: null, ended: false, tenantAnswer: "LEAVE" },
      { id: "r2", title: "دور أرضي في حطين", tenantName: "هدى", tenantPhone: "966500000503", ownerName: null, ownerPhone: null, endsOn: riyadhDate(now + 73 * DAY), annualRent: 95_000, remindDays: 60, paymentsPerYear: 4,
        tenantRemindedAt: null, ownerRemindedAt: null, lastError: null, ended: false },
      { id: "r3", title: "مكتب في العليا", tenantName: "شركة رواد", tenantPhone: "966500000504", ownerName: "أبو ريان", ownerPhone: "966500000505", endsOn: riyadhDate(now + 214 * DAY), annualRent: 120_000, remindDays: 90,
        tenantRemindedAt: null, ownerRemindedAt: null, lastError: null, ended: false },
    ] as Rental[],
    day: true, terms: { rate: 5, years: 25, down: 10 } as InstallmentTerms["terms"],
    deposits: [
      { id: "d1", conversationId: buyers[0].conversationId, customer: buyers[0].name, listingId: "3", listing: "شقة بمدخل خاص في الملقا", amount: 30_000, holder: "OWNER", dueOn: riyadhDate(now + 3 * DAY), status: "ASKED", createdAt: iso(now - DAY) },
    ] as Deposit[],
    missedCalls: true, recap: true, officePercent: 2.5, shares: { m1: 40, m2: 40, m3: 35 } as Record<string, number | null>,
    edits: new Map<string, { marketerId: string | null; commission: number | null; share: number | null; paid: boolean }>(),
    owners: new Map<string, { name: string | null; phone: string | null; weekly: boolean; bids?: boolean; reasons?: boolean; last: ListingOwner["last"] }>([
      ["1", { name: "أبو سعد", phone: "966500000301", weekly: true, last: { status: "SENT", error: null, at: iso(now - ((new Date(now).getDay() || 7) * DAY)) } }],
    ]),
    logins: [
      { marketerId: "m1", email: "khalid@example.com", active: true, lastLoginAt: iso(now - 2 * HOUR) },
      { marketerId: "m2", email: "sara@example.com", active: false, lastLoginAt: null },
    ] as MarketerLogin[],
    chat: [] as Message[], chatReady: 0, chatWant: {} as Want, chatListing: null as Listing | null,
    office: { name: "مكتب الأفق العقاري", falLicense: "1200000000", falStatus: "VERIFIED", falNote: null, ownerPhone: "0500000100", reportEnabled: true, reportHour: 21 } as OfficeSettings,
    booking: {
      days: [0, 1, 2, 3, 4, 5, 6], startTime: "16:00", endTime: "21:00", slotMinutes: 45, bufferMinutes: 15, minLeadMinutes: 120, reminderMinutes: 120, selfVisitEnabled: true,
      selfVisitRequiresApproval: true, selfStartTime: "09:00", selfEndTime: "20:00", selfVacantOnly: true, selfQualifiedOnly: true, codeWindowMinutes: 30, followUpEnabled: true,
      templateRep: "أهلا {العميل}، تأكد موعدك لمعاينة {العقار} في {الحي}\n{اليوم} الساعة {الوقت}\nيستقبلك {المسوق}، {جوال_المسوق}\nالموقع: {الموقع}",
      templateSelf: "أهلا {العميل}، تأكدت زيارتك لـ{العقار} في {الحي}\n{اليوم} من {من} إلى {إلى}\nالدخول: {طريقة_الدخول}، الرمز {الرمز}\nالموقع: {الموقع}",
    } as BookingSettings,
  };
}

type Want = { type?: string; district?: string; purpose?: "SALE" | "RENT"; budget?: number };
let D: ReturnType<typeof build> | null = null;
const office = () => (D ??= build());

/** Starts the office over, for a new visit. */
export function resetDemo() { D = null; resetGrowth(); resetHomes(); }

function photosOf(l: Listing): { id: string; url: string }[] {
  // An apartment is shown from inside, then from the street; a plot of land has nothing else to show.
  const own = PICTURES[l.propertyType as PropertyType] ?? front, pictures = l.propertyType === "أرض" ? [own] : [own, front, gate, street];
  return pictures.slice(0, l.uploadedPhotos).map((p, i) => ({ id: `${l.id}-${i}`, url: p.src }));
}

function threadOf(c: Customer): Message[] {
  const d = office();
  const known = d.threads.get(c.conversationId);
  if (known) return known;
  const l = d.listings.find((x) => x.district === c.districts && x.propertyType === c.propertyType && x.purpose === c.purpose);
  const end = new Date(c.lastMessageAt).getTime(), t = (back: number) => end - back * 80_000;
  const what = `${c.propertyType} ${c.purpose === "SALE" ? "للشراء" : "للإيجار"} في ${c.districts}`;
  const out = [d.msg("CUSTOMER", `السلام عليكم، أبي ${what}`, t(6)), d.msg("AGENT", "وعليكم السلام، أبشر. كم ميزانيتك تقريبا؟", t(5)), d.msg("CUSTOMER", `حدود ${f(c.budgetMax)}`, t(4))];
  if (!l) out.push(d.msg("AGENT", `حاليا ما عندنا ${c.propertyType} في ${c.districts}. أول ما يتوفر نرسله لك`, t(3)), d.msg("CUSTOMER", "تمام، بانتظاركم", t(0)));
  else {
    out.push(...d.showing(l, t(3)));
    if (c.bookings) out.push(d.msg("CUSTOMER", "أبي أعاينها", t(2)), d.msg("AGENT", `تم، حجزت لك مع ${c.marketer ?? "المكتب"}. يوصلك تذكير قبل الموعد`, t(1)), d.msg("CUSTOMER", "شكرا", t(0)));
    else out.push(d.msg("CUSTOMER", c.temperature === "COLD" ? "أفكر وأرد عليكم" : "ممتاز، أشوفها مع الأهل وأرجع لكم", t(0)));
  }
  d.threads.set(c.conversationId, out);
  return out;
}

const numberName = (id: string) => { const n = office().numbers.find((x) => x.id === id); return n ? n.label ?? n.displayPhone : "رقم مفصول"; };

function numbersState() {
  const d = office(), month = Date.now() - 30 * DAY;
  return {
    limit: 5, planName: "النمو", templatesTotal: 10,
    numbers: d.numbers.map((n): WaNumber => ({
      ...n, marketer: d.marketers.find((m) => m.id === n.marketerId)?.name ?? null,
      customers30d: d.people.filter((c) => c.numberId === n.id && new Date(c.lastMessageAt).getTime() > month).length,
    })),
  };
}

const middle = (xs: number[]) => { if (!xs.length) return null; const s = [...xs].sort((a, b) => a - b), m = Math.floor(s.length / 2); return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };

/** The same questions the server's AnalyticsController answers, over the sample customers. */
function analytics(days: 7 | 30 | 90): Analytics {
  const d = office(), first = new Date(`${riyadhDate(Date.now() - (days - 1) * DAY)}T00:00:00+03:00`).getTime();
  const born = (c: Customer) => new Date(c.createdAt).getTime();
  const now = d.people.filter((c) => born(c) >= first), then = d.people.filter((c) => born(c) < first && born(c) >= first - days * DAY);
  const funnel = (xs: Customer[]): Funnel => {
    const viewings = xs.filter((c) => c.bookings > 0 || c.stage === "VIEWING" || c.stage === "WON"), won = xs.filter((c) => c.stage === "WON");
    return { customers: xs.length, serious: xs.filter((c) => c.temperature === "HOT" || viewings.includes(c)).length, viewings: viewings.length, deals: won.length, value: won.reduce((t, c) => t + (c.dealValue ?? 0), 0) };
  };
  const reasons = new Map<string | null, number>();
  now.filter((c) => c.stage === "LOST").forEach((c) => reasons.set(c.lostReason, (reasons.get(c.lostReason) ?? 0) + 1));
  const gaps = new Map<string, Customer[]>();
  const same = (c: Customer) => d.listings.filter((l) => l.status === "ACTIVE" && l.district === c.districts && l.propertyType === c.propertyType && l.purpose === c.purpose);
  now.filter((c) => c.stage !== "WON" && !same(c).some((l) => l.price <= c.budgetMax * 1.1)).forEach((c) => {
    const k = `${c.districts}|${c.propertyType}|${c.purpose}`;
    gaps.set(k, [...(gaps.get(k) ?? []), c]);
  });
  const won = now.filter((c) => c.stage === "WON");
  return {
    days, funnel: funnel(now), previous: funnel(then),
    numbers: d.numbers.map((n) => ({ id: n.id, name: n.label ?? n.displayPhone ?? "واتساب", phone: n.displayPhone, connected: true, ...funnel(now.filter((c) => c.numberId === n.id)) })),
    lostReasons: [...reasons].map(([reason, count]) => ({ reason, count })).sort((a, b) => b.count - a.count),
    hoursToViewing: now.some((c) => c.bookings) ? 5 : null, daysToDeal: won.length ? middle(won.map((c) => Math.min(9, (Date.now() - born(c)) / DAY))) : null,
    gaps: [...gaps.values()].sort((a, b) => b.length - a.length).slice(0, 10).map((xs) => ({
      district: xs[0].districts, type: xs[0].propertyType, purpose: xs[0].purpose, customers: xs.length, budget: middle(xs.map((c) => c.budgetMax)),
      cheapest: same(xs[0]).length ? Math.min(...same(xs[0]).map((l) => l.price)) : null,
    })),
  };
}

const windowOpen = (c: Customer) => Date.now() - new Date(c.lastMessageAt).getTime() < DAY;

function chatWith(c: Customer): Conversation {
  const d = office(), last = threadOf(c).at(-1);
  return {
    id: c.conversationId, waId: `966${c.phone.slice(1)}`, name: c.name, lastMessageAt: c.lastMessageAt, lastInboundAt: c.lastMessageAt,
    agentActive: !d.paused.has(c.conversationId), takenOver: d.paused.has(c.conversationId), lastBody: last?.body ?? "", lastSender: last?.sender ?? null,
    numberId: c.numberId, numberLabel: numberName(c.numberId),
  };
}

function conversations(): Conversation[] {
  const d = office();
  const list = [...d.people].sort((a, b) => b.lastMessageAt.localeCompare(a.lastMessageAt)).slice(0, 40).map(chatWith);
  const mine = d.chat.at(-1);
  return mine ? [{ id: "sandbox", waId: "تجربتك", name: "تجربة المكتب", lastMessageAt: mine.createdAt, lastInboundAt: mine.createdAt, agentActive: !d.paused.has("sandbox"), takenOver: false, lastBody: mine.body, lastSender: mine.sender, numberId: null, numberLabel: null }, ...list] : list;
}

/** Customers a listing fits who are still looking: same type, purpose and district, with a budget up to 10% short. */
function matchesOf(l: Listing) {
  const d = office();
  return d.people
    .filter((c) => c.propertyType === l.propertyType && c.purpose === l.purpose && c.districts === l.district && c.budgetMax * 1.1 >= l.price
      && (c.stage === "NEW" || c.stage === "CONTACTED") && !d.erased.has(c.conversationId))
    .sort((a, b) => b.lastMessageAt.localeCompare(a.lastMessageAt)).slice(0, 12)
    .map((c) => ({
      conversationId: c.conversationId, name: c.name, phone: c.phone, need: c.propertyType, budgetMax: c.budgetMax, temperature: c.temperature,
      why: [`${c.propertyType} في ${c.districts}`, c.budgetMax >= l.price ? `ميزانيته ${f(c.budgetMax)}` : `ميزانيته ${f(c.budgetMax)}، أقل بـ ${Math.ceil((1 - c.budgetMax / l.price) * 100)}%`],
      alreadySent: d.sent.has(`${l.id}:${c.conversationId}`), lastAlertAt: null, windowOpen: windowOpen(c), suggested: c.temperature !== "COLD" && !d.sent.has(`${l.id}:${c.conversationId}`),
    }));
}

function insights(days: 7 | 30 | 90): Insights {
  const d = office(), today = at(0, "12:00");
  const serious = (c: Customer) => c.temperature === "HOT";
  const count = (xs: Customer[]) => ({ inquiries: xs.length, serious: xs.filter(serious).length, bookings: xs.filter((c) => c.bookings).length, handoffs: xs.filter((c) => serious(c) && !c.bookings).length });
  const byDate = new Map<string, Customer[]>();
  d.people.forEach((c) => { const k = riyadhDate(new Date(c.createdAt).getTime()); byDate.set(k, [...(byDate.get(k) ?? []), c]); });
  const span = (from: number) => Array.from({ length: days }, (_, i) => riyadhDate(today - (from + days - 1 - i) * DAY));
  const cur = span(0).flatMap((k) => byDate.get(k) ?? []), prev = span(days).flatMap((k) => byDate.get(k) ?? []);
  const PROFILE = [5, 3, 2, 1, 1, 1, 2, 3, 4, 6, 7, 7, 8, 7, 6, 7, 9, 10, 10, 12, 13, 13, 11, 8];
  const byHour = PROFILE.map((x) => Math.round((x * cur.length) / 26));
  const demand = (key: "districts" | "propertyType", supply: "district" | "propertyType") => {
    const m = new Map<string, number>();
    cur.forEach((c) => m.set(c[key], (m.get(c[key]) ?? 0) + 1));
    return [...m].sort((a, b) => b[1] - a[1]).slice(0, 5).map(([name, requests]) => ({ name, requests, listings: d.listings.filter((l) => l.status === "ACTIVE" && l[supply] === name).length }));
  };
  const share = <K extends string>(keys: K[], of: (c: Customer) => K) => Object.fromEntries(keys.map((k) => [k, cur.filter((c) => of(c) === k).length])) as Record<K, number>;
  return {
    days, from: span(0)[0], series: span(0).map((date) => ({ date, ...count(byDate.get(date) ?? []) })), totals: count(cur), previous: count(prev), medianReplyMs: 6200,
    hours: { byHour, afterHours: byHour.reduce((t, x, h) => t + (h >= 22 || h < 8 ? x : 0), 0), messages: byHour.reduce((t, x) => t + x, 0) },
    leads: cur.length, temperature: share(["HOT", "WARM", "COLD"], (c) => c.temperature), purpose: share(["SALE", "RENT"], (c) => c.purpose),
    topDistricts: demand("districts", "district"), topTypes: demand("propertyType", "propertyType"),
  };
}

const stagesOf = (xs: Customer[]) => ({ NEW: 0, CONTACTED: 0, VIEWING: 0, WON: 0, LOST: 0, ...Object.fromEntries((["NEW", "CONTACTED", "VIEWING", "WON", "LOST"] as const).map((s) => [s, xs.filter((c) => c.stage === s).length])) });

function customersPage(q: URLSearchParams) {
  const d = office(), g = (k: string) => q.get(k) ?? "";
  const all = d.people.filter((c) => !d.erased.has(c.conversationId)
    && (!g("q") || [c.name, c.phone, c.districts].some((x) => x.includes(g("q")))) && (!g("temperature") || c.temperature === g("temperature"))
    && (!g("purpose") || c.purpose === g("purpose")) && (!g("type") || c.propertyType === g("type")) && (!g("district") || c.districts.includes(g("district")))
    && (!g("marketer") || (g("marketer") === "none" ? !c.marketerId : c.marketerId === g("marketer")))
    && (!g("minBudget") || c.budgetMax >= Number(g("minBudget"))) && (!g("maxBudget") || c.budgetMax <= Number(g("maxBudget"))))
    .sort((a, b) => b.lastMessageAt.localeCompare(a.lastMessageAt));
  const shown = g("stage") ? all.filter((c) => c.stage === g("stage")) : all;
  return {
    customers: shown.slice(0, 60), total: shown.length, stages: { ALL: all.length, ...stagesOf(all) }, types: [...new Set(d.people.map((c) => c.propertyType))],
    marketers: d.marketers.map(({ id, name }) => ({ id, name })), truncated: shown.length > 60,
  };
}

/** The customers list as a file Excel opens, for the page's download button. */
export function demoCustomersCsv(query: string): Blob {
  const rows = customersPage(new URLSearchParams(query)).customers.map((c) => [c.name, c.phone, c.propertyType, c.districts, c.budgetMax, c.marketer ?? ""].join(","));
  return new Blob(["\ufeff", ["الاسم,الجوال,نوع العقار,الحي,الميزانية,المسوق", ...rows].join("\r\n")], { type: "text/csv;charset=utf-8" });
}

function performance(days: number) {
  const d = office(), since = Date.now() - days * DAY;
  return d.marketers.map((m, i) => {
    const mine = d.people.filter((c) => c.marketerId === m.id && new Date(c.createdAt).getTime() > since);
    const answered = Math.round(mine.length * [0.93, 0.97, 0.84][i % 3]), won = mine.filter((c) => c.stage === "WON");
    return {
      marketerId: m.id, name: m.name, active: m.active, received: mine.length, answered, movedOn: Math.max(0, mine.length - answered - 1), open: mine.length > answered ? 1 : 0,
      medianAnswerMinutes: mine.length ? [7, 4, 16][i % 3] : null, viewingsDone: mine.filter((c) => c.bookings).length, noShows: Math.floor(mine.length / 20),
      upcoming: d.bookings.filter((b) => b.marketerId === m.id && b.status === "CONFIRMED").length, deals: won.length, dealValue: won.reduce((t, c) => t + (c.dealValue ?? 0), 0),
      ratings: Math.floor(mine.filter((c) => c.bookings).length * 0.7), rating: mine.length ? [4.6, 4.8, 3.9][i % 3] : null,
    };
  });
}

function report(days: number) {
  const d = office(), key = riyadhDate(Date.now() - days * DAY);
  const day = d.people.filter((c) => riyadhDate(new Date(c.createdAt).getTime()) === key);
  const visits = days === 0 ? d.bookings.filter((b) => riyadhDate(new Date(b.startsAt).getTime()) === key).length : day.filter((c) => c.bookings).length;
  return `استفسارات جديدة: ${day.length}\nعملاء جادون: ${day.filter((c) => c.temperature === "HOT").length}\nمعاينات: ${visits}\nتحويلات: ${days === 0 ? d.handoffs.filter((h) => h.status === "OPEN").length : day.filter((c) => c.temperature === "HOT" && !c.bookings).length}`;
}

function fill(template: string) {
  const v: Record<string, string> = {
    العميل: "أبو فهد", العقار: "فيلا 5 غرف", الحي: "النرجس", اليوم: "الخميس", الوقت: "6:00 م", من: "5:30 م", إلى: "6:30 م", الموقع: "maps.google.com/?q=24.8,46.6",
    طريقة_الدخول: "رمز قفل ذكي", المسوق: "خالد", جوال_المسوق: "0500000101", الرمز: "4821",
  };
  return template.replace(/\{([^}]+)\}/g, (all, key: string) => v[key] ?? all);
}

/* ---- «جرب الوكيل»: simple written rules standing in for the agent, over the same sample listings. ---- */

const plain = (s: string) => latinDigits(s).toLowerCase().replace(/[\u064b-\u0652]/g, "").replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/ى/g, "ي").replace(/(\d)[,٬](?=\d{3})/g, "$1");
const TYPES: [RegExp, string][] = [[/فيلا|فلل|فله|villa/, "فيلا"], [/شقه|شقق|flat|apartment/, "شقة"], [/ارض|اراضي|land|plot/, "أرض"], [/مكتب|office/, "مكتب"], [/دور|floor/, "دور"]];
const DISTRICTS: [RegExp, string][] = [[/نرجس|narjis/, "النرجس"], [/ياسمين|yasm/, "الياسمين"], [/ملقا|malqa/, "الملقا"], [/قيروان|qayr/, "القيروان"], [/حطين|hitt?in/, "حطين"], [/صحافه|sahaf/, "الصحافة"], [/عارض|arid/, "العارض"], [/عليا|olaya/, "العليا"]];

function budgetIn(t: string): number | undefined {
  // «مليون وثلاثميه»، «مليونين وميتين وخمسين»: hundreds of thousands after the millions.
  const after = t.match(/(?:(\d+)\s*)?مليون(ين)?\s+و\s*(ثلاث|اربع|خمس|ست|سبع|ثمان|تسع)?(ميه|ميتين)(?:\s+و\s*(عشره|عشرين|ثلاثين|اربعين|خمسين|ستين|سبعين|ثمانين|تسعين))?/);
  if (after) {
    const hundreds = after[4] === "ميتين" ? 2 : after[3] ? ["ثلاث", "اربع", "خمس", "ست", "سبع", "ثمان", "تسع"].indexOf(after[3]) + 3 : 1;
    const tens = after[5] ? ["عشره", "عشرين", "ثلاثين", "اربعين", "خمسين", "ستين", "سبعين", "ثمانين", "تسعين"].indexOf(after[5]) + 1 : 0;
    return (after[2] ? 2 : Number(after[1] ?? 1)) * 1_000_000 + hundreds * 100_000 + tens * 10_000;
  }
  if (/مليونين/.test(t)) return /مليونين ونص/.test(t) ? 2_500_000 : 2_000_000;
  const m = t.match(/(\d+(?:\.\d+)?)\s*(مليون|m\b|million|الف|k\b|thousand)/);
  if (m) return Math.round(Number(m[1]) * (/مليون|m/.test(m[2]) ? 1_000_000 : 1000)) + (/مليون ونص/.test(t) ? 500_000 : 0);
  if (/مليون/.test(t)) return /مليون ونص/.test(t) ? 1_500_000 : 1_000_000;
  const raw = t.match(/\d{5,}/);
  return raw ? Number(raw[0]) : undefined;
}

function agentReplies(text: string, when: number): Message[] {
  const d = office(), t = plain(text), en = !/[\u0600-\u06ff]/.test(text) && /[a-z]{2}/i.test(text);
  const say = (ar: string, eng: string) => d.msg("AGENT", en ? eng : ar, when);
  const who = d.chatListing ? d.marketers.find((m) => m.id === d.chatListing!.marketerId) ?? d.marketers[0] : d.marketers[0];
  const name = who?.name ?? "المكتب";
  const toOffice = (reason: string, summary: string) => {
    d.handoffs.unshift({ id: `h${++d.next}`, conversationId: "sandbox", reason, summary, status: "OPEN", createdAt: iso(when), marketer: who?.name ?? null, customer: "تجربة المكتب" });
  };

  if (/بوت|روبوت|انت موظف|انت شخص|are you (a )?(bot|human|real)/.test(t)) return [say(`أنا مساعد المكتب الآلي، وأقدر أوصلك ب${name} متى ما تبي`, "I'm the office's automated assistant, and I can put you through to someone whenever you like")];
  const bidding = d.chatListing?.priceType === "BID" ? d.chatListing : d.listings.find((l) => l.priceType === "BID" && l.status === "ACTIVE");
  if (bidding && /(^|\s)(ال|ا|ب|لل)?(سوم|سومه|سومتي|سومها|سيمت|اسوم|اسومها|واصل|واصله)(?=$|[^\u0621-\u064a])/.test(t)) {
    d.chatListing = bidding;
    const amount = budgetIn(t), now = `${bidding.title} في ${bidding.district} على السوم، وواصل ${f(bidding.price)} ريال`;
    if (!amount) return [say(`${now}. بكم تسومها؟`, `It is open to bids, and the bid has reached SAR ${f(bidding.price)}. How much would you bid?`)];
    if (amount <= bidding.price) return [say(`${now}، وسومتك لازم تكون أعلى. تبي تزيد؟`, `The bid has reached SAR ${f(bidding.price)}, so yours has to be higher. Would you like to raise it?`)];
    d.bids = [...d.bids.filter((x) => x.conversationId !== "sandbox"), { id: `s${++d.next}`, listingId: bidding.id, conversationId: "sandbox", customer: "تجربة المكتب", amount, at: iso(when), reachesLimit: amount >= (bidding.limitPrice ?? Infinity) }];
    return [say(`سجلت سومتك ${f(amount)} ريال، والمكتب يشوفها ويوصلك الرد هنا`, `I've recorded your bid of SAR ${f(amount)}. The office will look at it and you'll hear back here`)];
  }
  if (/(^|\s)(ال)?(حد|حده|حدها)(?=$|[^\u0621-\u064a])/.test(t) && d.chatListing && d.chatListing.priceType !== "FIXED" && d.chatListing.priceType) {
    const l = d.chatListing;
    return [l.priceType === "FINAL" ? say(`الحد ${f(l.price)} ريال`, `The owner's last price is SAR ${f(l.price)}`)
      : say(`المالك ما أعلن حد، والسوم واصل ${f(l.price)} ريال. بكم تسومها؟`, `The owner has not named a last price. The bid has reached SAR ${f(l.price)}. How much would you bid?`)];
  }
  if (/اخر سعر|السعر النهائي|تنزل|نزل السعر|خصم|final price|discount|lower/.test(t)) {
    toOffice("NEGOTIATION", `يسأل عن آخر سعر${d.chatListing ? `\n${d.chatListing.title}، ${f(d.chatListing.price)} ريال` : ""}`);
    return [say(`السعر يحدده المكتب، وحولت طلبك ل${name} يكلمك بخصوصه`, "The office decides the price. I've passed your request on, and they'll talk to you about it")];
  }
  if (/اكلم|كلمني|يتصل|اتصلوا|موظف|المسوق|احد من المكتب|talk to|call me|human|agent/.test(t)) {
    toOffice("ASKED_HUMAN", "طلب يكلم أحد من المكتب");
    return [say(`أكيد، حولتك ل${name} ومعه ملخص طلبك`, "Of course. I've passed you on, with a summary of what you need")];
  }
  const words = (s: string) => plain(s).split(/[^\u0600-\u06ff\da-z]+/).map((w) => w.replace(/^ال/, "")).filter((w) => w.length > 2 && !/^(هل|وش|كيف|متي|عندكم|فيها|عن|علي|كان)$/.test(w));
  const asked = words(text), type = TYPES.find(([r]) => r.test(t))?.[1], district = DISTRICTS.find(([r]) => r.test(t))?.[1], budget = budgetIn(t);
  const fact = d.facts.map((x) => ({ x, hits: words(x.question).filter((w) => asked.some((a) => a.includes(w) || w.includes(a))).length })).filter((y) => y.hits > 0).sort((a, b) => b.hits - a.hits)[0];
  if (fact && !type && !district) return [d.msg("AGENT", fact.x.answer, when)];

  if (/اعاين|معاينه|موعد|احجز|اشوفها|اشوفه|زياره|بكره|بكرا|viewing|visit|see it|book|tomorrow/.test(t) && !type && !district) {
    const l = d.chatListing ?? d.listings.find((x) => x.status === "ACTIVE" && (!d.chatWant.type || x.propertyType === d.chatWant.type))!;
    const m = d.marketers.find((x) => x.id === l.marketerId) ?? d.marketers[0];
    const time = /عصر|afternoon|4/.test(t) ? "16:30" : "19:30";
    const busy = d.bookings.some((b) => b.startsAt === iso(at(1, time)) && b.marketerId === m?.id && b.status === "CONFIRMED");
    const starts = at(busy ? 2 : 1, time);
    d.bookings.push({
      id: `b${++d.next}`, conversationId: "sandbox", listingId: l.id, marketerId: m?.id ?? null, mode: "WITH_MARKETER", startsAt: iso(starts), endsAt: iso(starts + 45 * MIN), status: "CONFIRMED",
      accessMethod: null, accessCode: null, customerName: "تجربة المكتب", note: null, confirmation: null, listingTitle: l.title, listingDistrict: l.district, customerWaId: "تجربتك", marketerName: m?.name ?? null,
    });
    return [say(`تم، حجزت لك معاينة ${l.title} في ${l.district}، ${busy ? "بعد بكرة" : "بكرة"} ${time === "16:30" ? "4:30 العصر" : "7:30 المساء"}${m ? ` مع ${m.name}` : ""}. يوصلك تذكير قبلها`,
      `Done. Your viewing is ${busy ? "in two days" : "tomorrow"} at ${time === "16:30" ? "4:30" : "7:30"} pm. You'll get a reminder before it`)];
  }

  if (type || district || budget) {
    const w: Want = { ...d.chatWant };
    if (type) w.type = type;
    if (district) w.district = district;
    if (budget) w.budget = budget;
    if (/ايجار|استاجر|للاجار|rent/.test(t)) w.purpose = "RENT";
    else if (/شراء|تمليك|اشتري|للبيع|كاش|تمويل|buy|sale/.test(t) || (budget ?? 0) >= 400_000) w.purpose = "SALE";
    d.chatWant = w;
    const open = d.listings.filter((l) => l.status === "ACTIVE" && (!w.type || l.propertyType === w.type) && (!w.purpose || l.purpose === w.purpose) && (!w.budget || l.price <= w.budget * 1.1));
    const here = open.filter((l) => !w.district || l.district === w.district);
    const l = here[0] ?? open[0];
    if (!l) return [say("حاليا ما عندنا عقار بهالمواصفات. حفظت طلبك، وأول ما يتوفر نرسله لك", "We have nothing like that right now. I've kept your request, and we'll message you when something comes in")];
    d.chatListing = l;
    const first = here.length ? say("عندنا اللي يناسبك", "We have one that fits") : say(`حاليا ما عندنا ${w.type ?? "عقار"} في ${w.district}. أقرب شي عندنا`, "We have nothing in that district right now. This is the closest");
    return [first, ...d.showing(l, when + 200), d.msg("AGENT", en ? "Shall I book you a viewing?" : "أحجز لك معاينة؟ عندنا بكرة 4:30 العصر أو 7:30 المساء", when + 1400)];
  }
  if (/سلام|مرحبا|هلا|اهلا|صباح|مساء|^hi\b|hello/.test(t)) return [say("وعليكم السلام، حياك الله. تبحث عن شراء أو إيجار؟ وأي حي؟", "Hello and welcome. Are you looking to buy or rent, and in which district?")];
  if (/شكرا|يعطيك|مشكور|تسلم|thank/.test(t)) return [say("العفو، بالخدمة", "You're welcome")];

  d.gaps.unshift({ conversationId: "sandbox", at: iso(when), kind: "HANDOFF", summary: null, question: text.slice(0, 200), customer: "تجربة المكتب" });
  toOffice("UNKNOWN", `سؤال ما يعرف الوكيل جوابه:\n${text.slice(0, 200)}`);
  return [say(`ما عندي معلومة مؤكدة عن هذا، حولت سؤالك ل${name} يرد عليك`, "I don't have a confirmed answer to that, so I've passed your question to the office")];
}

/** An ad's text into the form's fields: the basics only. The real reader does more. */
function readAd(text: string): { listing: ListingForm; warnings: string[]; missing: string[] } {
  const t = plain(text), num = (r: RegExp) => { const m = t.match(r); return m ? Number(m[1]) : null; };
  const listing: ListingForm = {
    title: text.trim().split("\n").map((x) => x.trim()).find((x) => x && !/^مثال/.test(x))?.slice(0, 80) ?? "", district: DISTRICTS.find(([r]) => r.test(t))?.[1] ?? "",
    propertyType: TYPES.find(([r]) => r.test(t))?.[1] ?? "", purpose: /ايجار/.test(t) ? "RENT" : "SALE", price: num(/(?:السعر|بسعر|price)\D{0,12}(\d{4,})/) ?? budgetIn(t) ?? 0,
    areaSqm: num(/(\d{2,5})\s*(?:م²|م2|متر)/) ?? num(/المساحه\D{0,6}(\d{2,5})/), rooms: num(/(\d{1,2})\s*غرف/), adLicense: t.match(/7[12]\d{8}/)?.[0] ?? "", licenseExpiry: "", vacant: true, marketerId: null,
    latitude: null, longitude: null, videoUrl: null, photoUrls: [], description: null, sourceUrl: null, source: "AQAR_TEXT",
  };
  const missing = ([["الحي", listing.district], ["نوع العقار", listing.propertyType], ["السعر", listing.price], ["رقم الترخيص", listing.adLicense], ["تاريخ انتهاء الترخيص", ""]] as const).filter(([, v]) => !v).map(([k]) => k);
  return { listing, warnings: ["في التجربة نقرأ الأساسيات فقط"], missing };
}

/* ---- The calls the portal makes ---- */

type Call = { id: string; id2: string; q: URLSearchParams; b: Body; form: FormData | null };
const str = (v: unknown) => String(v ?? "").trim();
function found<T>(x: T | undefined): T {
  if (x === undefined) throw new ApiError(404, "not_found", "غير موجود");
  return x;
}
const listing = (id: string) => found(office().listings.find((l) => l.id === id));
/** The bid reached goes up, and the ones it beats are closed. */
function raiseBid(id: string, amount: number): Listing {
  const d = office(), l = listing(id);
  if (!(amount > l.price)) throw new ApiError(409, "bid_low", "السوم الحالي أعلى من هذا المبلغ، أو العقار ما هو على السوم");
  l.price = amount;
  d.bids = d.bids.filter((x) => x.listingId !== id || x.amount > amount);
  return l;
}
const person = (id: string) => found(office().people.find((c) => c.conversationId === id));

const ALL: Feature[] = ["REACH_OUT", "MISSED_CALLS", "OFFERS", "POSTS", "WAITLIST", "MARKETER_LOGINS", "ROUTING", "OWNER_REPORTS", "RENTALS", "ANALYTICS", "PRICE_ADVICE", "COMMISSIONS", "WANTED", "OLD_CUSTOMERS", "ASSISTANT", "SOURCES", "PARTNERS", "OWNER_BIDS", "WHY_NOT", "MARKETER_DAY", "INSTALLMENTS", "DEPOSITS", "NO_SHOWS", "SHORTLISTS", "AFTER_DEAL", "OPEN_HOUSES", "MEDIATION", "RENT_PAYMENTS", "MAINTENANCE", "UNITS"];

const ROUTES: [string, RegExp, (c: Call) => unknown][] = [
  ["GET", /^\/names\/([^/]+)$/, NAMES.known],
  ["POST", /^\/names\/([^/]+)$/, NAMES.known],
  ["PUT", /^\/names\/([^/]+)$/, NAMES.set],
  ["GET", /^\/me$/, (): Me => {
    const d = office();
    return { plan: { id: "GROWTH", name: "النمو", trial: false, features: ALL }, user: { id: "demo", email: "demo@example.com", fullName: "فهد", role: "OWNER", emailVerified: true }, office: { id: "demo", name: d.office.name, falLicense: d.office.falLicense, status: "ACTIVE" },
      whatsapp: { connected: true, displayPhone: "+966 50 000 0100", verifiedName: d.office.name, coexistence: true, status: "connected", numbers: d.numbers.length } };
  }],
  // dashboard
  ["GET", /^\/insights$/, ({ q }) => insights((Number(q.get("days")) || 30) as 7 | 30 | 90)],
  ["GET", /^\/analytics$/, ({ q }) => analytics((Number(q.get("days")) || 30) as 7 | 30 | 90)],
  ["GET", /^\/alerts$/, () => office().alerts],
  ["POST", /^\/alerts\/read-all$/, () => { office().alerts = []; }],
  ["POST", /^\/alerts\/([^/]+)\/read$/, ({ id }) => { const d = office(); d.alerts = d.alerts.filter((a) => a.id !== id); }],
  ["GET", /^\/usage$/, () => {
    const n = Math.round(insights(30).totals.inquiries * 4.3);
    return { plan: "GROWTH", planName: "النمو", conversations: n, included: 2000, percent: Math.round(n / 20), overage: 0, overageSar: 0, marketersLimit: 5 };
  }],
  ["GET", /^\/stats$/, () => {
    const d = office(), w = insights(7).totals;
    const today = d.people.filter((c) => riyadhDate(new Date(c.createdAt).getTime()) === riyadhDate(Date.now())).length;
    return { inquiriesToday: today, inquiriesWeek: w.inquiries, qualifiedWeek: w.serious, bookingsToday: d.bookings.filter((b) => riyadhDate(new Date(b.startsAt).getTime()) === riyadhDate(Date.now()) && b.status === "CONFIRMED").length,
      bookedWeek: w.bookings, openHandoffs: d.handoffs.filter((h) => h.status === "OPEN").length, afterHoursWeek: d.people.filter((c) => { const t = new Date(c.createdAt).getTime(), h = riyadhHour(t); return t > Date.now() - 7 * DAY && (h >= 22 || h < 8); }).length, medianReplyMs: 6200 };
  }],
  ["GET", /^\/onboarding$/, () => ({ steps: [], done: 0, total: 0, subscription: "ACTIVE", trialDaysLeft: 0, serving: true, falStatus: "VERIFIED" })],
  // customers
  ["GET", /^\/customers\/summary$/, () => {
    const xs = office().people, won = (from: number, to: number) => { const w = xs.filter((c) => c.stage === "WON" && Date.now() - new Date(c.createdAt).getTime() >= from * DAY && Date.now() - new Date(c.createdAt).getTime() < to * DAY); return { deals: w.length, value: w.reduce((t, c) => t + (c.dealValue ?? 0), 0) }; };
    return { stages: stagesOf(xs), thisMonth: won(0, 30), lastMonth: won(30, 60), everWon: true };
  }],
  ["GET", /^\/customers\/followups$/, () => followUps()],
  ["PUT", /^\/customers\/followups$/, ({ b }) => { office().followUp = b.days as number | null; return followUps(); }],
  ["PUT", /^\/customers\/auto-listings$/, ({ b }) => { office().autoListings = b.on === true; return followUps(); }],
  ["PUT", /^\/customers\/auto-price-drops$/, ({ b }) => { office().autoPriceDrops = b.on === true; return followUps(); }],
  ["GET", /^\/customers$/, ({ q }) => customersPage(q)],
  ["POST", /^\/customers\/([^/]+)\/stage$/, ({ id, b }) => Object.assign(person(id), { stage: b.stage, stageAuto: false, stageAt: iso(Date.now()), dealValue: b.stage === "WON" ? b.dealValue ?? null : null, lostReason: b.stage === "LOST" ? b.lostReason ?? null : null })],
  // conversations
  ["GET", /^\/conversations$/, conversations],
  ["GET", /^\/conversations\/([^/]+)$/, ({ id }) => chatWith(person(id))],
  ["GET", /^\/conversations\/([^/]+)\/messages$/, ({ id }) => (id === "sandbox" ? visibleChat() : threadOf(person(id)))],
  ["POST", /^\/conversations\/([^/]+)\/messages$/, ({ id, b }) => {
    const d = office(), m = d.msg("HUMAN", str(b.text), Date.now());
    d.paused.add(id); // when someone from the office replies, the agent stops
    if (id === "sandbox") d.chat.push(m);
    else { threadOf(person(id)).push(m); person(id).lastMessageAt = m.createdAt; }
  }],
  ["GET", /^\/conversations\/([^/]+)\/details$/, ({ id }) => {
    const d = office(), c = id === "sandbox" ? null : person(id);
    return {
      waId: c ? `966${c.phone.slice(1)}` : "", agentActive: !d.paused.has(id),
      lead: c ? { customerName: c.name, purpose: c.purpose, propertyType: c.propertyType, districts: c.districts, budgetMin: null, budgetMax: c.budgetMax, payment: c.payment, timeline: c.timeline, notes: c.notes, temperature: c.temperature }
        : { purpose: d.chatWant.purpose, propertyType: d.chatWant.type, districts: d.chatWant.district, budgetMax: d.chatWant.budget, temperature: d.chatWant.budget ? "HOT" : "WARM" },
      bookings: d.bookings.filter((x) => x.conversationId === id).map((x) => ({ id: x.id, mode: x.mode, startsAt: x.startsAt, status: x.status, listing: x.listingTitle })),
      handoffs: d.handoffs.filter((x) => x.conversationId === id),
    };
  }],
  ["POST", /^\/conversations\/([^/]+)\/takeover$/, ({ id }) => { office().paused.add(id); }],
  ["POST", /^\/conversations\/([^/]+)\/resume$/, ({ id }) => { office().paused.delete(id); }],
  ["POST", /^\/conversations\/([^/]+)\/assign$/, ({ id, b }) => {
    const d = office(), m = found(d.marketers.find((x) => x.id === b.marketerId));
    const c = id === "sandbox" ? null : Object.assign(person(id), { marketerId: m.id, marketer: m.name });
    d.paused.add(id);
    d.handoffs.unshift({ id: `h${++d.next}`, conversationId: id, reason: "ASSIGNED", summary: c ? `${c.propertyType} في ${c.districts}، حتى ${f(c.budgetMax)} ريال\nحوله المكتب` : "حوله المكتب", status: "CLAIMED", createdAt: iso(Date.now()), marketer: m.name, customer: c?.name ?? "تجربة المكتب" });
  }],
  ["DELETE", /^\/conversations\/([^/]+)\/personal-data$/, ({ id }) => {
    const d = office();
    if (id === "sandbox") { d.chat = []; return; }
    d.erased.add(id);
    d.threads.delete(id);
    d.people = d.people.filter((c) => c.conversationId !== id);
  }],
  // handoffs and bookings
  ["GET", /^\/handoffs$/, ({ q }) => office().handoffs.filter((h) => h.status === (q.get("status") ?? "OPEN"))],
  ["POST", /^\/handoffs\/([^/]+)\/claim$/, ({ id }) => { found(office().handoffs.find((h) => h.id === id)).status = "CLAIMED"; }],
  ["POST", /^\/handoffs\/([^/]+)\/close$/, ({ id }) => { found(office().handoffs.find((h) => h.id === id)).status = "CLOSED"; }],
  ["GET", /^\/bookings$/, ({ q }) => {
    const from = q.get("from"), to = q.get("to");
    return [...office().bookings].sort((a, b) => a.startsAt.localeCompare(b.startsAt)).filter((b) => { const k = riyadhDate(new Date(b.startsAt).getTime()); return (!from || k >= from) && (!to || k < to); });
  }],
  ["POST", /^\/bookings\/([^/]+)\/status$/, ({ id, b }) => { found(office().bookings.find((x) => x.id === id)).status = b.status as Booking["status"]; }],
  ["POST", /^\/bookings\/([^/]+)\/approve$/, ({ id, b }) => {
    const d = office(), x = found(d.bookings.find((y) => y.id === id));
    Object.assign(x, { status: "CONFIRMED", accessMethod: b.accessMethod, accessCode: b.accessMethod === "LOCK" ? str(b.accessCode) || "4821" : null });
    d.alerts = d.alerts.filter((a) => a.subjectId !== id);
    const c = d.people.find((y) => y.conversationId === x.conversationId);
    if (c) { const m = d.msg("AGENT", `تأكدت زيارتك لـ${x.listingTitle}. ${x.accessCode ? `رمز الدخول ${x.accessCode}` : "تفاصيل الدخول وصلتك"}`, Date.now()); threadOf(c).push(m); c.lastMessageAt = m.createdAt; }
  }],
  ["POST", /^\/bookings\/([^/]+)\/reject$/, ({ id }) => { const d = office(); found(d.bookings.find((x) => x.id === id)).status = "REJECTED"; d.alerts = d.alerts.filter((a) => a.subjectId !== id); }],
  ["GET", /^\/booking-settings$/, () => office().booking],
  ["PUT", /^\/booking-settings$/, ({ b }) => { office().booking = b as unknown as BookingSettings; }],
  ["POST", /^\/booking-settings\/preview$/, ({ b }) => ({ text: fill(str(b.template)) })],
  // listings
  ["GET", /^\/listings$/, () => office().listings],
  ["POST", /^\/listings$/, ({ b }) => {
    const d = office(), id = String(++d.next);
    d.listings.unshift({ ...(b as unknown as Listing), id, status: "ACTIVE", uploadedPhotos: 0, source: "MANUAL", photoUrls: (b.photoUrls as string[]) ?? [] });
    return { id };
  }],
  ["GET", /^\/bids$/, () => [...office().bids].sort((a, b) => b.amount - a.amount)],
  ["POST", /^\/bids\/([^/]+)\/accept$/, ({ id }) => {
    const d = office(), b = found(d.bids.find((x) => x.id === id)), l = raiseBid(b.listingId, b.amount), c = d.people.find((x) => x.conversationId === b.conversationId);
    const m = d.msg("AGENT", `أبشر، اعتمد المكتب سومتك على ${l.title} في ${l.district}: ${f(b.amount)} ريال`, Date.now());
    if (c) { threadOf(c).push(m); c.lastMessageAt = m.createdAt; } else d.chat.push(m);
    return { price: l.price, told: true };
  }],
  ["POST", /^\/bids\/([^/]+)\/ask-owner$/, ({ id }) => { Object.assign(found(office().bids.find((x) => x.id === id)), { ownerAskedAt: iso(Date.now()), ownerAnswer: null, ownerPrice: null }); }],
  ["POST", /^\/bids\/([^/]+)\/reject$/, ({ id }) => { const d = office(); d.bids = d.bids.filter((x) => x.id !== id); }],
  ["POST", /^\/listings\/([^/]+)\/bid$/, ({ id, b }) => ({ price: raiseBid(id, Number(b.amount)).price })],
  ["GET", /^\/listings\/price-drops$/, () => Object.fromEntries([...office().drops].map(([id, d]) => [id, { was: d.was, waiting: d.told ? 0 : 7 }]))],
  ["POST", /^\/listings\/([^/]+)\/price-drop\/send$/, ({ id }) => { found(office().drops.get(id)).told = true; return { sent: 7, failed: 0, error: null }; }],
  ["POST", /^\/listings\/([^/]+)\/link$/, () => ({ url: `${window.location.origin}/p/demo`, views: 184, clicks: 23, scans: 57 })],
  ["GET", /^\/listings\/((?!interest$|matches$|why-not$|price-)[^/]+)$/, ({ id }) => listing(id)],
  ["GET", /^\/listings\/price-advice$/, () => Object.fromEntries(office().listings.filter((l) => l.status === "ACTIVE" && l.priceType !== "BID").flatMap((l) => {
    const b = office().people.filter((c) => c.propertyType === l.propertyType && c.districts === l.district && c.purpose === l.purpose).map((c) => c.budgetMax).sort((x, y) => x - y);
    return b.length < 5 ? [] : [[l.id, { asked: b.length + 2, withBudget: b.length, below: b.filter((x) => x < l.price).length, median: b[Math.floor(b.length / 2)] }]];
  }))],
  ["POST", /^\/listings\/([^/]+)\/owner\/link$/, () => ({ url: `${window.location.origin}/o/demo`, lastViewedAt: iso(Date.now() - 5 * HOUR) })],
  ["GET", /^\/listings\/why-not$/, () => ({ "1": { answers: 8, price: 5, place: 2, home: 1 } })],
  ["GET", /^\/marketers\/day$/, () => ({ on: office().day })],
  ["PUT", /^\/marketers\/day$/, ({ b }) => ({ on: (office().day = b.on === true) })],
  ["GET", /^\/installments$/, () => installments()],
  ["PUT", /^\/installments$/, ({ b }) => { office().terms = b as { rate: number; years: number; down: number }; return installments(); }],
  ["DELETE", /^\/installments$/, () => { office().terms = null; return installments(); }],
  ["GET", /^\/deposits$/, () => office().deposits],
  ["POST", /^\/deposits$/, ({ b }) => {
    const d = office(), l = listing(str(b.listingId));
    if (Number(b.amount) > l.price * 0.05) throw new ApiError(400, "over_limit", `نظام الوساطة يحدد العربون بـ5% من قيمة الصفقة، وهي هنا ${f(l.price * 0.05)} ريال`);
    if (d.deposits.some((x) => x.listingId === l.id && (x.status === "ASKED" || x.status === "PAID"))) throw new ApiError(409, "has_deposit", "على هذا العقار عربون قائم");
    d.deposits.unshift({ id: `d${++d.next}`, conversationId: str(b.conversationId), customer: person(str(b.conversationId)).name, listingId: l.id, listing: `${l.title} في ${l.district}`, amount: Number(b.amount),
      holder: b.holder as Deposit["holder"], dueOn: str(b.dueOn), status: "ASKED", createdAt: iso(Date.now()) });
    return { told: true, deposits: d.deposits };
  }],
  ["POST", /^\/deposits\/([^/]+)\/paid$/, ({ id }) => { const d = office(), x = found(d.deposits.find((y) => y.id === id)); x.status = "PAID"; listing(x.listingId).status = "HIDDEN"; return { told: true, deposits: d.deposits }; }],
  ["POST", /^\/deposits\/([^/]+)\/close$/, ({ id, b }) => {
    const d = office(), x = found(d.deposits.find((y) => y.id === id));
    if (x.status === "PAID") listing(x.listingId).status = b.end === "DONE" ? "SOLD" : "ACTIVE";
    x.status = b.end as Deposit["status"];
    return { deposits: d.deposits };
  }],
  ["GET", /^\/upgrade-signal$/, () => ({ kind: null })],
  ["GET", /^\/recap$/, () => recap()],
  ["PUT", /^\/recap$/, ({ b }) => { office().recap = b.enabled === true; return recap(); }],
  ["GET", /^\/commissions$/, ({ q }) => commissions(q.get("month"))],
  ["PUT", /^\/commissions\/rates$/, ({ b, q }) => { const d = office(); d.officePercent = Number(b.office); Object.assign(d.shares, b.marketers); return commissions(q.get("month")); }],
  ["PUT", /^\/commissions\/([^/]+)$/, ({ id, b, q }) => { office().edits.set(id, b as { marketerId: string | null; commission: number | null; share: number | null; paid: boolean }); return commissions(q.get("month")); }],
  ["GET", /^\/offers$/, () => office().offers],
  ["POST", /^\/offers\/([^/]+)\/accept$/, ({ id, b }) => {
    const o = found(office().offers.find((x) => x.id === id));
    listing(str(b.listingId)).uploadedPhotos = o.photos.length;
    Object.assign(o, { status: "ACCEPTED", listingId: b.listingId, photos: [] });
    return { photos: 2 };
  }],
  ["POST", /^\/offers\/([^/]+)\/dismiss$/, ({ id }) => { found(office().offers.find((x) => x.id === id)).status = "DISMISSED"; }],
  ["GET", /^\/rentals$/, () => rentalPage()],
  ["POST", /^\/rentals$/, ({ b }) => {
    const d = office();
    d.rentals.push({ ...(b as unknown as Rental), id: `r${++d.next}`, tenantRemindedAt: null, ownerRemindedAt: null, lastError: null, ended: false });
    return rentalPage();
  }],
  ["GET", /^\/rentals\/next$/, () => Object.fromEntries(office().rentals.filter((x) => x.tenantAnswer === "LEAVE" && !x.advertised && !x.ended)
    .map((x) => [x.id, { title: x.title, propertyType: "شقة", district: "الياسمين", price: x.annualRent, endsOn: x.endsOn, waiting: 4 }]))],
  ["POST", /^\/rentals\/([^/]+)\/listing$/, ({ id }) => { found(office().rentals.find((x) => x.id === id)).advertised = true; }],
  ["PUT", /^\/rentals\/([^/]+)$/, ({ id, b }) => { Object.assign(found(office().rentals.find((x) => x.id === id)), b); return rentalPage(); }],
  ["POST", /^\/rentals\/([^/]+)\/renew$/, ({ id }) => {
    const x = found(office().rentals.find((y) => y.id === id));
    Object.assign(x, { endsOn: `${Number(x.endsOn.slice(0, 4)) + 1}${x.endsOn.slice(4)}`, tenantRemindedAt: null, ownerRemindedAt: null, tenantAnswer: null, advertised: false });
    return rentalPage();
  }],
  ["DELETE", /^\/rentals\/([^/]+)$/, ({ id }) => { found(office().rentals.find((x) => x.id === id)).ended = true; return rentalPage(); }],
  ["GET", /^\/missed-calls$/, () => missedCalls()],
  ["POST", /^\/missed-calls\/address$/, () => { office().missedCalls = true; return missedCalls(); }],
  ["DELETE", /^\/missed-calls\/address$/, () => { office().missedCalls = false; return missedCalls(); }],
  ["GET", /^\/listings\/matches$/, () => Object.fromEntries(office().listings.map((l) => [l.id, l.status === "ACTIVE" ? matchesOf(l).filter((m) => !m.alreadySent).length : 0]))],
  ["GET", /^\/listings\/interest$/, () => {
    const d = office(), active = d.listings.filter((l) => l.status === "ACTIVE");
    const shown = Object.fromEntries(active.map((l) => {
      const n = l.id === "10" ? 0 : d.people.filter((c) => c.propertyType === l.propertyType && c.districts === l.district && Date.now() - new Date(c.createdAt).getTime() < 30 * DAY).length;
      return [l.id, { shown: n, cards: Math.ceil(n * 0.6), viewings: Math.floor(n / 4) }];
    }));
    return { listings: shown, attention: { noInterest: d.listings.some((l) => l.id === "10") ? 1 : 0, noInterestIds: ["10"], licenceEnding: active.filter((l) => l.licenseExpiry <= riyadhDate(Date.now() + 14 * DAY)).length, noCard: active.filter((l) => l.uploadedPhotos + l.photoUrls.length === 0).length } };
  }],
  ["GET", /^\/listings\/([^/]+)\/matches$/, ({ id }) => ({ listing: listing(id), matches: matchesOf(listing(id)) })],
  ["POST", /^\/listings\/([^/]+)\/matches\/send$/, ({ id, b }) => {
    const d = office(), l = listing(id), ids = (b.conversationIds as string[]) ?? [];
    const results = ids.map((cid) => {
      const c = person(cid), open = windowOpen(c);
      threadOf(c).push(d.msg("AGENT", `أهلا ${c.name}، وصلنا عقار قد يناسب طلبك: ${l.title} في ${l.district}، ${priceText(l, inArabic)}. أرسل لك الصور؟`, Date.now()));
      d.sent.add(`${id}:${cid}`);
      return { conversationId: cid, sent: true, via: open ? "TEXT" : "TEMPLATE", error: null };
    });
    return { sent: results.length, results, matches: matchesOf(l) };
  }],
  ["GET", /^\/listings\/([^/]+)\/owner$/, ({ id }) => ownerOf(id)],
  ["PUT", /^\/listings\/([^/]+)\/owner$/, ({ id, b }) => {
    office().owners.set(id, { name: str(b.name) || null, phone: (b.phone as string | null) ?? null, weekly: b.weekly === true, bids: b.bids === true, reasons: b.reasons === true, last: office().owners.get(id)?.last ?? null });
    return ownerOf(id);
  }],
  ["POST", /^\/listings\/([^/]+)\/owner\/send$/, () => { throw notHere("إرسال التقرير للمالك"); }],
  ["POST", /^\/listings\/([^/]+)\/status$/, ({ id, b }) => { listing(id).status = b.status as Listing["status"]; }],
  ["PUT", /^\/listings\/([^/]+)$/, ({ id, b }) => { Object.assign(listing(id), b, { id }); }],
  ["PUT", /^\/listings\/([^/]+)\/access$/, ({ id, b }) => { Object.assign(listing(id), { selfVisitAccess: b.methods, accessLockNote: b.lockNote, accessGuard: b.guard, accessKeyPoint: b.keyPoint }); }],
  ["GET", /^\/listings\/([^/]+)\/photos$/, ({ id }) => { const d = office(); if (!d.photos.has(id)) d.photos.set(id, photosOf(listing(id))); return d.photos.get(id); }],
  ["POST", /^\/listings\/([^/]+)\/photos$/, ({ id, form }) => {
    // The visitor's picture stays in this tab: it is shown from their own device.
    const d = office(), file = form && [...form.values()].find((x): x is File => x instanceof File), list = d.photos.get(id) ?? photosOf(listing(id));
    if (file) d.photos.set(id, [...list, { id: `p${++d.next}`, url: URL.createObjectURL(file) }]);
    listing(id).uploadedPhotos = d.photos.get(id)?.length ?? 0;
  }],
  ["DELETE", /^\/listings\/([^/]+)\/photos\/([^/]+)$/, ({ id, id2 }) => {
    const d = office(), left = (d.photos.get(id) ?? photosOf(listing(id))).filter((p) => p.id !== id2);
    d.photos.set(id, left);
    listing(id).uploadedPhotos = left.length;
  }],
  ["POST", /^\/imports$/, () => { throw notHere("قراءة ملفات Excel"); }],
  ["POST", /^\/imports\/ad-text$/, ({ b }) => readAd(str(b.text))],
  ["POST", /^\/imports\/aqar-link$/, () => { throw new ApiError(409, "page_blocked", "قراءة الروابط في حسابك، مو في التجربة. الصق نص الإعلان هنا"); }],
  ["POST", /^\/imports\/aqar-feed$/, () => undefined],
  // marketers
  ["GET", /^\/marketers$/, () => office().marketers],
  ["POST", /^\/marketers$/, ({ b }) => {
    const d = office(), waPhone = saudiMobile(str(b.waPhone));
    if (!waPhone) throw new ApiError(400, "bad_phone", "رقم الجوال غير صحيح، مثل 0512345678");
    if (d.marketers.length >= 5) throw new ApiError(409, "limit", "باقة النمو تسمح بـ 5 مسوقين");
    d.marketers.push({ id: `m${++d.next}`, name: str(b.name), waPhone, districts: (b.districts as string[]) ?? [], active: true });
  }],
  ["POST", /^\/marketers\/([^/]+)\/deactivate$/, ({ id }) => { const d = office(); d.marketers = d.marketers.filter((m) => m.id !== id); }],
  ["GET", /^\/marketers\/logins$/, () => office().logins],
  ["POST", /^\/marketers\/([^/]+)\/login$/, ({ id, b }) => {
    const d = office();
    return (d.logins = [...d.logins.filter((l) => l.marketerId !== id), { marketerId: id, email: str(b.email), active: false, lastLoginAt: null }]);
  }],
  ["DELETE", /^\/marketers\/([^/]+)\/login$/, ({ id }) => { const d = office(); return (d.logins = d.logins.filter((l) => l.marketerId !== id)); }],
  ["GET", /^\/marketers\/routing$/, () => ({ timeoutMinutes: office().routing })],
  ["PUT", /^\/marketers\/routing$/, ({ b }) => ({ timeoutMinutes: (office().routing = b.timeoutMinutes as number | null) })],
  ["GET", /^\/marketers\/performance$/, ({ q }) => performance(Number(q.get("days")) || 30)],
  // what the agent knows, and trying it
  ["GET", /^\/agent\/facts$/, () => office().facts],
  ["POST", /^\/agent\/facts$/, ({ b }) => {
    const d = office(), question = str(b.question);
    d.facts.unshift({ id: `f${++d.next}`, question, answer: str(b.answer), createdAt: iso(Date.now()) });
    d.gaps = d.gaps.filter((g) => g.question !== question);
    return d.facts;
  }],
  ["DELETE", /^\/agent\/facts\/([^/]+)$/, ({ id }) => { const d = office(); return (d.facts = d.facts.filter((x) => x.id !== id)); }],
  ["GET", /^\/agent\/gaps$/, () => office().gaps],
  ["GET", /^\/sandbox$/, () => ({ messages: visibleChat() })],
  ["POST", /^\/sandbox\/messages$/, ({ b }) => {
    const d = office(), text = str(b.text), now = Date.now();
    d.chat.push(d.msg("CUSTOMER", text, now));
    if (!d.paused.has("sandbox")) {
      d.chat.push(...agentReplies(text, now + 1300));
      d.chatReady = now + 1300;
    }
  }],
  ["POST", /^\/sandbox\/reset$/, () => { const d = office(); d.chat = []; d.chatWant = {}; d.chatListing = null; d.paused.delete("sandbox"); }],
  // office, reports, WhatsApp, subscription
  ["GET", /^\/office$/, () => office().office],
  ["PUT", /^\/office$/, ({ b }) => (office().office = b as unknown as OfficeSettings)],
  ["GET", /^\/reports$/, () => [1, 2, 3, 4, 5].map((n) => ({ date: riyadhDate(Date.now() - n * DAY), body: report(n), sentTo: "0500000100", sentAt: iso(at(-n, "21:00")), error: null }))],
  ["GET", /^\/reports\/today$/, () => ({ body: report(0) })],
  ["POST", /^\/reports\/send-now$/, () => { throw notHere("إرسال التقرير"); }],
  ["GET", /^\/whatsapp\/numbers$/, numbersState],
  ["PUT", /^\/whatsapp\/numbers\/([^/]+)$/, ({ id, b }) => {
    Object.assign(found(office().numbers.find((n) => n.id === id)), { label: str(b.label) || null, marketerId: b.marketerId ?? null });
    return numbersState();
  }],
  ["POST", /^\/whatsapp\/numbers\/([^/]+)\/main$/, ({ id }) => { office().numbers.forEach((n) => { n.main = n.id === id; }); office().numbers.sort((a, b) => Number(b.main) - Number(a.main)); return numbersState(); }],
  ["DELETE", /^\/whatsapp\/numbers\/([^/]+)$/, ({ id }) => {
    const d = office();
    if (d.numbers.length === 1) throw new ApiError(409, "demo", "خل رقم واحد على الأقل في التجربة");
    d.numbers = d.numbers.filter((n) => n.id !== id);
    if (!d.numbers.some((n) => n.main)) d.numbers[0].main = true;
    return numbersState();
  }],
  ["POST", /^\/whatsapp\/connect$/, () => { throw notHere("ربط الأرقام"); }],
  ["GET", /^\/whatsapp\/config$/, () => ({ mode: "mock", appId: "", configId: "", graphVersion: "" })],
  ["GET", /^\/whatsapp\/setup$/, () => ({ hasBusinessApp: true, phone: "0500000100", businessAppSince: riyadhDate(Date.now() - 400 * DAY), readyOn: null, daysLeft: 0, officeName: office().office.name, connected: true, current: null, done: 1, total: 1,
    steps: [{ key: "test", label: "أول رسالة", done: true, doneAt: iso(Date.now() - 60 * DAY), auto: true }] })],
  ["GET", /^\/whatsapp\/templates$/, templates],
  ["POST", /^\/whatsapp\/templates\/sync$/, templates],
  ["GET", /^\/billing$/, (): Billing => ({ status: "ACTIVE", plan: "GROWTH", cycle: "MONTHLY", trialEndsAt: iso(Date.now() - 88 * DAY), trialDaysLeft: 0, paidUntil: iso(Date.now() + 18 * DAY), serving: true, vatPercent: 0, provider: "demo", mockPayments: false, plans: office().plans, suspended: false, promo: null, paymentMode: "LIVE" })],
  // No invoices or receipts: a payment that never happened should not leave a paper that looks like one.
  ["GET", /^\/billing\/invoices$/, () => []],
  ["POST", /^\/billing\/(checkout|promo)$/, () => { throw notHere("الاشتراك والدفع"); }],
  ["POST", /^\/auth\/logout$/, () => undefined],
];

const followUps = (): FollowUpState => ({ days: office().followUp, sentLast30Days: 23, templateStatus: "APPROVED", autoListings: office().autoListings, listingsSentLast30Days: 41, listingTemplateStatus: "APPROVED", autoPriceDrops: office().autoPriceDrops, priceTemplateStatus: "APPROVED" });
const rentalPage = (): RentalPage => ({ templateStatus: "APPROVED", rentals: [...office().rentals].sort((a, b) => a.endsOn.localeCompare(b.endsOn)) });
const missedCalls = (): MissedCallState => ({ url: office().missedCalls ? "https://hidaaco.com/api/public/missed-call/demo" : null, sentLast30Days: 38, last: { sent: true, error: null, at: iso(Date.now() - 2 * HOUR) }, templateStatus: "APPROVED" });

function recap() {
  const w = insights(7).totals;
  return { enabled: office().recap, recap: { days: 7, answered: w.inquiries, afterHours: Math.round(w.inquiries * 0.31), viewings: w.bookings, voiceNotes: 9, reachedOut: 34, cameBack: 12, missedCalls: 8, offers: 2 } };
}

function commissions(month: string | null): CommissionMonth {
  const d = office(), m = month ?? riyadhDate(Date.now()).slice(0, 7), pct = (v: number, p: number) => Math.round(v * p) / 100;
  return {
    month: m, officePercent: d.officePercent, marketers: d.marketers.map((x) => ({ id: x.id, name: x.name, percent: d.shares[x.id] ?? null, active: true })),
    deals: d.people.filter((c) => c.stage === "WON" && c.stageAt && riyadhDate(new Date(c.stageAt).getTime()).startsWith(m)).map((c) => {
      const e = d.edits.get(c.conversationId), marketerId = e ? e.marketerId : c.marketerId, commission = e?.commission ?? (c.dealValue == null ? null : pct(c.dealValue, d.officePercent));
      const p = marketerId ? d.shares[marketerId] : null;
      return { conversationId: c.conversationId, customer: c.name, value: c.dealValue, at: c.stageAt, marketerId, commission, share: e?.share ?? (commission != null && p != null ? pct(commission, p) : null), written: !!e, paid: e?.paid ?? false };
    }),
  };
}

function installments(): InstallmentTerms {
  const t = office().terms;
  if (!t) return { terms: null, example: null };
  const down = 10_000 * t.down, r = t.rate / 1200, monthly = Math.round(((1_000_000 - down) * r) / (1 - (1 + r) ** (-12 * t.years)) / 10) * 10;
  return { terms: t, example: `عقار بـ1,000,000 ريال: دفعة أولى ${f(down)} ريال وقسط شهري تقريبا ${f(monthly)} ريال` };
}

function ownerOf(id: string): ListingOwner {
  const o = office().owners.get(id) ?? { name: null, phone: null, weekly: false, last: null }, l = listing(id);
  const n = office().people.filter((c) => c.propertyType === l.propertyType && c.districts === l.district && Date.now() - new Date(c.createdAt).getTime() < 7 * DAY).length;
  const text = `أهلا ${o.name ?? "مالكنا العزيز"}، تقرير عقارك «${l.title}» لآخر 7 أيام. عملاء عرضناه عليهم: ${n}، عملاء وصلتهم الصور والموقع: ${Math.ceil(n * 0.6)}، معاينات محجوزة: ${Math.floor(n / 3)}. للاستفسار رد على هذه الرسالة، ولإيقاف التقرير أرسل «إيقاف».`;
  return { ...o, preview: o.phone && l.status === "ACTIVE" ? { text, empty: n === 0 } : null };
}

function templates() {
  return ["HANDOFF", "REMINDER", "FOLLOWUP", "REPORT", "NEW_LISTING", "CHECKIN", "OWNER_REPORT", "PRICE_DROP", "MISSED_CALL", "RENEWAL", "OWNER_BID", "WHY_NOT", "MARKETER_DAY", "NO_SHOW", "AFTER_DEAL", "OPEN_HOUSE", "MEDIATION", "RENT_DUE", "RENT_PAID", "MAINTENANCE"].map((kind) => ({ kind, name: kind.toLowerCase(), status: "APPROVED", reason: null, updatedAt: iso(Date.now() - 30 * DAY) }));
}

/** The visitor's chat, without the reply still being "typed". */
function visibleChat(): Message[] {
  const { chat, chatReady } = office();
  return Date.now() >= chatReady ? chat : chat.slice(0, chat.findLastIndex((m) => m.sender === "CUSTOMER") + 1);
}

const GROWTH = growthRoutes({
  listings: () => office().listings, marketers: () => office().marketers, gaps: () => analytics(90).gaps, office: () => office().office, nextId: () => String(++office().next),
  waiting: (type, purpose, district, price) => office().people.filter((c) => c.propertyType === type && c.purpose === purpose && c.districts === district && c.budgetMax * 1.1 >= price && c.stage !== "WON" && c.stage !== "LOST").length,
});

const HOMES = homeRoutes({
  listing: (id) => listing(id), rentals: () => office().rentals, waiting: (l) => matchesOf(l), people: () => office().people, nextId: () => String(++office().next),
});

/** Answers one portal call from the sample office. Called by api() while the demo is on. */
export async function demoAnswer(path: string, method: string, json: unknown, body: unknown): Promise<unknown> {
  const [route, query = ""] = path.split("?");
  await new Promise((r) => setTimeout(r, 90));
  for (const [verb, pattern, answer] of [...ROUTES, ...GROWTH, ...HOMES]) {
    const m = verb === method ? route.match(pattern) : null;
    if (!m) continue;
    const out = answer({ id: decodeURIComponent(m[1] ?? ""), id2: decodeURIComponent(m[2] ?? ""), q: new URLSearchParams(query), b: (json ?? {}) as Body, form: body instanceof FormData ? body : null });
    return out === undefined ? undefined : structuredClone(out); // the pages get copies, as they would from the server
  }
  throw notHere("هذه الخطوة");
}
