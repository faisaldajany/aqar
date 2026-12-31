"use client";

import Link from "next/link";

/** The demo's walk through the portal, in the order an office would meet it. */
const STOPS: { path: string; name: string; tip: string }[] = [
  { path: "/dashboard", name: "الرئيسية", tip: "الاستفسارات والمعاينات والصفقات، ومين يحتاج ردك اليوم" },
  { path: "/analytics", name: "التحليلات", tip: "وين يوقف العملاء قبل الصفقة، وأي رقم يجيبهم، ووش يطلبون وما عندك" },
  { path: "/try", name: "محادثة الوكيل", tip: "اكتب كأنك عميل، أو اختر رسالة جاهزة" },
  { path: "/inbox", name: "المحادثات", tip: "افتح محادثة نورة، أرسلت صوتية ورد عليها حداء" },
  { path: "/listings", name: "العقارات", tip: "أرض القيروان على السوم وجتها سومتين، اعتمد أعلاها. واضغط «ينتظرون مثله» وشوفهم" },
  { path: "/offers", name: "عروض الملاك", tip: "مالك عرض فيلته على واتساب، أضفها لعقاراتك بضغطة" },
  { path: "/marketing", name: "التسويق", tip: "سناب جاب صفقتين وإكس ولا وحدة. وتحت منشور جاهز باللي يطلبونه عملاؤك وما عندك" },
  { path: "/partners", name: "التعاون", tip: "مكتب ثاني عنده عميل لفيلتك، وافق وتقتسمون العمولة" },
  { path: "/customers", name: "العملاء", tip: "طلب كل عميل وميزانيته ومرحلته" },
  { path: "/bookings", name: "المواعيد", tip: "سلطان يطلب زيارة بدون مسوق، وافق عليها" },
  { path: "/handoffs", name: "التحويلات", tip: "كل عميل يحتاج شخص من المكتب، مع ملخص طلبه" },
  { path: "/rentals", name: "عقود الإيجار", tip: "يسأل المستأجر والمالك عن التجديد قبل نهاية العقد" },
  { path: "/marketers", name: "المسوقون", tip: "كل عميل يروح لمسوق حيه" },
  { path: "/commissions", name: "العمولات", tip: "عمولة كل صفقة، ونصيب المسوق، ومين باقي له، والعربون القائم" },
  { path: "/knowledge", name: "معلومات للوكيل", tip: "أضف جواب، واسأل عنه في «جرب الوكيل»" },
  { path: "/whatsapp", name: "أرقام واتساب", tip: "رقم لكل فرع أو مسوق، والمحادثات في مكان واحد" },
  { path: "/settings", name: "التقرير اليومي", tip: "ملخص يومك يوصل جوالك كل مساء، وهنا التقارير السابقة" },
];

export function DemoGuide({ path }: { path: string }) {
  const at = STOPS.findIndex((s) => path === s.path || path.startsWith(`${s.path}/`));
  const stop = STOPS[at], next = STOPS[at + 1];
  return (
    <aside className="demo" aria-label="دليل التجربة">
      <div>
        <b>{stop?.tip ?? "تصفح براحتك، كل الصفحات تشتغل"}</b>
        <p className="small">مكتب تجريبي{stop && `، ${at + 1}\u00a0من\u00a0${STOPS.length}`}</p>
      </div>
      <div className="row">
        {(next || !stop) && <Link className="btn" href={(next ?? STOPS[0]).path}>{stop ? "التالي: " : "ابدأ من: "}{(next ?? STOPS[0]).name}</Link>}
        <a className="btn primary" href="/signup">سجل مكتبك</a>
      </div>
    </aside>
  );
}
