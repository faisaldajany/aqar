"use client";

import { useRef, useState } from "react";
import { translate, type Lang } from "@/lib/i18n";
import s from "./page.module.css";

/** The photos in one row you swipe; the small ones under it jump to theirs. */
export function Gallery({ photos, alt, lang }: { photos: string[]; alt: string; lang: Lang }) {
  const t = translate(lang);
  const track = useRef<HTMLDivElement>(null);
  const [at, setAt] = useState(0);
  if (photos.length === 0) return null;

  function onScroll() {
    const row = track.current;
    if (row) setAt(Math.min(photos.length - 1, Math.round(Math.abs(row.scrollLeft) / row.clientWidth)));
  }
  function go(i: number) {
    track.current?.children[i]?.scrollIntoView({ block: "nearest", inline: "start", behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
  }

  return (
    <div className={s.gallery}>
      <div className={s.track} ref={track} onScroll={onScroll} tabIndex={0} role="group" aria-label={t("صور العقار")}>
        {/* eslint-disable-next-line @next/next/no-img-element */}
        {photos.map((p, i) => <img key={p} src={p} alt={t`${alt}، صورة ${i + 1}`} loading={i === 0 ? "eager" : "lazy"} referrerPolicy="no-referrer" />)}
      </div>
      {photos.length > 1 && (
        <div className={s.thumbs}>
          {photos.map((p, i) => (
            <button key={p} type="button" aria-label={t`صورة ${i + 1}`} aria-current={i === at} onClick={() => go(i)}>
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={p} alt="" loading="lazy" referrerPolicy="no-referrer" />
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
