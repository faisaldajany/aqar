"use client";

import { useState } from "react";
import type { SiteLang } from "@/lib/i18n";
import { PICTURES, TYPES, type PropertyType } from "@/lib/property-pictures";
import { COPY } from "./copy";
import s from "./home.module.css";

/** A customer's chat with the office, for the type of property the visitor picks. */
export function PropertyChat({ lang }: { lang: SiteLang }) {
  const c = COPY[lang].chat;
  const [type, setType] = useState<PropertyType>("فيلا");
  const x = c.types[type], photo = PICTURES[type];
  return (
    <div className={`${s.wrap} ${s.g}`}>
      <div>
        <h2>{c.title}</h2>
        <ul className={s.steps}>{c.steps.map((step) => <li key={step}><b>{step}</b></li>)}</ul>
      </div>
      <div>
        <div className={s.types} role="group" aria-label={c.pick}>
          {TYPES.map((t) => <button key={t} type="button" aria-pressed={t === type} onClick={() => setType(t)}>{c.types[t].name}</button>)}
        </div>
        <div className={s.ph}>
          <header><b>{c.office}</b><span>{c.by}</span></header>
          <div className={s.wa} aria-live="polite">
            <p className={s.i}>{x.ask}</p>
            <p className={`${s.o} ${s.pic}`}><img key={type} className={s.swap} src={photo.src} width={photo.width} height={photo.height} alt={x.name} /><span>{x.what}<br />{x.price}</span></p>
            <p className={s.o}>{c.rest[0]}</p><p className={s.i}>{c.rest[1]}</p><p className={s.o}>{c.rest[2]}</p>
          </div>
        </div>
      </div>
    </div>
  );
}
