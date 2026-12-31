"use client";

import Link from "next/link";
import { AuthPage } from "@/components/AuthPage";
import { useEffect, useState } from "react";
import { useLang } from "@/components/LangProvider";
import { Field, Form, Submit } from "@/components/Form";
import { api, saudiMobile, type Me } from "@/lib/api";

/** Public support form. Signed-in offices get their details filled in. */
export default function ContactPage() {
  const { t, tx } = useLang();
  const [topics, setTopics] = useState<string[]>([]);
  const [me, setMe] = useState<Me | null>(null);
  const [ref, setRef] = useState("");

  useEffect(() => {
    api<string[]>("/public/support/topics").then(setTopics).catch(() => setTopics([t("أخرى")]));
    api<Me>("/me").then(setMe).catch(() => undefined);
  }, []);

  async function send(f: FormData) {
    const r = await api<{ reference?: string }>("/public/support", {
      method: "POST",
      json: {
        name: f.get("name"), email: f.get("email"), phone: f.get("phone"), topic: f.get("topic"),
        message: f.get("message"), office: me?.office.name ?? f.get("office"), website: f.get("website"), source: "portal",
      },
    });
    setRef(r.reference ?? t("تم"));
  }

  /** The server needs one way to reply; say so under both fields, and check the mobile's shape. */
  function check(f: FormData): Record<string, string> {
    const email = String(f.get("email") ?? "").trim(), phone = String(f.get("phone") ?? "").trim();
    if (!email && !phone) {
      const both = t("اكتب بريدك أو جوالك لنرد عليك");
      return { email: both, phone: both };
    }
    if (phone && !saudiMobile(phone) && !/^\+?[0-9\s-]{9,16}$/.test(phone)) {
      return { phone: t("رقم الجوال غير صحيح، مثل 0512345678") };
    }
    return {};
  }

  if (ref) {
    return (
      <AuthPage>
        <div className="authform">
          <h1>{t("وصلتنا رسالتك")}</h1>
          <p>
            {tx("رقم الطلب {0}. نرد عليك خلال يوم عمل على البريد أو الجوال الذي كتبته", <span className="mono">{ref}</span>)}
          </p>
          <Link className="btn" href={me ? "/dashboard" : "/login"}>{t("رجوع")}</Link>
        </div>
      </AuthPage>
    );
  }

  return (
    <AuthPage>
      <Form className="authform two" onSubmit={send} validate={check}
        fieldFor={{ no_name: "name", bad_email: "email", bad_phone: "phone", no_contact: "email", short: "message" }}>
        <h1>{t("تواصل مع دعم حداء")}</h1>
        <Field name="name" label={t("الاسم")}>
          <input type="text" required maxLength={120} autoComplete="name" defaultValue={me?.user.fullName} key={me?.user.id} data-required={t("اكتب اسمك لنعرف من نخاطب")} />
        </Field>
        {!me && (
          <Field name="office" label={t("اسم المكتب")} optional>
            <input type="text" maxLength={200} autoComplete="organization" />
          </Field>
        )}
        <Field name="email" label={t("البريد الإلكتروني")}>
          <input type="email" dir="ltr" maxLength={200} autoComplete="email" defaultValue={me?.user.email} key={`e${me?.user.id}`} />
        </Field>
        <Field name="phone" label={t("الجوال")}>
          <input type="tel" dir="ltr" inputMode="tel" autoComplete="tel" maxLength={30} />
        </Field>
        <Field name="topic" label={t("الموضوع")}>
          <select>{topics.map((x) => <option key={x} value={x}>{t(x)}</option>)}</select>
        </Field>
        <Field className="full" name="message" label={t("الرسالة")}>
          <textarea rows={5} required minLength={10} maxLength={4000}
            data-required={t("اكتب رسالتك")} />
        </Field>
        {/* Hidden from people; bots fill it in. */}
        <input type="text" name="website" tabIndex={-1} autoComplete="off" aria-hidden="true" style={{ position: "absolute", width: 1, height: 1, margin: -1, padding: 0, border: 0, overflow: "hidden", clipPath: "inset(50%)", opacity: 0, pointerEvents: "none" }} />
        <Submit busyLabel={t("جار الإرسال…")}>{t("إرسال")}</Submit>
        <p className="small muted"><Link href={me ? "/dashboard" : "/login"}>{t("رجوع")}</Link></p>
      </Form>
    </AuthPage>
  );
}
