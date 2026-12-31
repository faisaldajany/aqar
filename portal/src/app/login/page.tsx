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
        <h1>{t("تسجيل الدخول")}</h1>
        <Field name="email" label={t("البريد الإلكتروني")}>
          <input type="email" autoComplete="email" maxLength={200} required
            data-required={t("اكتب بريدك الذي سجلت به")} />
        </Field>
        <Field name="password"
          label={<span className="lbl">{t("كلمة المرور")} <Link href="/forgot" className="small">{t("نسيت كلمة المرور؟")}</Link></span>}>
          <input type="password" autoComplete="current-password" maxLength={128} required
            data-required={t("اكتب كلمة المرور")} />
        </Field>
        <Submit busyLabel={t("جار الدخول…")}>{t("دخول")}</Submit>
        <p className="small muted">
          {t("مكتب جديد؟")} <Link href="/signup">{t("سجل مكتبك")}</Link> · <Link href="/contact">{t("تواصل معنا")}</Link>
        </p>
      </Form>
    </AuthPage>
  );
}
