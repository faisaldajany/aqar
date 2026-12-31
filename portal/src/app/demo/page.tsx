import type { Metadata } from "next";
import { address } from "@/lib/seo";
import { EnterDemo } from "./EnterDemo";

export const metadata: Metadata = {
  title: "جرب حداء ببيانات تجريبية",
  description: "ادخل لوحة مكتب عقاري كاملة ببيانات تجريبية: المحادثات والعملاء والمعاينات والعقارات، بدون تسجيل",
  alternates: address("/demo", "ar", false),
};

/** «جرب حداء»: opens the portal on the sample office. */
export default function Demo() {
  return <EnterDemo />;
}
