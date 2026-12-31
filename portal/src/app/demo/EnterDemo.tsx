"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useLang } from "@/components/LangProvider";
import { startDemo } from "@/lib/demo";
import { resetDemo } from "@/lib/demo-office";

export function EnterDemo() {
  const router = useRouter();
  const { t } = useLang();
  useEffect(() => {
    resetDemo();
    startDemo();
    router.replace("/dashboard");
  }, [router]);
  return <main className="auth"><p className="muted">{t("نفتح لك المكتب التجريبي…")}</p></main>;
}
