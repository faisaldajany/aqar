import type { Alert } from "./api";

/** Where each kind of alert is dealt with: the button's words and its page. A new kind needs a line here only. */
const PLACES: Record<string, { label: string; href: (subject: string) => string; needsSubject?: boolean }> = {
  LICENSE_EXPIRING: { label: "العقارات", href: () => "/listings?tab=issues" },
  LICENSE_EXPIRED: { label: "العقارات", href: () => "/listings?tab=issues" },
  SELF_VISIT_REQUEST: { label: "راجع الطلب", href: () => "/bookings" },
  HANDOFF_WAITING: { label: "التحويلات", href: () => "/handoffs" },
  HANDOFF_UNANSWERED: { label: "التحويلات", href: () => "/handoffs" },
  HANDOFF_MOVED: { label: "التحويلات", href: () => "/handoffs" },
  VOICE_NOTE: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  OWNER_REPLY: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  RENEWAL_REPLY: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  LOW_RATING: { label: "المحادثة", href: (id) => `/inbox?c=${id}`, needsSubject: true },
  BID: { label: "السومات", href: () => "/listings" },
  PROPERTY_OFFER: { label: "عروض الملاك", href: () => "/offers" },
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
