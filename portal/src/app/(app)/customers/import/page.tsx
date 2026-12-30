"use client";

import Link from "next/link";
import { useState } from "react";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, ApiError, customersAr, type CustomerImportDone, type CustomerImportPreview } from "@/lib/api";
import { useHas } from "../../session";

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
      setError(e instanceof ApiError ? e.message : "تعذر قراءة الملف");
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
        <h1>{done.added > 0 ? `انضاف ${customersAr(done.added)}` : "كلهم عندك من قبل"}</h1>
        <section className="card emptystate">
          {done.listings > 0 && <h2>{done.listings === 1 ? "عقار عندك عليه عملاء ينتظرون مثله" : `${done.listings} عقارات عندك عليها عملاء ينتظرون مثلها`}</h2>}
          {done.known > 0 && <p className="muted">{`${customersAr(done.known)} موجودين من قبل`}</p>}
          {done.skipped > 0 && <p className="muted">{`${done.skipped} صف ما انضاف، جواله ناقص أو مكرر أو لأحد مسوقيك`}</p>}
          <div className="row"><Link className="btn primary" href="/listings">شف العقارات</Link><Link className="btn" href="/customers">العملاء</Link></div>
        </section>
      </>
    );
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}><h1>أضف عملاءك القدام</h1><Link className="btn" href="/customers">رجوع للعملاء</Link></div>
      {!has && <Upgrade feature="OLD_CUSTOMERS" />}
      <section className="card stacked">
        <div className="row">
          <label className={p ? "btn pickfile" : "btn primary pickfile"}>{p ? "ملف ثاني" : "اختر ملف Excel أو CSV"}
            <input id="old-file" className="sr-only" type="file" accept=".xlsx,.xls,.csv" disabled={busy} onChange={(e) => { const f = e.target.files?.[0]; if (f) void look(f, null); }} />
          </label>
          {file && <bdi className="muted">{file.name}</bdi>}
        </div>
        {p && (
          <>
            <details open={columns.PHONE == null}>
              <summary>أعمدة الملف</summary>
              <div className="grid3">
              {p.fields.map((f) => (
                <label key={f.field} className="f" htmlFor={`col-${f.field}`}>{f.label}
                  <select id={`col-${f.field}`} value={columns[f.field] ?? ""} disabled={busy}
                    onChange={(e) => { if (file) void look(file, { ...columns, [f.field]: e.target.value === "" ? null : Number(e.target.value) }); }}>
                    <option value="">غير موجود</option>
                    {p.headers.map((h, i) => <option key={i} value={i}>{h || `عمود ${i + 1}`}</option>)}
                  </select>
                </label>
              ))}
              </div>
            </details>
            <Table head={["الاسم", "الجوال", "الطلب", ""]} kind="glance">
              {p.rows.map((r) => (
                <tr key={r.row}>
                  <td>{r.name ?? "بلا اسم"}</td><td className="mono">{r.phone ?? ""}</td><td>{r.need || <span className="muted">ما هو واضح</span>}</td>
                  <td>{r.problem ? <Status tone={r.phone ? "warn" : "bad"}>{r.problem}</Status> : <Status tone="ok">جاهز</Status>}</td>
                </tr>
              ))}
            </Table>
            <label className="check"><input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />كلهم وافقوا توصلهم رسائل مكتبي على واتساب</label>
            <div className="row">
              <button type="button" className="btn primary" disabled={busy || !has || p.ready === 0} onClick={() => void add()}>{`أضف ${customersAr(p.ready)}`}</button>
              <span className="muted">{`${p.matchable} منهم طلبهم واضح ويتطابق مع العقارات${p.invalid ? `، و${p.invalid} جوالهم غير صحيح` : ""}`}</span>
            </div>
          </>
        )}
        {error && <p className="err" role="alert">{error}</p>}
      </section>
    </>
  );
}
