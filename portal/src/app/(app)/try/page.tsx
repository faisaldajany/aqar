"use client";

import Link from "next/link";
import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { MessageBody } from "@/components/MessageBody";
import { api, ApiError, timeAr, type Message } from "@/lib/api";
import { t } from "@/lib/i18n";

const SUGGESTIONS = [
  t("السلام عليكم، عندكم شقة للإيجار؟"),
  t("أبي فيلا بالنرجس حدود مليونين كاش"),
  t("أبي أعاين بكرة العصر"),
  t("كم آخر سعر؟"),
  t("أبي أكلم المسوق"),
];

/** The office plays the customer and chats with its own agent, using its real listings and rules. */
export default function TryAgentPage() {
  const [messages, setMessages] = useState<Message[]>([]);
  const [text, setText] = useState("");
  const [waiting, setWaiting] = useState(false);
  const [error, setError] = useState("");
  const bottom = useRef<HTMLDivElement>(null);

  const load = useCallback(async () => {
    const r = await api<{ messages: Message[] }>("/sandbox");
    setMessages(r.messages);
    const last = r.messages[r.messages.length - 1];
    if (last && last.sender !== "CUSTOMER") setWaiting(false);
    return r.messages;
  }, []);

  useEffect(() => { void load().catch(() => setError(t("تعذر تحميل المحادثة"))); }, [load]);
  useEffect(() => {
    if (!waiting) return;
    const one = setInterval(() => void load().catch(() => undefined), 1500);
    const stop = setTimeout(() => { setWaiting(false); setError(t("لم يصل رد خلال 40 ثانية. حاول مرة أخرى")); }, 40000);
    return () => { clearInterval(one); clearTimeout(stop); };
  }, [waiting, load]);
  useEffect(() => { const box = bottom.current?.parentElement; if (box) box.scrollTop = box.scrollHeight; }, [messages.length, waiting]);

  async function send(value: string) {
    if (!value.trim() || waiting) return;
    setError("");
    try {
      await api("/sandbox/messages", { method: "POST", json: { text: value } });
      setText("");
      setWaiting(true);
      await load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t("تعذر الإرسال"));
    }
  }

  async function reset() {
    await api("/sandbox/reset", { method: "POST" });
    setMessages([]);
    setWaiting(false);
  }

  return (
    <>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>{t("جرب الوكيل")}</h1>
        </div>
        {messages.length > 0 && <button className="btn" onClick={reset}>{t("ابدأ محادثة جديدة")}</button>}
      </div>

      <div className="thread trychat">
        <div className="msgs" aria-live="polite">
          {messages.length === 0 && (
            <div className="tryempty">
              <p>{t("جرب وحدة")}</p>
              <div className="row">
                {SUGGESTIONS.map((s) => <button key={s} className="chip" onClick={() => send(s)}>{s}</button>)}
              </div>
              <p className="small muted">{t("ما عندك عقارات بعد؟")}{" "}<Link href="/listings">{t("أضف عقارا")}</Link></p>
            </div>
          )}
          {messages.map((m) => (
            <div key={m.id} className={`msg m-${m.sender}`}>
              <span className="who">{m.sender === "CUSTOMER" ? t("أنت (العميل)") : m.sender === "AGENT" ? t("الوكيل") : t("المكتب")}</span>
              <MessageBody m={m} />
              <time>{timeAr(m.createdAt)}</time>
            </div>
          ))}
          {waiting && <div className="msg m-AGENT typing" role="status" aria-label={t("الوكيل يكتب")}><i /><i /><i /></div>}
          <div ref={bottom} />
        </div>
        <form className="compose" onSubmit={(e: FormEvent) => { e.preventDefault(); void send(text); }}>
          <input type="text" aria-label={t("رسالتك كعميل")} placeholder={t("اكتب رسالة كأنك عميل")} value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} />
          <button className="btn primary" disabled={!text.trim() || waiting}>{t("إرسال")}</button>
        </form>
      </div>
      {error && <p className="err" role="alert">{error}</p>}
      <p className="small muted">{t("تنحسب من محادثات الشهر")}</p>
    </>
  );
}
