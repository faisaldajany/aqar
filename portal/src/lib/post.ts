import type { Listing, WantedItem } from "@/lib/api";
import { priceText } from "@/lib/price";
import { dirOf, t, translate, type Lang, type Translate } from "@/lib/i18n";
import { nameIn } from "@/lib/names";
import { qrImage } from "@/lib/qr";
import { COLOURS } from "@/theme";


export type PostFormat = { id: string; name: string; w: number; h: number };
export const FORMATS: PostFormat[] = [
  { id: "story", name: t("سناب"), w: 1080, h: 1920 },
  { id: "square", name: t("انستقرام"), w: 1080, h: 1080 },
  { id: "x", name: t("إكس"), w: 1600, h: 900 },
];

function load(src: string): Promise<HTMLImageElement> {
  return new Promise((ok, no) => {
    const i = new Image();
    i.onload = () => ok(i);
    i.onerror = no;
    i.src = src;
  });
}

const n = (x: number) => Number(x).toLocaleString("en-US");
const first = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
const fonts = () => Promise.all([document.fonts.load("700 40px Ghain", "ا1"), document.fonts.load("400 30px Ghain", "ا1")]);

/** Writes lines that start at the reader's side of {@code left} and {@code left + max}. A long one gets smaller, never cut. */
function writer(c: CanvasRenderingContext2D, left: number, max: number, u: number, rtl: boolean) {
  c.direction = rtl ? "rtl" : "ltr";
  c.textAlign = rtl ? "right" : "left";
  c.textBaseline = "alphabetic";
  return (s: string, y: number, size: number, color: string, head = false, width = max) => {
    let px = size * u;
    const font = () => `${head ? 700 : 400} ${px}px Ghain, sans-serif`;
    c.font = font();
    while (c.measureText(s).width > width && px > 16 * u) { px -= 2 * u; c.font = font(); }
    c.fillStyle = color;
    c.fillText(s, rtl ? left + max : left, y);
  };
}

/** Who made it, on the photo's lower left corner: quiet words, then Hidaa's mark and name together, then the site. */
function madeBy(c: CanvasRenderingContext2D, pic: { x: number; y: number; w: number; h: number }, u: number, dark: string, bright: string, lang: Lang) {
  const rtl = dirOf(lang) === "rtl", tl = translate(lang), brand = tl("حداء");
  const h = 60 * u, pad = 20 * u, mark = 40 * u;
  const font = (weight: number, px: number) => `${weight} ${px * u}px Ghain, sans-serif`;
  const words = [ // in reading order, each with the space before it
    { text: tl("التصميم من"), font: font(400, 22), color: "rgba(255,255,255,.7)", before: 0 },
    { text: brand, font: font(700, 30), color: "#fff", before: 14 * u + mark + 6 * u },
    { text: "hidaaco.com", font: font(400, 24), color: "#fff", before: 16 * u },
  ].map((w) => { c.font = w.font; return { ...w, width: c.measureText(w.text).width }; });
  const w = pad * 2 + words.reduce((t, x) => t + x.before + x.width, 0);
  const x = pic.x + 28 * u, y = pic.y + pic.h - h - 28 * u, mid = y + h / 2;
  c.save();
  c.globalAlpha = 0.86;
  c.fillStyle = dark;
  c.beginPath();
  c.roundRect(x, y, w, h, 14 * u);
  c.fill();
  c.restore();
  c.textBaseline = "middle";
  c.textAlign = "left";
  c.direction = rtl ? "rtl" : "ltr";
  let read = pad; // how far along, from the side reading starts
  const at = (from: number, width: number) => (rtl ? x + w - from - width : x + from);
  for (const word of words) {
    read += word.before;
    c.font = word.font;
    c.fillStyle = word.color;
    c.fillText(word.text, at(read, word.width), mid + 2 * u);
    if (word.text === brand) {
      const k = mark / 64, mx = at(read - 6 * u - mark, mark), my = mid - 34 * k;
      for (const [cx, cy, r, color] of [[12, 44, 8, "#fff"], [32, 44, 8, "#fff"], [52, 24, 9, bright]] as const) {
        c.fillStyle = color;
        c.beginPath();
        c.arc(mx + cx * k, my + cy * k, r * k, 0, Math.PI * 2);
        c.fill();
      }
    }
    read += word.width;
  }
}

/**
 * The photo above, and a dark band under it with what an ad must say: what it is, the price, and both licence numbers.
 * On the wide one the band stands beside the photo. In {@code lang}, and laid out from its side.
 */
export async function drawPost(canvas: HTMLCanvasElement, f: PostFormat, d: { l: Listing; photo: string; url: string; office: string; fal: string; lang: Lang }) {
  const [photo, qr] = await Promise.all([load(d.photo), qrImage(d.url).then(load), fonts()]);
  const c = canvas.getContext("2d");
  if (!c) throw new Error("no canvas");
  const { dark, bright } = COLOURS, { lang } = d, rtl = dirOf(lang) === "rtl", tl = translate(lang);
  const wide = f.w > f.h, pad = f.w * (wide ? 0.035 : 0.065);
  const band = wide ? { x: 0, y: 0, w: f.w * 0.42, h: f.h } : { x: 0, y: f.h * (f.h > f.w ? 0.62 : 0.45), w: f.w, h: f.h * (f.h > f.w ? 0.38 : 0.55) };
  const pic = wide ? { x: band.w, y: 0, w: f.w - band.w, h: f.h } : { x: 0, y: 0, w: f.w, h: band.y };
  c.clearRect(0, 0, f.w, f.h);
  // The photo fills its part, cut evenly on both sides.
  const k = Math.max(pic.w / photo.width, pic.h / photo.height), sw = pic.w / k, sh = pic.h / k;
  c.drawImage(photo, (photo.width - sw) / 2, (photo.height - sh) / 2, sw, sh, pic.x, pic.y, pic.w, pic.h);
  c.fillStyle = dark;
  c.fillRect(band.x, band.y, band.w, band.h);
  madeBy(c, pic, Math.min(f.w, f.h) / 1080, dark, bright, lang);

  const max = band.w - pad * 2, u = Math.min(f.w, f.h) / 1080;
  const text = writer(c, band.x + pad, max, u, rtl);
  const { l } = d, q = (wide ? 280 : 250) * u;
  let y = band.y + (wide ? f.h * 0.17 : pad + 34 * u);
  text(first(tl`${l.purpose === "SALE" ? tl("للبيع") : tl("للإيجار")} في ${nameIn(lang, l.district)}`), y, 38, bright);
  y += 82 * u;
  text(nameIn(lang, l.title), y, 58, "#fff", true);
  y += 62 * u;
  text([l.areaSqm ? tl`${n(l.areaSqm)} م²` : null, l.rooms ? tl`${l.rooms} غرف` : null].filter(Boolean).join(tl("، ")), y, 36, "rgba(255,255,255,.75)");
  y += 96 * u;
  const bottom = band.y + band.h - pad, beside = max - q - 30 * u;
  text(priceText(l, tl), y, 68, "#fff", true, y > bottom - q ? beside : max);

  c.drawImage(qr, rtl ? band.x + pad : band.x + band.w - pad - q, bottom - q, q, q);
  text(nameIn(lang, d.office), bottom - 76 * u, 34, "#fff", true, beside);
  text(tl`رخصة فال ${d.fal}`, bottom - 36 * u, 25, "rgba(255,255,255,.75)", false, beside);
  text(tl`ترخيص الإعلان ${l.adLicense}`, bottom, 25, "rgba(255,255,255,.75)", false, beside);
}

const waiting = (k: number, tl: Translate) =>
  (k === 1 ? tl("عندنا عميل ينتظر") : k === 2 ? tl("عندنا عميلين ينتظرون") : k <= 10 ? tl`عندنا ${k} عملاء ينتظرون` : tl`عندنا ${n(k)} عميل ينتظرون`);
const looking = (w: WantedItem, tl: Translate) => (w.purpose === "SALE" ? tl("للشراء") : tl("للإيجار"));
const money = (w: WantedItem, tl: Translate) => tl`ميزانيتهم حول ${priceText({ price: w.budget!, purpose: w.purpose }, tl)}`;

/** The same words under the picture, to paste with it. */
export function wantedWords(w: WantedItem, office: string, fal: string, url: string, lang: Lang) {
  const tl = translate(lang);
  return [tl`مطلوب ${tl`${tl(w.type)} ${looking(w, tl)} في ${nameIn(lang, w.district)}`}`, waiting(w.customers, tl), w.budget ? money(w, tl) : null,
    tl`عندك؟ راسلنا ${url}`, tl`${nameIn(lang, office)}، رخصة فال ${fal}`].filter(Boolean).join("\n");
}

/** Opens the office's WhatsApp with what an owner would say, so the agent takes the property's details from there. */
export function ownerLink(w: WantedItem, whatsapp: string, lang: Lang) {
  const tl = translate(lang);
  return `https://wa.me/${whatsapp}?text=${encodeURIComponent(tl`السلام عليكم، عندي ${tl(w.type)} ${w.purpose === "SALE" ? tl("للبيع") : tl("للإيجار")} في ${nameIn(lang, w.district)} وأبي أعرضها عندكم`)}`;
}

/** «مطلوب»: no photo, since there is no property yet. The number of customers is the picture. */
export async function drawWanted(canvas: HTMLCanvasElement, f: PostFormat, d: { w: WantedItem; url: string; office: string; fal: string; lang: Lang }) {
  const [qr] = await Promise.all([qrImage(d.url).then(load), fonts()]);
  const c = canvas.getContext("2d");
  if (!c) throw new Error("no canvas");
  const { dark, bright } = COLOURS, { w, lang } = d, u = Math.min(f.w, f.h) / 1080, wide = f.w > f.h, pad = 84 * u;
  const rtl = dirOf(lang) === "rtl", tl = translate(lang);
  c.fillStyle = dark;
  c.fillRect(0, 0, f.w, f.h);
  const text = writer(c, pad, f.w - pad * 2, u, rtl), bottom = f.h - pad, q = (wide ? 300 : 260) * u;
  // The kind and the place on lines of their own: read from across a feed, and larger on the tall one.
  const tall = f.h > f.w, k = tall ? 1.3 : 1, beside = f.w - pad * 3 - q;
  let y = tall ? f.h * 0.24 : pad + 50 * u;
  text(tl("مطلوب"), y, 64 * k, bright, true);
  y += 142 * u * k;
  text(`${tl(w.type)} ${looking(w, tl)}`, y, 118 * k, "#fff", true);
  y += 132 * u * k;
  text(tl`في ${nameIn(lang, w.district)}`, y, 118 * k, "#fff", true);
  y += 118 * u * k;
  text(waiting(w.customers, tl), y, 52 * k, "#fff", false, wide ? beside : undefined);
  if (w.budget) {
    y += 74 * u * k;
    text(money(w, tl), y, 42 * k, "rgba(255,255,255,.75)", false, wide ? beside : undefined);
  }
  c.drawImage(qr, rtl ? pad : f.w - pad - q, bottom - q, q, q);
  text(tl("عندك مثل هذا العقار؟ صور الرمز"), bottom - 190 * u, 44, bright, true, beside);
  text(nameIn(lang, d.office), bottom - 118 * u, 40, "#fff", true, beside);
  text(tl`رخصة فال ${d.fal}`, bottom - 72 * u, 28, "rgba(255,255,255,.75)", false, beside);
  text(tl("التصميم من حداء، hidaaco.com"), bottom - 8 * u, 26, "rgba(255,255,255,.6)", false, beside);
}
