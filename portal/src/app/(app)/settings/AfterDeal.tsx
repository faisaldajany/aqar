"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, type AfterDealState } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../session";
import { t } from "@/lib/i18n";

/** Thanks and a review, some days after a deal. It works once the office gives its Google link. */
export function AfterDeal() {
  const has = useHas("AFTER_DEAL"), { busy, note, error, act } = useAct();
  const [d, setD] = useState<AfterDealState | null>(null);
  useEffect(() => { api<AfterDealState>("/after-deal").then(setD).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="AFTER_DEAL" />;
  if (!d) return null;
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const url = String(new FormData(e.currentTarget).get("url")).trim();
    void act(async () => { setD(await api<AfterDealState>("/after-deal", { method: "PUT", json: { url } })); return t("انحفظ. توصل العميل بعد 3 أيام من الصفقة"); });
  }
  return (
    <form key={d.url ?? "off"} className="card" onSubmit={save} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>{t("بعد الصفقة")}</h2>
      <label className="f">{t("رابط تقييم مكتبك على Google")}<input name="url" type="url" dir="ltr" required defaultValue={d.url ?? ""} /></label>
      {d.sent > 0 && <p className="small" role="status">{t`وصلت ${d.sent} من عملائك`}</p>}
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
      <div className="row">
        <button className="btn primary" disabled={busy}>{t("حفظ")}</button>
        {d.url && <button type="button" className="btn" disabled={busy} onClick={() => void act(async () => { setD(await api<AfterDealState>("/after-deal", { method: "DELETE" })); })}>{t("أوقفها")}</button>}
      </div>
    </form>
  );
}
