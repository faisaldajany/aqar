/** Everything the home page says, in Arabic and English. */
import type { PropertyType } from "@/lib/property-pictures";

/** What one type of property shows in the chat: the customer's question, and the property in the answer. */
export type Sample = { name: string; ask: string; what: string; price: string };
export type Listing = { kind: string; title: string; asked: string; district: string; min: number; max: number; step: number; price: number };
export type Seeker = { name: string; listing: number; budget: number; days: number };

/** Sample customers of the matching demo; {@code listing} is the sample property each one asked for. */
const seekers = (names: string[]): Seeker[] =>
  [[0, 2000000, 12], [1, 65000, 5], [2, 1000000, 20], [0, 2300000, 31], [1, 75000, 9], [0, 1800000, 3], [2, 1200000, 16]]
    .map(([listing, budget, days], i) => ({ name: names[i], listing, budget, days }));

const n = (x: number) => x.toLocaleString("en-US");

const ar = {
  nav: { label: "القائمة", features: "المميزات", pricing: "الأسعار", faq: "الأسئلة", login: "دخول" },
  brand: "حداء",
  hero: {
    before: "يرد على عملائك، ويعلمك مين ينتظر", waits: ["شقة بالملقا", "فيلا بالنرجس", "عقارك الجديد"],
    say: "", // Arabic takes one of messages.ts
    chat: ["أهلا أبو فهد، وصلنا عقار قد يناسب طلبك: فيلا في النرجس بسعر 1,950,000 ريال", "أرسل لي صورتها", "أحجز لك معاينة بكرة 4:30 العصر؟"],
  },
  cta: "سجل مكتبك", demo: "جرب حداء", trial: "14 يوم بكل المزايا، بدون بطاقة",
  villa: "واجهة فيلا حديثة وقت المغرب، بسور حجري وباب كراج خشبي ونخيل",
  match: {
    title: "عميلك اللي ما لقى طلبه أمس، ترجع له اليوم",
    legend: "العقار الجديد", price: "السعر", sar: (x: number) => `${n(x)} ريال`,
    listings: [
      { kind: "v", title: "فيلا للبيع في النرجس", asked: "فيلا بيع في النرجس", district: "النرجس", min: 1500000, max: 2600000, step: 50000, price: 1950000 },
      { kind: "a", title: "شقة للإيجار في الياسمين", asked: "شقة إيجار في الياسمين", district: "الياسمين", min: 40000, max: 90000, step: 5000, price: 60000 },
      { kind: "m", title: "شقة للبيع في الملقا", asked: "شقة بيع في الملقا", district: "الملقا", min: 700000, max: 1400000, step: 50000, price: 950000 },
    ] as Listing[],
    seekers: seekers(["أبو فهد", "أم سعود", "عبدالله", "نورة", "ناصر", "سلطان", "ريم"]),
    budget: (what: string, b: number) => `${what}، حدود ${n(b)}`,
    count: (c: number) => (c === 0 ? "ما فيه عميل بهالميزانية حاليا" : c === 1 ? "عميل واحد طلب مثله" : c === 2 ? "عميلين طلبوا مثله" : `${c} عملاء طلبوا مثله`),
    fits: "ضمن الميزانية", over: (p: number) => `أعلى بـ ${p}%`, ago: (d: number) => `قبل ${d} يوم`,
    sent: "انرسل", send: (c: number): string => (c === 1 ? "أرسل له العقار" : "أرسل لهم العقار"),
  },
  chat: {
    title: "يلقى طلبه ويحجز، في نفس المحادثة",
    steps: ["يبحث في عقاراتك أنت", "يرسل الصور والموقع والسعر", "يحجز المعاينة ويغيرها"],
    office: "مكتب الأفق العقاري", by: "يرد عن المكتب: حداء، 11:42 مساء",
    pick: "نوع العقار",
    types: {
      "فيلا": { name: "فيلا", ask: "السلام عليكم، عندكم فيلا بالنرجس حدود 2 مليون؟", what: "فيلا في النرجس، 5 غرف، 375 م²", price: "1,950,000 ريال" },
      "شقة": { name: "شقة", ask: "أبي شقة إيجار بالياسمين حدود 65 ألف", what: "شقة في الياسمين، 3 غرف، 150 م²", price: "60,000 ريال بالسنة" },
      "دور": { name: "دور", ask: "عندكم دور علوي بحطين؟", what: "دور علوي في حطين بمدخل مستقل، 4 غرف، 260 م²", price: "95,000 ريال بالسنة" },
      "دوبلكس": { name: "دوبلكس", ask: "أدور دوبلكس للشراء بالياسمين", what: "دوبلكس في الياسمين، 5 غرف، 320 م²", price: "2,350,000 ريال" },
      "أرض": { name: "أرض", ask: "فيه أرض سكنية بالقيروان؟", what: "أرض سكنية في القيروان، شارع 15، 400 م²", price: "1,250,000 ريال" },
      "عمارة": { name: "عمارة", ask: "أبي عمارة استثمار بالعارض", what: "عمارة سكنية في العارض، 600 م²", price: "6,500,000 ريال" },
      "محل": { name: "محل", ask: "عندكم محل للإيجار بالصحافة؟", what: "محل في الصحافة على شارع تجاري، 90 م²", price: "110,000 ريال بالسنة" },
      "مكتب": { name: "مكتب", ask: "أبي مكتب بالعليا حدود 130 ألف", what: "مكتب في العليا، 180 م²", price: "120,000 ريال بالسنة" },
      "استراحة": { name: "استراحة", ask: "عندكم استراحة للبيع بالعمارية؟", what: "استراحة في العمارية بمسبح، 1,200 م²", price: "1,900,000 ريال" },
      "مستودع": { name: "مستودع", ask: "أبي مستودع إيجار بالسلي", what: "مستودع في السلي، 800 م²", price: "160,000 ريال بالسنة" },
    } as Record<PropertyType, Sample>,
    rest: ["أحجز لك معاينة؟ عندنا بكرة 4:30 العصر أو 6:00 المغرب", "4:30 العصر", "تم، موعدك بكرة 4:30 العصر مع خالد"],
  },
  compare: {
    title: "ثلاث رسايل وصلت وأنت مشغول", label: "قارن اليوم", withIt: "مع حداء", without: "بدون حداء", none: "بدون رد",
    rows: [["2:15 م", "متى أقدر أشوف الشقة بالملقا؟", "حجز معاينة بكرة 7:30"], ["6:05 م", "كم إيجار الشقة اللي بالياسمين؟", "أرسل لها شقتين تختار منها"], ["11:42 م", "عندكم فيلا بالنرجس حدود 2 مليون؟", "حجز معاينة بكرة 4:30"]],
    good: "لما فضيت: معاينتين محجوزة، وعميلة تنتظر تختار", bad: "لما فضيت: ترد عليهم واحد واحد، وواحد منهم حجز عند مكتب ثاني",
  },
  day: {
    title: "تفتح الصبح وتعرف وش عليك", head: "اليوم في مكتبك",
    viewings: "معاينات اليوم", viewingRows: [["4:30 م", "أبو فهد، فيلا النرجس", "خالد"], ["6:00 م", "أم سعود، شقة الياسمين", "سارة"], ["7:30 م", "عبدالله، شقة الملقا", "خالد"]],
    needs: "يحتاجون منك شي", needRows: [["اتصال", "نورة تبي تكلم أحد من المكتب"], ["تفاوض", "ناصر يسأل عن آخر سعر"], ["ترخيص", "إعلان فيلا النرجس ينتهي بعد 7 أيام"]],
    why: ["كل عميل عند مسوق حيه", "الإعلان المنتهي ما ينعرض", "المالك يعرف وش صار على عقاره", "المسوق يشوف عملاءه فقط", "نزل السعر؟ يعرفون", "المالك يعرض، وحداء يكتب", "صفحة لكل عقار", "عقد الإيجار ما ينتهي فجأة"],
  },
  limits: {
    title: "يعرف حدوده، والقرار عندك",
    items: [["السعر يحدده مكتبك", "طيب كم آخر سعر؟ تنزل للستين؟", "السعر يحدده المكتب، بخلي خالد يكلمك بخصوصه"], ["ما يخترع عقار ما عندك", "عندكم شي بالعارض؟", "حاليا ما عندنا بالعارض، بس عندنا بالنرجس والياسمين. أرسلها لك؟"], ["يقول إنه مساعد آلي", "أنت موظف ولا بوت؟", "أنا مساعد المكتب الآلي، وأقدر أوصلك بخالد متى ما تبي"]],
  },
  setup: {
    title: "تشغله بنفسك في نص ساعة",
    steps: [["سجل", "دقيقتين"], ["اربط واتساب المكتب", "5 دقايق"], ["ارفع عقاراتك", "15 دقيقة"], ["جربه كأنك عميل", "5 دقايق"]],
  },
  pricing: {
    title: "تدفع على قد شغلك", chats: "محادثات بالشهر",
    month: "ر.س بالشهر", day: (x: number) => ["يعني ", `${n(x)} ريال باليوم`, "، ويرد على عملائك ليل ونهار"],
    names: ["البداية", "الأساسي", "النمو"], has: "موجودة", hasNot: "مو في الباقة", plan: (name: string, extra: number, cost: number) => `باقة ${name}${extra ? `، فيها ${n(extra)} محادثة زيادة بـ ${n(cost)} ر.س` : ""}`,
    rows: [["بالشهر", "199 ر.س", "499 ر.س", "999 ر.س"], ["محادثات", "100", "500", "2,000"], ["بعد الحد", "يحولها لك", "0.50 ر.س للمحادثة", "0.50 ر.س للمحادثة"], ["يرد ويحجز ويسمع الصوتيات", "✓", "✓", "✓"], ["صفحة لكل عقار وصفحة لمكتبك", "✓", "✓", "✓"], ["يراسل اللي سألوا قبل", "", "✓", "✓"], ["المكالمات الفائتة وعروض الملاك", "", "✓", "✓"], ["صور جاهزة ومنشورات «مطلوب»", "", "✓", "✓"], ["عملاؤك القدام من Excel", "", "✓", "✓"], ["مساعد للمسوق على واتساب", "", "✓", "✓"], ["دخول لكل مسوق، وتحويل إذا تأخر", "", "", "✓"], ["تقرير وصفحة لكل مالك", "", "", "✓"], ["العمولات وعقود الإيجار والتحليلات", "", "", "✓"], ["أي إعلان جاب لك صفقات", "", "", "✓"], ["التعاون مع المكاتب الثانية", "", "", "✓"], ["مسوقين", "1", "1", "حتى 5"], ["أرقام واتساب", "1", "1", "حتى 5"]],
  },
  faq: {
    title: "قبل ما تقرر",
    items: [
      ["وش يصير بعد التجربة؟", "التجربة 14 يوم بكل مزايا باقة النمو وبدون بطاقة، وبعدها تختار باقتك"],
      ["كيف تنحسب المحادثة؟", "كل عميل تتواصل معه خلال 24 ساعة محادثة وحدة، مهما كان عدد الرسائل"],
      ["فيه رسوم غير الباقة؟", "رسوم واتساب تدفعها لميتا مباشرة حسب تسعيرتها، وحداء ما ياخذ عليها أي زيادة. وما فيه رسوم تأسيس، ولا ضريبة على الأسعار لأن حداء غير مسجل في ضريبة القيمة المضافة حاليا"],
      ["رقم واتساب مكتبي يتأثر؟", "تربطه من نافذة Meta الرسمية، ويبقى نفس الرقم وتكمل ترد من تطبيق واتساب للأعمال. وإذا رد أحد منكم في محادثة، يوقف حداء فيها"],
      ["مين يقدر يقرأ محادثات عملائي؟", "أنت وفريق مكتبك. وفريق حداء يقدر يراجعها لتحسين جودة الردود. ما نبيع بياناتك، وما نستخدم محادثات مكتبك لمكتب ثاني"],
      ["وإذا انباع العقار؟", "تعلم عليه «مباع» أو «مؤجر» من لوحتك، ويوقف حداء عرضه على العملاء. تحديث عقاراتك عليك"],
      ["لو عطى العميل معلومة غلط؟", "حداء يرد من العقارات اللي رفعتها فقط. إذا سأل العميل عن شي مو عنده، يقول ما عنده معلومة ويحوله لك"],
      ["عملائي يرسلون صوتيات", "حداء يسمعها ويرد عليها كتابة، وتلقى كلام العميل مكتوب في المحادثة. وإذا ما كانت واضحة، يطلب منه يعيدها أو يكتب طلبه"],
      ["يرد بأكثر من لغة؟", "إيه، بالعربي والإنجليزي. يرد على العميل بنفس اللغة اللي كتب فيها"],
      ["أقدر ألغي؟", "متى ما تبي، بدون عقد وبدون رسوم إلغاء"],
    ],
  },
  talk: {
    title: "عندك سؤال؟ اكتبه لنا", name: "اسمك", contact: "جوالك أو بريدك", message: "رسالتك", send: "أرسل", sending: "جار الإرسال…",
    incomplete: "اكتب اسمك وجوالك أو بريدك ورسالة من 10 أحرف على الأقل", failed: "تعذر الإرسال. حاول مرة أخرى",
    sent: "وصلتنا رسالتك، ونرد عليك خلال يوم عمل", offline: "تعذر الإرسال. تحقق من الاتصال وحاول مرة أخرى",
  },
  close: {
    title: "نص ساعة، ويصير يرد عن مكتبك",
  },
};

export type HomeCopy = typeof ar;

const en: HomeCopy = {
  nav: { label: "Menu", features: "Features", pricing: "Pricing", faq: "Questions", login: "Sign in" },
  brand: "Hidaa",
  hero: {
    before: "Answers your customers, and tells you who is waiting for", waits: ["a flat in Al Malqa", "a villa in Al Narjis", "your new listing"],
    say: "Hidaa is an automated assistant on your real-estate office's WhatsApp number. It answers from your listings 24 hours a day, books the viewing, and hands you the customer with a summary of what they want",
    chat: ["Hello Abu Fahad, we have a property that may suit you: a villa in Al Narjis at SAR 1,950,000", "Send me a photo", "Shall I book you a viewing tomorrow at 4:30 pm?"],
  },
  cta: "Register your office", demo: "Try Hidaa", trial: "14 days with everything, no card",
  villa: "The front of a modern villa at dusk, with a stone wall, a wooden garage door and palm trees",
  match: {
    title: "Yesterday you had nothing for them. Today you do",
    legend: "The new property", price: "Price", sar: (x) => `SAR ${n(x)}`,
    listings: [
      { ...ar.match.listings[0], title: "Villa for sale in Al Narjis", asked: "Villa to buy in Al Narjis", district: "Al Narjis" },
      { ...ar.match.listings[1], title: "Flat for rent in Al Yasmin", asked: "Flat to rent in Al Yasmin", district: "Al Yasmin" },
      { ...ar.match.listings[2], title: "Flat for sale in Al Malqa", asked: "Flat to buy in Al Malqa", district: "Al Malqa" },
    ],
    seekers: seekers(["Abu Fahad", "Umm Saud", "Abdullah", "Noura", "Nasser", "Sultan", "Reem"]),
    budget: (what, b) => `${what}, around ${n(b)}`,
    count: (c) => (c === 0 ? "No customer has this budget right now" : c === 1 ? "One customer asked for this" : `${c} customers asked for this`),
    fits: "Within budget", over: (p) => `${p}% over`, ago: (d) => `${d} days ago`,
    sent: "Sent", send: (c) => (c === 1 ? "Send them the property" : "Send it to all of them"),
  },
  chat: {
    title: "They find it and book it, in the same chat",
    steps: ["It searches your own listings", "It sends the photos, location and price", "It books the viewing, and moves it"],
    office: "Al Ofoq Real Estate", by: "Hidaa is answering for the office, 11:42 pm",
    pick: "Property type",
    types: {
      "فيلا": { name: "Villa", ask: "Hello, do you have a villa in Al Narjis for around 2 million?", what: "Villa in Al Narjis, 5 bedrooms, 375 m²", price: "SAR 1,950,000" },
      "شقة": { name: "Apartment", ask: "I need an apartment to rent in Al Yasmin, up to 65,000", what: "Apartment in Al Yasmin, 3 bedrooms, 150 m²", price: "SAR 60,000 a year" },
      "دور": { name: "Floor", ask: "Do you have an upper floor in Hittin?", what: "Upper floor in Hittin with its own entrance, 4 bedrooms, 260 m²", price: "SAR 95,000 a year" },
      "دوبلكس": { name: "Duplex", ask: "I want to buy a duplex in Al Yasmin", what: "Duplex in Al Yasmin, 5 bedrooms, 320 m²", price: "SAR 2,350,000" },
      "أرض": { name: "Land", ask: "Any residential land in Al Qairawan?", what: "Residential land in Al Qairawan, 15 m street, 400 m²", price: "SAR 1,250,000" },
      "عمارة": { name: "Building", ask: "I want a building to invest in, in Al Arid", what: "Residential building in Al Arid, 600 m²", price: "SAR 6,500,000" },
      "محل": { name: "Shop", ask: "Do you have a shop to rent in Al Sahafah?", what: "Shop in Al Sahafah on a commercial street, 90 m²", price: "SAR 110,000 a year" },
      "مكتب": { name: "Office", ask: "I need an office in Al Olaya, around 130,000", what: "Office in Al Olaya, 180 m²", price: "SAR 120,000 a year" },
      "استراحة": { name: "Rest house", ask: "Do you have a rest house for sale in Al Ammariyah?", what: "Rest house in Al Ammariyah with a pool, 1,200 m²", price: "SAR 1,900,000" },
      "مستودع": { name: "Warehouse", ask: "I need a warehouse to rent in Al Sulay", what: "Warehouse in Al Sulay, 800 m²", price: "SAR 160,000 a year" },
    } as Record<PropertyType, Sample>,
    rest: ["Shall I book you a viewing? Tomorrow we have 4:30 pm or 6:00 pm", "4:30 pm", "Done, you're booked for tomorrow at 4:30 pm with Khalid"],
  },
  compare: {
    title: "Three messages came in while you were busy", label: "Compare the day", withIt: "With Hidaa", without: "Without Hidaa", none: "No reply",
    rows: [["2:15 pm", "When can I see the flat in Al Malqa?", "Viewing booked, tomorrow 7:30"], ["6:05 pm", "How much is the flat in Al Yasmin?", "Two flats sent to choose from"], ["11:42 pm", "Do you have a villa in Al Narjis, around 2 million?", "Viewing booked, tomorrow 4:30"]],
    good: "When you're free: two viewings booked, and one customer choosing", bad: "When you're free: you answer them one by one, and one has already booked with another office",
  },
  day: {
    title: "Open it in the morning and know what needs you", head: "Today at your office",
    viewings: "Today's viewings", viewingRows: [["4:30 pm", "Abu Fahad, Al Narjis villa", "Khalid"], ["6:00 pm", "Umm Saud, Al Yasmin flat", "Sara"], ["7:30 pm", "Abdullah, Al Malqa flat", "Khalid"]],
    needs: "Waiting for you", needRows: [["Call", "Noura wants to talk to someone at the office"], ["Offer", "Nasser is asking for the final price"], ["Licence", "The Al Narjis villa ad expires in 7 days"]],
    why: ["Each customer goes to their district's marketer", "An expired ad is never shown", "Owners know what happened with their property", "A marketer sees only their own customers", "Price dropped? They hear about it", "Owners offer, Hidaa writes it down", "A page for every property", "Leases don't end by surprise"],
  },
  limits: {
    title: "It knows its limits, and you decide",
    items: [["Your office sets the price", "So what's your final price? Would you take sixty?", "The office decides the price. I'll ask Khalid to talk to you about it"], ["It never invents a property", "Anything in Al Arid?", "We have nothing in Al Arid right now, but we do in Al Narjis and Al Yasmin. Shall I send them?"], ["It says it is automated", "Are you a person or a bot?", "I'm the office's automated assistant, and I can put you through to Khalid whenever you like"]],
  },
  setup: {
    title: "Set it up yourself in half an hour",
    steps: [["Sign up", "2 minutes"], ["Connect WhatsApp", "5 minutes"], ["Add your listings", "15 minutes"], ["Try it as a customer", "5 minutes"]],
  },
  pricing: {
    title: "Pay for the work you have", chats: "Conversations a month",
    month: "SAR a month", day: (x) => ["That's ", `SAR ${n(x)} a day`, ", with your customers answered day and night"],
    names: ["Starter", "Basic", "Growth"], has: "Included", hasNot: "Not included", plan: (name, extra, cost) => `${name} plan${extra ? `, with ${n(extra)} extra conversations for SAR ${n(cost)}` : ""}`,
    rows: [["A month", "SAR 199", "SAR 499", "SAR 999"], ["Conversations", "100", "500", "2,000"], ["Past the limit", "Handed to you", "SAR 0.50 each", "SAR 0.50 each"], ["Replies, books, hears voice notes", "✓", "✓", "✓"], ["A page per property and one for your office", "✓", "✓", "✓"], ["Writes to customers who asked before", "", "✓", "✓"], ["Missed calls and owners' offers", "", "✓", "✓"], ["Ready pictures and “wanted” posts", "", "✓", "✓"], ["Your old customers from Excel", "", "✓", "✓"], ["A WhatsApp assistant for marketers", "", "✓", "✓"], ["A login per marketer, and handover if slow", "", "", "✓"], ["A report and page for each owner", "", "", "✓"], ["Commissions, leases and full analytics", "", "", "✓"], ["Which ad brought you deals", "", "", "✓"], ["Working with other offices", "", "", "✓"], ["Marketers", "1", "1", "Up to 5"], ["WhatsApp numbers", "1", "1", "Up to 5"]],
  },
  faq: {
    title: "Before you decide",
    items: [
      ["What happens after the trial?", "The trial is 14 days with everything in Growth and no card, then you choose your plan"],
      ["What counts as a conversation?", "One customer within 24 hours is one conversation, however many messages"],
      ["Is there anything to pay besides the plan?", "You pay WhatsApp's fees straight to Meta at its own rates, and Hidaa adds nothing on top. There is no setup fee, and no VAT on the prices because Hidaa is not registered for VAT at the moment"],
      ["Does it affect my office's WhatsApp number?", "You connect it in Meta's own window, keep the same number, and carry on replying from the WhatsApp Business app. When one of you replies in a chat, Hidaa stops in it"],
      ["Who can read my customers' chats?", "You and your office's team. The Hidaa team can review them to improve the replies. We don't sell your data, and we don't use your office's chats for another office"],
      ["What if a property is sold?", "Mark it sold or rented in your dashboard, and Hidaa stops showing it to customers. Keeping your listings up to date is up to you"],
      ["What if it gives a customer wrong information?", "Hidaa answers only from the listings you added. If a customer asks about something it doesn't have, it says so and passes them to you"],
      ["My customers send voice notes", "Hidaa listens to them and replies in writing, and you find what the customer said written out in the chat. If one isn't clear, it asks them to repeat it or type it"],
      ["Does it reply in more than one language?", "Yes, in Arabic and English. It replies in the language the customer wrote in"],
      ["Can I cancel?", "Whenever you like, with no contract and no cancellation fee"],
    ],
  },
  talk: {
    title: "Have a question? Write to us", name: "Your name", contact: "Your mobile or email", message: "Your message", send: "Send", sending: "Sending…",
    incomplete: "Write your name, your mobile or email, and a message of at least 10 characters", failed: "Couldn't send. Please try again",
    sent: "We got your message and will reply within one working day", offline: "Couldn't send. Check your connection and try again",
  },
  close: {
    title: "Half an hour, and it answers for your office",
  },
};

export const COPY = { ar, en };
