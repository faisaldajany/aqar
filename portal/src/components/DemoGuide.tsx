"use client";

import Link from "next/link";

/** The demo's walk through the portal, in the order an office would meet it. */
const STOPS: { path: string; name: string; tip: string }[] = [
  { path: "/dashboard", name: "الرئيسية", tip: "الاستفسارات والمعاينات والصفقات، ومين يحتاج ردك اليوم" },
  { path: "/analytics", name: "التحليلات", tip: "وين يوقف العملاء قبل الصفقة، وأي رقم يجيبهم، ووش يطلبون وما عندك" },
  { path: "/try", name: "محادثة الوكيل", tip: "اكتب كأنك عميل أو اختر رسالة جاهزة. الردود هنا مبسطة للتجربة، وفي حسابك يفهم الوكيل أكثر ويرد من عقاراتك" },
  { path: "/inbox", name: "المحادثات", tip: "افتح محادثة نورة: أرسلت صوتية وحداء كتبها ورد عليها. وتقدر تتولى أي محادثة بنفسك" },
  { path: "/listings", name: "العقارات", tip: "اضغط «يطابق» تحت أي عقار، وشوف مين كان ينتظر مثله. واضغط «انشر» لتشوف صفحة العقار ورمز اللوحة وصور السناب، و«تعديل» لصفحة المالك" },
  { path: "/offers", name: "عروض الملاك", tip: "مالك عرض فيلته على واتساب، وحداء سأله عن التفاصيل والصور. بضغطة تصير ضمن عقاراتك" },
  { path: "/customers", name: "العملاء", tip: "طلب كل عميل وميزانيته ومرحلته. فلتر الجادين، أو غير مرحلة عميل" },
  { path: "/bookings", name: "المواعيد", tip: "سلطان يطلب زيارة بدون مسوق. راجع طلبه ووافق عليه، ويوصله رمز الدخول. وبعد المعاينة يقيمها العميل" },
  { path: "/handoffs", name: "التحويلات", tip: "كل عميل يحتاج شخص من المكتب، مع ملخص طلبه في ثلاثة أسطر" },
  { path: "/rentals", name: "عقود الإيجار", tip: "قبل نهاية العقد يسأل حداء المستأجر والمالك عن التجديد. أضف عقد وجربها" },
  { path: "/marketers", name: "المسوقون", tip: "كل عميل يروح لمسوق حيه، ويدخل حداء من حسابه ويشوف عملاءه هو فقط" },
  { path: "/commissions", name: "العمولات", tip: "عمولة كل صفقة ونصيب المسوق منها، ومين باقي له. علم على وحدة أنها انصرفت" },
  { path: "/knowledge", name: "معلومات للوكيل", tip: "أضف جواب لسؤال، وبعدها اسأل عنه في «جرب الوكيل» وشوفه يرد به" },
  { path: "/whatsapp", name: "أرقام واتساب", tip: "رقم للمكتب ورقم لكل فرع أو مسوق، وكل المحادثات في مكان واحد. سم الرقم أو اربطه بمسوق" },
  { path: "/settings", name: "التقرير اليومي", tip: "ملخص يومك يوصل جوالك كل مساء، وهنا التقارير السابقة" },
];

export function DemoGuide({ path }: { path: string }) {
  const at = STOPS.findIndex((s) => path === s.path || path.startsWith(`${s.path}/`));
  const stop = STOPS[at], next = STOPS[at + 1];
  return (
    <aside className="demo" aria-label="دليل التجربة">
      <div>
        <b>{stop?.tip ?? "تصفح براحتك، كل الصفحات تشتغل"}</b>
        <p className="small">مكتب تجريبي ببيانات غير حقيقية، ما ينرسل منه شي لأحد{stop && `، ${at + 1}\u00a0من\u00a0${STOPS.length}`}</p>
      </div>
      <div className="row">
        {(next || !stop) && <Link className="btn" href={(next ?? STOPS[0]).path}>{stop ? "التالي: " : "ابدأ من: "}{(next ?? STOPS[0]).name}</Link>}
        <a className="btn primary" href="/signup">سجل مكتبك</a>
      </div>
    </aside>
  );
}
