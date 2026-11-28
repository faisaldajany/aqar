"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Logo } from "@/components/Logo";
import { decodeAdPayload, PENDING_AD_KEY } from "@/lib/adImport";

/**
 * Where «أرسل إلى حداء» lands. The ad is in the address fragment, which the browser never sends to a server; it is
 * kept for this tab only and the listings page picks it up (after sign-in, if needed).
 */
export default function ImportAdPage() {
  const router = useRouter();
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const fragment = window.location.hash.slice(1);
    history.replaceState(null, "", window.location.pathname);
    void decodeAdPayload(fragment).then((ad) => {
      if (!ad) {
        setFailed(true);
        return;
      }
      try {
        sessionStorage.setItem(PENDING_AD_KEY, JSON.stringify(ad));
      } catch {
        setFailed(true);
        return;
      }
      router.replace("/listings?import=ad");
    });
  }, [router]);

  return (
    <main className="auth">
      <Link href="/" className="brand authbrand"><Logo size={30} /></Link>
      <div className="card" style={{ maxWidth: 440, display: "flex", flexDirection: "column", gap: 12 }}>
        {failed ? (
          <>
            <h1>تعذّر قراءة الإعلان</h1>
            <p>لم يصل الإعلان كاملاً من صفحة عقار. افتح صفحة الإعلان نفسها واضغط «أرسل إلى حداء» مرة أخرى، أو الصق نص الإعلان في صفحة العقارات.</p>
            <Link className="btn primary" href="/listings">صفحة العقارات</Link>
          </>
        ) : (
          <>
            <h1>جارٍ فتح الإعلان في حداء…</h1>
            <p className="small muted">نقرأ بيانات الإعلان ثم تراجعها قبل الحفظ.</p>
          </>
        )}
      </div>
    </main>
  );
}
