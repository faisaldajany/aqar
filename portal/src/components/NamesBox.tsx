"use client";

import { useState, type FormEvent } from "react";
import { LANGUAGES } from "@/lang";
import { t, type Lang } from "@/lib/i18n";
import { correctName, nameIn } from "@/lib/names";
import { useAct } from "@/lib/useAct";

/** The property's name, district and description in another language, as customers see them there, for the office to correct. */
export function NamesBox({ lang, texts, onSaved }: { lang: Lang; texts: { label: string; source: string; long?: boolean }[]; onSaved: () => void }) {
  const { busy, note, error, act } = useAct();
  const [saved, setSaved] = useState(0);
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void act(async () => {
      for (const [i, x] of texts.entries()) {
        const words = String(f.get(`w${i}`) ?? "").trim();
        if (words && words !== nameIn(lang, x.source)) await correctName(lang, x.source, words);
      }
      setSaved((n) => n + 1);
      onSaved();
      return t("انحفظ");
    });
  }
  return (
    <form key={`${lang}${saved}`} className="card wide stacked" aria-labelledby="nm-h" onSubmit={save}>
      <h2 id="nm-h">{t`العقار بلغة ${LANGUAGES[lang].name}`}</h2>
      <div className="grid2">
        {texts.map((x, i) => {
          const field = { name: `w${i}`, lang, dir: LANGUAGES[lang].dir, defaultValue: nameIn(lang, x.source), required: true, maxLength: x.long ? 2000 : 160 };
          return <label key={x.source} className="f" style={x.long ? { gridColumn: "1 / -1" } : undefined}>{x.label}{x.long ? <textarea rows={3} {...field} /> : <input type="text" {...field} />}</label>;
        })}
      </div>
      <div className="row"><button className="btn primary" disabled={busy}>{t("حفظ")}</button>{note && <span className="small ok" role="status">{note}</span>}</div>
      {error && <p className="err" role="alert">{error}</p>}
    </form>
  );
}
