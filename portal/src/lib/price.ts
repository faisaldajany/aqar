export type PriceType = "FIXED" | "BID" | "FINAL";
export const PRICE_TYPES: [PriceType, string][] = [["FIXED", "سعر محدد"], ["BID", "على السوم"], ["FINAL", "حد"]];

type Priced = { price: number; purpose?: string | null; priceType?: PriceType | null };
const n = (x: number) => Number(x).toLocaleString("en-US");

/** A price the way the market says it: «1,900,000 ريال», «على السوم، واصل 1,900,000 ريال», «الحد 1,900,000 ريال». */
export const priceText = (l: Priced) =>
  l.priceType === "BID" ? `على السوم، واصل ${n(l.price)} ريال` : l.priceType === "FINAL" ? `الحد ${n(l.price)} ريال`
    : `${n(l.price)} ريال${l.purpose === "RENT" ? " بالسنة" : ""}`;
