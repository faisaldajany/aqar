"use client";

import { useSyncExternalStore } from "react";

/**
 * How much one card may show before the rest waits behind a press. The only place to change it.
 *   glance  a card that is one of several on its page (alerts, today's viewings, a day's bookings)
 *   list    what a page is about (properties, customers, handoffs)
 *   aside   what hangs under a value in a table (the bids on a property)
 *   tiles   numbers side by side
 * A table row on a card shows its name and three facts: see "facts" in globals.css, which must match FACTS.
 */
const LIMITS = {
  glance: { phone: 3, wide: 4 },
  list: { phone: 5, wide: 8 },
  aside: { phone: 1, wide: 1 },
  tiles: { phone: 4, wide: 8 },
};
export type Density = keyof typeof LIMITS;
export const FACTS = 3;

const PHONE = "(max-width: 600px)";
const subscribe = (changed: () => void) => {
  const m = matchMedia(PHONE);
  m.addEventListener("change", changed);
  return () => m.removeEventListener("change", changed);
};

/** How many of this kind fit on the reader's screen now. */
export function useLimit(kind: Density): number {
  const phone = useSyncExternalStore(subscribe, () => matchMedia(PHONE).matches, () => false);
  return LIMITS[kind][phone ? "phone" : "wide"];
}
