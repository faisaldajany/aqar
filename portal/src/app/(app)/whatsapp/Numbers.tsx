"use client";

import Link from "next/link";
import { ReactNode, useCallback, useEffect, useState } from "react";
import { ErrorNote, Field, Form, FormNote, Submit } from "@/components/Form";
import { api, customersAr, type Marketer, type WaNumber, type WaNumbers } from "@/lib/api";

/** The office's connected numbers: what each is called, whose it is, the main one, and disconnecting one. */
export function Numbers({ add, onChanged }: {
  /** The button that opens Meta's window for another number. */
  add: ReactNode;
  /** After a change that shows elsewhere (the main number, or none left). */
  onChanged: () => Promise<void>;
}) {
  const [data, setData] = useState<WaNumbers | null>(null);
  const [marketers, setMarketers] = useState<Marketer[]>([]);
  const [error, setError] = useState<unknown>(null);

  const load = useCallback(() => api<WaNumbers>("/whatsapp/numbers").then(setData).catch(setError), []);
  useEffect(() => {
    void load();
    api<Marketer[]>("/marketers").then(setMarketers).catch(() => undefined);
  }, [load]);

  if (!data) return error != null ? <ErrorNote error={error} /> : <p className="muted">جار التحميل…</p>;
  const room = data.numbers.length < data.limit;

  async function change(r: Promise<WaNumbers>) {
    setError(null);
    try {
      setData(await r);
      await onChanged();
    } catch (e) {
      setError(e);
    }
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>أرقام واتساب</h1>
          <p className="small muted" style={{ margin: 0 }}>{data.numbers.length} من {data.limit} في باقة {data.planName}</p>
        </div>
        {room ? add : <Link className="btn" href="/billing">{data.limit === 1 ? "رق الباقة لتضيف رقم" : "الباقات"}</Link>}
      </div>
      {room && <p className="small muted" style={{ margin: 0 }}>الرقم الجديد لازم يكون شغال على تطبيق واتساب للأعمال من 7 أيام على الأقل</p>}
      {error != null && <ErrorNote error={error} />}
      <ul className="numlist">
        {data.numbers.map((n) => (
          <NumberCard key={n.id} n={n} only={data.numbers.length === 1} marketers={marketers} templates={data.templatesTotal} change={change} />
        ))}
      </ul>
    </>
  );
}

function NumberCard({ n, only, marketers, templates, change }: {
  n: WaNumber; only: boolean; marketers: Marketer[]; templates: number; change: (r: Promise<WaNumbers>) => Promise<void>;
}) {
  const [open, setOpen] = useState<"edit" | "disconnect" | null>(null);
  const name = n.label ?? n.verifiedName ?? "رقم المكتب";
  return (
    <li className="card">
      <div className="numhead">
        <div>
          <h2>{name} {n.main && !only && <span className="pill p-acc">الرئيسي</span>}</h2>
          <bdi className="mono small muted">{n.displayPhone}</bdi>
        </div>
        <div className="row">
          <button type="button" className="btn" aria-expanded={open === "edit"} onClick={() => setOpen(open === "edit" ? null : "edit")}>تعديل</button>
          {!n.main && <button type="button" className="btn" onClick={() => void change(api<WaNumbers>(`/whatsapp/numbers/${n.id}/main`, { method: "POST" }))}>اجعله الرئيسي</button>}
          <button type="button" className="btn" aria-expanded={open === "disconnect"} onClick={() => setOpen(open === "disconnect" ? null : "disconnect")}>افصل</button>
        </div>
      </div>
      <dl className="numfacts">
        <div><dt>عملاء آخر 30 يوم</dt><dd>{n.customers30d.toLocaleString("en-US")}</dd></div>
        <div><dt>يستلم عملاءه</dt><dd>{n.marketer ?? "حسب الحي"}</dd></div>
        <div><dt>قوالب معتمدة</dt><dd>{n.templatesApproved} من {templates}</dd></div>
      </dl>
      {open === "edit" && (
        <Form className="grid2" onSubmit={async (f) => {
          await change(api<WaNumbers>(`/whatsapp/numbers/${n.id}`, { method: "PUT", json: { label: f.get("label"), marketerId: f.get("marketer") || null } }));
          setOpen(null);
        }}>
          <Field name="label" label="اسم الرقم"><input type="text" maxLength={40} defaultValue={n.label ?? ""} placeholder="مثال: فرع الشمال" /></Field>
          <Field name="marketer" label="يستلم عملاءه">
            <select defaultValue={n.marketerId ?? ""}>
              <option value="">المسوق حسب الحي</option>
              {marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
            </select>
          </Field>
          <div className="row"><Submit>احفظ</Submit><button type="button" className="btn" onClick={() => setOpen(null)}>إلغاء</button></div>
          <FormNote />
        </Form>
      )}
      {open === "disconnect" && (
        <div className="note note-warn">
          <div className="note-body">
            <p>{only ? "يتوقف حداء عن الرد على عملائك حتى تربط رقم" : "يتوقف حداء عن الرد على هذا الرقم، وباقي الأرقام تكمل"}. المحادثات السابقة تبقى عندك، والرقم يبقى شغال على جوالك</p>
            <div className="row">
              <button type="button" className="btn primary" onClick={() => void change(api<WaNumbers>(`/whatsapp/numbers/${n.id}`, { method: "DELETE" }))}>افصل الرقم</button>
              <button type="button" className="btn" onClick={() => setOpen(null)}>إلغاء</button>
            </div>
          </div>
        </div>
      )}
    </li>
  );
}
