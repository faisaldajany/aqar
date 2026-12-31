"use client";

import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Icon } from "@/components/Icon";
import { Failures } from "@/components/Failures";
import { Broken } from "@/components/PageError";
import { Guard } from "@/components/Guard";
import { Shell } from "@/components/Shell";
import { api, ApiError } from "@/lib/api";
import { OpsContext } from "./context";

const NAV = [
  { href: "/ops", label: "المكاتب", icon: "building" },
  { href: "/ops/revenue", label: "الإيرادات والفواتير", icon: "money" },
  { href: "/ops/usage", label: "الاستخدام والتكلفة", icon: "chart" },
  { href: "/ops/reviews", label: "مراجعة الردود", icon: "chat" },
  { href: "/ops/promos", label: "أكواد الخصم", icon: "card" },
  { href: "/ops/affiliates", label: "المسوقون بالعمولة", icon: "people" },
  { href: "/ops/support", label: "رسائل الدعم", icon: "help" },
  { href: "/ops/audit", label: "سجل العمليات", icon: "check" },
];


export default function OpsLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const path = usePathname();
  const [state, setState] = useState<{ mailConfigured: boolean } | null>(null);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    api<{ ok: boolean; mailConfigured: boolean }>("/ops/session")
      .then((s) => setState({ mailConfigured: s.mailConfigured }))
      .catch((e) => {
        if (e instanceof ApiError && (e.status === 404 || e.status === 401)) router.replace("/ops/login");
        else setError(e);
      });
  }, [router]);

  async function logout() {
    await api("/ops/logout", { method: "POST" }).catch(() => undefined);
    router.replace("/ops/login");
  }

  if (!state) return <main className="auth">{error != null ? <Broken error={error} /> : <p className="muted">جار التحميل…</p>}</main>;

  return (
    <OpsContext.Provider value={state}>
      <Shell home="/ops" name="لوحة الإدارة" status={{ text: "فريق حداء فقط", ok: false }} navLabel="أقسام الإدارة"
        groups={[NAV.map((n) => ({ ...n, current: n.href === "/ops" ? path === "/ops" || path.startsWith("/ops/offices") : path.startsWith(n.href) }))]}
        foot={<button type="button" className="railrow" onClick={logout}><span className="railicon"><Icon name="out" size={20} /></span>خروج</button>}>
        <Guard path={path}>{children}</Guard>
        <Failures />
      </Shell>
    </OpsContext.Provider>
  );
}
