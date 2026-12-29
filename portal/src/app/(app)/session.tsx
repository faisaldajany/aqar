"use client";

import { createContext, useContext } from "react";
import type { Feature, Me } from "@/lib/api";

export const SessionContext = createContext<{ me: Me; refresh: () => Promise<void> } | null>(null);

/** False for a marketer's own login, which has only their customers and no office settings. */
export function useOwner(): boolean {
  return useSession().me.user.role !== "MARKETER";
}

/** Whether the office's plan (or its trial) has this. */
export function useHas(f: Feature): boolean {
  return useSession().me.plan.features.includes(f);
}

export function useSession() {
  const s = useContext(SessionContext);
  if (!s) throw new Error("useSession outside the app shell");
  return s;
}
