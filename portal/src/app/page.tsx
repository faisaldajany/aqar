import type { Metadata } from "next";
import { CompanyLine } from "@/components/CompanyLine";
import { HOME_HTML } from "./home-html";
import { HomeInteractions } from "./HomeInteractions";
import { HOME_STYLE } from "./home-style";

export const metadata: Metadata = {
  title: "حداء — وكيل لمكاتب العقار",
  description: "فرص أكثر لمكتبك، وشغل أقل عليك. حداء يرد على واتساب مكتبك 24 ساعة ويحجز المعاينات، ولما يتوفر عقار طلبه عميل من قبل، يطلع لك اسمه وترسله له بضغطة.",
  alternates: { languages: { en: "/en" } },
};

export default function Home() {
  return (
    <>
      <style>{HOME_STYLE}</style>
      <div id="home" dangerouslySetInnerHTML={{ __html: HOME_HTML }} />
      <div className="company-bar"><CompanyLine /></div>
      <HomeInteractions />
    </>
  );
}
