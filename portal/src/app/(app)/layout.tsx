"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { api, ApiError, SIGNED_OUT, type Me } from "@/lib/api";
import { SessionContext } from "./session";
import { Icon } from "@/components/Icon";
import { DemoGuide } from "@/components/DemoGuide";
import { Failures } from "@/components/Failures";
import { Shell } from "@/components/Shell";
import { demoOn, stopDemo } from "@/lib/demo";

const NAV: { href: string; label: string; icon: string; group: "work" | "setup" }[] = [
  { href: "/dashboard", label: "الرئيسية", icon: "home", group: "work" },
  { href: "/analytics", label: "التحليلات", icon: "chart", group: "work" },
  { href: "/inbox", label: "المحادثات", icon: "chat", group: "work" },
  { href: "/customers", label: "العملاء", icon: "person", group: "work" },
  { href: "/handoffs", label: "التحويلات", icon: "handoff", group: "work" },
  { href: "/bookings", label: "المواعيد", icon: "calendar", group: "work" },
  { href: "/try", label: "جرب الوكيل", icon: "try", group: "work" },
  { href: "/listings", label: "العقارات", icon: "building", group: "setup" },
  { href: "/marketers", label: "المسوقون", icon: "people", group: "setup" },
  { href: "/offers", label: "عروض الملاك", icon: "key", group: "work" },
  { href: "/marketing", label: "التسويق", icon: "megaphone", group: "work" },
  { href: "/partners", label: "التعاون", icon: "link", group: "work" },
  { href: "/rentals", label: "عقود الإيجار", icon: "contract", group: "work" },
  { href: "/commissions", label: "العمولات", icon: "percent", group: "work" },
  { href: "/knowledge", label: "معلومات للوكيل", icon: "book", group: "setup" },
  { href: "/whatsapp", label: "أرقام واتساب", icon: "phone", group: "setup" },
  { href: "/billing", label: "الاشتراك", icon: "card", group: "setup" },
  { href: "/settings", label: "الإعدادات", icon: "gear", group: "setup" },
];

/** What a marketer's own login opens; the server refuses the rest too. */
const MARKETER_PAGES = ["/inbox", "/customers", "/handoffs", "/bookings", "/listings"];

export default function AppLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const path = usePathname();
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState("");

  const refresh = useCallback(async () => {
    try {
      const m = await api<Me>("/me");
      if (m.user.emailVerified === false) {
        router.replace("/verify-email");
        return;
      }
      setMe(m);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) router.replace("/login");
      else setError("تعذر الاتصال بالخادم");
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
    return <main className="auth"><p className="muted">{error || "جار التحميل…"}</p></main>;
  }

  const status = !me.whatsapp.connected ? { text: "واتساب غير مربوط", ok: false }
    : me.whatsapp.verifiedName === "مكتب تجريبي" ? { text: "واتساب تجريبي", ok: false } : { text: (me.whatsapp.numbers ?? 1) > 1 ? `${me.whatsapp.numbers} أرقام مربوطة`.replace("2 أرقام مربوطة", "رقمين مربوطة") : "واتساب مربوط", ok: true };

  return (
    <SessionContext.Provider value={{ me, refresh }}>
      <Shell home={marketer ? "/inbox" : "/dashboard"} name={me.office.name} status={marketer ? { text: me.user.fullName, ok: true } : status} navLabel="أقسام البوابة"
        groups={(["work", "setup"] as const).map((g) => NAV.filter((n) => n.group === g && (!marketer || MARKETER_PAGES.includes(n.href))).map((n) => ({ ...n, current: path === n.href || path === `${n.href}/import` })))}
        notice={demoOn() ? <DemoGuide path={path} /> : undefined}
        foot={<>
          <Link href="/contact" className="railrow"><span className="railicon"><Icon name="help" size={20} /></span>الدعم</Link>
          <button type="button" className="railrow" onClick={logout}><span className="railicon"><Icon name="out" size={20} /></span>خروج</button>
        </>}>
        {children}
        <Failures />
      </Shell>
    </SessionContext.Provider>
  );
}
