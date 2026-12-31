"use client";

import { useEffect, useState } from "react";
import { api, type Recap } from "@/lib/api";
import { Few } from "./Few";
import { t } from "@/lib/i18n";

const ROWS: [keyof Recap, string][] = [
  ["answered", t("عميل رد عليه")], ["afterHours", t("منهم بين 10 الليل و8 الصباح")], ["viewings", t("معاينة حجزها")], ["voiceNotes", t("رسالة صوتية رد عليها")],
  ["reachedOut", t("رسالة لعملاء سابقين")], ["cameBack", t("منهم رجعوا لك")], ["missedCalls", t("مكالمة فائتة رد عليها")], ["offers", t("مالك عرض عقاره")],
];

/** What Hidaa did in the last days. Only what happened; nothing at all when nothing did. */
export function RecapCard({ days, title }: { days: 7 | 14; title: string }) {
  const [r, setR] = useState<Recap | null>(null);
  useEffect(() => { api<{ recap: Recap }>(`/recap?days=${days}`).then((x) => setR(x.recap)).catch(() => undefined); }, [days]);
  const rows = r ? ROWS.filter(([k]) => r[k] > 0) : [];
  if (!r || rows.length === 0) return null;
  return (
    <section className="card" aria-labelledby="recap-h">
      <h2 id="recap-h">{title}</h2>
      <Few kind="tiles" as="dl" className="recap">{rows.map(([k, label]) => <div key={k}><dt>{label}</dt><dd>{r[k].toLocaleString("en-US")}</dd></div>)}</Few>
    </section>
  );
}
