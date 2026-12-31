"use client";

import Link from "next/link";
import { useState } from "react";
import { AuthPage } from "@/components/AuthPage";
import { useLang } from "@/components/LangProvider";
import { Field, Form, Submit } from "@/components/Form";
import { api } from "@/lib/api";
import { said } from "@/lib/i18n";

export default function ForgotPage() {
  const { t, tx } = useLang();
  const [sent, setSent] = useState("");

  async function send(f: FormData) {
    const email = String(f.get("email") ?? "").trim();
    const r = await api<{ message: string }>("/auth/forgot", { method: "POST", json: { email } });
    setSent(said(r.message));
  }

  return (
    <AuthPage>
      {sent ? (
        <div className="authform">
          <h1>{t("تحقق من بريدك")}</h1>
          <p>{sent}</p>
          <p className="small muted">
            {tx("لم يصلك شيء؟ تحقق من الرسائل غير المرغوبة، أو {0}", <Link href="/contact">{t("تواصل معنا")}</Link>)}
          </p>
          <Link className="btn" href="/login">{t("رجوع لتسجيل الدخول")}</Link>
        </div>
      ) : (
        <Form className="authform" onSubmit={send}>
          <h1>{t("نسيت كلمة المرور")}</h1>
          <Field name="email" label={t("البريد الإلكتروني")}>
            <input type="email" autoComplete="email" maxLength={200} required
              data-required={t("اكتب بريدك المسجل")} />
          </Field>
          <Submit busyLabel={t("جار الإرسال…")}>{t("أرسل الرابط")}</Submit>
          <p className="small muted"><Link href="/login">{t("رجوع لتسجيل الدخول")}</Link></p>
        </Form>
      )}
    </AuthPage>
  );
}
