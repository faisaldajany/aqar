import type { PriceType } from "./price";
import { demoOn } from "./demo";
import { type Tone } from "@/components/Status";
import { t, browserLang, said, locale, localeOf } from "@/lib/i18n";

/** Where a failed call went, so «أبلغ عن الخطأ» can tell the support team exactly what to look up. */
export type CallInfo = { requestId?: string; method?: string; path?: string };

export class ApiError extends Error {
  /**
   * status 0 means the call never reached the server (offline, DNS, blocked).
   * fields: for invalid input, a message for each wrong field, keyed by the field's name in the request.
   */
  constructor(public status: number, public code: string, message: string, public fields: Record<string, string> = {},
              public call: CallInfo = {}) {
    super(message);
  }
}

function fallbackMessage(status: number): string {
  if (status === 0) return t("تعذر الاتصال بحداء. تحقق من اتصال الإنترنت وأعد المحاولة");
  if (status === 502 || status === 503 || status === 504) return t("حداء ما يرد الآن. أعد المحاولة بعد شوي");
  if (status === 413) return t("الملف كبير. صغره وأعد المحاولة");
  if (status >= 500) return t("حدث خطأ من جهتنا ولم يكتمل طلبك. أعد المحاولة، وإن تكرر فأبلغنا");
  return t`حدث خطأ غير متوقع (${status}). حاول مرة أخرى`;
}

/** "عميل واحد", "عميلان", "5 عملاء", "12 عميلا". */
export function customersAr(n: number): string {
  return n === 1 ? t("عميل واحد") : n === 2 ? t("عميلان") : n >= 3 && n <= 10 ? t`${n} عملاء` : t`${n} عميل`;
}

/** "2027-04-05" as «5 أبريل 2027». */
export const dateAr = (d: string, lang = browserLang()) => new Date(`${d}T12:00:00Z`).toLocaleDateString(localeOf(lang), { day: "numeric", month: "long", year: "numeric" });

/** ٠١٢٣ and ۰۱۲۳ (Arabic and Persian keyboards) as 0123. */
export function latinDigits(s: string): string {
  return s.replace(/[\u0660-\u0669]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[\u06F0-\u06F9]/g, (d) => String(d.charCodeAt(0) - 0x06F0));
}

/**
 * A Saudi mobile as the server stores it (9665XXXXXXXX), or null. Accepts 05…, 5…, 9665…, +9665…, 009665…, Arabic
 * digits, spaces and dashes, the same as the server.
 */
export function saudiMobile(raw: string): string | null {
  let d = latinDigits(raw).replace(/\D/g, "");
  if (d.startsWith("00")) d = d.slice(2);
  if (d.startsWith("05")) d = "966" + d.slice(1);
  else if (d.startsWith("5") && d.length === 9) d = "966" + d;
  return /^9665\d{8}$/.test(d) ? d : null;
}

/** A stored Saudi mobile the way people write it: 0551234567. Any other number with its +. */
export const phoneAr = (waId: string) => (/^9665\d{8}$/.test(waId) ? `0${waId.slice(3)}` : `+${waId}`);

export const SIGNED_OUT = "hidaa:signed-out";
/** Something a page shows did not load, or loaded after all; components/Failures.tsx says so. Its detail: the address, and whether it loaded. */
export const LOADING = "hidaa:loading";
const loaded = (path: string, ok: boolean) => window.dispatchEvent(new CustomEvent(LOADING, { detail: { path: path.split("?")[0], ok } }));

/** The longest wait for an answer, so no button stays «جار…» forever. Files take longer on a slow connection. */
const WAIT_MS = 120_000, WAIT_FILE_MS = 280_000;

/** Calls the Spring API through the same-origin /api proxy; the session cookie rides along. */
export async function api<T>(path: string, init?: RequestInit & { json?: unknown }): Promise<T> {
  const { json, ...rest } = init ?? {};
  if (demoOn()) {
    const { demoAnswer } = await import("./demo-office");
    try {
      return await demoAnswer(path, (rest.method ?? "GET").toUpperCase(), json, rest.body) as T;
    } catch (e) {
      throw e instanceof ApiError ? new ApiError(e.status, e.code, said(e.message), e.fields) : e;
    }
  }
  const call: CallInfo = { method: (rest.method ?? "GET").toUpperCase(), path: `/api${path.split("?")[0]}` };
  const reading = call.method === "GET";
  let res: Response, text: string;
  try {
    res = await fetch(`/api${path}`, {
      signal: AbortSignal.timeout(rest.body instanceof FormData ? WAIT_FILE_MS : WAIT_MS),
      ...rest,
      // The server answers in the page's language where it can.
      headers: { "Accept-Language": browserLang(), ...(json !== undefined ? { "Content-Type": "application/json" } : {}), ...rest.headers },
      body: json !== undefined ? JSON.stringify(json) : rest.body,
      credentials: "same-origin",
      cache: "no-store",
    });
    text = res.status === 204 ? "" : await res.text();
  } catch (e) {
    if (reading) loaded(path, false);
    const slow = e instanceof DOMException && e.name === "TimeoutError";
    throw new ApiError(0, slow ? "timeout" : "network", slow ? t("تأخر الرد. حدث الصفحة وتأكد قبل ما تعيد المحاولة") : fallbackMessage(0), {}, call);
  }
  if (reading) loaded(path, res.status < 500);
  if (res.status === 204) return undefined as T;
  let data;
  try {
    data = text ? JSON.parse(text) : undefined;
  } catch {
    data = undefined; // not JSON, e.g. a proxy's error page
  }
  if (!res.ok) {
    // Also from a page that reloads quietly in the background, which would otherwise go on showing old data (app/(app)/layout.tsx).
    if (res.status === 401) window.dispatchEvent(new Event(SIGNED_OUT));
    // The request id finds this call in the server logs; it rides along when the person reports the error.
    call.requestId = res.headers.get("X-Request-Id") ?? (typeof data?.requestId === "string" ? data.requestId : undefined);
    throw new ApiError(res.status, data?.error ?? "error", data?.message ? said(data.message) : fallbackMessage(res.status),
      Object.fromEntries(Object.entries((data?.fields ?? {}) as Record<string, string>).map(([field, words]) => [field, said(words)])), call);
  }
  return data as T;
}

/** What a plan adds (PlanLimits.Feature on the server). */
export type Feature = "REACH_OUT" | "MISSED_CALLS" | "OFFERS" | "POSTS" | "WAITLIST" | "MARKETER_LOGINS" | "ROUTING" | "OWNER_REPORTS" | "RENTALS"
  | "ANALYTICS" | "PRICE_ADVICE" | "COMMISSIONS" | "WANTED" | "OLD_CUSTOMERS" | "ASSISTANT" | "SOURCES" | "PARTNERS" | "OWNER_BIDS" | "WHY_NOT" | "MARKETER_DAY" | "INSTALLMENTS" | "DEPOSITS"
  | "NO_SHOWS" | "SHORTLISTS" | "AFTER_DEAL" | "OPEN_HOUSES" | "MEDIATION" | "RENT_PAYMENTS" | "MAINTENANCE" | "UNITS";

export type Unit = { id: string; name: string; rooms?: number | null; areaSqm?: number | null; price: number; status: "FREE" | "HELD" | "TAKEN" };
export type OpenHouse = { when: string | null; canInvite: number; guests: { conversationId: string; name?: string | null; status: "INVITED" | "FAILED" | "COMING" | "DECLINED"; error?: string | null }[] };
export type MediationState = { endsOn: string | null; askedAt: string | null; answer: "RENEW" | "STOP" | null; preview: string | null };
export type AfterDealState = { url: string | null; templateStatus: string | null; sent: number };
/** The customer's few properties and what their family said: names, joined. */
export type Shortlist = { url: string | null; items: { listingId: string; listing: string; liked: string; disliked: string }[] };
export type RentPayment = { id: string; rentalId: string; title: string; tenant: string; dueOn: string; amount: number; reminded: boolean; claimed: boolean; paid: boolean };
export type MaintenanceReport = {
  id: string; conversationId: string; title: string; tenant: string; details: string; urgent: boolean; status: "OPEN" | "WORKING" | "DONE"; ownerTold: boolean; hasOwner: boolean; at: string;
};

export type Deposit = {
  id: string; conversationId: string; customer?: string | null; listingId: string; listing: string; amount: number; holder: "OWNER" | "OFFICE"; dueOn: string;
  status: "ASKED" | "PAID" | "DONE" | "RETURNED" | "CANCELLED"; createdAt: string;
};
/** What the office's estimates of an instalment are based on; null when it gives none. */
export type InstallmentTerms = { terms: { rate: number; years: number; down: number } | null; example: string | null };

export type Me = {
  /** What the office may use now; during the trial, everything. */
  plan: { id: Plan["id"]; name: string; trial: boolean; features: Feature[] };
  user: { id: string; email: string; fullName: string; role: string; emailVerified?: boolean };
  office: { id: string; name: string; falLicense: string; status: string };
  whatsapp: { connected: boolean; displayPhone?: string; verifiedName?: string; coexistence?: boolean; status?: string; numbers?: number };
};

export type Conversation = {
  id: string;
  waId: string;
  name: string | null;
  lastMessageAt: string | null;
  lastInboundAt: string | null;
  agentActive: boolean;
  takenOver: boolean;
  lastBody: string | null;
  lastSender: string | null;
  /** The office's number replies go out from. */
  numberId: string | null;
  numberLabel: string | null;
};

export type WaNumber = {
  id: string; displayPhone: string | null; verifiedName: string | null; label: string | null; marketerId: string | null; marketer: string | null;
  main: boolean; coexistence: boolean; connectedAt: string; templatesApproved: number; customers30d: number; lastMessageAt: string | null;
};
export type WaNumbers = { limit: number; planName: string; templatesTotal: number; numbers: WaNumber[] };

/** Each step includes the ones after it. */
export type Funnel = { customers: number; serious: number; viewings: number; deals: number; value: number };
export type Analytics = {
  days: 7 | 30 | 90; funnel: Funnel; previous: Funnel; numbers: (Funnel & { id: string; name: string; phone: string | null; connected: boolean })[];
  lostReasons: { reason: string | null; count: number }[]; hoursToViewing: number | null; daysToDeal: number | null;
  /** False: only the funnel, and how many customers asked for something the office does not have. */
  full?: boolean; gapCustomers?: number;
  gaps: { district: string; type: string; purpose: "SALE" | "RENT"; customers: number; budget: number | null; cheapest: number | null }[];
};

export type Message = {
  id: string;
  direction: "IN" | "OUT";
  sender: "CUSTOMER" | "AGENT" | "HUMAN" | "SYSTEM";
  type: string;
  body: string | null;
  mediaId: string | null;
  status: string | null;
  /** Why it did not reach the customer. */
  error?: string | null;
  createdAt: string;
};

export function timeAr(iso: string | null): string {
  if (!iso) return "";
  return new Date(iso).toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit", timeZone: "Asia/Riyadh" });
}

export function windowOpen(lastInboundAt: string | null): boolean {
  if (!lastInboundAt) return false;
  return Date.now() < new Date(lastInboundAt).getTime() + (24 * 60 - 5) * 60 * 1000;
}

/** A customer's bid (سومة) waiting for the office. */
export type Bid = { id: string; listingId: string; conversationId: string; customer?: string | null; amount: number; at: string; reachesLimit: boolean;
  /** What became of asking the owner: YES and NO settle it, so only the rest are seen here. */
  hasOwner?: boolean; ownerAskedAt?: string | null; ownerAnswer?: "YES" | "NO" | "PRICE" | "ASKED_PRICE" | "OTHER" | null; ownerPrice?: number | null };
/** Customers who saw a property and said why they did not go ahead. */
export type WhyNot = { answers: number; price: number; place: number; home: number };
/** The next ad of a home whose tenant is leaving. */
export type NextTenant = { title: string; propertyType?: string | null; district?: string | null; price?: number | null; endsOn: string; waiting?: number | null };

export type Listing = {
  id: string;
  title: string;
  district: string;
  propertyType: string;
  purpose: "SALE" | "RENT";
  price: number;
  areaSqm: number | null;
  rooms: number | null;
  adLicense: string;
  licenseExpiry: string;
  vacant: boolean;
  status: "ACTIVE" | "HIDDEN" | "SOLD";
  marketerId: string | null;
  latitude: number | null;
  longitude: number | null;
  videoUrl: string | null;
  photoUrls: string[];
  uploadedPhotos: number;
  description: string | null;
  source: string;
  sourceUrl: string | null;
  selfVisitAccess?: string[];
  accessLockNote?: string | null;
  accessGuard?: string | null;
  accessKeyPoint?: string | null;
  priceType?: PriceType | null;
  limitPrice?: number | null;
};

export type ListingForm = Omit<Listing, "id" | "status" | "uploadedPhotos" | "source"> & { source?: string };

export type ImportField = { field: string; label: string; required: boolean; column: number | null };
export type ImportRow = {
  row: number; title: string | null; district: string | null; purpose: string | null; price: string | null;
  license: string | null; expiry: string | null; status: "READY" | "WARNING" | "INVALID"; errors: string[]; warnings: string[];
};
export type ImportPreview = {
  batchId: string; fileName: string; headers: string[]; fields: ImportField[];
  total: number; ready: number; withWarnings: number; invalid: number; rows: ImportRow[];
};
export type ImportCommitted = { created: number; updated: number; skipped: number; skippedRows: ImportRow[] };
export type AqarDraft = { listing: ListingForm; warnings: string[]; missing: string[] };
export type Alert = { id: string; kind: string; subjectId: string | null; message: string; read: boolean; createdAt: string };
export type Usage = { plan: string; planName: string; conversations: number; included: number; percent: number; overage: number; overageSar: number; marketersLimit: number };
/** "اليوم", "أمس", "قبل 5 أيام", "قبل 12 يوم". */
export function timeAgoAr(iso: string): string {
  const day = (d: Date) => new Date(d.toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" })).getTime();
  const n = Math.round((day(new Date()) - day(new Date(iso))) / 86_400_000);
  return n <= 0 ? t("اليوم") : n === 1 ? t("أمس") : n === 2 ? t("قبل يومين") : n <= 10 ? t`قبل ${n} أيام` : t`قبل ${n} يوم`;
}

export type Marketer = { id: string; name: string; waPhone: string; districts: string[]; active: boolean; assistant?: boolean };

/** A marketer's own login; active once they have chosen a password. */
export type MarketerLogin = { marketerId: string; email: string; active: boolean; lastLoginAt: string | null };
/** A listing's public page. */
export type ListingLink = { url: string; views: number; clicks: number; scans: number };
/** The listing's price against what customers wanting one like it said they can pay. Without the plan, only how many asked. */
export type PriceAdvice = { asked: number; withBudget?: number | null; below?: number | null; median?: number | null };
export type Recap = {
  days: number; answered: number; afterHours: number; viewings: number; voiceNotes: number; reachedOut: number; cameBack: number; missedCalls: number; offers: number;
};
export type UpgradeSignal = { kind?: "PRICE_WAITING" | "LISTINGS_WAITING" | "NEAR_LIMIT" | "SLOW_REPLIES" | null; count?: number };
export type CommissionDeal = {
  conversationId: string; customer?: string | null; value?: number | null; at: string; marketerId?: string | null; commission?: number | null; share?: number | null;
  written: boolean; paid: boolean;
};
export type CommissionMonth = {
  month: string; officePercent: number; marketers: { id: string; name: string; percent?: number | null; active: boolean }[]; deals: CommissionDeal[];
};
/** A property its owner offered the office on WhatsApp. */
export type Offer = {
  id: string; conversationId: string; ownerName: string | null; ownerPhone: string; purpose: "SALE" | "RENT" | null; propertyType: string | null;
  district: string | null; price: number | null; areaSqm: number | null; rooms: number | null; details: string | null;
  priceType?: PriceType | null;
  status: "OPEN" | "ACCEPTED" | "DISMISSED"; listingId: string | null; createdAt: string; photos: string[];
};
export type Rental = {
  id: string; title: string; tenantName: string; tenantPhone: string; ownerName: string | null; ownerPhone: string | null; endsOn: string;
  annualRent: number | null; remindDays: number; tenantRemindedAt: string | null; ownerRemindedAt: string | null; lastError: string | null; ended: boolean;
  tenantAnswer?: "RENEW" | "LEAVE" | null; advertised?: boolean; paymentsPerYear?: number | null;
};
export type RentalPage = { templateStatus: string | null; rentals: Rental[] };
export type MissedCallState = { url: string | null; sentLast30Days: number; last: { sent: boolean; error: string | null; at: string } | null; templateStatus: string | null };
/** 966512345678 as 0512345678. */
export const localPhone = (p: string | null | undefined) => (p?.startsWith("966") ? `0${p.slice(3)}` : p ?? "");
/** The property's owner and their weekly report. */
export type ListingOwner = {
  name: string | null; phone: string | null; weekly: boolean; bids?: boolean; reasons?: boolean; preview: { text: string; empty: boolean } | null;
  last: { status: "SENDING" | "SENT" | "FAILED"; error: string | null; at: string } | null; sent?: boolean;
};
export type FollowUpState = {
  days: number | null; sentLast30Days: number; templateStatus: string | null;
  autoListings: boolean; listingsSentLast30Days: number; listingTemplateStatus: string | null;
  autoPriceDrops: boolean; priceTemplateStatus: string | null;
};

export function today(): string {
  return new Date().toISOString().slice(0, 10);
}

export function daysUntil(date: string): number {
  return Math.round((new Date(date + "T00:00:00").getTime() - new Date(today() + "T00:00:00").getTime()) / 86400000);
}

export const fmt = (n: number | null | undefined) => (n == null ? "" : Number(n).toLocaleString("en-US"));

/** Google Maps link or "lat, lng" → coordinates. */
export function parseLocation(s: string): { lat: number; lng: number } | null {
  const one = s.trim();
  const m = one.match(/@(-?\d+\.\d+),(-?\d+\.\d+)/) || one.match(/[?&](?:q|query|ll)=(-?\d+\.\d+)(?:,|%2C)(-?\d+\.\d+)/) || one.match(/^(-?\d{1,2}\.\d+)\s*[,،]\s*(-?\d{1,3}\.\d+)$/);
  return m ? { lat: Number(m[1]), lng: Number(m[2]) } : null;
}

export type Booking = {
  id: string; conversationId: string; listingId: string; marketerId: string | null;
  mode: "WITH_MARKETER" | "SELF_VISIT"; startsAt: string; endsAt: string;
  status: "PENDING_APPROVAL" | "CONFIRMED" | "REJECTED" | "CANCELLED" | "DONE" | "NO_SHOW";
  accessMethod: string | null; accessCode: string | null; customerName: string | null; note: string | null;
  rating?: number | null; ratingNote?: string | null; confirmation: string | null; listingTitle: string; listingDistrict: string; customerWaId: string; marketerName: string | null;
  /** Their answer to the reminder. */
  comingAt?: string | null; changeAskedAt?: string | null;
};

export type BookingSettings = {
  days: number[]; startTime: string; endTime: string; slotMinutes: number; bufferMinutes: number; minLeadMinutes: number;
  reminderMinutes: number; selfVisitEnabled: boolean; selfVisitRequiresApproval: boolean; selfStartTime: string;
  selfEndTime: string; selfVacantOnly: boolean; selfQualifiedOnly: boolean; codeWindowMinutes: number;
  followUpEnabled: boolean; templateRep: string; templateSelf: string;
};

export const DAY_NAMES = [t("الأحد"), t("الاثنين"), t("الثلاثاء"), t("الأربعاء"), t("الخميس"), t("الجمعة"), t("السبت")];
export const ACCESS_LABELS: Record<string, string> = { LOCK: t("رمز قفل ذكي"), GUARD: t("الحارس أو المالك في الموقع"), KEY: t("استلام المفتاح") };

export function riyadhDay(iso: string): string {
  return new Date(iso).toLocaleDateString(locale(), { weekday: "long", day: "numeric", month: "numeric", timeZone: "Asia/Riyadh" });
}
export function riyadhTime(iso: string): string {
  return new Date(iso).toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit", timeZone: "Asia/Riyadh" });
}

export type Lead = {
  customerName?: string | null; purpose?: string | null; propertyType?: string | null; districts?: string | null;
  budgetMin?: number | null; budgetMax?: number | null; payment?: string | null; timeline?: string | null; notes?: string | null;
  temperature?: "HOT" | "WARM" | "COLD";
};
export type Handoff = {
  id: string; conversationId: string; reason: string; summary: string; status: "OPEN" | "CLAIMED" | "CLOSED";
  createdAt: string; marketer: string | null; customer: string;
};
export type ConversationDetails = {
  waId: string; agentActive: boolean; lead: Lead;
  bookings: { id: string; mode: string; startsAt: string; status: string; listing: string }[];
  handoffs: Handoff[];
};
export type Stats = {
  inquiriesToday: number; inquiriesWeek: number; qualifiedWeek: number; bookingsToday: number; bookedWeek: number;
  openHandoffs: number; afterHoursWeek: number; medianReplyMs: number | null;
};
export type InsightCounts = { inquiries: number; serious: number; bookings: number; handoffs: number };
export type Demand = { name: string; requests: number; listings: number };
export type Insights = {
  days: 7 | 30 | 90; from: string; series: (InsightCounts & { date: string })[]; totals: InsightCounts; previous: InsightCounts;
  medianReplyMs: number | null; hours: { byHour: number[]; afterHours: number; messages: number };
  leads: number; temperature: Record<"HOT" | "WARM" | "COLD", number>; purpose: Record<"SALE" | "RENT", number>;
  topDistricts: Demand[]; topTypes: Demand[];
};
/** One page with everything the office has on the market. */
export type OfficePageInfo = { slug: string; url: string; views: number; clicks: number; listings: number };
/** A link for one ad, and what became of whoever came through it. */
export type AdSource = { id: string; name: string; opens: "WHATSAPP" | "PAGE"; url: string; cost: number | null; clicks: number; createdAt: string; funnel: Funnel };
export type WantedItem = Analytics["gaps"][number];
export type Wanted = { days: number; customers: number; wanted: WantedItem[]; office: string; falLicense: string; whatsapp: string | null };
export type SharedListing = {
  listingId: string; officeId: string; sharePercent: number; title: string; district: string; propertyType: string; purpose: "SALE" | "RENT"; price: number;
  priceType: PriceType | null; areaSqm: number | null; rooms: number | null; onMarket: boolean;
};
export type PartnerRequest = {
  id: string; incoming: boolean; office: string; falLicense: string; whatsapp: string | null; url: string | null; listingId: string | null; title: string; district: string;
  sharePercent: number; customers: number; note: string | null; status: "PENDING" | "ACCEPTED" | "REJECTED" | "CLOSED"; createdAt: string;
};
export type PartnerPage = { mine: SharedListing[]; offered: { listing: SharedListing; office: string; customers: number }[]; requests: PartnerRequest[] };
export type CustomerImportPreview = {
  headers: string[]; fields: { field: string; label: string; required: boolean; column: number | null }[]; total: number; ready: number; matchable: number; invalid: number;
  rows: { row: number; name: string | null; phone: string | null; need: string; problem: string | null }[];
};
export type CustomerImportDone = { added: number; known: number; skipped: number; listings: number };
/** How ready a customer is, wherever it is shown. */
export const TEMP_LABELS: Record<string, [string, Tone]> = { HOT: [t("جاد"), "ok"], WARM: [t("مهتم"), "plain"], COLD: [t("يستكشف"), "idle"] };
export const PURPOSE_LABELS: Record<string, string> = { SALE: t("شراء"), BUY: t("شراء"), RENT: t("إيجار") };

export type Plan = {
  id: "STARTER" | "BASIC" | "GROWTH"; name: string; monthlySar: number; annualSar: number; includedConversations: number;
  marketers: number; whatsappNumbers: number; overageSar: number | null;
  /** Price after the office's promo code when it applies to this plan and cycle. */
  discountedMonthlySar: string | null; discountedAnnualSar: string | null;
};
export type BillingPromo = {
  code: string; kind: "PERCENT" | "FIXED" | "TRIAL_DAYS"; summary: string; percentOff: number | null; amountOffSar: string | null;
  durationPeriods: number | null; periodsUsed: number; remainingPeriods: number | null; usedUp: boolean;
  /** The code belongs to one of Hidaa's marketers, who sees the office's business details while it is used. */
  fromMarketer?: boolean;
};
export type Billing = {
  status: "TRIAL" | "ACTIVE" | "PAST_DUE" | "EXPIRED" | "CANCELLED"; plan: Plan["id"]; cycle: "MONTHLY" | "ANNUAL";
  trialEndsAt: string; trialDaysLeft: number; paidUntil: string | null; serving: boolean; vatPercent: number;
  provider: string; mockPayments: boolean; plans: Plan[]; suspended: boolean; promo: BillingPromo | null; applied?: string;
  /** TEST: internal (Hidaa team) office paying with Moyasar test cards; INTERNAL_UNCONFIRMED: company email not confirmed yet. */
  paymentMode?: "LIVE" | "TEST" | "INTERNAL_UNCONFIRMED";
};
export type Invoice = {
  id: string; number: string; kind: "SUBSCRIPTION" | "OVERAGE" | "SETUP" | "COMP"; plan: string | null; cycle: string | null;
  description: string; subtotalHalalas: number; vatHalalas: number; totalHalalas: number; status: "DUE" | "PAID" | "VOID" | "REFUNDED";
  payUrl: string | null; createdAt: string; paidAt: string | null; discountHalalas: number; promoCode: string | null;
  refundedHalalas: number; refundedAt: string | null; periodStart?: string | null; periodEnd?: string | null;
  /** The provider's reason for the last declined attempt on the payment page. */
  lastFailureReason: string | null; lastFailureAt: string | null;
};
export type OfficeSettings = {
  name: string; falLicense: string; falStatus: "PENDING_REVIEW" | "VERIFIED" | "REJECTED"; falNote: string | null;
  ownerPhone: string | null; reportEnabled: boolean; reportHour: number;
};
export type Onboarding = {
  steps: { key: string; label: string; href: string; done: boolean }[]; done: number; total: number;
  subscription: Billing["status"]; trialDaysLeft: number; serving: boolean; falStatus: OfficeSettings["falStatus"];
};
export type DailyReportRow = { date: string; body: string; sentTo: string | null; sentAt: string | null; error: string | null };
export const sar = (halalas: number) => (halalas / 100).toLocaleString("en-US", { minimumFractionDigits: halalas % 100 ? 2 : 0, maximumFractionDigits: 2 });
export const SUB_LABELS: Record<Billing["status"], [string, Tone]> = {
  TRIAL: [t("تجربة مجانية"), "plain"], ACTIVE: [t("فعال"), "ok"], PAST_DUE: [t("بانتظار التجديد"), "warn"],
  EXPIRED: [t("متوقف"), "bad"], CANCELLED: [t("ملغى"), "idle"],
};
