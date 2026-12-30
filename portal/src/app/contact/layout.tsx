import type { Metadata } from "next";
import { address } from "@/lib/seo";

export const metadata: Metadata = {
  title: "تواصل مع حداء",
  description: "اكتب لفريق حداء عن مكتبك العقاري، ونرد عليك خلال يوم عمل",
  alternates: address("/contact", "ar", false),
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return children;
}
