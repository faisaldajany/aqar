import type { Alert } from "./api";

/** Where each kind of alert is dealt with: the button's words and its page. A new kind needs a line here only. */
const PLACES: Record<string, { label: string; href: (subject: string) => string; needsSubject?: boolean }> = {
  LICENSE_EXPIRING: { label: "العقارات", href: () => "/listings?tab=issues" },
  LICENSE_EXPIRED: { label: "العقارات", href: () => "/listings?tab=issues" },
  SELF_VISIT_REQUEST: { label: "المواعيد", href: () => "/bookings" },
  HANDOFF_WAITING: { label: "التحويلات", href: () => "/handoffs" },
  HANDOFF_UNANSWERED: { label: "التحويلات", href: () => "/handoffs" },
  HANDOFF_MOVED: { label: "التحويلات", href: () => "/handoffs" },
  VOICE_NOTE: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  OWNER_REPLY: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  RENEWAL_REPLY: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  LOW_RATING: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  BID: { label: "السومات", href: () => "/listings" },
  OWNER_BID: { label: "السومات", href: () => "/listings" },
  BID_NOT_TOLD: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  PRICE_HIGH: { label: "العقارات", href: () => "/listings" },
  DEPOSIT_LATE: { label: "العربون", href: () => "/commissions" },
  TENANT_LEAVING: { label: "جهز الإعلان", href: (id) => `/listings?rental=${id}`, needsSubject: true },
  PROPERTY_OFFER: { label: "عروض الملاك", href: () => "/offers" },
  VIEWING_CANCELLED: { label: "المواعيد", href: () => "/bookings" },
  CANCEL_NOT_SENT: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  MARKETER_LEFT_VIEWINGS: { label: "المواعيد", href: () => "/bookings" },
  MARKETER_LEFT_CUSTOMERS: { label: "التحويلات", href: () => "/handoffs" },
  REPLY_FAILED: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  REPLY_CAP: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  AGENT_STOPPED: { label: "الاشتراك", href: () => "/billing" },
  PRICE_DROP_SENT: { label: "العقارات", href: () => "/listings" },
  FAL_REJECTED: { label: "الإعدادات", href: () => "/settings" },
  VIEWING_CHANGE: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  MARKETER_CHANGE: { label: "العقارات", href: () => "/listings" },
  PARTNER: { label: "التعاون", href: () => "/partners" },
  RENEWAL_SENT: { label: "عقود الإيجار", href: () => "/rentals" },
  NEW_LISTING_SENT: { label: "من وصله", href: (id) => `/listings/${id}/matches`, needsSubject: true },
  BOOKING: { label: "المواعيد", href: () => "/bookings" },
  REMINDER_NOT_SENT: { label: "المواعيد", href: () => "/bookings" },
  CONFIRMATION_NOT_SENT: { label: "المواعيد", href: () => "/bookings" },
  INVOICE_DUE: { label: "الاشتراك", href: () => "/billing" },
  TRIAL_ENDING: { label: "الاشتراك", href: () => "/billing" },
  TRIAL_ENDED: { label: "الاشتراك", href: () => "/billing" },
  RENEWAL_DUE: { label: "الاشتراك", href: () => "/billing" },
  RENEWAL_SOON: { label: "الاشتراك", href: () => "/billing" },
  SUBSCRIPTION_EXPIRED: { label: "الاشتراك", href: () => "/billing" },
  PLAN_LIMIT: { label: "الاشتراك", href: () => "/billing" },
  USAGE: { label: "الاشتراك", href: () => "/billing" },
  REFUND: { label: "الفواتير", href: () => "/billing" },
};

export function alertPlace(a: Alert): { label: string; href: string } | null {
  const place = PLACES[a.kind];
  return !place || (place.needsSubject && !a.subjectId) ? null : { label: place.label, href: place.href(a.subjectId ?? "") };
}
