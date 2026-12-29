"use client";

import Link from "next/link";
import { AuthPage } from "@/components/AuthPage";
import { useRouter } from "next/navigation";
import { useLang } from "@/components/LangProvider";
import { Field, Form, Submit } from "@/components/Form";
import { api } from "@/lib/api";

export default function LoginPage() {
  const router = useRouter();
  const { t } = useLang();

  async function signIn(form: FormData) {
    await api("/auth/login", { method: "POST", json: { email: form.get("email"), password: form.get("password") } });
    router.replace("/dashboard");
  }

  return (
    <AuthPage>
      <Form className="authform" onSubmit={signIn}>
        <h1>{t("تسجيل الدخول", "Sign in")}</h1>
        <Field name="email" label={t("البريد الإلكتروني", "Email")}>
          <input type="email" autoComplete="email" maxLength={200} required
            data-required={t("اكتب بريدك الذي سجلت به", "Enter the email you registered with")} />
        </Field>
        <Field name="password"
          label={<span className="lbl">{t("كلمة المرور", "Password")} <Link href="/forgot" className="small">{t("نسيت كلمة المرور؟", "Forgot your password?")}</Link></span>}>
          <input type="password" autoComplete="current-password" maxLength={128} required
            data-required={t("اكتب كلمة المرور", "Enter your password")} />
        </Field>
        <Submit busyLabel={t("جار الدخول…", "Signing in…")}>{t("دخول", "Sign in")}</Submit>
        <p className="small muted">
          {t("مكتب جديد؟", "New office?")} <Link href="/signup">{t("سجل مكتبك", "Register your office")}</Link> · <Link href="/contact">{t("تواصل معنا", "Contact us")}</Link>
        </p>
      </Form>
    </AuthPage>
  );
}
