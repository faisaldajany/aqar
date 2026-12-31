"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, latinDigits, type InstallmentTerms } from "@/lib/api";
import { useHas } from "../session";
import { t, said } from "@/lib/i18n";

const num = (f: FormData, k: string) => Number(latinDigits(String(f.get(k) ?? "")).replace(/[^\d.]/g, ""));

/** The numbers the agent's estimate of an instalment is based on. The office writes its own: there is no default. */
export function Installments() {
  const has = useHas("INSTALLMENTS");
  const [d, setD] = useState<InstallmentTerms | null>(null);
  const [error, setError] = useState("");
  useEffect(() => { api<InstallmentTerms>("/installments").then(setD).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="INSTALLMENTS" />;
  if (!d) return null;

  async function run(init: RequestInit & { json?: unknown }) {
    setError("");
    try {
      setD(await api<InstallmentTerms>("/installments", init));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    }
  }
  function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    void run({ method: "PUT", json: { rate: num(f, "rate"), years: Math.round(num(f, "years")), down: Math.round(num(f, "down")) } });
  }
  return (
    <form key={d.terms ? "on" : "off"} className="card" onSubmit={save} style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <h2>{t("القسط التقريبي")}</h2>
      <div className="grid3">
        <label className="f">{t("نسبة الربح السنوية %")}<input name="rate" type="text" inputMode="decimal" required defaultValue={d.terms?.rate ?? ""} /></label>
        <label className="f">{t("المدة بالسنين")}<input name="years" type="text" inputMode="numeric" required defaultValue={d.terms?.years ?? ""} /></label>
        <label className="f">{t("الدفعة الأولى %")}<input name="down" type="text" inputMode="numeric" required defaultValue={d.terms?.down ?? ""} /></label>
      </div>
      {d.example && <p className="small" role="status">{said(d.example)}</p>}
      {error && <p className="err" role="alert">{error}</p>}
      <div className="row">
        <button className="btn primary">{t("حفظ")}</button>
        {d.terms && <button type="button" className="btn" onClick={() => void run({ method: "DELETE" })}>{t("أوقف التقدير")}</button>}
      </div>
    </form>
  );
}
