import apartment from "@/assets/types/apartment.jpg";
import building from "@/assets/types/building.jpg";
import duplex from "@/assets/types/duplex.jpg";
import floor from "@/assets/types/floor.jpg";
import land from "@/assets/types/land.jpg";
import office from "@/assets/types/office.jpg";
import resthouse from "@/assets/types/resthouse.jpg";
import shop from "@/assets/types/shop.jpg";
import warehouse from "@/assets/types/warehouse.jpg";
import villa from "@/assets/villa.jpg";

/**
 * One drawn picture for each type of property, all 1200x688. They are for Hidaa's own pages and its demo: never put one on
 * an office's real property, where people take a picture for the property itself.
 */
export const PICTURES = {
  "فيلا": villa, "شقة": apartment, "دور": floor, "دوبلكس": duplex, "أرض": land, "عمارة": building, "محل": shop, "مكتب": office, "استراحة": resthouse, "مستودع": warehouse,
};
export type PropertyType = keyof typeof PICTURES;
export const TYPES = Object.keys(PICTURES) as PropertyType[];
