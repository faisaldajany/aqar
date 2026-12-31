import { apiOrigin } from "@/lib/api-origin";
import { NAMES } from "@/lib/demo-names";
import type { Lang } from "@/lib/i18n";
import type { PriceType } from "@/lib/price";
import front from "@/assets/demo-front.jpg";
import gate from "@/assets/demo-gate.jpg";
import villa from "@/assets/villa.jpg";

export type PublicListing = {
  title: string; district: string; propertyType: string; purpose: "SALE" | "RENT"; price: number; priceType?: PriceType | null; previousPrice: number | null; areaSqm: number | null;
  units?: { id: string; name: string; rooms?: number | null; areaSqm?: number | null; price: number }[];
  rooms: number | null; description: string | null; videoUrl: string | null; latitude: number | null; longitude: number | null; adLicense: string;
  licenseExpiry: string; photos: string[]; office: string; falLicense: string; whatsapp: boolean;
  /** The other languages its name is written in. */
  languages?: string[];
};

/** /p/demo: what a page looks like, for visitors of the demo. The office, the property and the numbers are invented. */
const SAMPLE: PublicListing = {
  title: "فيلا 5 غرف بفناء داخلي", district: "النرجس", propertyType: "فيلا", purpose: "SALE", price: 1_950_000, previousPrice: 2_100_000, areaSqm: 375, rooms: 5,
  description: "درج داخلي، مجلس خارجي، موقف سيارتين", videoUrl: null, latitude: 24.805, longitude: 46.6233, adLicense: "7200000001", licenseExpiry: "2027-04-04",
  photos: [villa.src, front.src, gate.src], office: "مكتب الأفق العقاري", falLicense: "1200000000", whatsapp: true,
};

/** What a listing that is off the market was, when the office takes requests for another like it. */
export async function readGone(code: string): Promise<{ title: string; district: string; office: string } | null> {
  if (!/^[a-z0-9]{6,20}$/.test(code)) return null;
  const res = await fetch(`${apiOrigin()}/api/public/p/${code}/gone`, { cache: "no-store" });
  return res.ok ? res.json() : null;
}

/** Read by the server while it renders. Null when the listing is no longer on the market. */
export async function readListing(code: string, lang: Lang): Promise<PublicListing | null> {
  if (code === "demo") return { ...SAMPLE, title: NAMES.of(lang, SAMPLE.title), office: NAMES.of(lang, SAMPLE.office), description: NAMES.of(lang, SAMPLE.description!), languages: ["en"] };
  if (!/^[a-z0-9]{6,20}$/.test(code)) return null;
  const res = await fetch(`${apiOrigin()}/api/public/p/${code}${lang === "ar" ? "" : `?lang=${lang}`}`, { cache: "no-store" });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Listing page: ${res.status}`);
  return res.json();
}
