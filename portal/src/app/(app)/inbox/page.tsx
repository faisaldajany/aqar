"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useCallback, useEffect, useRef, useState } from "react";
import { MessageBody } from "@/components/MessageBody";
import { useHas, useOwner } from "../session";
import { api, ApiError, fmt, PURPOSE_LABELS, riyadhDay, riyadhTime, TEMP_LABELS, timeAr, windowOpen, type Conversation, type ConversationDetails, type Marketer, type Message, type Shortlist } from "@/lib/api";
import { Status } from "@/components/Status";
import { usePoll } from "@/lib/usePoll";
import { t, said } from "@/lib/i18n";
import { named, namedList } from "@/lib/names";

const WHO: Record<Message["sender"], string> = { CUSTOMER: t("العميل"), AGENT: t("الوكيل"), HUMAN: t("المكتب"), SYSTEM: t("النظام") };

export default function InboxPage() {
  return <Suspense fallback={null}><Inbox /></Suspense>;
}

function Inbox() {
  const params = useSearchParams();
  const [q, setQ] = useState("");
  const [number, setNumber] = useState("");
  const [list, setList] = useState<Conversation[]>([]);
  const [older, setOlder] = useState<Conversation | null>(null); // opened from a link, not among the latest
  const [active, setActive] = useState<string | null>(null);
  const [messages, setMessages] = useState<Message[] | null>(null); // null while a chat is opening
  const [error, setError] = useState("");
  const [text, setText] = useState("");
  const [sending, setSending] = useState(false);
  const open = useRef<string | null>(null); // the chat on the screen: an answer for another one came too late
  const bottom = useRef<HTMLDivElement>(null);

  const loadList = useCallback(async () => {
    const l = await api<Conversation[]>("/conversations");
    setList(l);
    const linked = params.get("c");
    if (linked && !l.some((c) => c.id === linked)) setOlder(await api<Conversation>(`/conversations/${linked}`).catch(() => null));
    setActive((a) => a ?? linked ?? l[0]?.id ?? null);
  }, [params]);

  const loadThread = useCallback(async (id: string) => {
    const m = await api<Message[]>(`/conversations/${id}/messages`);
    if (open.current === id) setMessages(m);
  }, []);

  useEffect(() => { void loadList().catch(() => setError(t("تعذر تحميل المحادثات"))); }, [loadList]);
  usePoll(() => loadList().catch(() => undefined), 5000);

  // Another chat: nothing of the last one stays, above all not a reply half written to someone else.
  useEffect(() => {
    open.current = active;
    setMessages(null);
    setText("");
    setError("");
    if (active) void loadThread(active).catch(() => setError(t("تعذر تحميل المحادثة")));
  }, [active, loadThread]);
  usePoll(() => (active ? loadThread(active).catch(() => undefined) : undefined), 4000);

  useEffect(() => { const box = bottom.current?.parentElement; if (box) box.scrollTop = box.scrollHeight; }, [messages?.length]);

  const conv = list.find((c) => c.id === active) ?? (older?.id === active ? older : undefined);
  const needle = q.trim();
  const numbers = [...new Map(list.filter((c) => c.numberId).map((c) => [c.numberId!, c.numberLabel ?? t("واتساب")]))];
  const mine = number ? list.filter((c) => c.numberId === number) : list;
  const shown = needle ? mine.filter((c) => (c.name ?? "").includes(needle) || c.waId.includes(needle) || (c.lastBody ?? "").includes(needle)) : mine;

  async function toggleAgent() {
    if (!conv) return;
    await api(`/conversations/${conv.id}/${conv.agentActive ? "takeover" : "resume"}`, { method: "POST" });
    await loadList();
  }

  async function send(e: FormEvent) {
    e.preventDefault();
    if (!conv || !text.trim() || sending) return;
    setError("");
    setSending(true);
    try {
      await api(`/conversations/${conv.id}/messages`, { method: "POST", json: { text } });
      if (open.current === conv.id) setText("");
      await Promise.all([loadThread(conv.id), loadList()]);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذر الإرسال"));
    } finally {
      setSending(false);
    }
  }

  return (
    <>
      <h1>{t("المحادثات")}</h1>
      {error && <p className="err" role="alert">{error}</p>}
      <div className="inbox with-side">
        <div className="list">
          <input className="search" type="search" aria-label={t("بحث في المحادثات")} placeholder={t("بحث بالاسم أو الرقم أو النص")} value={q} onChange={(e) => setQ(e.target.value)} />
          {numbers.length > 1 && (
            <select className="numpick" aria-label={t("رقم واتساب")} value={number} onChange={(e) => setNumber(e.target.value)}>
              <option value="">{t("كل الأرقام")}</option>
              {numbers.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
            </select>
          )}
          {list.length === 0 && <p className="small muted" style={{ padding: 14 }}>{t("لا محادثات بعد")}</p>}
          {shown.map((c) => (
            <button key={c.id} className="item" aria-current={c.id === active} onClick={() => setActive(c.id)}>
              <span className="row" style={{ justifyContent: "space-between" }}>
                <b>{c.name || c.waId}</b>
                <Status tone={c.agentActive ? "plain" : "ok"}>{c.agentActive ? t("يرد الوكيل") : t("المكتب يرد")}</Status>
              </span>
              <span className="last">{c.lastBody ?? ""}</span>
              {numbers.length > 1 && !number && c.numberLabel && <span className="onnumber">{c.numberLabel}</span>}
            </button>
          ))}
        </div>
        <div className="thread">
          {conv ? (
            <>
              <div className="thread-head">
                <div><b>{conv.name || t("عميل")}</b> <span className="mono small muted">{conv.waId}</span>{numbers.length > 1 && conv.numberLabel && <span className="small muted">{t` على ${conv.numberLabel}`}</span>}</div>
                <button className="btn" onClick={toggleAgent}>{conv.agentActive ? t("تول المحادثة") : t("أعدها للوكيل")}</button>
              </div>
              <div className="msgs">
                {messages?.length === 0 && <p className="small muted">{t("لا رسائل مع هذا العميل")}</p>}
                {messages?.map((m) => (
                  <div key={m.id} className={`msg m-${m.sender}`}>
                    <span className="who">{WHO[m.sender]}</span>
                    <MessageBody m={m} />
                    {m.status === "failed" && <p className="notsent">{m.error ? t`ما وصلت: ${said(m.error)}` : t("ما وصلت")}</p>}
                    <time>{timeAr(m.createdAt)}</time>
                  </div>
                ))}
                <div ref={bottom} />
              </div>
              <form className="compose" onSubmit={send}>
                <input type="text" aria-label={t("اكتب ردا")} value={text} onChange={(e) => setText(e.target.value)}
                  placeholder={windowOpen(conv.lastInboundAt) ? t("اكتب ردا باسم المكتب") : t("انتهت نافذة 24 ساعة: لا يسمح إلا بقالب معتمد")}
                  disabled={!windowOpen(conv.lastInboundAt)} />
                <button className="btn primary" disabled={!windowOpen(conv.lastInboundAt) || !text.trim() || sending}>{t("إرسال")}</button>
              </form>
            </>
          ) : (
            <p className="muted" style={{ padding: 16 }}>{t("اختر محادثة")}</p>
          )}
        </div>
        {conv && <LeadPanel key={conv.id} id={conv.id} onChanged={loadList} />}
      </div>
    </>
  );
}

/** The properties the customer sent their family, and what they said. */
function Family({ id }: { id: string }) {
  const [l, setL] = useState<Shortlist | null>(null);
  useEffect(() => { api<Shortlist>(`/conversations/${id}/shortlist`).then(setL).catch(() => undefined); }, [id]);
  if (!l?.url) return null;
  return (
    <div>
      <h3><a href={l.url} target="_blank" rel="noopener noreferrer">{t("قائمة العائلة")}</a></h3>
      {l.items.map((x) => <p key={x.listingId} className="small" style={{ margin: "2px 0" }}><b>{named(x.listing)}</b>
        {!x.liked && !x.disliked ? t("، ما قالوا رأيهم") : `${x.liked ? t`، عجب ${x.liked}` : ""}${x.disliked ? t`، ما عجب ${x.disliked}` : ""}`}</p>)}
    </div>
  );
}

function LeadPanel({ id, onChanged }: { id: string; onChanged: () => Promise<void> }) {
  const owner = useOwner();
  const [d, setD] = useState<ConversationDetails | null>(null);
  const [marketers, setMarketers] = useState<Marketer[]>([]);
  const [pick, setPick] = useState("");
  const [erase, setErase] = useState(false);
  const deposits = useHas("DEPOSITS");
  const load = useCallback(() => api<ConversationDetails>(`/conversations/${id}/details`).then(setD).catch(() => undefined), [id]);
  useEffect(() => { void load(); }, [load]);
  usePoll(load, 10000);
  useEffect(() => { if (owner) api<Marketer[]>("/marketers").then((m) => setMarketers(m.filter((x) => x.active))).catch(() => undefined); }, [owner]);

  async function assign() {
    if (!pick) return;
    await api(`/conversations/${id}/assign`, { method: "POST", json: { marketerId: pick } });
    setPick("");
    await Promise.all([load(), onChanged()]);
  }

  if (!d) return <aside className="leadside"><p className="small muted">…</p></aside>;
  const l = d.lead;
  const open = l.temperature ? TEMP_LABELS[l.temperature] : null;
  const budget = l.budgetMax ? (l.budgetMin ? `${fmt(l.budgetMin)} – ${fmt(l.budgetMax)}` : t`حتى ${fmt(l.budgetMax)}`) : null;
  return (
    <aside className="leadside" aria-label={t("بطاقة العميل")}>
      <div>
        <div className="row" style={{ justifyContent: "space-between" }}><h3>{t("بطاقة العميل")}</h3>{open && <Status tone={open[1]}>{open[0]}</Status>}</div>
        {Object.keys(l).length === 0 ? <p className="small muted">{t("ما ذكر طلبه حتى الآن")}</p> : (
          <dl>
            {l.customerName && <><dt>{t("الاسم")}</dt><dd>{l.customerName}</dd></>}
            {l.purpose && <><dt>{t("الغرض")}</dt><dd>{PURPOSE_LABELS[l.purpose] ?? l.purpose}</dd></>}
            {l.propertyType && <><dt>{t("النوع")}</dt><dd>{t(l.propertyType)}</dd></>}
            {l.districts && <><dt>{t("الأحياء")}</dt><dd>{namedList(l.districts)}</dd></>}
            {budget && <><dt>{t("الميزانية")}</dt><dd>{budget}</dd></>}
            {l.payment && <><dt>{t("الدفع")}</dt><dd>{l.payment === "CASH" ? t("كاش") : l.payment === "FINANCE" ? t("تمويل") : l.payment}</dd></>}
            {l.timeline && <><dt>{t("متى")}</dt><dd>{l.timeline}</dd></>}
            {l.notes && <><dt>{t("ملاحظات")}</dt><dd>{l.notes}</dd></>}
          </dl>
        )}
      </div>
      {d.bookings.length > 0 && (
        <div>
          <h3>{t("المواعيد")}</h3>
          {d.bookings.map((b) => <p key={b.id} className="small" style={{ margin: "2px 0" }}>{riyadhDay(b.startsAt)} {riyadhTime(b.startsAt)} · {named(b.listing)}</p>)}
        </div>
      )}
      <Family id={id} />
      {d.handoffs.length > 0 && (
        <div>
          <h3>{t("التحويلات")}</h3>
          {d.handoffs.map((h) => <p key={h.id} className="small" style={{ margin: "2px 0", whiteSpace: "pre-wrap" }}>{h.marketer ? t`إلى ${h.marketer}: ` : ""}{h.summary}</p>)}
        </div>
      )}
      {owner && <><div>
        <h3>{t("حول لمسوق")}</h3>
        <div className="row">
          <select aria-label={t("اختر مسوقا")} value={pick} onChange={(e) => setPick(e.target.value)} style={{ flex: 1 }}>
            <option value="">{t("اختر")}</option>
            {marketers.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
          </select>
          <button className="btn" disabled={!pick} onClick={assign}>{t("حول")}</button>
        </div>
      </div>
      {deposits && <Link className="btn" href={`/commissions?deposit=${id}`}>{t("سجل عربون")}</Link>}
      <div>
        <h3>{t("بيانات العميل")}</h3>
        {!erase ? <button className="btn" onClick={() => setErase(true)}>{t("حذف بيانات العميل بطلبه")}</button> : (
          <div className="row">
            <button className="btn" style={{ color: "var(--bad)" }} onClick={async () => {
              await api(`/conversations/${id}/personal-data`, { method: "DELETE" });
              setErase(false);
              await Promise.all([load(), onChanged()]);
            }}>{t("تأكيد الحذف النهائي")}</button>
            <button className="btn" onClick={() => setErase(false)}>{t("إلغاء")}</button>
          </div>
        )}
        {erase && <p className="small muted">{t("يحذف الرسائل والاسم والطلب نهائيا")}</p>}
      </div></>}
    </aside>
  );
}
