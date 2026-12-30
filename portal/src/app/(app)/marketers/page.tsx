"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, saudiMobile, timeAgoAr, type Marketer, type MarketerLogin, type Usage } from "@/lib/api";
import { Sure } from "@/components/Sure";
import { Table } from "@/components/Table";

/** Marketers receive handoffs for the districts they cover. */
export default function MarketersPage() {
  const canLogin = useHas("MARKETER_LOGINS"), routing = useHas("ROUTING"), assistant = useHas("ASSISTANT");
  const [list, setList] = useState<Marketer[]>([]);
  const [usage, setUsage] = useState<Usage | null>(null);
  const [logins, setLogins] = useState<MarketerLogin[]>([]);
  const [open, setOpen] = useState<string | null>(null); // whose invitation is being written
  const [error, setError] = useState("");

  const load = () => {
    api<Marketer[]>("/marketers").then(setList).catch(() => setError("تعذر التحميل"));
    api<MarketerLogin[]>("/marketers/logins").then(setLogins).catch(() => undefined);
    api<Usage>("/usage").then(setUsage).catch(() => undefined);
  };
  useEffect(load, []);

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget;
    const f = new FormData(form);
    const waPhone = saudiMobile(String(f.get("phone") ?? ""));
    setError("");
    if (!waPhone) return setError("الجوال يبدأ بـ05 ويتكون من 10 أرقام");
    try {
      await api("/marketers", {
        method: "POST",
        json: { name: f.get("name"), waPhone, districts: String(f.get("districts") ?? "").split(/[,،]/).map((s) => s.trim()).filter(Boolean) },
      });
      form.reset();
      load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذرت الإضافة");
    }
  }

  async function act(what: () => Promise<unknown>) {
    setError("");
    try {
      await what();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذر الحفظ");
    }
  }

  async function turn(m: Marketer, on: boolean) {
    setError("");
    try {
      setList(await api<Marketer[]>(`/marketers/${m.id}/assistant`, { method: "PUT", json: { on } }));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "تعذر الحفظ");
    }
  }

  return (
    <>
      <h1>المسوقون</h1>
      {usage && <p className="small muted">{`${list.length} من ${usage.marketersLimit} في باقتك`}</p>}
      <Table head={["الاسم", "واتساب", assistant && "مساعد واتساب", "الأحياء", canLogin && "دخول المسوق", ""]}>
        {list.map((m) => {
          const login = logins.find((l) => l.marketerId === m.id), inviting = open === m.id;
          return (
            <tr key={m.id}>
              <td><b>{m.name}</b></td>
              <td className="mono">{m.waPhone}</td>
              {assistant && <td><label className="check assistant"><input type="checkbox" checked={m.assistant === true} onChange={(e) => void turn(m, e.target.checked)} aria-label={`مساعد واتساب لـ${m.name}`} />{m.assistant ? "يشتغل" : "متوقف"}</label></td>}
              <td>{m.districts.join("، ") || <span className="muted">كل الأحياء</span>}</td>
              {canLogin && <td>{inviting ? <Invite marketer={m} login={login} onDone={(l) => { setOpen(null); if (l) setLogins(l); }} /> : <LoginState login={login} />}</td>}
              <td><div className="rowbtns">
                {canLogin && (login?.active
                  ? <Sure ask="تأكيد" onSure={() => act(async () => setLogins(await api<MarketerLogin[]>(`/marketers/${m.id}/login`, { method: "DELETE" })))}>أوقف دخوله</Sure>
                  : <button type="button" className="btn" aria-expanded={inviting} onClick={() => setOpen(inviting ? null : m.id)}>{login ? "الدعوة" : "أعطه دخول"}</button>)}
                <Sure ask="تأكيد" onSure={() => act(async () => { await api(`/marketers/${m.id}/deactivate`, { method: "POST" }); load(); })}>أوقف المسوق</Sure>
              </div></td>
            </tr>
          );
        })}
        {list.length === 0 && <tr><td colSpan={6} className="muted">ما أضفت مسوقين بعد</td></tr>}
      </Table>
      <form className="card addrow" onSubmit={add}>
        <label className="f" htmlFor="name">الاسم<input id="name" name="name" type="text" required /></label>
        <label className="f" htmlFor="phone">جوال واتساب<input id="phone" name="phone" type="text" dir="ltr" required /></label>
        <label className="f" htmlFor="districts">الأحياء<input id="districts" name="districts" type="text" placeholder="النرجس، الياسمين" /></label>
        <button className="btn primary">أضف مسوق</button>
      </form>
      {error && <p className="err" role="alert">{error}</p>}
      {!assistant && <Upgrade feature="ASSISTANT" />}
      {routing ? <Routing /> : <Upgrade feature="ROUTING" />}
      <Performance />
    </>
  );
}

function LoginState({ login }: { login?: MarketerLogin }) {
  if (!login) return <span className="muted">بدون دخول</span>;
  return (
    <div className="loginform">
      <bdi>{login.email}</bdi>
      <span className="small muted">{!login.active ? "بانتظار اختيار كلمة المرور" : login.lastLoginAt ? `آخر دخول ${timeAgoAr(login.lastLoginAt)}` : "فعال"}</span>
    </div>
  );
}

/** A marketer's own login: invite by email, send again, or take the invitation back. {@code onDone} gets the new list, or nothing. */
function Invite({ marketer, login, onDone }: { marketer: Marketer; login?: MarketerLogin; onDone: (l?: MarketerLogin[]) => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function run(init: RequestInit & { json?: unknown }) {
    setBusy(true);
    setError("");
    try {
      onDone(await api<MarketerLogin[]>(`/marketers/${marketer.id}/login`, init));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
      setBusy(false);
    }
  }

  return (
    <form className="loginform" onSubmit={(e) => { e.preventDefault(); void run({ method: "POST", json: { email: String(new FormData(e.currentTarget).get("email") ?? "").trim() } }); }}>
      <input name="email" type="email" dir="ltr" required autoFocus defaultValue={login?.email} placeholder="name@example.com" aria-label={`بريد ${marketer.name}`} />
      <div className="rowbtns">
        <button className="btn primary" disabled={busy}>أرسل الدعوة</button>
        {login ? <button type="button" className="btn" disabled={busy} onClick={() => void run({ method: "DELETE" })}>ألغ الدعوة</button>
          : <button type="button" className="btn" disabled={busy} onClick={() => onDone()}>إلغاء</button>}
      </div>
      {error && <p className="err" role="alert">{error}</p>}
    </form>
  );
}

/** Moving a customer on when the marketer does not answer in time. */
function Routing() {
  const [minutes, setMinutes] = useState<number | null | undefined>(undefined);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<{ timeoutMinutes: number | null }>("/marketers/routing").then((r) => setMinutes(r.timeoutMinutes)).catch(() => undefined); }, []);
  if (minutes === undefined) return null;

  async function change(v: string) {
    setBusy(true);
    setError("");
    try {
      const r = await api<{ timeoutMinutes: number | null }>("/marketers/routing", { method: "PUT", json: { timeoutMinutes: v ? Number(v) : null } });
      setMinutes(r.timeoutMinutes);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر الحفظ");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card followups" aria-labelledby="routing-h">
      <div>
        <h2 id="routing-h">إذا لم يرد المسوق</h2>
      </div>
      <select aria-label="مهلة الرد" value={minutes ?? ""} disabled={busy} onChange={(e) => void change(e.target.value)}>
        <option value="">لا تحوله</option>
        {[10, 15, 30, 60].map((m) => <option key={m} value={m}>بعد {m === 60 ? "ساعة" : `${m} دقيقة`} بلا رد</option>)}
      </select>
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

type Perf = {
  marketerId: string; name: string; active: boolean; received: number; answered: number; movedOn: number; open: number;
  medianAnswerMinutes: number | null; viewingsDone: number; noShows: number; upcoming: number; deals: number; dealValue: number; rating: number | null; ratings: number;
};

function minutesAr(m: number | null): string {
  if (m == null) return "—";
  if (m < 1) return "أقل من دقيقة";
  if (m < 60) return `${Math.round(m)} د`;
  const h = m / 60;
  return h < 24 ? `${h.toFixed(h < 10 ? 1 : 0)} س` : `${Math.round(h / 24)} يوم`;
}

/** Each marketer's customers, answers, viewings and deals, over a chosen period. */
function Performance() {
  const [days, setDays] = useState<7 | 30 | 90>(30);
  const [rows, setRows] = useState<Perf[] | null>(null);
  useEffect(() => { api<Perf[]>(`/marketers/performance?days=${days}`).then(setRows).catch(() => setRows([])); }, [days]);
  if (rows === null) return null;
  return (
    <section aria-labelledby="perf-h" style={{ display: "flex", flexDirection: "column", gap: 10 }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2 id="perf-h">أداء المسوقين</h2>
        <div className="periods" role="group" aria-label="الفترة">
          {([[7, "7 أيام"], [30, "30 يوما"], [90, "90 يوما"]] as const).map(([d, l]) => (
            <button key={d} type="button" aria-pressed={days === d} onClick={() => setDays(d)}>{l}</button>
          ))}
        </div>
      </div>
      {rows.length === 0 ? <p className="small muted">لا مسوقين بعد</p> : (
        <Table head={["المسوق", "عملاء استلمهم", "رد عليهم", "متوسط زمن الرد", "حولوا لغيره", "معاينات تمت", "لم يحضر العميل", "تقييم العملاء", "صفقات"]}>
            {rows.map((r) => (
              <tr key={r.marketerId} style={{ opacity: r.active ? 1 : 0.6 }}>
                <td><b>{r.name}</b>{!r.active && <span className="small muted"> (موقوف)</span>}</td>
                <td className="num">{r.received}{r.open > 0 && <span className="small muted"> · {r.open} بانتظاره</span>}</td>
                <td className="num">{r.received ? `${r.answered} (${Math.round((r.answered / r.received) * 100)}٪)` : "—"}</td>
                <td className="num">{minutesAr(r.medianAnswerMinutes)}</td>
                <td className="num">{r.movedOn || "—"}</td>
                <td className="num">{r.viewingsDone}{r.upcoming > 0 && <span className="small muted"> · {r.upcoming} قادمة</span>}</td>
                <td className="num">{r.noShows || "—"}</td>
                <td className="num">{r.rating == null ? "—" : <>{r.rating} <span className="small muted">{`من 5 (${r.ratings})`}</span></>}</td>
                <td className="num">{r.deals}{r.dealValue > 0 && <span className="small muted"> · {Math.round(r.dealValue).toLocaleString("en-US")} ريال</span>}</td>
              </tr>
            ))}
          </Table>
      )}
    </section>
  );
}
