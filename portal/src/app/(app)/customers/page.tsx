"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Upgrade } from "@/components/Upgrade";
import { useHas, useOwner } from "../session";
import { api, ApiError, latinDigits, type FollowUpState, TEMP_LABELS } from "@/lib/api";
import { demoOn } from "@/lib/demo";
import { Status } from "@/components/Status";
import { Few } from "@/components/Few";
import { t, locale } from "@/lib/i18n";
import { namedList } from "@/lib/names";

type Stage = "NEW" | "CONTACTED" | "VIEWING" | "WON" | "LOST";
type Temperature = "HOT" | "WARM" | "COLD";

type Customer = {
  conversationId: string; name: string | null; phone: string | null; purpose: "SALE" | "RENT" | null; propertyType: string | null;
  districts: string | null; budgetMin: number | null; budgetMax: number | null; payment: string | null; timeline: string | null;
  notes: string | null; temperature: Temperature; stage: Stage; stageAuto: boolean; stageAt: string | null; dealValue: number | null;
  lostReason: string | null; marketerId: string | null; marketer: string | null; createdAt: string; lastMessageAt: string | null;
  bookings: number; imported?: boolean; mayWrite?: boolean;
};
type Page = {
  customers: Customer[]; total: number; stages: Record<"ALL" | Stage, number>; types: string[];
  marketers: { id: string; name: string }[]; truncated: boolean;
};

const STAGES: [Stage | "ALL", string][] = [
  ["ALL", t("الكل")], ["NEW", t("جديد")], ["CONTACTED", t("تواصلنا")], ["VIEWING", t("عاين")], ["WON", t("تمت الصفقة")], ["LOST", t("لم تتم")],
];
const STAGE_LABEL: Record<Stage, string> = { NEW: t("جديد"), CONTACTED: t("تواصلنا"), VIEWING: t("عاين"), WON: t("تمت الصفقة"), LOST: t("لم تتم") };
const PAYMENT: Record<string, string> = { CASH: t("كاش"), FINANCE: t("تمويل"), INSTALLMENTS: t("أقساط") };

const sarFmt = (n: number) => t`${Math.round(n).toLocaleString("en-US")} ريال`;
function budget(c: Customer): string {
  if (c.budgetMax == null && c.budgetMin == null) return "";
  if (c.budgetMin != null && c.budgetMax != null && c.budgetMin !== c.budgetMax) {
    return `${Math.round(c.budgetMin).toLocaleString("en-US")} – ${sarFmt(c.budgetMax)}`;
  }
  return t`حتى ${sarFmt((c.budgetMax ?? c.budgetMin)!)}`;
}
function ago(iso: string | null): string {
  if (!iso) return "";
  const d = new Date(iso);
  const day = (x: Date) => x.toLocaleDateString("en-CA", { timeZone: "Asia/Riyadh" });
  const today = day(new Date()), that = day(d);
  if (that === today) return t`اليوم ${d.toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit", timeZone: "Asia/Riyadh" })}`;
  const days = Math.round((new Date(today).getTime() - new Date(that).getTime()) / 86_400_000);
  if (days === 1) return t("أمس");
  if (days < 7) return t`قبل ${days} أيام`;
  return d.toLocaleDateString(locale(), { day: "numeric", month: "long", timeZone: "Asia/Riyadh" });
}

/** In the demo the file is made in the browser. */
async function demoDownload(query: string) {
  const { demoCustomersCsv } = await import("@/lib/demo-office");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(demoCustomersCsv(query));
  a.download = "hidaa-demo-customers.csv";
  a.click();
  URL.revokeObjectURL(a.href);
}

export default function CustomersPage() {
  return <Suspense fallback={null}><Customers /></Suspense>;
}

function Customers() {
  const owner = useOwner(), reach = useHas("REACH_OUT");
  const params = useSearchParams();
  const [stage, setStage] = useState<Stage | "ALL">((params.get("stage") as Stage) || "ALL");
  const [f, setF] = useState({
    q: "", temperature: params.get("temperature") ?? "", purpose: "", type: "", district: "", marketer: "", minBudget: "", maxBudget: "",
  });
  const [q, setQ] = useState("");
  const [data, setData] = useState<Page | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [showFilters, setShowFilters] = useState(false);

  // Typing in the search box waits a moment before asking the server.
  useEffect(() => {
    const one = setTimeout(() => setF((x) => (x.q === q ? x : { ...x, q })), 300);
    return () => clearTimeout(one);
  }, [q]);

  const query = useMemo(() => {
    const p = new URLSearchParams();
    Object.entries(f).forEach(([k, v]) => { if (v.trim()) p.set(k, k.endsWith("Budget") ? latinDigits(v).replace(/[^\d]/g, "") : v.trim()); });
    if (stage !== "ALL") p.set("stage", stage);
    return p.toString();
  }, [f, stage]);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setData(await api<Page>(`/customers${query ? `?${query}` : ""}`));
      setError("");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر تحميل العملاء"));
    } finally {
      setLoading(false);
    }
  }, [query]);
  useEffect(() => { void load(); }, [load]);

  function replace(c: Customer) {
    setData((d) => d && { ...d, customers: d.customers.map((x) => (x.conversationId === c.conversationId ? c : x)) });
    void load(); // the tab counts, and the row leaves a tab it no longer belongs to
  }

  const set = (k: keyof typeof f) => (v: string) => setF((x) => ({ ...x, [k]: v }));
  const active = Object.entries(f).filter(([k, v]) => k !== "q" && v).length;

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between", alignItems: "flex-end" }}>
        <div>
          <h1>{t("العملاء")}</h1>
        </div>
        <div className="row">
        {owner && <Link className="btn primary" href="/customers/import">{t("أضف عملاءك القدام")}</Link>}
        {owner && <a className="btn" href={`/api/customers/export${query ? `?${query}` : ""}`} download onClick={(e) => { if (demoOn()) { e.preventDefault(); void demoDownload(query); } }}>{t("تنزيل Excel")}</a>}
        </div>
      </div>

      <div className="tabs" role="tablist" aria-label={t("مرحلة العميل")}>
        {STAGES.map(([s, label]) => (
          <button key={s} type="button" role="tab" className="tab" aria-selected={stage === s} onClick={() => setStage(s)}>
            {label} <span className="small muted">{data?.stages[s] ?? ""}</span>
          </button>
        ))}
      </div>

      <div className="card custfilters">
        <div className="row">
          <input type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t("ابحث بالاسم أو الجوال أو الحي")} aria-label={t("بحث")} style={{ flex: "1 1 220px" }} />
          <select value={f.temperature} onChange={(e) => set("temperature")(e.target.value)} aria-label={t("الجدية")} style={{ flex: "0 1 150px" }}>
            <option value="">{t("كل الجدية")}</option><option value="HOT">{t("جاد")}</option><option value="WARM">{t("مهتم")}</option><option value="COLD">{t("يستكشف")}</option>
          </select>
          <button type="button" className="btn" aria-expanded={showFilters} onClick={() => setShowFilters((v) => !v)}>{t`فلاتر${active > 0 ? ` (${active})` : ""}`}</button>
        </div>
        {showFilters && (
          <div className="custgrid">
            <label className="f">{t("الطلب")}
              <select value={f.purpose} onChange={(e) => set("purpose")(e.target.value)}>
                <option value="">{t("الكل")}</option><option value="SALE">{t("شراء")}</option><option value="RENT">{t("إيجار")}</option>
              </select>
            </label>
            <label className="f">{t("نوع العقار")}
              <select value={f.type} onChange={(e) => set("type")(e.target.value)}>
                <option value="">{t("الكل")}</option>{data?.types.map((one) => <option key={one} value={one}>{one}</option>)}
              </select>
            </label>
            <label className="f">{t("الحي")}
              <input value={f.district} onChange={(e) => set("district")(e.target.value)} />
            </label>
            {owner && <label className="f">{t("المسوق")}
              <select value={f.marketer} onChange={(e) => set("marketer")(e.target.value)}>
                <option value="">{t("الكل")}</option><option value="none">{t("بلا مسوق")}</option>
                {data?.marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
              </select>
            </label>}
            <label className="f">{t("الميزانية من")}
              <input inputMode="numeric" value={f.minBudget} onChange={(e) => set("minBudget")(e.target.value)} placeholder={t("ريال")} />
            </label>
            <label className="f">{t("الميزانية إلى")}
              <input inputMode="numeric" value={f.maxBudget} onChange={(e) => set("maxBudget")(e.target.value)} placeholder={t("ريال")} />
            </label>
            {active > 0 && (
              <button type="button" className="linkbtn" onClick={() => setF((x) => ({ ...x, temperature: "", purpose: "", type: "", district: "", marketer: "", minBudget: "", maxBudget: "" }))}>
                {t("مسح الفلاتر")}
              </button>
            )}
          </div>
        )}
      </div>

      {error && <p className="err" role="alert">{error}</p>}
      {!data ? <p className="muted">{t("جار التحميل…")}</p> : data.customers.length === 0 ? (
        <section className="card emptystate">
          <h2>{data.stages.ALL === 0 && !query ? t("لا عملاء بعد") : t("لا عملاء مطابقون")}</h2>
        </section>
      ) : (
        <Few key={query} kind="list" as="ul" className={loading ? "custlist loading" : "custlist"} aria-busy={loading}>
          {data.customers.map((c) => <Row key={c.conversationId} c={c} onSaved={replace} />)}
        </Few>
      )}
      {data && data.total > data.customers.length && (
        <p className="small muted">{t`يظهر أول ${data.customers.length} من ${data.total}.`}</p>
      )}
      {owner && (reach ? <FollowUps /> : <Upgrade feature="REACH_OUT" />)}
    </>
  );
}

/** The automatic check-in with serious customers who stopped replying. */
function FollowUps() {
  const [s, setS] = useState<FollowUpState | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { api<FollowUpState>("/customers/followups").then(setS).catch(() => undefined); }, []);
  if (!s) return null;

  async function change(v: string) {
    setBusy(true);
    setError("");
    try {
      setS(await api<FollowUpState>("/customers/followups", { method: "PUT", json: { days: v ? Number(v) : null } }));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="card" aria-labelledby="fu-h" style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      <div className="followups">
        <div>
          <h2 id="fu-h">{t("المتابعة التلقائية")}</h2>
        </div>
        <select aria-label={t("المتابعة التلقائية")} value={s.days ?? ""} disabled={busy} onChange={(e) => void change(e.target.value)}>
          <option value="">{t("متوقفة")}</option>
          {[2, 3, 5, 7, 14].map((d) => <option key={d} value={d}>{t`بعد ${d === 2 ? t("يومين") : d <= 10 ? t`${d} أيام` : t`${d} يوما`} من التوقف`}</option>)}
        </select>
      </div>
      {s.days != null && s.templateStatus !== "APPROVED" && (
        <p className="small" role="status">{t`تبدأ الرسائل بعد أن تعتمد Meta قالب «المتابعة» على رقمكم${s.templateStatus === "REJECTED" ? t(" (رفض: راجع صفحة ربط واتساب)") : t(" (عادة خلال دقائق إلى ساعات)")}.`}</p>
      )}
      {s.sentLast30Days > 0 && <p className="small muted">{t`أرسلت ${s.sentLast30Days} متابعة في آخر 30 يوما`}</p>}
      {error && <p className="err" role="alert">{error}</p>}
    </section>
  );
}

function Row({ c, onSaved }: { c: Customer; onSaved: (c: Customer) => void }) {
  const [editing, setEditing] = useState<Stage | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const value = useRef<HTMLInputElement>(null);

  async function save(stage: Stage, extra: { dealValue?: number | null; lostReason?: string | null } = {}) {
    setBusy(true);
    setError("");
    try {
      onSaved(await api<Customer>(`/customers/${c.conversationId}/stage`, { method: "POST", json: { stage, ...extra } }));
      setEditing(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
    } finally {
      setBusy(false);
    }
  }

  function pick(s: Stage) {
    if (s === "WON" || s === "LOST") setEditing(s);
    else void save(s);
  }

  function submitDetail(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const v = String(new FormData(e.currentTarget).get("detail") ?? "").trim();
    if (editing === "WON") {
      const n = latinDigits(v).replace(/[^\d.]/g, "");
      void save("WON", { dealValue: n ? Number(n) : null });
    } else if (editing === "LOST") {
      void save("LOST", { lostReason: v || null });
    }
  }

  const need = [c.propertyType && t(c.propertyType), c.purpose === "SALE" ? t("للشراء") : c.purpose === "RENT" ? t("للإيجار") : null].filter(Boolean).join(" ");
  const [tLabel, tCls] = TEMP_LABELS[c.temperature];
  return (
    <li className="custrow">
      <div className="who">
        <Link href={`/inbox?c=${c.conversationId}`} className="name">{c.name || t("عميل بلا اسم")}</Link>
        {c.phone && <bdi className="mono small muted">{c.phone}</bdi>}
      </div>
      <div className="need small">
        <span>{need || <span className="muted">{t("لم يحدد طلبه بعد")}</span>}{c.districts ? ` · ${namedList(c.districts)}` : ""}</span>
        {(budget(c) || c.payment) && <span className="muted">{[budget(c), c.payment ? PAYMENT[c.payment] : null].filter(Boolean).join(" · ")}</span>}
      </div>
      <div className="meta small">
        <Status tone={tCls}>{tLabel}</Status>
        {c.imported && <span className="muted">{t("من ملفك")}</span>}
        <span className="muted">{c.marketer ?? t("بلا مسوق")}</span>
        <span className="muted">{ago(c.lastMessageAt ?? c.createdAt)}</span>
      </div>
      <div className="stagecell">
        <select aria-label={t`مرحلة ${c.name ?? t("العميل")}`} value={editing ?? c.stage} disabled={busy}
                onChange={(e) => pick(e.target.value as Stage)} className={`stage s-${(editing ?? c.stage).toLowerCase()}`}>
          {(Object.keys(STAGE_LABEL) as Stage[]).map((s) => <option key={s} value={s}>{STAGE_LABEL[s]}</option>)}
        </select>
        {!editing && c.stage === "WON" && c.dealValue != null && <span className="small">{sarFmt(c.dealValue)}</span>}
        {!editing && c.stage === "LOST" && c.lostReason && <span className="small muted">{c.lostReason}</span>}
        {!editing && c.stageAuto && <span className="small muted" title={t("من المحادثة: رد أحد من المكتب، أو حجز موعد أو تمت معاينة")}>{t("حددها حداء")}</span>}
        {editing && (
          <form className="stagedetail" onSubmit={submitDetail}>
            <input ref={value} name="detail" autoFocus inputMode={editing === "WON" ? "numeric" : "text"}
                   placeholder={editing === "WON" ? t("قيمة الصفقة بالريال (اختياري)") : t("السبب (اختياري)")} aria-label={editing === "WON" ? t("قيمة الصفقة") : t("السبب")} />
            <div className="row">
              <button className="btn primary" disabled={busy}>{t("حفظ")}</button>
              <button type="button" className="btn" disabled={busy} onClick={() => setEditing(null)}>{t("إلغاء")}</button>
            </div>
          </form>
        )}
        {error && <span className="err" role="alert">{error}</span>}
      </div>
    </li>
  );
}
