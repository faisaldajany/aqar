"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { startDemo } from "@/lib/demo";
import { resetDemo } from "@/lib/demo-office";

export function EnterDemo() {
  const router = useRouter();
  useEffect(() => {
    resetDemo();
    startDemo();
    router.replace("/dashboard");
  }, [router]);
  return <main className="auth"><p className="muted">نفتح لك المكتب التجريبي…</p></main>;
}
