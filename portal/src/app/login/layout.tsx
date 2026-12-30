import type { Metadata } from "next";
import { address } from "@/lib/seo";

export const metadata: Metadata = {
  title: "دخول المكتب | حداء",
  alternates: address("/login", "ar", false),
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return children;
}
