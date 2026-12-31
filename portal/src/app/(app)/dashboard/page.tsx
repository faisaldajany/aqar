"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { BarList, ColumnChart, Delta, num, SplitBar, type ChartDatum } from "@/components/Charts";
import { Icon } from "@/components/Icon";
import { RecapCard } from "@/components/RecapCard";
import { Upgrade } from "@/components/Upgrade";
import { api, customersAr, type Alert, type Booking, type Demand, type Insights, type Onboarding, type Stats, type UpgradeSignal, type Usage } from "@/lib/api";
import { useSession } from "../session";
import { ViewingAnswer } from "@/components/ViewingAnswer";
import { Status, type Tone } from "@/components/Status";
import { Few } from "@/components/Few";
import { alertPlace } from "@/lib/alerts";
import { t, tx, locale, said } from "@/lib/i18n";
import { named } from "@/lib/names";

const STEP_HINT: Record<string, string> = {
  whatsapp: t("الرقم نفسه والتطبيق نفسه، من نافذة Meta الرسمية"),
  listings: t("ملف Excel أو رابط إعلان من عقار. الوكيل لا يعرض إلا ما هنا"),
  marketers: t("لكل مسوق أحياؤه، ليصل كل عميل جاد للشخص الصحيح"),
  booking: t("أيام وساعات المعاينة، وصيغة رسالة التأكيد للعميل"),
  report: t("ملخص يومك يصل جوالك كل مساء"),
  test: t("حادث وكيلك كأنك عميل، قبل أن يرد على عملائك"),
  subscribe: t("اختر باقتك قبل نهاية التجربة ليستمر الوكيل دون توقف"),
};

const PERIODS: [7 | 30 | 90, string][] = [[7, t("7 أيام")], [30, t("30 يوما")], [90, t("90 يوما")]];

function dayLabel(iso: string) {
  const d = new Date(`${iso}T12:00:00`);
  return `${d.getDate()}/${d.getMonth() + 1}`;
}

function dayTitle(iso: string) {
  return new Date(`${iso}T12:00:00`).toLocaleDateString(locale(), { weekday: "long", day: "numeric", month: "long" });
}

function hourLabel(h: number) {
  const n = h % 12 === 0 ? 12 : h % 12;
  return `${n}${h < 12 ? t("ص") : t("م")}`;
}

const AFTER_HOURS = (h: number) => h >= 22 || h < 8;

/** "3 عقارات" next to a district or type customers ask for, or a warning when the office has none there. */
function supply(d: Demand) {
  if (d.listings === 0) return <Status tone="warn">{t("لا عقارات")}</Status>;
  return <span className="muted">{d.listings === 1 ? t("عقار واحد") : d.listings === 2 ? t("عقاران") : t`${d.listings} عقارات`}</span>;
}

function signalText(kind: NonNullable<UpgradeSignal["kind"]>, n: number): string {
  switch (kind) {
    case "PRICE_WAITING": return t`${customersAr(n)} شافوا عقار عندك قبل ما ينزل سعره، وما دروا`;
    case "LISTINGS_WAITING": return t`${customersAr(n)} سألوا عن عقار مثل اللي عندك، وما وصلهم`;
    case "NEAR_LIMIT": return t`رد حداء على ${n} محادثة هذا الشهر، وقربت من حد باقتك`;
    case "SLOW_REPLIES": return t`${customersAr(n)} انتظروا رد المسوق أكثر من ساعة هذا الأسبوع`;
  }
}

export default function Dashboard() {
  const { me } = useSession();
  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [usage, setUsage] = useState<Usage | null>(null);
  const [stats, setStats] = useState<Stats | null>(null);
  const [onb, setOnb] = useState<Onboarding | null>(null);
  const [showDone, setShowDone] = useState(false);
  const [days, setDays] = useState<7 | 30 | 90>(30);
  const [ins, setIns] = useState<Insights | null>(null);
  const [loadingIns, setLoadingIns] = useState(false);
  const [deals, setDeals] = useState<Deals | null>(null);
  const [todayBookings, setTodayBookings] = useState<Booking[]>([]);
  const [attention, setAttention] = useState<{ noInterest: number; licenceEnding: number; noCard: number } | null>(null);
  const [gaps, setGaps] = useState(0);
  const [signal, setSignal] = useState<UpgradeSignal>({});

  useEffect(() => {
    setLoadingIns(true);
    api<Insights>(`/insights?days=${days}`).then(setIns).catch(() => undefined).finally(() => setLoadingIns(false));
  }, [days]);

  useEffect(() => {
    api<Alert[]>("/alerts?unread=true").then(setAlerts).catch(() => undefined);
    api<Usage>("/usage").then(setUsage).catch(() => undefined);
    api<Stats>("/stats").then(setStats).catch(() => undefined);
    api<Onboarding>("/onboarding").then(setOnb).catch(() => undefined);
    api<Deals>("/customers/summary").then(setDeals).catch(() => undefined);
    const day = (d: Date) => d.toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });
    const now = new Date();
    api<Booking[]>(`/bookings?from=${day(now)}&to=${day(new Date(now.getTime() + 86_400_000))}`)
      .then((b) => setTodayBookings(b.filter((x) => !["CANCELLED", "REJECTED"].includes(x.status))))
      .catch(() => undefined);
    api<{ attention: { noInterest: number; licenceEnding: number; noCard: number } }>("/listings/interest?days=30")
      .then((r) => setAttention(r.attention)).catch(() => undefined);
    api<UpgradeSignal>("/upgrade-signal").then(setSignal).catch(() => undefined);
    api<unknown[]>("/agent/gaps?days=7").then((g) => setGaps(g.length)).catch(() => undefined);
  }, []);

  async function dismiss(id: string) {
    await api(`/alerts/${id}/read`, { method: "POST" });
    setAlerts((a) => a.filter((x) => x.id !== id));
  }

  const next = onb?.steps.find((s) => !s.done);
  const rest = onb?.steps.filter((s) => !s.done && s !== next) ?? [];
  const done = onb?.steps.filter((s) => s.done) ?? [];
  const quiet = ins && stats && ins.totals.inquiries === 0 && ins.previous.inquiries === 0 && ins.totals.bookings === 0 && stats.openHandoffs === 0;
  const mockWa = me.whatsapp.connected && me.whatsapp.verifiedName === "مكتب تجريبي";

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h1 className="greet">{t`أهلا ${me.user.fullName.split(" ")[0]}`}</h1>
        {onb?.subscription === "TRIAL" && <Link href="/billing">{t`كل المزايا مفتوحة لك، باقي ${onb.trialDaysLeft} يوم من التجربة`}</Link>}
      </div>

      {onb && !onb.serving && (
        <div className="banner bad" role="alert">
          <b>{t("الوكيل متوقف عن الرد")}</b>{" "}{t("لأن الاشتراك غير فعال، ورسائل العملاء تنتظرك في المحادثات.")}
          <Link href="/billing" className="btn primary">{t("فعل الاشتراك")}</Link>
        </div>
      )}
      {mockWa && (
        <div className="banner">
          <span>{t("الرقم المربوط تجريبي، فلن تصل رسائل عملاء حقيقيين. جرب الوكيل من البوابة الآن، واربط رقم المكتب الحقيقي حين يتاح")}</span>
          <Link href="/try" className="btn">{t("جرب الوكيل")}</Link>
        </div>
      )}

      {next && onb && (
        <section className="card setup" aria-labelledby="setup-h">
          <div className="row" style={{ justifyContent: "space-between" }}>
            <h2 id="setup-h">{t("جهز وكيلك")}</h2>
            <span className="small muted">{t`${onb.done} من ${onb.total} خطوات`}</span>
          </div>
          <div className="dots" role="progressbar" aria-valuenow={onb.done} aria-valuemin={0} aria-valuemax={onb.total} aria-label={t("تقدم التجهيز")}>
            {onb.steps.map((st) => <i key={st.key} className={st.done ? "on" : st === next ? "next" : ""} />)}
          </div>
          <div className="nextstep">
            <div>
              <span className="small muted">{t("الخطوة التالية")}</span>
              <h3>{said(next.label)}</h3>
              <p className="small muted">{STEP_HINT[next.key]}</p>
            </div>
            <Link href={next.href} className="btn reply">{t("ابدأ")}</Link>
          </div>
          {rest.length > 0 && (
            <ul className="steplist">
              {rest.map((s) => <li key={s.key}><Link href={s.href}>{said(s.label)}</Link></li>)}
            </ul>
          )}
          {done.length > 0 && (
            <button type="button" className="linkbtn small" onClick={() => setShowDone((v) => !v)} aria-expanded={showDone}>
              {showDone ? t("إخفاء المكتمل") : t`المكتمل (${done.length})`}
            </button>
          )}
          {showDone && <ul className="steplist done">{done.map((s) => <li key={s.key}><Icon name="check" size={16} />{said(s.label)}</li>)}</ul>}
          {onb.falStatus === "PENDING_REVIEW" && <p className="small muted">{t("نتحقق من رخصة فال خلال يوم عمل، والوكيل يعمل خلال ذلك")}</p>}
        </section>
      )}

      {alerts.length > 0 && (
        <section className="card" aria-labelledby="alerts-h">
          <div className="row" style={{ justifyContent: "space-between" }}>
            <h2 id="alerts-h">{t("يحتاج انتباهك")}</h2>
            <button className="linkbtn small" onClick={async () => { await api("/alerts/read-all", { method: "POST" }); setAlerts([]); }}>{t("تعليم الكل كمقروء")}</button>
          </div>
          <Few kind="glance" as="ul" className="alerts">
            {alerts.map((a) => {
              const place = alertPlace(a);
              return <li key={a.id}>
                <span>{said(a.message, named)}</span>
                <span className="alertacts">
                  {place && <Link className="btn" href={place.href}>{place.label}</Link>}
                  <button className="btn" onClick={() => dismiss(a.id)}>{t("تم")}</button>
                </span>
              </li>;
            })}
          </Few>
        </section>
      )}

      {todayBookings.length > 0 && <TodayViewings list={todayBookings} />}

      {((attention && attention.noInterest + attention.licenceEnding + attention.noCard > 0) || gaps > 0) && (
        <section className="card" aria-labelledby="attn-h" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          <h2 id="attn-h">{t("يستحق نظرة")}</h2>
          <div className="attn">
            {([["/knowledge", t("أسئلة بلا جواب"), gaps], ["/listings?tab=issues", t("تراخيص تنتهي خلال 14 يوم"), attention?.licenceEnding],
              ["/listings?tab=quiet", t("عقارات ما طلبها أحد"), attention?.noInterest], ["/listings?tab=nocard", t("عقارات بدون صور أو موقع"), attention?.noCard]] as const)
              .map(([href, what, n]) => (n ? <Link key={href} className="btn" href={href}><span>{what}</span><b>{n}</b></Link> : null))}
          </div>
        </section>
      )}

      <RecapCard days={7} title={t("وش سوى لك حداء في آخر 7 أيام")} />
      {signal.kind && signal.count != null && <Upgrade feature={signal.kind === "SLOW_REPLIES" ? "ROUTING" : "REACH_OUT"} fact={signalText(signal.kind, signal.count)}
        note={signal.kind === "NEAR_LIMIT" ? t("الأساسي فيه 500 محادثة، ويكمل حداء الرد بعدها") : undefined} />}

      {ins && stats && (
        <div className="row" style={{ justifyContent: "space-between" }}>
          <h2>{t("أرقام المكتب")}</h2>
          <div className="periods" role="group" aria-label={t("الفترة")}>
            {PERIODS.map(([d, l]) => <button key={d} type="button" aria-pressed={days === d} onClick={() => setDays(d)}>{l}</button>)}
          </div>
        </div>
      )}

      {ins && stats && (quiet ? (
        <section className="card emptystate">
          <h2>{t("أرقامك تظهر هنا بعد أول عميل")}</h2>
          <div className="row">
            <Link href="/try" className="btn">{t("جرب الوكيل")}</Link>
            {!me.whatsapp.connected || mockWa ? <Link href="/whatsapp" className="btn">{t("اربط رقم المكتب")}</Link> : null}
          </div>
        </section>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 12, opacity: loadingIns ? 0.6 : 1, transition: "opacity .2s" }}>
          <section className="kpis" aria-label={t`أرقام آخر ${ins.days} يوما`}>
            <Link href="/customers" className="kpi">
              <div className="kpi-top"><b>{num(ins.totals.inquiries)}</b><Delta now={ins.totals.inquiries} before={ins.previous.inquiries} /></div>
              <span>{t("استفسار جديد")}</span>
            </Link>
            <Link href="/customers?temperature=HOT" className="kpi">
              <div className="kpi-top"><b>{num(ins.totals.serious)}</b><Delta now={ins.totals.serious} before={ins.previous.serious} /></div>
              <span>{t("عميل جاد (عرف ميزانيته وطريقة الدفع)")}</span>
            </Link>
            <Link href="/bookings" className="kpi">
              <div className="kpi-top"><b>{num(ins.totals.bookings)}</b><Delta now={ins.totals.bookings} before={ins.previous.bookings} /></div>
              <span>{t`موعد معاينة حجز${stats.bookingsToday > 0 ? t`، ${stats.bookingsToday} اليوم` : ""}`}</span>
            </Link>
            <Link href="/handoffs" className="kpi">
              <div className="kpi-top"><b>{num(ins.totals.handoffs)}</b><Delta now={ins.totals.handoffs} before={ins.previous.handoffs} /></div>
              <span>{t`تحويل لمسوق${stats.openHandoffs > 0 ? t`، ${stats.openHandoffs} بانتظار الرد` : ""}`}</span>
            </Link>
            <div className="kpi">
              <b>{ins.hours.messages === 0 ? "—" : t`${Math.round((ins.hours.afterHours / ins.hours.messages) * 100)}٪`}</b>
              <span>{t("من رسائل العملاء بعد الدوام، رد عليها الوكيل")}</span>
            </div>
            <div className="kpi">
              <b>{ins.medianReplyMs == null ? "—" : t`${(ins.medianReplyMs / 1000).toFixed(1)} ث`}</b>
              <span>{t("متوسط سرعة رد الوكيل")}</span>
            </div>
          </section>

          {deals && <DealsCard d={deals} />}

          <section className="card" aria-labelledby="daily-h">
            <h2 id="daily-h">{t("الاستفسارات يوما بيوم")}</h2>
            <ColumnChart
              label={t("الاستفسارات يوميا")}
              series={[{ key: "serious", label: t("عملاء جادون"), color: "var(--viz-1)" }, { key: "other", label: t("استفسارات أخرى"), color: "var(--viz-1-soft)" }]}
              data={ins.series.map((d): ChartDatum => ({ label: dayLabel(d.date), title: dayTitle(d.date),
                values: { serious: d.serious, other: Math.max(0, d.inquiries - d.serious) } }))}
            />
          </section>

          <div className="grid2" style={{ alignItems: "stretch" }}>
            <section className="card" style={{ alignSelf: "stretch" }} aria-labelledby="districts-h">
              <h2 id="districts-h">{t("الأحياء التي يطلبها عملاؤك")}</h2>
              {ins.topDistricts.length === 0 ? <p className="small muted">{t("لم يذكر العملاء أحياء بعد")}</p> : (
                <>
                  <BarList label={t("طلبات العملاء حسب الحي")} rows={ins.topDistricts.map((d) => ({ name: named(d.name), value: d.requests, note: supply(d) }))} />
                  {ins.topDistricts.some((d) => d.listings === 0) && (
                    <p className="small" style={{ marginBottom: 0 }}>{tx("عملاء يسألون عن أحياء ليس لديك فيها عقار. {0} لتصلهم.", <Link href="/listings">{t("أضف عقارات")}</Link>)}</p>
                  )}
                </>
              )}
            </section>
            <section className="card" style={{ alignSelf: "stretch", display: "flex", flexDirection: "column", gap: 14 }} aria-labelledby="types-h">
              <h2 id="types-h">{t("ماذا يريدون")}</h2>
              {ins.topTypes.length > 0 && <BarList label={t("طلبات العملاء حسب نوع العقار")} rows={ins.topTypes.map((d) => ({ name: t(d.name), value: d.requests, note: supply(d) }))} />}
              <div>
                <h3 className="small muted" style={{ fontFamily: "var(--f-body)", marginBottom: 6 }}>{t("شراء أم إيجار")}</h3>
                <SplitBar label={t("شراء أم إيجار")} parts={[
                  { label: t("شراء"), value: ins.purpose.SALE ?? 0, color: "var(--viz-1)" },
                  { label: t("إيجار"), value: ins.purpose.RENT ?? 0, color: "var(--viz-2)" }]} />
              </div>
              <div>
                <h3 className="small muted" style={{ fontFamily: "var(--f-body)", marginBottom: 6 }}>{t("جدية العملاء")}</h3>
                <SplitBar label={t("جدية العملاء")} parts={[
                  { label: t("جاد"), value: ins.temperature.HOT ?? 0, color: "var(--viz-1)" },
                  { label: t("مهتم"), value: ins.temperature.WARM ?? 0, color: "var(--viz-2)" },
                  { label: t("يستكشف"), value: ins.temperature.COLD ?? 0, color: "var(--viz-3)" }]} />
              </div>
            </section>
          </div>

          {ins.hours.messages > 0 && (
            <section className="card" aria-labelledby="hours-h">
              <h2 id="hours-h">{t("متى يكتب عملاؤك")}</h2>
              <ColumnChart
                label={t("رسائل العملاء حسب الساعة")}
                height={150}
                series={[{ key: "messages", label: t("رسالة"), color: "var(--viz-1-soft)" }]}
                highlight={(_, i) => (AFTER_HOURS(i) ? "var(--viz-2)" : undefined)}
                data={ins.hours.byHour.map((v, h): ChartDatum => ({ label: hourLabel(h), title: `${hourLabel(h)} – ${hourLabel((h + 1) % 24)}${AFTER_HOURS(h) ? t(" (بعد الدوام)") : ""}`, values: { messages: v } }))}
              />
              <ul className="legend" aria-hidden="true">
                <li><i style={{ background: "var(--viz-1-soft)" }} />{t("وقت الدوام")}</li>
                <li><i style={{ background: "var(--viz-2)" }} />{t("بعد الدوام")}</li>
              </ul>
            </section>
          )}
        </div>
      ))}

      <div className="grid2">
        <section className="card">
          <h2>{t("رقم واتساب المكتب")}</h2>
          {me.whatsapp.connected ? (
            <p className="row"><span className="mono">{me.whatsapp.displayPhone}</span>{mockWa ? <Status tone="warn">{t("تجريبي")}</Status> : <Status tone="ok">{t("مربوط")}</Status>}</p>
          ) : (
            <p className="muted">{t("لم يربط بعد.")}{" "}<Link href="/whatsapp">{t("اربط الرقم")}</Link></p>
          )}
        </section>
        {usage && (
          <section className="card">
            <h2>{t`باقة ${t(usage.planName)}`}</h2>
            <p className="small">{t`${usage.conversations.toLocaleString("en-US")} من ${usage.included.toLocaleString("en-US")} محادثة هذا الشهر`}</p>
            <div className="meter" role="progressbar" aria-valuenow={usage.percent} aria-valuemin={0} aria-valuemax={100} aria-label={t("استهلاك الردود")}>
              <i style={{ width: `${Math.min(usage.percent, 100)}%` }} />
            </div>
            {usage.overage > 0 && <p className="small" style={{ color: "var(--warn)" }}>{t`محادثات إضافية: ${usage.overage} (${usage.overageSar} ريال)`}</p>}
          </section>
        )}
      </div>
    </>
  );
}

type Deals = {
  stages: Record<"NEW" | "CONTACTED" | "VIEWING" | "WON" | "LOST", number>;
  thisMonth: { deals: number; value: number }; lastMonth: { deals: number; value: number }; everWon: boolean;
};

/** Deals the office marked closed in قائمة العملاء: what Hidaa brought in this month. */
function DealsCard({ d }: { d: Deals }) {
  const open = d.stages.NEW + d.stages.CONTACTED + d.stages.VIEWING;
  if (!d.everWon) {
    return (
      <section className="card nextstep" aria-label={t("الصفقات")}>
        <div>
          <h3>{t("الصفقات")}</h3>
        </div>
        <Link href="/customers" className="btn">{t("قائمة العملاء")}</Link>
      </section>
    );
  }
  const money = (n: number) => (n >= 1_000_000 ? t`${(n / 1_000_000).toFixed(n >= 10_000_000 ? 0 : 1)} مليون` : Math.round(n).toLocaleString("en-US"));
  return (
    <section className="kpis" aria-label={t("الصفقات")}>
      <Link href="/customers?stage=WON" className="kpi">
        <div className="kpi-top"><b>{num(d.thisMonth.deals)}</b><Delta now={d.thisMonth.deals} before={d.lastMonth.deals} /></div>
        <span>{t`صفقة هذا الشهر${d.lastMonth.deals ? t`، ${d.lastMonth.deals} الشهر الماضي` : ""}`}</span>
      </Link>
      <Link href="/customers?stage=WON" className="kpi">
        <b>{d.thisMonth.value > 0 ? money(d.thisMonth.value) : "—"}</b>
        <span>{t("ريال قيمة صفقات الشهر")}</span>
      </Link>
      <Link href="/customers" className="kpi">
        <b>{num(open)}</b>
        <span>{t`عميل لم يحسم بعد (${d.stages.VIEWING} عاينوا)`}</span>
      </Link>
    </section>
  );
}

const BOOKING_STATUS: Record<Booking["status"], [string, Tone]> = {
  PENDING_APPROVAL: [t("بانتظار موافقتك"), "warn"], CONFIRMED: [t("مؤكد"), "plain"], DONE: [t("تمت"), "ok"],
  NO_SHOW: [t("لم يحضر"), "bad"], CANCELLED: [t("ألغي"), "idle"], REJECTED: [t("مرفوض"), "idle"],
};

/** Today's viewings, in order, with who shows them. */
function TodayViewings({ list }: { list: Booking[] }) {
  const sorted = [...list].sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  return (
    <section className="card" aria-labelledby="today-h" style={{ display: "flex", flexDirection: "column", gap: 6 }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h2 id="today-h">{t("مواعيد اليوم")}{" "}<span className="small muted">({sorted.length})</span></h2>
        <Link href="/bookings" className="linkbtn small">{t("كل المواعيد")}</Link>
      </div>
      <Few kind="glance" as="ul" className="today">
        {sorted.map((b) => {
          const [label, cls] = BOOKING_STATUS[b.status];
          return (
            <li key={b.id}>
              <span className="t">{new Date(b.startsAt).toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit", timeZone: "Asia/Riyadh" })}</span>
              <span className="small">
                <b>{named(b.listingTitle)}</b> · {named(b.listingDistrict)}
                <br /><span className="muted">{b.customerName ?? b.customerWaId.replace(/^9665/, "05")} · {b.mode === "SELF_VISIT" ? t("زيارة ذاتية") : b.marketerName ?? t("مع مسوق")}</span>
              </span>
              {b.status === "CONFIRMED" && (b.comingAt || b.changeAskedAt) ? <ViewingAnswer b={b} /> : <Status tone={cls}>{label}</Status>}
            </li>
          );
        })}
      </Few>
    </section>
  );
}
