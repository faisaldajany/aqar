import { apiOrigin } from "@/lib/api-origin";
import type { PriceType } from "@/lib/price";
import front from "@/assets/demo-front.jpg";
import gate from "@/assets/demo-gate.jpg";
import street from "@/assets/demo-street.jpg";
import villa from "@/assets/villa.jpg";

export type Item = {
  code: string; title: string; district: string; propertyType: string; purpose: "SALE" | "RENT"; price: number; priceType: PriceType | null; areaSqm: number | null;
  rooms: number | null; adLicense: string; photo: string | null;
};
export type Office = { office: string; falLicense: string; whatsapp: boolean; listings: Item[] };

const item = (i: number, title: string, district: string, propertyType: string, purpose: Item["purpose"], price: number, areaSqm: number, rooms: number | null, photo: string | null): Item =>
  ({ code: "demo", title, district, propertyType, purpose, price, priceType: null, areaSqm, rooms, adLicense: `720000000${i}`, photo });

/** /m/demo: what the page looks like, for visitors of the demo. The office and its properties are invented. */
const SAMPLE: Office = {
  office: "مكتب الأفق العقاري", falLicense: "1200000000", whatsapp: true,
  listings: [
    item(1, "فيلا 5 غرف بفناء داخلي", "النرجس", "فيلا", "SALE", 1_950_000, 375, 5, villa.src), item(2, "شقة 3 غرف دور أول", "الياسمين", "شقة", "RENT", 60_000, 150, 3, front.src),
    item(3, "شقة بمدخل خاص", "الملقا", "شقة", "SALE", 950_000, 140, 3, street.src), item(4, "فيلا دوبلكس زاوية", "الياسمين", "فيلا", "SALE", 2_350_000, 320, 5, gate.src),
    item(5, "دور أرضي بحوش", "حطين", "دور", "RENT", 95_000, 260, 4, front.src), item(6, "أرض سكنية على شارع 15", "القيروان", "أرض", "SALE", 1_250_000, 400, null, null),
  ],
};

/** Read by the server while it renders. Null when there is no such office. */
export async function readOffice(slug: string): Promise<Office | null> {
  if (slug === "demo") return SAMPLE;
  if (!/^[a-z0-9][a-z0-9-]{2,29}$/.test(slug)) return null;
  const res = await fetch(`${apiOrigin()}/api/public/m/${slug}`, { cache: "no-store" });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Office page: ${res.status}`);
  return res.json();
}
