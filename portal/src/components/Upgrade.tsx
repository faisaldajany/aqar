"use client";

import Link from "next/link";
import type { Feature } from "@/lib/api";

const WHERE: Record<Feature, ["BASIC" | "GROWTH", string]> = {
  REACH_OUT: ["BASIC", "يراسل حداء العملاء اللي سألوا قبل: بالعقار الجديد، وبنزول السعر، ولمن توقف عن الرد"],
  MISSED_CALLS: ["BASIC", "اللي يتصل وما ترد عليه توصله رسالة على واتساب، ويكمل معه حداء"],
  OFFERS: ["BASIC", "إذا راسلك مالك يعرض عقاره، يجمع حداء التفاصيل والصور ويحطها هنا جاهزة"],
  POSTS: ["BASIC", "صور جاهزة لسناب وإكس من صور العقار، فيها السعر ورقم الترخيص والرمز"],
  WAITLIST: ["BASIC", "زر «بلغني إذا توفر مثله» على صفحة العقار بعد ما ينباع"],
  WANTED: ["BASIC", "منشور جاهز باللي يطلبونه عملاؤك وما عندك، يجيب لك ملاكه"],
  OLD_CUSTOMERS: ["BASIC", "ارفع عملاءك القدام من Excel، ويطابقهم حداء مع عقاراتك"],
  ASSISTANT: ["BASIC", "المسوق يضيف العقار ويغير سعره ويعرف مواعيده من واتساب"],
  SOURCES: ["GROWTH", "رابط لكل إعلان، وتعرف أي واحد جاب لك صفقات"],
  PARTNERS: ["GROWTH", "عندك العقار وعند مكتب ثاني العميل، أو العكس، وتقتسمون العمولة"],
  MARKETER_LOGINS: ["GROWTH", "كل مسوق يدخل من جواله ويشوف عملاءه هو فقط"],
  ROUTING: ["GROWTH", "إذا تأخر المسوق، ينتقل العميل لمسوق ثاني قبل ما يروح لمكتب غيرك"],
  OWNER_REPORTS: ["GROWTH", "كل مالك له تقرير أسبوعي وصفحة خاصة يشوف فيها وش صار على عقاره"],
  RENTALS: ["GROWTH", "يسأل حداء المستأجر والمالك عن التجديد قبل نهاية العقد"],
  ANALYTICS: ["GROWTH", "وش يطلب عملاؤك وما عندك، وأي رقم يجيب لك صفقات، وليش ما تمت الباقي"],
  PRICE_ADVICE: ["GROWTH", "سعر كل عقار مقابل ميزانيات العملاء اللي طلبوا مثله"],
  OWNER_BIDS: ["GROWTH", "السومة توصل المالك على واتساب، ويوافق أو يرفض أو يكتب سعره، والعميل يوصله الرد"],
  WHY_NOT: ["GROWTH", "يسأل حداء اللي عاين وما كمل عن السبب، وتشوف كم واحد قال السعر"],
  MARKETER_DAY: ["GROWTH", "كل صباح توصل المسوق معايناته بأوقاتها، ومين أكد، وكم واحد ينتظر رده"],
  INSTALLMENTS: ["GROWTH", "إذا سأل العميل كم القسط، يعطيه حداء تقدير على نسبتك ومدتك"],
  DEPOSITS: ["GROWTH", "سجل العربون، ويوصل العميل المتفق عليه مكتوب، والعقار يوقف عرضه إذا وصل"],
  NO_SHOWS: ["BASIC", "اللي ما حضر معاينته يعرض عليه حداء وقت ثاني في نفس اليوم"],
  SHORTLISTS: ["BASIC", "رابط واحد فيه العقارات اللي محتار بينها عميلك، يفتحه أهله ويقولون رأيهم"],
  AFTER_DEAL: ["BASIC", "بعد الصفقة يشكر حداء العميل، ويطلب تقييمه على Google"],
  OPEN_HOUSES: ["GROWTH", "حدد يوم وساعتين، ويدعو حداء كل اللي ينتظرون مثل هذا العقار"],
  MEDIATION: ["GROWTH", "قبل نهاية عقد الوساطة، يوصل المالك وش سويت لعقاره ونطلب التجديد"],
  RENT_PAYMENTS: ["GROWTH", "المستأجر يتذكر قبل كل دفعة، والمالك يعرف إذا وصلت"],
  MAINTENANCE: ["GROWTH", "المستأجر يكتب وش الخربان على واتساب، ويوصلك بلاغ تتابعه لين يخلص"],
  UNITS: ["GROWTH", "عمارة بترخيص واحد، والوكيل يعرف وش المتاح من شققها وأسعارها"],
  COMMISSIONS: ["GROWTH", "عمولة كل صفقة ونصيب المسوق منها، ومين باقي له"],
};
const NAME = { BASIC: "الأساسي", GROWTH: "النمو" };

/** What the next plan would do here. {@code fact} is the office's own number, when there is one: never an example. */
export function Upgrade({ feature, fact, note }: { feature: Feature; fact?: string; note?: string }) {
  const [plan, what] = WHERE[feature];
  return (
    <aside className="upgrade">
      <div>
        <b>{fact ?? what}</b>
        {note && <p>{note}</p>}
      </div>
      <Link className="btn" href={`/billing?plan=${plan}`}>{`في باقة ${NAME[plan]}`}</Link>
    </aside>
  );
}
