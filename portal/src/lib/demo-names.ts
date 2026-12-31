/** The demo's property names in English, as the server would have them translated; see lib/names.ts. */
const EN: Record<string, string> = {
  "مكتب الأفق العقاري": "Al Ufuq Real Estate",
  "فيلا 5 غرف بفناء داخلي": "5-room villa with an inner courtyard",
  "شقة 3 غرف دور أول": "3-room first-floor apartment",
  "شقة بمدخل خاص": "Apartment with a private entrance",
  "فيلا دوبلكس زاوية": "Corner duplex villa",
  "شقة عائلية قريبة من المدارس": "Family apartment close to schools",
  "فيلا مودرن درج صالة": "Modern villa with stairs in the living room",
  "دور علوي بمدخل مستقل": "Upper floor with its own entrance",
  "شقة غرفتين وصالة": "2-room apartment with a living room",
  "أرض سكنية على شارع 15": "Residential land on a 15 m street",
  "مكتب بإطلالة على الشارع": "Office overlooking the street",
  "فيلا واسعة بملحق": "Spacious villa with an annex",
  "شقة مؤثثة": "Furnished apartment",
  "شقة بروف خاص": "Apartment with a private roof",
  "فيلا جديدة بمصعد": "New villa with a lift",
  "شقة 12 في الياسمين": "Apartment 12 in Al Yasmin",
  "دور أرضي في حطين": "Ground floor in Hittin",
  "مكتب في العليا": "Office in Al Olaya",
  "درج داخلي، مجلس خارجي، موقف سيارتين": "Inner stairs, an outdoor majlis, parking for two cars",
};
const corrected: Record<string, Record<string, string>> = {};

const answer = (lang: string) => ({ words: { ...(lang === "en" ? EN : {}), ...corrected[lang] }, missing: 0 });
export const NAMES = {
  known: ({ id }: { id: string }) => answer(id),
  set: ({ id, b }: { id: string; b: Record<string, unknown> }) => {
    corrected[id] = { ...corrected[id], [String(b.source)]: String(b.words) };
    return answer(id);
  },
  /** For /p/demo, which the server draws. */
  of: (lang: string, text: string) => (lang === "en" ? EN[text] ?? text : text),
};
