"use client";

import { useEffect, useState, type ReactNode } from "react";

/** A button for what cannot be taken back: the first press asks, the second does it. It goes back by itself after a few seconds. */
export function Sure({ ask, onSure, children }: { ask: string; onSure: () => Promise<unknown>; children: ReactNode }) {
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!asking) return;
    const t = setTimeout(() => setAsking(false), 5000);
    return () => clearTimeout(t);
  }, [asking]);

  async function press() {
    if (!asking) return setAsking(true);
    setBusy(true);
    try {
      await onSure();
    } finally {
      setBusy(false);
      setAsking(false);
    }
  }

  return <button type="button" className={asking ? "btn danger" : "btn"} disabled={busy} onClick={() => void press()}>{asking ? ask : children}</button>;
}
