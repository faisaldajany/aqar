"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { priceText } from "@/lib/price";
import type { Item } from "./data";
import s from "./page.module.css";

const PURPOSES = [["", "الكل"], ["SALE", "للبيع"], ["RENT", "للإيجار"]] as const;
/** Spelling variants people type for the same word. */
const plain = (x: string) => x.toLowerCase().replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/ى/g, "ي").trim();

export function Listings({ all, ad }: { all: Item[]; ad: string }) {
  const [q, setQ] = useState(""), [purpose, setPurpose] = useState("");
  const shown = useMemo(() => {
    const words = plain(q).split(/\s+/).filter(Boolean);
    return all.filter((l) => (!purpose || l.purpose === purpose) && words.every((w) => plain(`${l.title} ${l.district} ${l.propertyType}`).includes(w)));
  }, [all, q, purpose]);
  if (all.length === 0) return <p className={s.none}>ما فيه عقارات معروضة الحين، راسل المكتب وقل له وش تدور</p>;
  return (
    <>
      <div className={s.find}>
        <input type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="الحي أو نوع العقار" aria-label="ابحث في العقارات" />
        <div role="group" aria-label="بيع أو إيجار">{PURPOSES.map(([k, t]) => <button key={k} type="button" aria-pressed={purpose === k} onClick={() => setPurpose(k)}>{t}</button>)}</div>
      </div>
      <p className={s.count} role="status">{`${shown.length} عقار`}</p>
      {shown.length === 0 ? <p className={s.none}>ما فيه عقار بهذا الوصف، راسل المكتب وقل له وش تدور</p> : (
        <ul className={s.grid}>
          {shown.map((l, i) => (
            <li key={`${l.code}${i}`}>
              <Link href={`/p/${l.code}${ad}`} prefetch={false}>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                {l.photo ? <img src={l.photo} alt="" loading={i < 3 ? "eager" : "lazy"} /> : <span className={s.bare}>{l.propertyType}</span>}
                <b className={s.price}>{priceText(l)}</b>
                <span className={s.title}>{l.title}</span>
                <span className={s.facts}>{[`${l.purpose === "SALE" ? "للبيع" : "للإيجار"} في ${l.district}`, l.areaSqm ? `${Number(l.areaSqm).toLocaleString("en-US")} م²` : null, l.rooms ? `${l.rooms} غرف` : null].filter(Boolean).join("، ")}</span>
                <span className={s.license}>ترخيص الإعلان <bdi>{l.adLicense}</bdi></span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}
