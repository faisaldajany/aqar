import type { Metadata } from "next";
import { address } from "@/lib/seo";
import { HomePage } from "./home/HomePage";

export const metadata: Metadata = {
  title: "حداء | رد آلي على واتساب مكاتب العقار وحجز المعاينات",
  description: "حداء يرد على واتساب مكتبك العقاري 24 ساعة ويحجز المعاينات، ولما يتوفر عقار طلبه عميل من قبل، يطلع لك اسمه وترسله له بضغطة",
  alternates: address("/"),
};

export default function Home() {
  return <HomePage lang="ar" />;
}
