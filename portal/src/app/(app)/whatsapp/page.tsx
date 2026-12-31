"use client";

import { useEffect, useRef, useState } from "react";
import { api } from "@/lib/api";
import { Notice } from "@/lib/errors";
import { ErrorNote } from "@/components/Form";
import { useSession } from "../session";
import { Numbers } from "./Numbers";
import { MissedCalls } from "./MissedCalls";
import { TemplateStatus, type TemplateRow } from "@/components/TemplateStatus";
import { FirstMessageStep, WhatsAppSetupGuide, type WaSetup } from "@/components/WhatsAppSetup";
import { t } from "@/lib/i18n";

type Config = { mode: "mock" | "cloud"; appId: string; configId: string; graphVersion: string };

type SignupInfo = { wabaId?: string; phoneNumberId?: string; coexistence: boolean };

/** Why Meta's window ended without a number: its own error, the screen it was closed on, or no word from it at all. */
type Stopped = { error?: string; step?: string } | null;

declare global {
  interface Window {
    FB?: {
      init: (o: Record<string, unknown>) => void;
      login: (cb: (r: { authResponse?: { code?: string } }) => void, o: Record<string, unknown>) => void;
    };
    fbAsyncInit?: () => void;
  }
}

/** What to tell the office. Silence means Meta did not know this address or the window was blocked, which the team must see. */
function whyNot(s: Stopped): Notice {
  if (s?.error) return new Notice("system", t`رفضت Meta الربط: ${s.error}`);
  if (s) return new Notice("blocked", t("أغلقت نافذة Meta قبل اكتمال الربط. أعد المحاولة وأكمل كل الخطوات"));
  return new Notice("system", t`ما وصل رد من نافذة Meta على ${window.location.host}. أعد المحاولة، وإذا تكرر أبلغنا`);
}

/**
 * Meta Embedded Signup with WhatsApp Business app coexistence. The SDK reports the WABA and phone
 * number ids through a postMessage event and the auth code through FB.login's callback; both are
 * sent to the backend, which finishes the exchange. See docs/meta-integration.md.
 */
export default function WhatsAppPage() {
  const { me, refresh } = useSession();
  const [config, setConfig] = useState<Config | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [templates, setTemplates] = useState<TemplateRow[]>([]);
  const [syncing, setSyncing] = useState(false);
  const [setup, setSetup] = useState<WaSetup | null>(null);
  const [setupFailed, setSetupFailed] = useState(false);

  useEffect(() => {
    api<WaSetup>("/whatsapp/setup").then(setSetup).catch(() => setSetupFailed(true));
  }, [me.whatsapp.connected]);

  // Connected and waiting for the first customer message: check every few seconds while the page is open.
  const waitingForMessage = me.whatsapp.connected && setup?.current === "test";
  useEffect(() => {
    if (!waitingForMessage) return;
    const one = setInterval(() => {
      if (document.visibilityState === "visible") api<WaSetup>("/whatsapp/setup").then(setSetup).catch(() => undefined);
    }, 6000);
    return () => clearInterval(one);
  }, [waitingForMessage]);

  useEffect(() => {
    if (me.whatsapp.connected) api<TemplateRow[]>("/whatsapp/templates").then(setTemplates).catch(() => undefined);
  }, [me.whatsapp.connected]);

  async function syncTemplates() {
    setSyncing(true);
    try {
      setTemplates(await api<TemplateRow[]>("/whatsapp/templates/sync", { method: "POST" }));
    } catch {
      // the list stays as it was
    } finally {
      setSyncing(false);
    }
  }
  const info = useRef<SignupInfo>({ coexistence: true });
  const stopped = useRef<Stopped>(null);

  useEffect(() => {
    api<Config>("/whatsapp/config").then(setConfig).catch(setError);
  }, []);

  useEffect(() => {
    if (config?.mode !== "cloud" || !config.appId) return;
    window.fbAsyncInit = () => window.FB?.init({ appId: config.appId, autoLogAppEvents: true, xfbml: true, version: config.graphVersion });
    if (!document.getElementById("facebook-jssdk")) {
      const s = document.createElement("script");
      s.id = "facebook-jssdk";
      s.src = "https://connect.facebook.net/en_US/sdk.js";
      s.async = true;
      s.crossOrigin = "anonymous";
      document.body.appendChild(s);
    }
    const onMessage = (event: MessageEvent) => {
      if (!/(^|\.)facebook\.com$/.test(new URL(event.origin).hostname)) return;
      try {
        const data = typeof event.data === "string" ? JSON.parse(event.data) : event.data;
        if (data?.type !== "WA_EMBEDDED_SIGNUP") return;
        if (data.data?.error_message) {
          stopped.current = { error: String(data.data.error_message) };
        } else if (data.event === "FINISH" || data.event === "FINISH_WHATSAPP_BUSINESS_APP_ONBOARDING") {
          info.current = {
            wabaId: data.data?.waba_id,
            phoneNumberId: data.data?.phone_number_id,
            coexistence: data.event === "FINISH_WHATSAPP_BUSINESS_APP_ONBOARDING",
          };
        } else if (data.event === "CANCEL") {
          stopped.current = { step: String(data.data?.current_step ?? "") };
        }
      } catch {
        /* not a signup message */
      }
    };
    window.addEventListener("message", onMessage);
    return () => window.removeEventListener("message", onMessage);
  }, [config]);

  async function finish(code: string | null) {
    setBusy(true);
    setError(null);
    try {
      await api("/whatsapp/connect", { method: "POST", json: { code, ...info.current } });
      info.current = { coexistence: true };
      await refresh();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  }

  function connectWithMeta() {
    if (!window.FB || !config) {
      setError(new Notice("offline", t("لم تحمل نافذة Meta بعد. انتظر لحظة ثم أعد المحاولة، وإن استمر فعطل مانع الإعلانات لهذه الصفحة")));
      return;
    }
    stopped.current = null;
    setError(null);
    window.FB.login(
      (r) => {
        if (r.authResponse?.code) void finish(r.authResponse.code);
        else setTimeout(() => setError(whyNot(stopped.current)), 300); // its last word may come just after this
      },
      {
        config_id: config.configId,
        response_type: "code",
        override_default_response_type: true,
        extras: { setup: {}, featureType: "whatsapp_business_app_onboarding", sessionInfoVersion: "3" },
      },
    );
  }

  if (me.whatsapp.connected) {
    return (
      <>
        {/* Counted again after Meta's window closes on another number. */}
        <Numbers key={me.whatsapp.numbers} onChanged={refresh}
          add={<button type="button" className="btn primary" disabled={busy || !config} onClick={() => (config?.mode === "mock" ? void finish(null) : connectWithMeta())}>{busy ? t("جار الربط…") : t("أضف رقم")}</button>} />
        {error != null && <ErrorNote error={error} />}
        {setup && <FirstMessageStep state={setup} />}
        <MissedCalls />
        <TemplateStatus rows={templates} busy={syncing} onSync={syncTemplates} />
      </>
    );
  }

  const button = config?.mode === "mock" ? (
    <div className="row">
      <button className="btn primary" disabled={busy} onClick={() => finish(null)}>{t("ربط تجريبي")}</button>
      <span className="small muted">{t("وضع التطوير: لا اتصال بـ Meta.")}</span>
    </div>
  ) : (
    <button className="btn primary" disabled={busy || !config} onClick={connectWithMeta}>{t("اربط عبر Meta")}</button>
  );

  if (!setup) {
    // Without the guide (it failed to load), connecting still works.
    return (
      <div className="card wasetup">
        <h1>{t("اربط رقم واتساب المكتب")}</h1>
        {setupFailed ? button : <p className="muted">{t("جار التحميل…")}</p>}
        {error != null && <ErrorNote error={error} />}
      </div>
    );
  }
  return (
    <>
      <WhatsAppSetupGuide state={setup} onChange={setSetup} connect={button} />
      {error != null && <ErrorNote error={error} />}
    </>
  );
}
