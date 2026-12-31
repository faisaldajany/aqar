"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { BarList, Delta, num } from "@/components/Charts";
import { api, customersAr, fmt, type Analytics, type Funnel } from "@/lib/api";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

const STEPS: { key: keyof Omit<Funnel, "value">; name: string; of: string }[] = [
  { key: "customers", name: t("راسلوا المكتب"), of: "" },
  { key: "serious", name: t("جادين"), of: t("من اللي راسلوك") },
  { key: "viewings", name: t("حجزوا معاينة"), of: t("من الجادين") },
  { key: "deals", name: t("تمت الصفقة"), of: t("من اللي حجزوا") },
];
const pct = (a: number, b: number) => (b === 0 ? 0 : Math.round((a / b) * 100));

function money(n: number): string {
  if (n >= 1_000_000) return t`${(n / 1_000_000).toLocaleString("en-US", { maximumFractionDigits: 1 })} مليون`;
  return n >= 1000 ? t`${Math.round(n / 1000).toLocaleString("en-US")} ألف` : fmt(n);
}

function hours(h: number | null): string {
  if (h == null) return "—";
  return h < 1 ? t("أقل من ساعة") : h < 48 ? t`${Math.round(h)} ساعة` : t`${Math.round(h / 24)} يوم`;
}

/** From the first message to the deal: where customers stop, what brings them, and what they asked for in vain. */
export default function AnalyticsPage() {
  const [days, setDays] = useState<7 | 30 | 90>(30);
  const [a, setA] = useState<Analytics | null>(null);
  const [error, setError] = useState(false);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    let stale = false;
    setLoading(true);
    setError(false);
    api<Analytics>(`/analytics?days=${days}`).then((x) => { if (!stale) setA(x); }).catch(() => { if (!stale) setError(true); })
      .finally(() => { if (!stale) setLoading(false); });
    return () => { stale = true; };
  }, [days]);

  const head = (
    <div className="row" style={{ justifyContent: "space-between" }}>
      <div>
        <h1>{t("التحليلات")}</h1>
      </div>
      <div className="periods" role="group" aria-label={t("الفترة")}>
        {([[7, t("7 أيام")], [30, t("30 يوم")], [90, t("90 يوم")]] as const).map(([d, l]) => (
          <button key={d} type="button" aria-pressed={days === d} onClick={() => setDays(d)}>{l}</button>
        ))}
      </div>
    </div>
  );
  if (!a) return <>{head}<p className="muted" role={error ? "alert" : "status"}>{error ? t("تعذر تحميل التحليلات. حدث الصفحة") : t("جار التحميل…")}</p></>;
  if (a.funnel.customers === 0) {
    return <>{head}<section className="card emptystate"><h2>{t("ما راسلك أحد في هالفترة")}</h2><Link className="btn" href="/try">{t("جرب الوكيل")}</Link></section></>;
  }
  const f = a.funnel;
  const full = a.full !== false;
  const lost = !full ? 0 : a.lostReasons.reduce((one, r) => one + r.count, 0);

  return (
    <>
      {head}
      <div className="analytics" aria-busy={loading} style={{ opacity: loading ? 0.6 : 1 }}>
        <section className="card" aria-labelledby="fn-h">
          <h2 id="fn-h">{t("من أول رسالة إلى الصفقة")}</h2>
          <ol className="funnel">
            {STEPS.map((s, i) => {
              const n = f[s.key], before = i === 0 ? 0 : f[STEPS[i - 1].key];
              return (
                <li key={s.key}>
                  <span className="fn-name">{s.name}</span>
                  <span className="fn-bar"><i style={{ width: `${Math.max(pct(n, f.customers), 1)}%` }} /></span>
                  <b>{num(n)}</b>
                  <span className="small muted">{i > 0 && `${pct(n, before)}% ${s.of}`}</span>
                  <span><Delta now={n} before={a.previous[s.key]} /></span>
                </li>
              );
            })}
          </ol>
        </section>

        {!full && <Upgrade feature="ANALYTICS" fact={a.gapCustomers ? t`${customersAr(a.gapCustomers)} طلبوا شي ما عندك له عقار في هالفترة` : undefined} />}
        {full && <><div className="kpis">
          <div className="kpi"><b>{f.value ? money(f.value) : "0"}</b><span>{t("ريال قيمة الصفقات اللي تمت")}</span></div>
          <div className="kpi"><b>{hours(a.hoursToViewing)}</b><span>{t("من أول رسالة إلى حجز المعاينة، في الغالب")}</span></div>
          <div className="kpi"><b>{a.daysToDeal == null ? "—" : t`${Math.max(1, Math.round(a.daysToDeal))} يوم`}</b><span>{t("من أول رسالة إلى الصفقة، في الغالب")}</span></div>
        </div>

        <section className="card" aria-labelledby="gap-h">
          <h2 id="gap-h">{t("طلبات ما عندك لها عقار")}</h2>
          {a.gaps.length === 0 ? <p className="small muted">{t("كل طلب محدد له عقار عندك يناسبه")}</p> : (
            <>
              <Table kind="glance" head={[t("الطلب"), t("عملاء"), t("ميزانيتهم في الغالب"), t("عندك")]}>
                  {a.gaps.map((g) => (
                    <tr key={`${g.district}${g.type}${g.purpose}`}>
                      <td><b>{t(g.type)} {g.purpose === "RENT" ? t("للإيجار") : t("للشراء")}</b>{" "}{t("في")}{" "}{named(g.district)}</td>
                      <td className="num">{num(g.customers)}</td>
                      <td className="num">{g.budget == null ? t("ما ذكروها") : t`${fmt(Math.round(g.budget))} ريال`}</td>
                      <td>{g.cheapest == null ? <Status tone="warn">{t("ولا عقار")}</Status> : <span className="small">{t`أرخص شي ${fmt(g.cheapest)} ريال`}</span>}</td>
                    </tr>
                  ))}
                </Table>
            </>
          )}
        </section>

        {a.numbers.length > 1 && (
          <section className="card" aria-labelledby="num-h">
            <h2 id="num-h">{t("أي رقم يجيب لك صفقات")}</h2>
            <Table kind="glance" head={[t("الرقم"), t("عملاء"), t("جادين"), t("معاينات"), t("صفقات"), t("قيمتها")]}>
                {a.numbers.map((n) => (
                  <tr key={n.id}>
                    <td><b>{n.name}</b>{!n.connected && <span className="small muted">{" "}{t("(مفصول)")}</span>}{n.phone && n.phone !== n.name && <><br /><bdi className="mono small muted">{n.phone}</bdi></>}</td>
                    <td className="num">{num(n.customers)}</td>
                    <td className="num">{num(n.serious)} <span className="small muted">({pct(n.serious, n.customers)}%)</span></td>
                    <td className="num">{num(n.viewings)}</td>
                    <td className="num">{num(n.deals)}</td>
                    <td className="num">{n.value ? t`${money(n.value)} ريال` : "—"}</td>
                  </tr>
                ))}
              </Table>
          </section>
        )}

        <section className="card" aria-labelledby="lost-h">
          <h2 id="lost-h">{t("ليش ما تمت الصفقة")}{" "}{lost > 0 && <span className="small muted">({num(lost)})</span>}</h2>
          {lost === 0 ? <p className="small muted">{t("ما فيه أسباب مكتوبة")}</p>
            : <BarList label={t("أسباب عدم إتمام الصفقة")} rows={a.lostReasons.map((r) => ({ name: r.reason ?? t("بدون سبب مكتوب"), value: r.count }))} />}
        </section></>}
      </div>
    </>
  );
}
