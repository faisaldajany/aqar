"use client";

import { Children, useState, type ElementType, type ReactNode } from "react";
import { useLimit, type Density } from "@/lib/density";
import { t } from "@/lib/i18n";

/** The first few of a list and how many are left; each press shows twice as many again. How few: lib/density.ts. */
export function useFew(all: ReactNode, kind: Density): { shown: ReactNode[]; more: ReactNode } {
  const limit = useLimit(kind), [presses, setPresses] = useState(0);
  const items = Children.toArray(all), left = items.length - limit * (1 + 2 * presses);
  // One left over takes no more room than the button would.
  if (left <= (limit > 1 ? 1 : 0)) return { shown: items, more: null };
  return {
    shown: items.slice(0, items.length - left),
    more: <button type="button" className="btn more" onClick={() => setPresses((n) => n + 1)}>{left <= limit * 2 ? t`عرض الباقي (${left})` : t`عرض ${limit * 2} من الباقي (${left})`}</button>,
  };
}

/** A list that starts short. {@code as} is the element that holds the items. */
export function Few({ kind, as: Tag = "div", className, children, ...rest }: { kind: Density; as?: ElementType; className?: string; children: ReactNode } & Record<`aria-${string}`, unknown>) {
  const { shown, more } = useFew(children, kind);
  return <><Tag className={className} {...rest}>{shown}</Tag>{more}</>;
}
