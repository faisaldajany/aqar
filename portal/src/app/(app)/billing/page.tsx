"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useCallback, useEffect, useState } from "react";
import { RecapCard } from "@/components/RecapCard";
import { api, ApiError, fmt, riyadhDay, sar, SUB_LABELS, type Billing, type Invoice } from "@/lib/api";
import { Status } from "@/components/Status";
import { Table } from "@/components/Table";

/** What each plan is for, and what it adds to the one before it. */
const PLAN_TEXT: Record<string, { promise: string; before?: string; adds: string[] }> = {
  STARTER: { promise: "ما يضيع عليك عميل", adds: ["يرد ليل ونهار، ويسمع الصوتيات", "يرسل الصور والموقع ويحجز المعاينة", "صفحة ورمز لوحة لكل عقار", "صفحة وحدة لكل عقاراتك", "العميل يأكد حضوره للمعاينة", "تقييم العملاء بعد المعاينة", "تقرير يومي وملخص أسبوعي"] },
  BASIC: { promise: "يرجع لك العملاء القدام", before: "كل اللي في البداية، ومعه", adds: ["يراسل اللي سألوا قبل: بالعقار الجديد ونزول السعر", "يتابع اللي توقف عن الرد", "يرد على المكالمات الفائتة", "يجمع عروض الملاك بصورها", "صور جاهزة لسناب وإكس", "زر «بلغني إذا توفر مثله»", "عملاؤك القدام من Excel", "منشورات «مطلوب» للملاك", "مساعد للمسوق على واتساب"] },
  GROWTH: { promise: "المكتب يمشي وأنت مشغول", before: "كل اللي في الأساسي، ومعه", adds: ["دخول لكل مسوق على عملائه", "ينقل العميل إذا تأخر المسوق", "تقرير أسبوعي وصفحة خاصة لكل مالك", "سعرك مقابل ميزانيات العملاء", "تذكير بتجديد عقود الإيجار", "العمولات والتحليلات الكاملة", "تعرف أي إعلان جاب لك صفقات", "التعاون مع المكاتب الثانية"] },
};

export default function BillingPage() {
  return <Suspense fallback={null}><BillingView /></Suspense>;
}

function BillingView() {
  const params = useSearchParams();
  const wanted = params.get("plan") ?? "BASIC";
  const [b, setB] = useState<Billing | null>(null);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [cycle, setCycle] = useState<"MONTHLY" | "ANNUAL">("MONTHLY");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState("");
  const [promoMsg, setPromoMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const [confirmMsg, setConfirmMsg] = useState("");

  async function resendConfirmation() {
    setConfirmMsg("");
    try {
      const r = await api<{ sent: boolean }>("/billing/confirm-email", { method: "POST" });
      setConfirmMsg(r.sent ? "أرسلنا رابط التأكيد إلى بريدك." : "البريد مؤكد من قبل، أو ليس على نطاق حداء.");
    } catch (e) {
      setConfirmMsg(e instanceof ApiError ? e.message : "تعذر الإرسال. حاول لاحقا.");
    }
  }

  const load = useCallback(async () => {
    const [x, inv] = await Promise.all([api<Billing>("/billing"), api<Invoice[]>("/billing/invoices")]);
    setB(x);
    setInvoices(inv);
  }, []);

  useEffect(() => {
    const returned = params.get("invoice");
    (returned ? api(`/billing/invoices/${returned}/confirm`, { method: "POST" }).catch(() => undefined) : Promise.resolve())
      .then(load).catch(() => setError("تعذر التحميل."));
  }, [load, params]);

  async function choose(plan: string) {
    setBusy(plan);
    setError("");
    try {
      const inv = await api<Invoice>("/billing/checkout", { method: "POST", json: { plan, cycle } });
      if (inv.payUrl) window.location.href = inv.payUrl;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر فتح صفحة الدفع.");
    } finally {
      setBusy("");
    }
  }

  /** «ادفع»: asks for the invoice's page, so an expired one (Moyasar pages last 7 days) is replaced first. */
  async function pay(i: Invoice) {
    setBusy(i.id);
    setError("");
    try {
      const inv = await api<Invoice>(`/billing/invoices/${i.id}/pay`, { method: "POST" });
      if (inv.status === "DUE" && inv.payUrl) window.location.href = inv.payUrl;
      else await load();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "تعذر فتح صفحة الدفع.");
    } finally {
      setBusy("");
    }
  }

  async function applyPromo(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const code = String(new FormData(e.currentTarget).get("promo") ?? "").trim();
    if (!code) return;
    setBusy("promo");
    setPromoMsg(null);
    try {
      const x = await api<Billing>("/billing/promo", { method: "POST", json: { code } });
      setB(x);
      setPromoMsg({ ok: true, text: `تم تطبيق الكود: ${x.applied ?? ""}` });
    } catch (err) {
      setPromoMsg({ ok: false, text: err instanceof ApiError ? err.message : "تعذر تطبيق الكود." });
    } finally {
      setBusy("");
    }
  }

  async function removePromo() {
    setBusy("promo");
    setPromoMsg(null);
    try {
      setB(await api<Billing>("/billing/promo", { method: "DELETE" }));
    } catch {
      setPromoMsg({ ok: false, text: "تعذر إزالة الكود." });
    } finally {
      setBusy("");
    }
  }

  if (!b) return <p className="muted">{error || "جار التحميل…"}</p>;
  const [label, cls] = SUB_LABELS[b.status];
  // A declined attempt in the last two days, still unpaid: say why, right at the top.
  const declined = invoices.find((i) => i.status === "DUE" && i.lastFailureReason && i.lastFailureAt
    && Date.now() - new Date(i.lastFailureAt).getTime() < 2 * 86_400_000);

  return (
    <>
      <h1>الاشتراك</h1>
      <div className="card">
        <p><Status tone={cls}>{label}</Status>{" "}
          {b.status === "TRIAL" && <>باقي {b.trialDaysLeft} يوم من التجربة المجانية (تنتهي {riyadhDay(b.trialEndsAt)}). وكل مزايا النمو مفتوحة لك فيها. اشترك الآن ولن تخسر الأيام المتبقية.</>}
          {b.status === "ACTIVE" && b.paidUntil && <>باقة {b.plans.find((p) => p.id === b.plan)?.name} · يتجدد في {riyadhDay(b.paidUntil)}</>}
          {b.status === "PAST_DUE" && <>فاتورة التجديد بانتظار الدفع. يتوقف الوكيل إن لم تدفع خلال أيام.</>}
          {b.status === "EXPIRED" && <>الوكيل متوقف ولا يرد على العملاء. اختر باقة ليعود فورا.</>}
        </p>
        {b.suspended && <p className="err" role="alert">حساب المكتب موقوف من فريق حداء والوكيل لا يرد. تواصل معنا على support@hidaaco.com.</p>}
      </div>

      {(b.status === "TRIAL" || b.status === "EXPIRED") && <RecapCard days={14} title="وش سوى لك حداء في آخر 14 يوم" />}

      {declined && (
        <div className="banner bad" role="alert">
          <span>لم تكتمل آخر محاولة دفع للفاتورة <bdi className="mono">{declined.number}</bdi>: {failureText(declined.lastFailureReason!)}. جرب بطاقة أخرى أو تواصل مع بنكك، ثم ادفع من جديد.</span>
          <button type="button" className="btn" disabled={!!busy} onClick={() => void pay(declined)}>ادفع</button>
        </div>
      )}
      {b.paymentMode === "TEST" && (
        <div className="banner" role="status">
          <span><b>حساب داخلي لفريق حداء:</b> الدفع هنا تجريبي عبر Moyasar ببطاقات الاختبار (مثل 4111 1111 1111 1111)، ولا يخصم أي مبلغ.</span>
        </div>
      )}
      {b.paymentMode === "INTERNAL_UNCONFIRMED" && (
        <div className="banner" role="status">
          <span>بريدك على نطاق حداء. أكده من الرابط الذي أرسلناه ليصبح الدفع تجريبيا؛ قبل ذلك يكون الدفع حقيقيا.{confirmMsg && ` ${confirmMsg}`}</span>
          <button type="button" className="btn" onClick={() => void resendConfirmation()}>أرسل رابط التأكيد</button>
        </div>
      )}

      <div className="card">
        {b.promo ? (
          <div className="row">
            <Status tone={b.promo.usedUp ? "idle" : "ok"} dir="ltr">{b.promo.code}</Status>
            <span>{b.promo.summary}
              {b.promo.usedUp ? " · انتهى الخصم"
                : b.promo.remainingPeriods != null && b.promo.periodsUsed > 0 ? ` · باقي ${b.promo.remainingPeriods} من ${b.promo.durationPeriods}` : ""}
            </span>
            <button type="button" className="btn" disabled={busy === "promo"} onClick={removePromo}>إزالة الكود</button>
            {b.promo.fromMarketer && (
              <p className="small muted" style={{ flexBasis: "100%", margin: 0 }}>
                هذا الكود من أحد مسوقي حداء. ما دمت تستخدمه يرى المسوق اسم مكتبك وباقتك وحالة اشتراكك وتاريخ التجديد
                والمبالغ المدفوعة، ولا يرى عملاءك ولا محادثاتك ولا بيانات التواصل.
              </p>
            )}
          </div>
        ) : (
          <form className="row" onSubmit={applyPromo} style={{ alignItems: "flex-end" }}>
            <label className="f" htmlFor="promo" style={{ flex: "1 1 220px" }}>عندك كود خصم؟
              <input id="promo" name="promo" type="text" dir="ltr" maxLength={40} autoComplete="off" autoCapitalize="characters" />
            </label>
            <button className="btn" disabled={busy === "promo"}>{busy === "promo" ? "جار التحقق…" : "تطبيق"}</button>
          </form>
        )}
        {promoMsg && <p className={promoMsg.ok ? "small" : "err"} role={promoMsg.ok ? "status" : "alert"}>{promoMsg.text}</p>}
      </div>

      <div className="row" role="radiogroup" aria-label="طريقة الدفع">
        <button className={`btn${cycle === "MONTHLY" ? " primary" : ""}`} role="radio" aria-checked={cycle === "MONTHLY"} onClick={() => setCycle("MONTHLY")}>شهري</button>
        <button className={`btn${cycle === "ANNUAL" ? " primary" : ""}`} role="radio" aria-checked={cycle === "ANNUAL"} onClick={() => setCycle("ANNUAL")}>سنوي (شهران مجانا)</button>
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      <div className="grid3" style={{ marginTop: 12 }}>
        {b.plans.map((p) => {
          const price = cycle === "ANNUAL" ? p.annualSar : p.monthlySar;
          const discounted = cycle === "ANNUAL" ? p.discountedAnnualSar : p.discountedMonthlySar;
          const current = b.plan === p.id && b.status === "ACTIVE" && b.cycle === cycle;
          return (
            <div key={p.id} className={`card plancard${b.status !== "ACTIVE" && p.id === wanted || b.status === "ACTIVE" && params.get("plan") === p.id ? " picked" : ""}`}>
              <div className="row" style={{ justifyContent: "space-between" }}><h2>{p.name}</h2>{p.id === "BASIC" && !current && <Status tone="plain">نقترحها لك</Status>}</div>
              <p style={{ margin: 0 }}>{PLAN_TEXT[p.id].promise}</p>
              <p>
                {discounted != null && <><s className="muted">{fmt(price)}</s>{" "}</>}
                <b style={{ fontSize: 28 }}>{fmt(discounted != null ? Number(discounted) : price)}</b> ريال {cycle === "ANNUAL" ? "سنويا" : "شهريا"}{" "}
                {b.vatPercent > 0 && <span className="small muted">+ ضريبة {b.vatPercent}٪</span>}
              </p>
              {discounted != null && b.promo && <p className="small" style={{ margin: 0 }}>بعد خصم {b.promo.code}{b.promo.durationPeriods ? ` (لأول ${b.promo.durationPeriods === 1 ? "دفعة" : b.promo.durationPeriods + " دفعات"})` : ""}</p>}
              {PLAN_TEXT[p.id].before && <b className="small">{PLAN_TEXT[p.id].before}</b>}
              <ul className="small">{PLAN_TEXT[p.id].adds.map((x) => <li key={x}>{x}</li>)}</ul>
              <p className="small muted" style={{ margin: 0 }}>
                {`${fmt(p.includedConversations)} محادثة بالشهر، وبعدها ${p.overageSar == null ? "يحول لك المحادثات الجديدة" : `${p.overageSar} ريال للمحادثة`}. ${p.marketers === 1 ? "مسوق واحد" : `حتى ${p.marketers} مسوقين`}، و${p.whatsappNumbers === 1 ? "رقم واتساب واحد" : `حتى ${p.whatsappNumbers} أرقام واتساب`}`}
              </p>
              <button className="btn primary" disabled={!!busy || current} onClick={() => choose(p.id)}>
                {current ? "باقتك الحالية" : busy === p.id ? "جار فتح صفحة الدفع…" : "اشترك"}
              </button>
            </div>
          );
        })}
      </div>
      <details className="card">
        <summary>الرسوم والدفع</summary>
        <ul style={{ margin: "10px 0 0", paddingInlineStart: 18 }}>
          <li>كل عميل خلال 24 ساعة محادثة وحدة، مهما كان عدد الرسائل</li>
          <li>رسوم واتساب تدفعها لميتا مباشرة</li>
          <li>بلا رسوم تأسيس وبلا عقد، وتغير باقتك متى ما تبي</li>
          <li>الدفع عبر ميسر: مدى وفيزا وماستركارد وApple Pay، وما نحفظ بيانات بطاقتك</li>
        </ul>
      </details>

      <div className="card">
        <h2>الفواتير</h2>
        {invoices.length === 0 ? <p className="small muted">لا فواتير بعد.</p> : (
          <Table head={["الرقم", "الوصف", b.vatPercent > 0 ? "المبلغ شامل الضريبة" : "المبلغ", "الحالة", ""]}>
              {invoices.map((i) => (
                <tr key={i.id}>
                  <td className="mono small">{i.number}</td>
                  <td className="small">{i.description}</td>
                  <td>{sar(i.totalHalalas)} ريال</td>
                  <td>
                    <InvoiceStatus i={i} />
                    {i.status === "DUE" && i.lastFailureReason && <><br /><span className="small err">رفضت آخر محاولة: {failureText(i.lastFailureReason)}</span></>}
                  </td>
                  <td>
                    {i.status === "DUE" && i.totalHalalas > 0 && (
                      <button className="btn" disabled={!!busy} onClick={() => pay(i)}>{busy === i.id ? "جار الفتح…" : "ادفع"}</button>
                    )}
                    {(i.status === "PAID" || i.status === "REFUNDED") && i.totalHalalas > 0 && <Link className="btn" href={`/receipt/${i.id}`}>الإيصال</Link>}
                  </td>
                </tr>
              ))}
            </Table>
        )}
      </div>
    </>
  );
}

function InvoiceStatus({ i }: { i: Invoice }) {
  if (i.status === "REFUNDED") return <Status tone="idle">مستردة</Status>;
  if (i.status === "PAID") {
    return (
      <>
        <Status tone="ok">مدفوعة</Status>
        {i.refundedHalalas > 0 && <><br /><span className="small muted">استرد {sar(i.refundedHalalas)} ريال</span></>}
      </>
    );
  }
  if (i.status === "DUE") return <Status tone="warn">مستحقة</Status>;
  return <Status tone="idle">ملغاة</Status>;
}

/** Moyasar's reasons are short English codes or sentences; the common ones in Arabic. */
function failureText(reason: string): string {
  const r = reason.toLowerCase();
  if (r.includes("insufficient")) return "الرصيد غير كاف";
  if (r.includes("expired")) return "البطاقة منتهية";
  if (r.includes("3d") || r.includes("authentication")) return "لم يكتمل التحقق من البنك";
  if (r.includes("declined") || r.includes("do not honor") || r.includes("rejected")) return "رفضها البنك";
  if (r.includes("country")) return "البطاقة من دولة غير مقبولة";
  return reason;
}
