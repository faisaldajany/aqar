"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { AuthPage } from "@/components/AuthPage";
import { useLang } from "@/components/LangProvider";
import { DoneNote, ErrorNote, Field, Form, Submit } from "@/components/Form";
import { api, ApiError, type Me } from "@/lib/api";

/** After signup: type the 6-digit code from the email (or click its link) before using the portal. */
export default function VerifyEmailPage() {
  const router = useRouter();
  const { t, tx } = useLang();
  const [email, setEmail] = useState("");
  const [code, setCode] = useState("");
  const [resendError, setResendError] = useState<unknown>(null);
  const [note, setNote] = useState("");
  const [wait, setWait] = useState(60);

  useEffect(() => {
    api<Me>("/me").then((m) => {
      if (m.user.emailVerified !== false) router.replace("/dashboard");
      else setEmail(m.user.email);
    }).catch((e) => {
      if (e instanceof ApiError && e.status === 401) router.replace("/login");
    });
  }, [router]);

  useEffect(() => {
    if (wait <= 0) return;
    const id = setTimeout(() => setWait((w) => w - 1), 1000);
    return () => clearTimeout(id);
  }, [wait]);

  async function confirm() {
    setNote("");
    await api("/verify-email", { method: "POST", json: { code } });
    router.replace("/dashboard");
  }

  async function resend() {
    setResendError(null);
    setNote("");
    try {
      const r = await api<{ sent: boolean; verified: boolean }>("/verify-email/resend", { method: "POST" });
      if (r.verified) { router.replace("/dashboard"); return; }
      setNote(t("أرسلنا رمزا جديدا، والسابق توقف. إذا ما وصلك، راجع الرسائل غير المرغوبة"));
      setCode("");
      setWait(60);
    } catch (err) {
      setResendError(err);
    }
  }

  async function logout() {
    await api("/auth/logout", { method: "POST" }).catch(() => undefined);
    router.replace("/login");
  }

  return (
    <AuthPage>
      <Form className="authform" onSubmit={confirm} fieldFor={{ code_wrong: "code", bad_code: "code", code_expired: "code" }}
        validate={(): Record<string, string> => code.length === 6 ? {} : {
          code: code ? t`الرمز 6 أرقام، وكتبت ${code.length}.`
            : t("اكتب الرمز الذي وصلك في البريد"),
        }}>
        <h1>{t("أكد بريدك")}</h1>
        <p className="small">
          {tx("أرسلنا رمزا من 6 أرقام إلى {0}. اكتبه هنا، أو اضغط الزر في الرسالة", <b dir="ltr">{email || "…"}</b>)}
        </p>
        <Field name="code" label={t("رمز التحقق")}>
          <input inputMode="numeric" autoComplete="one-time-code" dir="ltr" maxLength={7}
                 value={code} onChange={(e) => setCode(e.target.value.replace(/[^0-9٠-٩]/g, "").slice(0, 6))}
                 style={{ fontSize: 26, letterSpacing: 8, textAlign: "center", fontFamily: "ui-monospace, Menlo, monospace" }}
                 placeholder="••••••" />
        </Field>
        <Submit busyLabel={t("جار التحقق…")}>{t("تأكيد")}</Submit>
        {note && <DoneNote>{note}</DoneNote>}
        {resendError != null && <ErrorNote error={resendError} />}
        <div className="row" style={{ justifyContent: "space-between" }}>
          <button type="button" className="linkbtn small" disabled={wait > 0} onClick={() => void resend()}>
            {wait > 0 ? t`أرسل الرمز مرة أخرى بعد ${wait} ث` : t("أرسل الرمز مرة أخرى")}
          </button>
          <button type="button" className="linkbtn small" onClick={() => void logout()}>{t("تسجيل الخروج")}</button>
        </div>
        <p className="small muted" style={{ margin: 0 }}>
          {t("البريد خطأ؟ سجل الخروج وأنشئ الحساب من جديد، أو راسلنا على support@hidaaco.com")}
        </p>
      </Form>
    </AuthPage>
  );
}
