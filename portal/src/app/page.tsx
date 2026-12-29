import type { Metadata } from "next";
import { HomePage } from "./home/HomePage";

export const metadata: Metadata = {
  title: "حداء — وكيل لمكاتب العقار",
  description: "حداء يرد على واتساب مكتبك العقاري 24 ساعة ويحجز المعاينات، ولما يتوفر عقار طلبه عميل من قبل، يطلع لك اسمه وترسله له بضغطة",
  alternates: { languages: { en: "/en" } },
};

export default function Home() {
  return <HomePage lang="ar" />;
}
