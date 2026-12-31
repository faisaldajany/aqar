import { apiOrigin } from "@/lib/api-origin";
import type { PriceType } from "@/lib/price";
import front from "@/assets/demo-front.jpg";
import villa from "@/assets/villa.jpg";

export type FamilyItem = {
  id: string; title: string; district: string; purpose: "SALE" | "RENT"; price: number; priceType?: PriceType | null; areaSqm?: number | null; rooms?: number | null; adLicense: string;
  path: string; photo?: string | null; liked: string; disliked: string;
};
export type FamilyList = { office: string; falLicense: string; items: FamilyItem[] };

/** /l/demo: an invented list, for visitors of the demo. */
const SAMPLE: FamilyList = { office: "مكتب الأفق العقاري", falLicense: "1200000000", items: [
  { id: "1", title: "فيلا 5 غرف بفناء داخلي", district: "النرجس", purpose: "SALE", price: 1_950_000, areaSqm: 375, rooms: 5, adLicense: "7200000001", path: "/p/demo", photo: villa.src, liked: "أم سعد، سعد", disliked: "" },
  { id: "4", title: "فيلا دوبلكس زاوية", district: "الياسمين", purpose: "SALE", price: 1_780_000, areaSqm: 312, rooms: 4, adLicense: "7200000004", path: "/p/demo", photo: front.src, liked: "سعد", disliked: "أم سعد" },
] };

export async function readList(code: string): Promise<FamilyList | null> {
  if (code === "demo") return SAMPLE;
  if (!/^[a-z0-9]{12}$/.test(code)) return null;
  const res = await fetch(`${apiOrigin()}/api/public/l/${code}`, { cache: "no-store" });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Family list: ${res.status}`);
  return res.json();
}
