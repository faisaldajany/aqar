"use client";

import { FormEvent, useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas } from "../session";
import { api, ApiError, phoneAr, saudiMobile, timeAgoAr, type Marketer, type MarketerLogin, type Usage } from "@/lib/api";
import { Sure } from "@/components/Sure";
import { Table } from "@/components/Table";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

/** On a phone the panel opens below the screen. */
const intoView = (panel: HTMLElement | null) => panel?.scrollIntoView({ block: "nearest", behavior: "smooth" });

/** Marketers receive handoffs for the districts they cover. */
export default function MarketersPage() {
  const canLogin = useHas("MARKETER_LOGINS"), routing = useHas("ROUTING"), assistant = useHas("ASSISTANT"), day = useHas("MARKETER_DAY");
  const [list, setList] = useState<Marketer[]>([]);
  const [usage, setUsage] = useState<Usage | null>(null);
  const [logins, setLogins] = useState<MarketerLogin[]>([]);
  const [open, setOpen] = useState<string | null>(null); // the marketer being managed
  const [error, setError] = useState("");

  const load = () => {
    api<Marketer[]>("/marketers").then(setList).catch(() => setError(t("تعذر التحميل")));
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
    if (!waPhone) return setError(t("الجوال يبدأ بـ05 ويتكون من 10 أرقام"));
    try {
      await api("/marketers", {
        method: "POST",
        json: { name: f.get("name"), waPhone, districts: String(f.get("districts") ?? "").split(/[,،]/).map((s) => s.trim()).filter(Boolean) },
      });
      form.reset();
      load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذرت الإضافة"));
    }
  }

  async function act(what: () => Promise<unknown>) {
    setError("");
    try {
      await what();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذر الحفظ"));
    }
  }

  async function turn(m: Marketer, on: boolean) {
    setError("");
    try {
      setList(await api<Marketer[]>(`/marketers/${m.id}/assistant`, { method: "PUT", json: { on } }));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذر الحفظ"));
    }
  }

  const chosen = list.find((m) => m.id === open);
  return (
    <>
      <h1>{t("المسوقون")}</h1>
      {usage && <p className="small muted">{t`${list.length} من ${usage.marketersLimit} في باقتك`}</p>}
      <Table head={[t("الاسم"), t("واتساب"), t("الأحياء"), assistant && t("مساعد واتساب"), canLogin && t("دخول المسوق"), ""]}>
        {list.map((m) => (
          <tr key={m.id} className="person" aria-current={m.id === open || undefined}>
            <td><b>{m.name}</b></td>
            <td className="num"><bdi>{phoneAr(m.waPhone)}</bdi></td>
            <td>{m.districts.map(named).join(t("، ")) || t("كل الأحياء")}</td>
            {assistant && <td>{m.assistant ? t("يشتغل") : <span className="muted">{t("متوقف")}</span>}</td>}
            {canLogin && <td><LoginState login={logins.find((l) => l.marketerId === m.id)} /></td>}
            <td><button type="button" className="btn" aria-expanded={m.id === open} onClick={() => { setError(""); setOpen(m.id === open ? null : m.id); }}>{m.id === open ? t("إغلاق") : t("إدارة")}</button></td>
          </tr>
        ))}
        {list.length === 0 && <tr><td colSpan={6} className="muted">{t("ما أضفت مسوقين بعد")}</td></tr>}
      </Table>
      {chosen && (
        <section key={chosen.id} ref={intoView} className="card manage" aria-labelledby="manage-h">
          <h2 id="manage-h">{chosen.name}</h2>
          {assistant && (
            <div>
              <span>{t("مساعد واتساب")}</span>
              <label className="check"><input type="checkbox" checked={chosen.assistant === true} onChange={(e) => void turn(chosen, e.target.checked)} />{chosen.assistant ? t("يشتغل") : t("متوقف")}</label>
            </div>
          )}
          {canLogin && <Login marketer={chosen} login={logins.find((l) => l.marketerId === chosen.id)} onChange={setLogins} />}
          <div>
            <span>{t("شغله معك")}</span>
            <Sure ask={t("تأكيد الإيقاف")} onSure={() => act(async () => { await api(`/marketers/${chosen.id}/deactivate`, { method: "POST" }); setOpen(null); load(); })}>{t("أوقف المسوق")}</Sure>
          </div>
        </section>
      )}
      <form className="card addrow" onSubmit={add}>
        <label className="f" htmlFor="name">{t("الاسم")}<input id="name" name="name" type="text" required /></label>
        <label className="f" htmlFor="phone">{t("جوال واتساب")}<input id="phone" name="phone" type="text" dir="ltr" required /></label>
        <label className="f" htmlFor="districts">{t("الأحياء")}<input id="districts" name="districts" type="text" placeholder={t("النرجس، الياسمين")} /></label>
        <button className="btn primary">{t("أضف مسوق")}</button>
      </form>
      {error && <p className="err" role="alert">{error}</p>}
      {!assistant ? <Upgrade feature="ASSISTANT" /> : day ? <MorningDay /> : <Upgrade feature="MARKETER_DAY" />}
      {routing ? <Routing /> : <Upgrade feature="ROUTING" />}
      <Performance />
    </>
  );
}

/** Each marketer's viewings, sent to them in the morning. */
function MorningDay() {
  const [on, setOn] = useState<boolean | null>(null);
  const [error, setError] = useState("");
  useEffect(() => { api<{ on: boolean }>("/marketers/day").then((d) => setOn(d.on)).catch(() => undefined); }, []);
  if (on === null) return null;
  async function turn(to: boolean) {
    setError("");
    try {
      setOn((await api<{ on: boolean }>("/marketers/day", { method: "PUT", json: { on: to } })).on);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    }
  }
  return (
    <section className="card" aria-labelledby="day-h">
      <h2 id="day-h">{t("يوم المسوق")}</h2>
      <label className="check"><input type="checkbox" role="switch" checked={on} onChange={(e) => void turn(e.target.checked)} />{t("توصله معايناته الساعة 8 الصباح على واتساب، إذا كان مساعده يشتغل")}</label>
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

function LoginState({ login }: { login?: MarketerLogin }) {
  if (!login) return <span className="muted">{t("بدون دخول")}</span>;
  return <>{!login.active ? t("بانتظار قبول الدعوة") : login.lastLoginAt ? t`آخر دخول ${timeAgoAr(login.lastLoginAt)}` : t("فعال")}</>;
}

/** A marketer's own login: invite by email, send again, take the invitation back, or end it. */
function Login({ marketer, login, onChange }: { marketer: Marketer; login?: MarketerLogin; onChange: (l: MarketerLogin[]) => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function run(init: RequestInit & { json?: unknown }) {
    setBusy(true);
    setError("");
    try {
      onChange(await api<MarketerLogin[]>(`/marketers/${marketer.id}/login`, init));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }

  const end = (words: string) => <Sure ask={t("تأكيد")} onSure={() => run({ method: "DELETE" })}>{words}</Sure>;
  return (
    <form onSubmit={(e) => { e.preventDefault(); void run({ method: "POST", json: { email: String(new FormData(e.currentTarget).get("email") ?? "").trim() } }); }}>
      <label htmlFor="login-email">{t("دخول المسوق")}</label>
      <input id="login-email" name="email" type="email" dir="ltr" required readOnly={login?.active} defaultValue={login?.email} placeholder="name@example.com" />
      {!login?.active && <button className="btn primary" disabled={busy}>{login ? t("أعد الدعوة") : t("أرسل الدعوة")}</button>}
      {login && end(login.active ? t("أوقف دخوله") : t("ألغ الدعوة"))}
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
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card followups" aria-labelledby="routing-h">
      <div>
        <h2 id="routing-h">{t("إذا لم يرد المسوق")}</h2>
      </div>
      <select aria-label={t("مهلة الرد")} value={minutes ?? ""} disabled={busy} onChange={(e) => void change(e.target.value)}>
        <option value="">{t("لا تحوله")}</option>
        {[10, 15, 30, 60].map((m) => <option key={m} value={m}>{t`بعد ${m === 60 ? t("ساعة") : t`${m} دقيقة`} بلا رد`}</option>)}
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
  if (m < 1) return t("أقل من دقيقة");
  if (m < 60) return t`${Math.round(m)} د`;
  const h = m / 60;
  return h < 24 ? t`${h.toFixed(h < 10 ? 1 : 0)} س` : t`${Math.round(h / 24)} يوم`;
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
        <h2 id="perf-h">{t("أداء المسوقين")}</h2>
        <div className="periods" role="group" aria-label={t("الفترة")}>
          {([[7, t("7 أيام")], [30, t("30 يوما")], [90, t("90 يوما")]] as const).map(([d, l]) => (
            <button key={d} type="button" aria-pressed={days === d} onClick={() => setDays(d)}>{l}</button>
          ))}
        </div>
      </div>
      {rows.length === 0 ? <p className="small muted">{t("لا مسوقين بعد")}</p> : (
        <Table head={[t("المسوق"), t("عملاء استلمهم"), t("رد عليهم"), t("متوسط زمن الرد"), t("حولوا لغيره"), t("معاينات تمت"), t("لم يحضر العميل"), t("تقييم العملاء"), t("صفقات")]}>
            {rows.map((r) => (
              <tr key={r.marketerId} style={{ opacity: r.active ? 1 : 0.6 }}>
                <td><b>{r.name}</b>{!r.active && <span className="small muted">{" "}{t("(موقوف)")}</span>}</td>
                <td className="num">{r.received}{r.open > 0 && <span className="small muted">{t` · ${r.open} بانتظاره`}</span>}</td>
                <td className="num">{r.received ? t`${r.answered} (${Math.round((r.answered / r.received) * 100)}٪)` : "—"}</td>
                <td className="num">{minutesAr(r.medianAnswerMinutes)}</td>
                <td className="num">{r.movedOn || "—"}</td>
                <td className="num">{r.viewingsDone}{r.upcoming > 0 && <span className="small muted">{t` · ${r.upcoming} قادمة`}</span>}</td>
                <td className="num">{r.noShows || "—"}</td>
                <td className="num">{r.rating == null ? "—" : <>{r.rating} <span className="small muted">{t`من 5 (${r.ratings})`}</span></>}</td>
                <td className="num">{r.deals}{r.dealValue > 0 && <span className="small muted">{t` · ${Math.round(r.dealValue).toLocaleString("en-US")} ريال`}</span>}</td>
              </tr>
            ))}
          </Table>
      )}
    </section>
  );
}
