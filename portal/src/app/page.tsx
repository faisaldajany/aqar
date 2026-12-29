import type { Metadata } from "next";
import { CompanyLine } from "@/components/CompanyLine";
import { HOME_HTML } from "./home-html";
import { HomeInteractions } from "./HomeInteractions";
import { HOME_STYLE } from "./home-style";

export const metadata: Metadata = {
  title: "حداء — وكيل لمكاتب العقار",
  description: "عميلك يلقى طلبه، ومكتبك ما يفوته عميل. حداء يرد على واتساب مكتبك 24 ساعة، يبحث في عقاراتك، يرسل الصور والموقع، يحجز المعاينة ويسلمك ملخص طلب العميل.",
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
