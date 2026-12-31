import type { Metadata } from "next";
import { address } from "@/lib/seo";

export const metadata: Metadata = {
  title: "سجل مكتبك العقاري في حداء",
  description: "تجربة 14 يوم بكل المزايا وبدون بطاقة، وتربط واتساب مكتبك بنفسك",
  alternates: address("/signup", "ar", false),
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return children;
}
