"use client";

import Link from "next/link";
import { useState } from "react";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, customersAr, type CustomerImportDone, type CustomerImportPreview } from "@/lib/api";
import { useHas } from "../../session";
import { t, said } from "@/lib/i18n";

/** The customers an office had before Hidaa: file, columns, add. Only those who agreed are ever written to. */
export default function ImportCustomers() {
  const has = useHas("OLD_CUSTOMERS");
  const [file, setFile] = useState<File | null>(null);
  const [p, setP] = useState<CustomerImportPreview | null>(null);
  const [columns, setColumns] = useState<Record<string, number | null>>({});
  const [agreed, setAgreed] = useState(false);
  const [done, setDone] = useState<CustomerImportDone | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function send<T>(path: string, f: File, cols: Record<string, number | null> | null): Promise<T | null> {
    const form = new FormData();
    form.append("file", f);
    if (cols) form.append("columns", JSON.stringify(cols));
    setBusy(true);
    setError("");
    try {
      return await api<T>(path, { method: "POST", body: form });
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر قراءة الملف"));
      return null;
    } finally {
      setBusy(false);
    }
  }

  async function look(f: File, cols: Record<string, number | null> | null) {
    const x = await send<CustomerImportPreview>("/customer-imports/preview", f, cols);
    if (!x) return;
    setFile(f);
    setP(x);
    setColumns(cols ?? Object.fromEntries(x.fields.map((c) => [c.field, c.column])));
  }

  async function add() {
    if (file) setDone(await send<CustomerImportDone>(`/customer-imports?agreed=${agreed}`, file, columns));
  }

  if (done) {
    return (
      <>
        <h1>{done.added > 0 ? t`انضاف ${customersAr(done.added)}` : t("كلهم عندك من قبل")}</h1>
        <section className="card emptystate">
          {done.listings > 0 && <h2>{done.listings === 1 ? t("عقار عندك عليه عملاء ينتظرون مثله") : t`${done.listings} عقارات عندك عليها عملاء ينتظرون مثلها`}</h2>}
          {done.known > 0 && <p className="muted">{t`${customersAr(done.known)} موجودين من قبل`}</p>}
          {done.skipped > 0 && <p className="muted">{t`${done.skipped} صف ما انضاف، جواله ناقص أو مكرر أو لأحد مسوقيك`}</p>}
          <div className="row"><Link className="btn primary" href="/listings">{t("شف العقارات")}</Link><Link className="btn" href="/customers">{t("العملاء")}</Link></div>
        </section>
      </>
    );
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}><h1>{t("أضف عملاءك القدام")}</h1><Link className="btn" href="/customers">{t("رجوع للعملاء")}</Link></div>
      {!has && <Upgrade feature="OLD_CUSTOMERS" />}
      <section className="card stacked">
        <div className="row">
          <label className={p ? "btn pickfile" : "btn primary pickfile"}>{p ? t("ملف ثاني") : t("اختر ملف Excel أو CSV")}
            <input id="old-file" className="sr-only" type="file" accept=".xlsx,.xls,.csv" disabled={busy} onChange={(e) => { const f = e.target.files?.[0]; if (f) void look(f, null); }} />
          </label>
          {file && <bdi className="muted">{file.name}</bdi>}
        </div>
        {p && (
          <>
            <details open={columns.PHONE == null}>
              <summary>{t("أعمدة الملف")}</summary>
              <div className="grid3">
              {p.fields.map((f) => (
                <label key={f.field} className="f" htmlFor={`col-${f.field}`}>{said(f.label)}
                  <select id={`col-${f.field}`} value={columns[f.field] ?? ""} disabled={busy}
                    onChange={(e) => { if (file) void look(file, { ...columns, [f.field]: e.target.value === "" ? null : Number(e.target.value) }); }}>
                    <option value="">{t("غير موجود")}</option>
                    {p.headers.map((h, i) => <option key={i} value={i}>{h || t`عمود ${i + 1}`}</option>)}
                  </select>
                </label>
              ))}
              </div>
            </details>
            <Table head={[t("الاسم"), t("الجوال"), t("الطلب"), ""]} kind="glance">
              {p.rows.map((r) => (
                <tr key={r.row}>
                  <td>{r.name ?? t("بلا اسم")}</td><td className="mono">{r.phone ?? ""}</td><td>{r.need || <span className="muted">{t("ما هو واضح")}</span>}</td>
                  <td>{r.problem ? <Status tone={r.phone ? "warn" : "bad"}>{said(r.problem)}</Status> : <Status tone="ok">{t("جاهز")}</Status>}</td>
                </tr>
              ))}
            </Table>
            <label className="check"><input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />{t("كلهم وافقوا توصلهم رسائل مكتبي على واتساب")}</label>
            <div className="row">
              <button type="button" className="btn primary" disabled={busy || !has || p.ready === 0} onClick={() => void add()}>{t`أضف ${customersAr(p.ready)}`}</button>
              <span className="muted">{t`${p.matchable} منهم طلبهم واضح ويتطابق مع العقارات${p.invalid ? t`، و${p.invalid} جوالهم غير صحيح` : ""}`}</span>
            </div>
          </>
        )}
        {error && <p className="err" role="alert">{error}</p>}
      </section>
    </>
  );
}
