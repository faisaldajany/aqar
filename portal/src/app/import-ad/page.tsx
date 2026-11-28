"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Logo } from "@/components/Logo";
import { decodeAdPayload, PENDING_AD_KEY, receivePhotos, setPendingPhotos } from "@/lib/adImport";

/**
 * Where «أرسل إلى حداء» lands. The ad is in the address fragment, which the browser never sends to a server; it is
 * kept for this tab only and the listings page picks it up (after sign-in, if needed).
 */
export default function ImportAdPage() {
  const router = useRouter();
  const [failed, setFailed] = useState(false);
  const [step, setStep] = useState("نقرأ بيانات الإعلان ثم تراجعها قبل الحفظ.");

  useEffect(() => {
    const fragment = window.location.hash.slice(1);
    history.replaceState(null, "", window.location.pathname);
    void decodeAdPayload(fragment).then(async (ad) => {
      if (!ad) {
        setFailed(true);
        return;
      }
      if (ad.photos.length > 0) {
        setStep("نحضر صور الإعلان من صفحة عقار…");
        setPendingPhotos(await receivePhotos());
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
            <p className="small muted" role="status">{step}</p>
          </>
        )}
      </div>
    </main>
  );
}
