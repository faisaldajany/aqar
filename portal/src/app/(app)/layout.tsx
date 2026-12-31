"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { api, ApiError, SIGNED_OUT, type Me } from "@/lib/api";
import { SessionContext } from "./session";
import { Icon } from "@/components/Icon";
import { useLang } from "@/components/LangProvider";
import { DemoGuide } from "@/components/DemoGuide";
import { Failures } from "@/components/Failures";
import { Broken } from "@/components/PageError";
import { Guard } from "@/components/Guard";
import { Shell } from "@/components/Shell";
import { demoOn, stopDemo } from "@/lib/demo";
import { browserLang, t } from "@/lib/i18n";
import { named, readNames, translateNames } from "@/lib/names";

const NAV: { href: string; label: string; icon: string; group: "work" | "setup" }[] = [
  { href: "/dashboard", label: t("الرئيسية"), icon: "home", group: "work" },
  { href: "/analytics", label: t("التحليلات"), icon: "chart", group: "work" },
  { href: "/inbox", label: t("المحادثات"), icon: "chat", group: "work" },
  { href: "/customers", label: t("العملاء"), icon: "person", group: "work" },
  { href: "/handoffs", label: t("التحويلات"), icon: "handoff", group: "work" },
  { href: "/bookings", label: t("المواعيد"), icon: "calendar", group: "work" },
  { href: "/try", label: t("جرب الوكيل"), icon: "try", group: "work" },
  { href: "/listings", label: t("العقارات"), icon: "building", group: "setup" },
  { href: "/marketers", label: t("المسوقون"), icon: "people", group: "setup" },
  { href: "/offers", label: t("عروض الملاك"), icon: "key", group: "work" },
  { href: "/marketing", label: t("التسويق"), icon: "megaphone", group: "work" },
  { href: "/partners", label: t("التعاون"), icon: "link", group: "work" },
  { href: "/rentals", label: t("عقود الإيجار"), icon: "contract", group: "work" },
  { href: "/commissions", label: t("العمولات"), icon: "percent", group: "work" },
  { href: "/knowledge", label: t("معلومات للوكيل"), icon: "book", group: "setup" },
  { href: "/whatsapp", label: t("أرقام واتساب"), icon: "phone", group: "setup" },
  { href: "/billing", label: t("الاشتراك"), icon: "card", group: "setup" },
  { href: "/settings", label: t("الإعدادات"), icon: "gear", group: "setup" },
];

/** What a marketer's own login opens; the server refuses the rest too. */
const MARKETER_PAGES = ["/inbox", "/customers", "/handoffs", "/bookings", "/listings"];

export default function AppLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const path = usePathname();
  const page = useLang();
  const [me, setMe] = useState<Me | null>(null);
  const asked = useRef(false);
  const [error, setError] = useState<unknown>(null);

  const refresh = useCallback(async () => {
    try {
      const m = await api<Me>("/me");
      if (m.user.emailVerified === false) {
        router.replace("/verify-email");
        return;
      }
      if (!asked.current) {
        asked.current = true;
        const missing = await readNames(browserLang()).catch(() => 0);
        // The rest while the person works; the pages opened after show them.
        if (missing > 0) void translateNames(browserLang(), missing).catch(() => undefined);
      }
      setMe(m);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) router.replace("/login");
      else setError(e);
    }
  }, [router]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  useEffect(() => {
    const out = () => router.replace("/login");
    window.addEventListener(SIGNED_OUT, out);
    return () => window.removeEventListener(SIGNED_OUT, out);
  }, [router]);

  async function logout() {
    if (demoOn()) {
      stopDemo();
      window.location.assign("/");
      return;
    }
    await api("/auth/logout", { method: "POST" }).catch(() => undefined);
    router.replace("/login");
  }

  const marketer = me?.user.role === "MARKETER";
  const outside = marketer && !MARKETER_PAGES.includes(path) && !/^\/listings\/[^/]+\/share$/.test(path);
  useEffect(() => { if (outside) router.replace("/inbox"); }, [outside, router]);

  if (!me || outside) {
    return <main className="auth">{error != null && !me ? <Broken error={error} /> : <p className="muted">{page.t("جار التحميل…")}</p>}</main>;
  }

  const status = !me.whatsapp.connected ? { text: t("واتساب غير مربوط"), ok: false }
    : me.whatsapp.verifiedName === "مكتب تجريبي" ? { text: t("واتساب تجريبي"), ok: false } : { text: (me.whatsapp.numbers ?? 1) > 1 ? me.whatsapp.numbers === 2 ? t("رقمين مربوطة") : t`${me.whatsapp.numbers} أرقام مربوطة` : t("واتساب مربوط"), ok: true };

  return (
    <SessionContext.Provider value={{ me, refresh }}>
      <Shell home={marketer ? "/inbox" : "/dashboard"} name={named(me.office.name)} status={marketer ? { text: me.user.fullName, ok: true } : status} navLabel={t("أقسام البوابة")}
        groups={(["work", "setup"] as const).map((g) => NAV.filter((n) => n.group === g && (!marketer || MARKETER_PAGES.includes(n.href))).map((n) => ({ ...n, current: path === n.href || path === `${n.href}/import` })))}
        notice={demoOn() ? <DemoGuide path={path} /> : undefined}
        foot={<>
          <Link href="/contact" className="railrow"><span className="railicon"><Icon name="help" size={20} /></span>{t("الدعم")}</Link>
          <button type="button" className="railrow" onClick={logout}><span className="railicon"><Icon name="out" size={20} /></span>{t("خروج")}</button>
        </>}>
        <Guard path={path}>{children}</Guard>
        <Failures />
      </Shell>
    </SessionContext.Provider>
  );
}
