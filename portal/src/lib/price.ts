import { t, type Translate } from "@/lib/i18n";

export type PriceType = "FIXED" | "BID" | "FINAL";
export const PRICE_TYPES: [PriceType, string][] = [["FIXED", t("سعر محدد")], ["BID", t("على السوم")], ["FINAL", t("حد")]];

type Priced = { price: number; purpose?: string | null; priceType?: PriceType | null };
const n = (x: number) => Number(x).toLocaleString("en-US");

/** A price the way the market says it: «1,900,000 ريال», «على السوم، واصل 1,900,000 ريال», «الحد 1,900,000 ريال». What is posted or sent takes {@code inArabic}. */
export const priceText = (l: Priced, tl: Translate = t) =>
  l.priceType === "BID" ? tl`على السوم، واصل ${n(l.price)} ريال` : l.priceType === "FINAL" ? tl`الحد ${n(l.price)} ريال`
    : tl`${n(l.price)} ريال${l.purpose === "RENT" ? tl(" بالسنة") : ""}`;
