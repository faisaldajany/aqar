"use client";

import { useState } from "react";
import { api, ApiError, type ImportCommitted, type ImportPreview } from "@/lib/api";
import { Status, type Tone } from "@/components/Status";
import { Table } from "@/components/Table";
import { t, tx, said } from "@/lib/i18n";

const STATUS: Record<string, [string, Tone]> = {
  READY: [t("جاهز"), "ok"],
  WARNING: [t("يحفظ مع ملاحظة"), "warn"],
  INVALID: [t("لن يستورد"), "bad"],
};

/** Upload → check the column mapping and preview → import. Re-importing updates listings by ad license. */
export default function ImportWizard({ onDone }: { onDone: () => void }) {
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [mapping, setMapping] = useState<Record<string, number | null>>({});
  const [result, setResult] = useState<ImportCommitted | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function upload(file: File) {
    setBusy(true);
    setError("");
    const form = new FormData();
    form.append("file", file);
    try {
      const p = await api<ImportPreview>("/imports", { method: "POST", body: form });
      setPreview(p);
      setMapping(Object.fromEntries(p.fields.map((f) => [f.field, f.column])));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر قراءة الملف"));
    } finally {
      setBusy(false);
    }
  }

  async function remap(field: string, column: number | null) {
    if (!preview) return;
    const next = { ...mapping, [field]: column };
    setMapping(next);
    try {
      setPreview(await api<ImportPreview>(`/imports/${preview.batchId}/preview`, { method: "POST", json: { mapping: next } }));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر تحديث المعاينة"));
    }
  }

  async function commit() {
    if (!preview) return;
    setBusy(true);
    setError("");
    try {
      setResult(await api<ImportCommitted>(`/imports/${preview.batchId}/commit`, { method: "POST", json: { mapping } }));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الاستيراد"));
    } finally {
      setBusy(false);
    }
  }

  if (result) {
    return (
      <div className="card" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        <h2>{t("تم الاستيراد")}</h2>
        <p>{tx("أضيف {0} عقارا، وحدث {1}، ولم يستورد {2}.", <b>{result.created}</b>, <b>{result.updated}</b>, <b>{result.skipped}</b>)}</p>
        {result.skippedRows.length > 0 && (
          <ul className="small">{result.skippedRows.map((r) => <li key={r.row}>{t`صف ${r.row}: ${r.errors.map((x) => said(x)).join(t("، "))}`}</li>)}</ul>
        )}
        <div><button className="btn primary" onClick={onDone}>{t("إلى العقارات")}</button></div>
      </div>
    );
  }

  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", gap: 14 }}>
      <h2>{t("استيراد من ملف Excel أو CSV")}</h2>
      {!preview ? (
        <>
          <input type="file" accept=".xlsx,.xls,.csv" disabled={busy} onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} aria-label={t("اختر الملف")} />
        </>
      ) : (
        <>
          <div className="row" style={{ justifyContent: "space-between" }}>
            <b>{t`${preview.fileName} · ${preview.total} صفا`}</b>
            <span className="row small">
              <Status tone="ok">{t`جاهز ${preview.ready}`}</Status>
              <Status tone="warn">{t`ملاحظات ${preview.withWarnings}`}</Status>
              <Status tone="bad">{t`مرفوض ${preview.invalid}`}</Status>
            </span>
          </div>
          <div className="grid3">
            {preview.fields.map((f) => (
              <label key={f.field} className="f" htmlFor={`map-${f.field}`}>{said(f.label)}{f.required ? " *" : ""}
                <select id={`map-${f.field}`} value={mapping[f.field] ?? ""} onChange={(e) => remap(f.field, e.target.value === "" ? null : Number(e.target.value))}>
                  <option value="">{t("— غير موجود —")}</option>
                  {preview.headers.map((h, i) => <option key={i} value={i}>{h || t`عمود ${i + 1}`}</option>)}
                </select>
              </label>
            ))}
          </div>
          <Table head={[t("الصف"), t("العقار"), t("السعر"), t("الترخيص"), t("الانتهاء"), t("الحالة")]}>
                {preview.rows.map((r) => (
                  <tr key={r.row}>
                    <td>{r.row}</td>
                    <td>{r.title}<div className="small muted">{r.district}</div></td>
                    <td>{r.price}</td>
                    <td className="mono">{r.license}</td>
                    <td>{r.expiry}</td>
                    <td><Status tone={STATUS[r.status][1]}>{STATUS[r.status][0]}</Status>
                      {[...r.errors, ...r.warnings].length > 0 && <div className="small muted">{[...r.errors, ...r.warnings].map((x) => said(x)).join(t("، "))}</div>}</td>
                  </tr>
                ))}
              </Table>
          {preview.total > preview.rows.length && <p className="small muted">{t`تعرض أول ${preview.rows.length} صفا`}</p>}
          <div className="row">
            <button className="btn primary" disabled={busy || preview.ready + preview.withWarnings === 0} onClick={commit}>{t`استورد ${preview.ready + preview.withWarnings} عقارا`}</button>
            <button className="btn" onClick={() => { void api(`/imports/${preview.batchId}/discard`, { method: "POST" }); setPreview(null); }}>{t("ملف آخر")}</button>
          </div>
        </>
      )}
      {error && <p className="err" role="alert">{error}</p>}
      <div><button className="btn" onClick={onDone}>{t("رجوع")}</button></div>
    </div>
  );
}
