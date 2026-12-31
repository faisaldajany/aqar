"use client";

import Link from "next/link";
import { t } from "@/lib/i18n";

/** The demo's walk through the portal, in the order an office would meet it. */
const STOPS: { path: string; name: string; tip: string }[] = [
  { path: "/dashboard", name: t("الرئيسية"), tip: t("الاستفسارات والمعاينات والصفقات، ومين يحتاج ردك اليوم") },
  { path: "/analytics", name: t("التحليلات"), tip: t("وين يوقف العملاء قبل الصفقة، وأي رقم يجيبهم، ووش يطلبون وما عندك") },
  { path: "/try", name: t("محادثة الوكيل"), tip: t("اكتب كأنك عميل، أو اختر رسالة جاهزة") },
  { path: "/inbox", name: t("المحادثات"), tip: t("افتح محادثة نورة، أرسلت صوتية ورد عليها حداء") },
  { path: "/listings", name: t("العقارات"), tip: t("أرض القيروان على السوم وجتها سومتين، اعتمد أعلاها. واضغط «ينتظرون مثله» وشوفهم") },
  { path: "/offers", name: t("عروض الملاك"), tip: t("مالك عرض فيلته على واتساب، أضفها لعقاراتك بضغطة") },
  { path: "/marketing", name: t("التسويق"), tip: t("سناب جاب صفقتين وإكس ولا وحدة. وتحت منشور جاهز باللي يطلبونه عملاؤك وما عندك") },
  { path: "/partners", name: t("التعاون"), tip: t("مكتب ثاني عنده عميل لفيلتك، وافق وتقتسمون العمولة") },
  { path: "/customers", name: t("العملاء"), tip: t("طلب كل عميل وميزانيته ومرحلته") },
  { path: "/bookings", name: t("المواعيد"), tip: t("سلطان يطلب زيارة بدون مسوق، وافق عليها") },
  { path: "/handoffs", name: t("التحويلات"), tip: t("كل عميل يحتاج شخص من المكتب، مع ملخص طلبه") },
  { path: "/rentals", name: t("عقود الإيجار"), tip: t("يسأل المستأجر والمالك عن التجديد قبل نهاية العقد") },
  { path: "/marketers", name: t("المسوقون"), tip: t("كل عميل يروح لمسوق حيه") },
  { path: "/commissions", name: t("العمولات"), tip: t("عمولة كل صفقة، ونصيب المسوق، ومين باقي له، والعربون القائم") },
  { path: "/knowledge", name: t("معلومات للوكيل"), tip: t("أضف جواب، واسأل عنه في «جرب الوكيل»") },
  { path: "/whatsapp", name: t("أرقام واتساب"), tip: t("رقم لكل فرع أو مسوق، والمحادثات في مكان واحد") },
  { path: "/settings", name: t("التقرير اليومي"), tip: t("ملخص يومك يوصل جوالك كل مساء، وهنا التقارير السابقة") },
];

export function DemoGuide({ path }: { path: string }) {
  const at = STOPS.findIndex((s) => path === s.path || path.startsWith(`${s.path}/`));
  const stop = STOPS[at], next = STOPS[at + 1];
  return (
    <aside className="demo" aria-label={t("دليل التجربة")}>
      <div>
        <b>{stop?.tip ?? t("تصفح براحتك، كل الصفحات تشتغل")}</b>
        <p className="small">{t`مكتب تجريبي${stop && t`، ${at + 1}\u00a0من\u00a0${STOPS.length}`}`}</p>
      </div>
      <div className="row">
        {(next || !stop) && <Link className="btn" href={(next ?? STOPS[0]).path}>{stop ? t("التالي: ") : t("ابدأ من: ")}{(next ?? STOPS[0]).name}</Link>}
        <a className="btn primary" href="/signup">{t("سجل مكتبك")}</a>
      </div>
    </aside>
  );
}
