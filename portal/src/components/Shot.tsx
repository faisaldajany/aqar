"use client";

import { useEffect, useRef, useState } from "react";
import { siInstagram, siSnapchat, siX } from "simple-icons";
import type { PostFormat } from "@/lib/post";
import { t } from "@/lib/i18n";

const LOGOS: Record<string, { path: string }> = { story: siSnapchat, square: siInstagram, x: siX };

/** One picture ready to post. {@code draw} must stay the same function while the picture does. {@code words} go with it on X. */
export function Shot({ f, draw, name, alt, words, url }: {
  f: PostFormat; draw: (canvas: HTMLCanvasElement, f: PostFormat) => Promise<void>; name: string; alt: string; words: string; url: string;
}) {
  const ref = useRef<HTMLCanvasElement>(null);
  const [state, setState] = useState<"drawing" | "ready" | "failed">("drawing");
  const [note, setNote] = useState("");
  const file = useRef<File | null>(null);
  useEffect(() => {
    let stale = false;
    setState("drawing");
    file.current = null;
    // Made into a file now, not on the press: Chrome can take seconds to do it, and a phone opens its share menu only right after one.
    const canvas = ref.current;
    if (canvas) draw(canvas, f)
      .then(() => new Promise<Blob>((ok, no) => canvas.toBlob((b) => (b ? ok(b) : no(new Error("no picture"))), "image/jpeg", 0.92)))
      .then((b) => {
        if (stale) return;
        file.current = new File([b], `hidaa-${f.id}-${name}.jpg`, { type: "image/jpeg" });
        setState("ready");
      }, () => { if (!stale) setState("failed"); });
    return () => { stale = true; };
  }, [f, draw, name]);

  /**
   * On a phone, the phone's own share menu with the picture in it: no app takes a picture from a web page any other way.
   * On a computer the picture is downloaded, and X opens with the post written.
   */
  async function publish() {
    const picture = file.current;
    if (!picture) return;
    setNote("");
    if (matchMedia("(pointer: coarse)").matches && navigator.canShare?.({ files: [picture] })) {
      try {
        await navigator.share(f.id === "x" ? { files: [picture], text: `${words}\n${url}` } : { files: [picture] });
        return;
      } catch (e) {
        if ((e as Error).name === "AbortError") return; // closed the menu
      }
    } else if (f.id === "x") {
      window.open(`https://x.com/intent/post?${new URLSearchParams({ text: words, url })}`, "_blank", "noopener");
    }
    const a = document.createElement("a");
    a.href = URL.createObjectURL(picture);
    a.download = picture.name;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
    setNote(f.id === "x" ? t("نزلت الصورة، أرفقها بالمنشور") : t`نزلت الصورة، ارفعها في ${f.name}`);
  }

  return (
    <figure>
      <canvas ref={ref} width={f.w} height={f.h} role="img" aria-label={t`صورة ${f.name}: ${alt}`} />
      <button type="button" className="btn" disabled={state !== "ready"} onClick={() => void publish()}>
        {state === "failed" ? t("تعذر رسم الصورة") : <><svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d={LOGOS[f.id].path} /></svg>{t`انشر في ${f.name}`}</>}
      </button>
      {note && <figcaption className="small" role="status">{note}</figcaption>}
    </figure>
  );
}
