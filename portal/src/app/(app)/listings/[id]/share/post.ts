import type { Listing } from "@/lib/api";

export type PostFormat = { id: string; name: string; w: number; h: number };
export const FORMATS: PostFormat[] = [
  { id: "story", name: "سناب والحالة", w: 1080, h: 1920 },
  { id: "square", name: "المربعة", w: 1080, h: 1080 },
  { id: "x", name: "إكس", w: 1600, h: 900 },
];

export async function qrImage(text: string): Promise<string> {
  const { toDataURL } = await import("qrcode");
  return toDataURL(text, { margin: 2, width: 900, errorCorrectionLevel: "M", color: { dark: "#000000", light: "#ffffff" } });
}

function load(src: string): Promise<HTMLImageElement> {
  return new Promise((ok, no) => {
    const i = new Image();
    i.onload = () => ok(i);
    i.onerror = no;
    i.src = src;
  });
}

const n = (x: number) => Number(x).toLocaleString("en-US");

/**
 * The photo above, and a dark band under it with what an ad must say: what it is, the price, and both licence numbers.
 * On the wide one the band stands beside the photo.
 */
export async function drawPost(canvas: HTMLCanvasElement, f: PostFormat, d: { l: Listing; photo: string; url: string; office: string; fal: string }) {
  const [photo, qr] = await Promise.all([load(d.photo), qrImage(d.url).then(load), document.fonts.load("600 40px Alexandria", "ا"), document.fonts.load("500 30px 'IBM Plex Sans Arabic'", "ا")]);
  const c = canvas.getContext("2d");
  if (!c) throw new Error("no canvas");
  const css = getComputedStyle(document.documentElement);
  const dark = css.getPropertyValue("--t-dark").trim() || "#0f1420", bright = css.getPropertyValue("--t-bright").trim() || "#e0574f";
  const wide = f.w > f.h, pad = f.w * (wide ? 0.035 : 0.065);
  const band = wide ? { x: 0, y: 0, w: f.w * 0.42, h: f.h } : { x: 0, y: f.h * (f.h > f.w ? 0.62 : 0.45), w: f.w, h: f.h * (f.h > f.w ? 0.38 : 0.55) };
  const pic = wide ? { x: band.w, y: 0, w: f.w - band.w, h: f.h } : { x: 0, y: 0, w: f.w, h: band.y };
  c.clearRect(0, 0, f.w, f.h);
  // The photo fills its part, cut evenly on both sides.
  const k = Math.max(pic.w / photo.width, pic.h / photo.height), sw = pic.w / k, sh = pic.h / k;
  c.drawImage(photo, (photo.width - sw) / 2, (photo.height - sh) / 2, sw, sh, pic.x, pic.y, pic.w, pic.h);
  c.fillStyle = dark;
  c.fillRect(band.x, band.y, band.w, band.h);

  c.direction = "rtl";
  c.textAlign = "right";
  c.textBaseline = "alphabetic";
  const right = band.x + band.w - pad, max = band.w - pad * 2, u = Math.min(f.w, f.h) / 1080;
  const text = (s: string, y: number, size: number, color: string, head = false, width = max) => {
    let px = size * u;
    const font = () => `${head ? 600 : 500} ${px}px ${head ? "Alexandria" : "'IBM Plex Sans Arabic'"}, sans-serif`;
    c.font = font();
    while (c.measureText(s).width > width && px > 16 * u) { px -= 2 * u; c.font = font(); } // a long name gets smaller, never cut
    c.fillStyle = color;
    c.fillText(s, right, y);
  };
  const { l } = d, q = (wide ? 230 : 210) * u;
  let y = band.y + (wide ? f.h * 0.17 : pad + 34 * u);
  text(`${l.purpose === "SALE" ? "للبيع" : "للإيجار"} في ${l.district}`, y, 38, bright);
  y += 82 * u;
  text(l.title, y, 58, "#fff", true);
  y += 62 * u;
  text([l.areaSqm ? `${n(l.areaSqm)} م²` : null, l.rooms ? `${l.rooms} غرف` : null].filter(Boolean).join("، "), y, 36, "rgba(255,255,255,.75)");
  y += 96 * u;
  const bottom = band.y + band.h - pad, beside = max - q - 30 * u;
  text(`${n(l.price)} ريال${l.purpose === "RENT" ? " بالسنة" : ""}`, y, 68, "#fff", true, y > bottom - q ? beside : max);

  c.drawImage(qr, band.x + pad, bottom - q, q, q);
  text(d.office, bottom - 76 * u, 34, "#fff", true, beside);
  text(`رخصة فال ${d.fal}`, bottom - 36 * u, 25, "rgba(255,255,255,.75)", false, beside);
  text(`ترخيص الإعلان ${l.adLicense}`, bottom, 25, "rgba(255,255,255,.75)", false, beside);
}
