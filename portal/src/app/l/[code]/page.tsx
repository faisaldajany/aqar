import type { Metadata } from "next";
import { LogoMark } from "@/components/Logo";
import { readList } from "./data";
import { Votes } from "./Votes";
import s from "./page.module.css";

export const metadata: Metadata = { title: "وش رايك؟", robots: { index: false, follow: false } };

/** A customer's few properties, for their family to say what they like. It never says who the customer is. */
export default async function FamilyPage({ params }: { params: Promise<{ code: string }> }) {
  const { code } = await params, list = await readList(code);
  if (!list) return <div className={s.ground} lang="ar" dir="rtl"><main className={s.gone}><h1>هذه القائمة لم تعد متاحة</h1></main></div>;
  return (
    <div className={s.ground} lang="ar" dir="rtl"><main className={s.page}>
      <header><p>{list.office}</p><h1>أي واحد يعجبك؟</h1></header>
      <Votes code={code} first={list.items} />
      <footer><span>رخصة فال <bdi>{list.falLicense}</bdi></span><a href="https://hidaaco.com"><LogoMark size={18} />صفحة من حداء</a></footer>
    </main></div>
  );
}
