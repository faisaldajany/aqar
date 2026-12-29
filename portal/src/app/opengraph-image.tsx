import { ImageResponse } from "next/og";
import { BOX, LOGO, WORDS } from "@/assets/preview-words";
import { dataUrl } from "@/lib/mark";
import { COLOURS as c } from "@/theme";

export const size = { width: 1200, height: 630 };
export const contentType = "image/png";
export const alt = "حداء، وكيل لمكاتب العقار";

/** What shows when Hidaa's link is sent on WhatsApp or posted. */
export default function LinkPreview() {
  const light = c.opening === "light", ink = light ? c.dark : "#fff", dot = light ? c.accent : c.bright;
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630"><rect width="1200" height="630" fill="${light ? c.paper : c.dark}"/>`
    + `<g transform="translate(${LOGO.x} 112) scale(1.5)"><circle cx="12" cy="44" r="8" fill="${ink}"/><circle cx="32" cy="44" r="8" fill="${ink}"/><circle cx="52" cy="24" r="9" fill="${dot}"/></g>`
    + `<rect x="${BOX.x}" y="354" width="${BOX.width}" height="86" rx="12" fill="${c.accent}"/>`
    + `<path d="${WORDS.name}${WORDS.title}" fill="${ink}"/><path d="${WORDS.marked}" fill="#fff"/><path d="${WORDS.small}" fill="${ink}" fill-opacity=".75"/></svg>`;
  // eslint-disable-next-line @next/next/no-img-element
  return new ImageResponse(<img src={dataUrl(svg)} width={1200} height={630} alt="" />, size);
}
