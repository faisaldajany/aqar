"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { AuthPage } from "@/components/AuthPage";
import { useLang } from "@/components/LangProvider";
import { Field, Form, Submit } from "@/components/Form";
import { api, ApiError } from "@/lib/api";

export default function ResetPage() {
  return <Suspense fallback={null}><ResetForm /></Suspense>;
}

function ResetForm() {
  const { t } = useLang();
  const token = useSearchParams().get("token") ?? "";
  const [done, setDone] = useState(false);
  const [expired, setExpired] = useState(false);

  async function save(f: FormData) {
    setExpired(false);
    try {
      await api("/auth/reset", { method: "POST", json: { token, password: String(f.get("password") ?? "") } });
      setDone(true);
    } catch (err) {
      setExpired(err instanceof ApiError && err.code === "reset_invalid");
      throw err;
    }
  }

  return (
    <AuthPage>
      {done ? (
        <div className="authform">
          <h1>{t("تم تغيير كلمة المرور")}</h1>
          <p>{t("سجل الدخول بكلمة المرور الجديدة. أي جلسة مفتوحة على جهاز آخر انتهت")}</p>
          <Link className="btn primary" href="/login">{t("تسجيل الدخول")}</Link>
        </div>
      ) : !token ? (
        <div className="authform">
          <h1>{t("الرابط ناقص")}</h1>
          <p>{t("افتح الرابط كاملا من رسالة البريد، أو اطلب رابطا جديدا")}</p>
          <Link className="btn" href="/forgot">{t("اطلب رابطا جديدا")}</Link>
        </div>
      ) : (
        <Form className="authform" onSubmit={save} fieldFor={{ weak_password: "password" }}
          validate={(f): Record<string, string> => {
            const p = String(f.get("password") ?? ""), c = String(f.get("confirm") ?? "");
            if (p && p.length < 8) return { password: t`8 أحرف على الأقل (كتبت ${p.length})` };
            return p && c && p !== c ? { confirm: t("لا تطابق كلمة المرور الأولى. اكتبها مرة أخرى") } : {};
          }}>
          <h1>{t("كلمة مرور جديدة")}</h1>
          <Field name="password" label={t("كلمة المرور الجديدة")}>
            <input type="password" autoComplete="new-password" maxLength={128} required placeholder={t("8 أحرف على الأقل")}
              data-required={t("اختر كلمة مرور جديدة")} />
          </Field>
          <Field name="confirm" label={t("أعد كتابتها")}>
            <input type="password" autoComplete="new-password" maxLength={128} required
              data-required={t("اكتب كلمة المرور مرة أخرى للتأكد")} />
          </Field>
          <Submit>{t("احفظ كلمة المرور")}</Submit>
          {expired && <p className="small"><Link href="/forgot">{t("اطلب رابطا جديدا")}</Link></p>}
        </Form>
      )}
    </AuthPage>
  );
}
