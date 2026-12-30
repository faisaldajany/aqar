"use client";

import { useEffect, useState } from "react";
import { priceText } from "@/lib/price";
import type { FamilyItem } from "./data";
import s from "./page.module.css";

const KEY = "hidaa-family";
type Me = { id: string; name: string; said: Record<string, boolean> };
const remembered = (): Me => {
  try {
    const x = JSON.parse(localStorage.getItem(KEY) ?? "") as Me;
    if (x.id && x.said) return x;
  } catch { /* first visit, or the browser keeps nothing: asked for the name again next time */ }
  return { id: crypto.randomUUID?.() ?? `${Date.now()}-${Math.random().toString(36).slice(2)}`, name: "", said: {} };
};

/** Each property with its two answers. The name is asked once, with the first of them. */
export function Votes({ code, first }: { code: string; first: FamilyItem[] }) {
  const [items, setItems] = useState(first);
  const [me, setMe] = useState<Me | null>(null);
  const [asking, setAsking] = useState<{ id: string; liked: boolean } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { setMe(remembered()); }, []);

  async function say(listingId: string, liked: boolean, name: string) {
    if (!me) return;
    if (!name.trim()) return setAsking({ id: listingId, liked });
    const now = { ...me, name: name.trim(), said: { ...me.said, [listingId]: liked } };
    setBusy(true);
    setError("");
    try {
      if (code !== "demo") {
        const res = await fetch(`/api/public/l/${code}/votes`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ listingId, voterId: now.id, name: now.name, liked }) });
        const body = await res.json().catch(() => null);
        if (!res.ok) throw new Error(body?.message ?? "ما وصل رأيك، جرب مرة ثانية");
        setItems(body.items);
      }
      setMe(now);
      setAsking(null);
      try { localStorage.setItem(KEY, JSON.stringify(now)); } catch { /* not kept */ }
    } catch (e) {
      setError(e instanceof Error ? e.message : "ما وصل رأيك، جرب مرة ثانية");
    } finally {
      setBusy(false);
    }
  }

  return (
    <ul className={s.items}>
      {items.map((x) => {
        const mine = me?.said[x.id];
        return (
          <li key={x.id}>
            {/* eslint-disable-next-line @next/next/no-img-element */}
            {x.photo ? <a href={x.path}><img src={x.photo} alt={x.title} loading="lazy" /></a> : <div className={s.nophoto} />}
            <div className={s.about}>
              <h2><a href={x.path}>{x.title}</a></h2>
              <p>{[x.district, x.rooms ? `${x.rooms} غرف` : null, x.areaSqm ? `${Number(x.areaSqm).toLocaleString("en-US")} م²` : null].filter(Boolean).join("، ")}</p>
              <p className={s.price}>{priceText(x)}</p>
              {asking?.id === x.id ? (
                <form className={s.name} onSubmit={(e) => { e.preventDefault(); void say(x.id, asking.liked, String(new FormData(e.currentTarget).get("name"))); }}>
                  <label>اسمك<input name="name" type="text" required maxLength={30} autoFocus /></label>
                  <button disabled={busy}>تم</button>
                </form>
              ) : (
                <div className={s.votes}>
                  <button type="button" aria-pressed={mine === true} disabled={busy || !me} onClick={() => void say(x.id, true, me?.name ?? "")}>عجبني</button>
                  <button type="button" aria-pressed={mine === false} disabled={busy || !me} onClick={() => void say(x.id, false, me?.name ?? "")}>ما عجبني</button>
                </div>
              )}
              {x.liked && <p className={s.said}>{`عجب ${x.liked}`}</p>}
              {x.disliked && <p className={s.said}>{`ما عجب ${x.disliked}`}</p>}
              <p className={s.licence}>ترخيص الإعلان <bdi>{x.adLicense}</bdi></p>
            </div>
          </li>
        );
      })}
      {error && <li className={s.err} role="alert">{error}</li>}
    </ul>
  );
}
