package sa.waslah.agent.agent;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic checks on the model's final reply before it reaches a customer. The prompt asks
 * for the same rules; this catches the cases where the model ignores them.
 */
public final class ReplyGuard {

    public record Verdict(boolean ok, String reason) {
        static final Verdict OK = new Verdict(true, null);

        /** What to tell the model so it can put the reply right; null when there is nothing to tell. */
        String correction() {
            if (ok) return null;
            return reason.startsWith("unknown_license") ? UNKNOWN_LICENSE : "too_long".equals(reason) ? TOO_LONG : null;
        }
    }

    static final int MAX_CHARS = 1200;

    /** Ad license numbers on Saudi listings are 10 digits starting with 7. Arabic-Indic digits are normalised first. */
    private static final Pattern LICENSE = Pattern.compile("(?<!\\d)7\\d{9}(?!\\d)");

    private ReplyGuard() {
    }

    /**
     * @param reply            the model's text
     * @param allowedLicenses  licenses returned by search in this run plus those already sent in this conversation
     */
    public static Verdict check(String reply, Collection<String> allowedLicenses) {
        if (reply == null || reply.isBlank()) {
            return new Verdict(false, "empty");
        }
        if (reply.length() > MAX_CHARS) {
            return new Verdict(false, "too_long");
        }
        Set<String> allowed = new HashSet<>(allowedLicenses);
        Matcher m = LICENSE.matcher(normalizeDigits(reply));
        while (m.find()) {
            if (!allowed.contains(m.group())) {
                return new Verdict(false, "unknown_license:" + m.group());
            }
        }
        return Verdict.OK;
    }

    private static final Pattern AVAILABILITY = Pattern.compile(
            "متوفر|متاح|عندنا|لدينا|موجود|ما فيه|مافي|لا يوجد|لا توجد|توجد|we have|available", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROPERTY = Pattern.compile(
            "فيل|فلل|فل[ةه]|شق[ةه]|شقق|أرض|ارض|أراضي|اراضي|دور|دوبلكس|عمار|محل|عقار|villa|apartment|land|shop",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HANDOFF_PROMISE = Pattern.compile(
            "(^|[^\\p{L}])و?حو[ّ]?ل(ت|نا)|بيواصل معك|بيتحو[ّ]?ل|[أا]ح+و[ّ]?ل|بح+و[ّ]?ل|س[أا]ح+و[ّ]?ل|مح+و[ّ]?لك|يح+و[ّ]?لك|سأقوم بتحويل|تحويلك|يتواصل معك|سيتواصل|(سيتم|بيتم|راح يتم)\\s+(ال)?تواصل|بيتواصل|بيكلمك|يكلمك|(بـ?|س)?يراجع معك|(بـ?|س)?يتابع معك|(بـ?|س)يرد عليك|يعطيك\\s+(ال)?(مس[ؤو]|زميل|مكتب|أحد|احد)|transfer|connect you",
            Pattern.CASE_INSENSITIVE);

    /** The model sometimes writes a tool call as text instead of calling it; that must never reach a customer. */
    private static final Pattern LEAKED_TOOL_SYNTAX = Pattern.compile(
            "</?tools?>|</?call|default_api|functionCall|tool_code|search_listings|save_lead|get_viewing_slots|book_viewing|cancel_viewing|send_listing_card|save_property_offer|place_bid|estimate_installment|license_found|share_shortlist|report_maintenance|free_units|price_type|handoff_to_marketer",
            Pattern.CASE_INSENSITIVE);
    /** The model's own notes about the conversation ("المستخدم طلب… الرد:") must never reach a customer. */
    private static final Pattern LEAKED_REASONING = Pattern.compile(
            "المستخدم|العميل طلب|الرد\\s*:|قمت بالبحث|تم العرض|انتظر رده|انتظر إجابته|أنتظر رده|the user|user (asked|wants)",
            Pattern.CASE_INSENSITIVE);

    /** "I'll look for you" without actually searching. */
    private static final Pattern SEARCH_PROMISE = Pattern.compile(
            "بدور لك|أدور لك|ادور لك|أبحث لك|ابحث لك|بأبحث|سأبحث|ببحث|بحثت|جاري البحث|بشوف لك|أشوف لك|let me (check|look|search)",
            Pattern.CASE_INSENSITIVE);

    /** "Shall I transfer you?" — the rules say to transfer without asking in the cases that need it. */
    private static final Pattern HANDOFF_OFFER = Pattern.compile(
            "أحو[ّ]?لك|احو[ّ]?لك|نحو[ّ]?لك|أحو[ّ]?له لك|احو[ّ]?له لك|يحو[ّ]?لك|محو[ّ]?لك");
    /** Claims a cancellation happened. */
    private static final Pattern CANCEL_CLAIM = Pattern.compile(
            "ألغيت|الغيت|ألغينا|الغينا|تم إلغاء|تم الغاء|جاري إلغاء|جاري الغاء|cancelled|canceled", Pattern.CASE_INSENSITIVE);

    /** Claims a bid was written down. "تبي أسجل سومتك؟" is a question, and "سومتك مسجلة" may be about an earlier one. */
    private static final Pattern BID_CLAIM = Pattern.compile(
            "(سجلت|سجلنا|رفعت|رفعنا|وصلت|قدمت|أرسلت|ارسلت|تم تسجيل|تم رفع)\\s+(لك\\s+)?(ال)?سوم|(recorded|placed|registered|submitted) your bid|your bid (has been|was|is) (recorded|placed|registered|submitted)",
            Pattern.CASE_INSENSITIVE);

    /** Claims an owner's property was written down: "سجلت عرض أرضك". */
    private static final Pattern OFFER_CLAIM = Pattern.compile(
            "(سجلت|سجلنا|رفعت|رفعنا|وصلت|حفظت|استلمت|أضفت|اضفت|تم تسجيل|تم رفع|تم إضافة|تم حفظ)\\s+(لك\\s+)?((عرض|بيانات|معلومات|تفاصيل|طلب)\\s+)?"
                    + "(عقارك|[أا]رضك|فيلتك|فلتك|شقتك|دورك|بيتك|عمارتك|محلك|مكتبك|استراحتك|مستودعك|دوبلكسك)");

    static final String MUST_OFFER = "تنبيه داخلي لا يراه العميل: قلت إن عقار العميل سُجل لكنك لم تستدعِ save_property_offer في هذا الرد. "
            + "استدعها الآن بما ذكره عن عقاره ثم أعد كتابة ردك حسب نتيجتها.";
    static final String UNKNOWN_LICENSE = "تنبيه داخلي لا يراه العميل: ذكرت رقم ترخيص لم يأتِ من نتائج البحث، والعقار الذي وصفته غير موثوق. "
            + "استدعِ search_listings الآن بمعلومات العميل ثم أعد كتابة ردك من نتائجها فقط، وانسخ رقم الترخيص كما هو.";
    static final String TOO_LONG = "تنبيه داخلي لا يراه العميل: ردك أطول من المسموح. أعد كتابته للعميل بأقل من 600 حرف مع أهم عقارين أو ثلاثة فقط.";

    static final String MUST_BID = "تنبيه داخلي لا يراه العميل: قلت إن سومة العميل سُجلت لكنك لم تستدعِ place_bid. "
            + "استدعها الآن بمعرّف العقار والمبلغ ثم أعد كتابة ردك حسب نتيجتها.";
    static final String OFFER_HANDOFF = "تنبيه داخلي لا يراه العميل: سألت العميل إن كان يريد التحويل للمسوّق. "
            + "إن كان طلبه تفاوضاً أو خصماً أو دفعات أو تمويلاً أو شكوى أو طلب التحدث مع شخص، فاستدعِ handoff_to_marketer الآن "
            + "ثم أعد كتابة ردك دون سؤال. وإلا فأعد كتابة ردك دون عرض التحويل وأكمل خدمته بنفسك بالأدوات.";
    static final String MUST_CANCEL = "تنبيه داخلي لا يراه العميل: قلت إن الموعد أُلغي لكنك لم تستدعِ cancel_viewing. "
            + "استدعها الآن بمعرّف الموعد ثم أعد كتابة ردك.";

    static final String NO_TOOL_TEXT = "تنبيه داخلي لا يراه العميل: كتبت استدعاء أداة كنص داخل الرد. "
            + "لا تكتب أسماء الأدوات أو صيغتها أبداً؛ استدعِ الأداة استدعاءً فعلياً ثم اكتب للعميل رداً عادياً فقط.";
    static final String NO_REASONING = "تنبيه داخلي لا يراه العميل: كتبت ملاحظاتك الداخلية (مثل: المستخدم طلب، الرد:) داخل الرد. "
            + "اكتب للعميل رسالته فقط بصيغة المخاطب، وإن احتجت معلومة عن العقارات فاستدعِ search_listings أولاً.";
    static final String MUST_SEARCH = "تنبيه داخلي لا يراه العميل: لم تستدعِ search_listings في هذا الرد. "
            + "لا تؤكد ولا تنفِ توفر أي عقار قبل البحث. استدعِ search_listings الآن بالمعلومات المتوفرة ثم أعد كتابة ردك.";
    static final String MUST_HANDOFF = "تنبيه داخلي لا يراه العميل: قلت إنك ستحوّل العميل أو إن أحداً سيتواصل معه، "
            + "لكنك لم تستدعِ handoff_to_marketer. استدعها الآن ثم أعد كتابة ردك.";

    /**
     * Returns an internal note when the reply relies on a tool the model did not call:
     * claiming a property is (or is not) available without searching, or promising a human
     * without handing off. Questions ("أحولك للمسوّق؟") are offers, not promises.
     */
    /** Sent to the model (never the customer) when it returned no text. */
    public static final String EMPTY_REPLY =
            "(تنبيه داخلي من النظام، لا تذكره للعميل) لم تكتب رداً للعميل. اكتب الآن ردك للعميل على آخر رسالة بناءً على نتائج الأدوات.";

    public static String correction(String reply, Set<String> toolsCalled, boolean handedOff) {
        if (reply == null) {
            return null;
        }
        if (LEAKED_TOOL_SYNTAX.matcher(reply).find()) {
            return NO_TOOL_TEXT;
        }
        if (LEAKED_REASONING.matcher(reply).find()) {
            return NO_REASONING;
        }
        boolean searched = toolsCalled.contains(AgentTools.SEARCH);
        if (!searched && AVAILABILITY.matcher(reply).find() && PROPERTY.matcher(reply).find()) {
            return MUST_SEARCH;
        }
        if (!searched && SEARCH_PROMISE.matcher(reply).find()) {
            return MUST_SEARCH;
        }
        if (CANCEL_CLAIM.matcher(reply).find() && !toolsCalled.contains(AgentTools.CANCEL)) {
            return MUST_CANCEL;
        }
        if (BID_CLAIM.matcher(withoutMarks(reply)).find() && !toolsCalled.contains(AgentTools.BID)) {
            return MUST_BID;
        }
        if (OFFER_CLAIM.matcher(withoutMarks(reply)).find() && !toolsCalled.contains(AgentTools.OFFER)) {
            return MUST_OFFER;
        }
        if (REPORT_CLAIM.matcher(withoutMarks(reply)).find() && !toolsCalled.contains(AgentTools.MAINTENANCE)) return MUST_REPORT;
        if (!handedOff && hasQuestionOffer(reply)) {
            return OFFER_HANDOFF;
        }
        // A bid or an owner's property already alerted the office, so "المكتب يتواصل معك" is true without a handoff.
        if (!handedOff && !toolsCalled.contains(AgentTools.BID) && !toolsCalled.contains(AgentTools.OFFER)) {
            // «بحولك للمسوق، تفضل واتساب أو اتصال؟» promises, then asks.
            for (String sentence : reply.split("(?<=[.!؟?،\\n])")) {
                String s = sentence.trim();
                if (!OFFERS.matcher(s).find() && !s.endsWith("؟") && !s.endsWith("?") && HANDOFF_PROMISE.matcher(s).find()) {
                    return MUST_HANDOFF;
                }
            }
        }
        return null;
    }

    /** Asking for the last price or a lower one. "أرخص شي عندكم" is a search, and "نزل سعرها؟" a question. */
    private static final Pattern HAGGLE = Pattern.compile("[آا]خر سعر|السعر النهائي|سعر نهائي|تنزل(ون|وا)?\\s+(لي\\s+|لنا\\s+)?(في |من |ب)?السعر|(فيه|في|ممكن|تعطوني|تعطيني|أبي|ابي)\\s+خصم");
    /** The reply answers with what the listing says its price is: الحد, or السوم. */
    private static final Pattern SAYS_PRICE_TYPE = Pattern.compile("(^|[^\\p{L}])[وب]?(ال)?(حد|حدا|سوم|حده|حدها)($|[^\\p{L}])");

    static final String MUST_NEGOTIATE = "تنبيه داخلي لا يراه العميل: العميل يسأل عن آخر سعر أو يطلب تنزيلاً، وهذا يقرره المكتب. "
            + "استدعِ handoff_to_marketer الآن بسبب NEGOTIATION ثم أعد كتابة ردك وأخبره أن المسوّق يتواصل معه بخصوص السعر.";

    /** "عندي أرض أبي أبيعها": someone with a property to offer, not someone looking for one. */
    private static final Pattern OFFERS_OWN = Pattern.compile("(عندي|لدي|عندنا|معي)\\s+(فيل|فل[ةه]|شق[ةه]|[أا]رض|دور|دوبلكس|بيت|عمار[ةه]|محل|مكتب|استراح[ةه]|مستودع|عقار).{0,60}?"
            + "(\\b|\\s)([أا]بيع|[أا]عرض|للبيع|[أا]+جر|ت[أا]جير|للإيجار|للايجار)");

    static final String MUST_SAVE_OFFER = "تنبيه داخلي لا يراه العميل: العميل مالك يعرض عقاره على المكتب ولم تسجله. "
            + "استدعِ save_property_offer الآن بما ذكره ثم أعد كتابة ردك حسب نتيجتها.";

    /** A note for the model when an owner offered a property and it was not written down; else null. */
    static String offering(String customer, Set<String> toolsCalled) {
        return customer != null && !toolsCalled.contains(AgentTools.OFFER) && OFFERS_OWN.matcher(withoutMarks(customer)).find() ? MUST_SAVE_OFFER : null;
    }

    /** A note for the model when the customer asked for a lower price and it neither handed off nor gave the owner's الحد; else null. */
    static String haggling(String customer, String reply) {
        return customer != null && reply != null && HAGGLE.matcher(withoutMarks(customer)).find()
                && !SAYS_PRICE_TYPE.matcher(withoutMarks(reply)).find() ? MUST_NEGOTIATE : null;
    }

    private static final Pattern INSTALMENT_AMOUNT = Pattern.compile("(قسط|[أا]قساط|instal+ment|per month)[^\\n]{0,60}?\\d{1,3}([,٬]\\d{3}|\\d)", Pattern.CASE_INSENSITIVE);
    static final String MUST_ESTIMATE = "تنبيه داخلي لا يراه العميل: ذكرت مبلغ قسط لم تحسبه الأداة. استدعِ estimate_installment بمعرّف العقار الآن ثم أعد كتابة ردك من نتيجتها فقط.";
    static final String NO_ESTIMATE = "تنبيه داخلي لا يراه العميل: ذكرت مبلغ قسط، والمكتب لا يعطي تقديرات. احذفه واستدعِ handoff_to_marketer ثم أعد كتابة ردك.";

    /** An instalment the tool did not work out must not reach a customer. */
    static String instalment(String reply, Set<String> toolsCalled, boolean estimates) {
        if (reply == null || toolsCalled.contains(AgentTools.INSTALLMENT) || !INSTALMENT_AMOUNT.matcher(normalizeDigits(withoutMarks(reply))).find()) return null;
        return estimates ? MUST_ESTIMATE : NO_ESTIMATE;
    }

    private static final Pattern DEPOSIT = Pattern.compile("عربون");
    private static final Pattern LEGAL = Pattern.compile("قانوني|قانونا|(موثق|توثيق|يتوثق|توثقون)[^\\n]{0,25}(عقد|[إا]يجار)|(عقد|العقد)[^\\n]{0,25}(موثق|يتوثق|توثيق)");
    static final String SAY_ESTIMATE = "لا تحوّل العميل: القسط محسوب في نتيجة estimate_installment. اكتب له القسط والدفعة الأولى والمدة الآن.";
    private static final Pattern HOW_MUCH_A_MONTH = Pattern.compile("(كم|وش|حاسب|[أا]حسب)[^\\n]{0,30}(قسط|بالشهر|شهري)");
    private static final Pattern BANK_DECIDES = Pattern.compile("يقبل|قبول|[أا]هلي[ةه]|راتبي|شروط|دعم|مدعوم|[أا]ي بنك|يعطوني");

    /** «كم قسطها؟» and nothing a lender decides. */
    static boolean asksInstalmentOnly(String customer) {
        String c = withoutMarks(customer);
        return HOW_MUCH_A_MONTH.matcher(c).find() && !BANK_DECIDES.matcher(c).find() && !WANTS_PERSON.matcher(c).find() && !COMPLAINS.matcher(c).find();
    }

    private static final Pattern ASKS_LIMIT = Pattern.compile("(كم|وش|ما هو)\\s+(هو\\s+)?(ال)?حد(ها|ه)?($|[\\s؟?])");
    static final String SAY_LIMIT = "لا تحوّل العميل: إذا كان price_type للعقار FINAL فالحد هو سعره فقله. وإذا كان BID فقل إن المالك ما أعلن حدا، واذكر السوم الحالي واسأله كم يسومها.";

    /** «كم الحد؟» is answered from the listing; the office has nothing to add. */
    static boolean asksLimitOnly(String customer) {
        String c = withoutMarks(customer);
        return ASKS_LIMIT.matcher(c).find() && !WANTS_PERSON.matcher(c).find() && !COMPLAINS.matcher(c).find();
    }

    private static final Pattern WANTS_VIEWING = Pattern.compile("([أا]عاين|معاين[ةه]|[أا]شوف(ها|ه)?)[^\\n]{0,40}(مع (ال)?مسو+ق|لحالي|بنفسي|ذاتي)");
    /** Asking for a person, or telling how a viewing went wrong. «أبي أكلمكم عن شقة» is neither. */
    private static final Pattern WANTS_PERSON = Pattern.compile("([أا]كلم|[أا]تكلم مع|[أا]تواصل مع|حولني|حولوني|وصلني|كلموني)[^\\n]{0,12}(موظف|شخص|[إا]نسان|بشر|[أا]حد|مسو+ق|مدير|مسؤول|مسئول)"
            + "|رقم (ال)?(مسو+ق|مدير|موظف|مسؤول)|(talk|speak) to (a |an )?(human|person|agent|someone)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPLAINS = Pattern.compile("(ما|محد|ما ?حد)\\s*([أا]?حد )?(حضر|جا|جاني|فتح|رد علي)|هالتعامل|(تعامل|تعاملكم|خدمة|خدمتكم) (سي|زفت|تعبان)|[أا]شتكي|شكوى|ت[أا]خروا علي");
    static final String GIVE_PERSON = "تنبيه داخلي لا يراه العميل: العميل يطلب شخصا أو يشتكي. استدعِ handoff_to_marketer الآن دون أن تسأله، ثم أعد كتابة ردك.";
    static final String ASK_OFFICE = "تنبيه داخلي لا يراه العميل: سؤال العميل عن العربون أو العقد أو القانون، وجوابه عند المكتب. إذا كان جوابه مكتوبا في «معلومات من المكتب» "
            + "فأجبه منها، وإلا فاستدعِ handoff_to_marketer الآن ثم أعد كتابة ردك وأخبره أن المسوّق يتواصل معه.";
    static final String GIVE_TIMES = "تنبيه داخلي لا يراه العميل: العميل طلب المعاينة وحدد نوعها، فلا تسأله إن كان يريدها. إذا لم تبحث فاستدعِ search_listings بما ذكره أولا. إذا كان عقار واحد يناسب طلبه فاستدعِ get_viewing_slots "
            + "بمعرّفه الآن واعرض عليه المواعيد. وإذا أكثر من واحد فاسأله أيها يقصد.";

    static final String GIVE_ITS_TIMES = "تنبيه داخلي لا يراه العميل: العميل طلب المعاينة والبحث رجع عقارا واحدا يناسبه. استدعِ get_viewing_slots بمعرّفه الآن واعرض عليه المواعيد، ولا تسأله أي عقار يقصد.";
    /** «عندكم محلات للإيجار؟»: a kind of property is enough to search with. */
    private static final Pattern SEEKS = Pattern.compile("(عندكم|عندك|فيه|[أا]بي|[أا]بغ[ىي]|[أا]دور|[أا]بحث|[أا]حتاج|do you have|looking for)[^\\n؟?]{0,25}(فيل|فلل|فل[ةه]|شق[ةه]|شقق|[أا]رض|[أا]راضي|دور |[أا]دوار|دوبلكس|عمار|عماير|محل|مكتب |مستودع|استراح|villa|apartment|shop)", Pattern.CASE_INSENSITIVE);
    /** «فيلا النرجس اللي بمليون كم مساحتها؟», before any property was shown: it can only be answered from a search. */
    private static final Pattern NAMES_ONE = Pattern.compile("(فيل[اتة]|فلل|فل[ةه]|شق[ةه]|شقق|[أا]رض|دوبلكس|عمار[ةه]).{0,40}(كم|وش|وين|متاح|موجود|باقي|للبيع|لل[إا]يجار)");
    static final String SEARCH_FIRST = "تنبيه داخلي لا يراه العميل: العميل ذكر نوع العقار ولم تبحث. استدعِ search_listings الآن بما ذكره فقط ثم أعد كتابة ردك من النتيجة، واسأله عن الناقص بعدها.";
    /** Paying the rent in parts is the owner's to agree to. */
    private static final Pattern INSTALMENTS_OF_RENT = Pattern.compile("(على|ب|ادفع|أدفع|كم|عدد)\\s*((ال)?دفعات|دفعتين|(ثلاث|[أا]ربع|ست|\\d+) دفعات)");
    static final String ASK_OFFICE_TERMS = "تنبيه داخلي لا يراه العميل: عدد الدفعات يقرره المكتب والمالك. إذا كان جوابه مكتوبا في «معلومات من المكتب» فأجبه منها، وإلا فاستدعِ handoff_to_marketer الآن ثم أعد كتابة ردك.";
    private static final Pattern BROKEN = Pattern.compile("خربان|خرب|عطلان|تعطل|ما (ي|ت)(شتغل|برد|فتح|قفل|صك)|مكسور|انكسر|تسريب|يسرب|تسرب|يقطر|مسدود|طافي|انقطع|ريح[ةه] غاز|رائح[ةه] غاز|ماس|صيان[ةه]");
    static final String MUST_REPORT = "تنبيه داخلي لا يراه العميل: المستأجر بلغ عن شي خربان أو خطر ولم تسجله. استدعِ report_maintenance الآن بما قاله، وurgent=true إذا فيه خطر، ثم أعد كتابة ردك. إذا فيه خطر فقل له أولا يبتعد ويتصل بـ911.";
    /** «سجلت البلاغ» with nothing written down. */
    private static final Pattern REPORT_CLAIM = Pattern.compile("(سجلت|سجلنا|رفعت|رفعنا|وصلت|وصلنا|وصل|[أا]رسلت|تم (تسجيل|رفع|[إا]رسال))\\s+(لك\\s+)?(ال)?بلاغ");

    /** Said to the model once when it passed over what the customer asked for; it may still answer as it did. */
    static String nudge(String customer, Set<String> toolsCalled, boolean tenant, boolean oneFound, boolean nothingShown) {
        if (customer == null) return null;
        String c = withoutMarks(customer);
        if (tenant && !toolsCalled.contains(AgentTools.MAINTENANCE) && BROKEN.matcher(c).find()) return MUST_REPORT;
        if (WANTS_PERSON.matcher(c).find() || COMPLAINS.matcher(c).find()) return GIVE_PERSON;
        if (DEPOSIT.matcher(c).find() || LEGAL.matcher(c).find()) return ASK_OFFICE;
        boolean gaveTimes = toolsCalled.contains(AgentTools.GET_SLOTS) || toolsCalled.contains(AgentTools.BOOK) || toolsCalled.contains(AgentTools.CANCEL);
        boolean searched = toolsCalled.contains(AgentTools.SEARCH);
        if (!gaveTimes && WANTS_VIEWING.matcher(c).find() && (searched || PROPERTY.matcher(c).find())) return searched && oneFound ? GIVE_ITS_TIMES : GIVE_TIMES;
        if (INSTALMENTS_OF_RENT.matcher(c).find()) return ASK_OFFICE_TERMS;
        return !searched && !toolsCalled.contains(AgentTools.OFFER) && !OFFERS_OWN.matcher(c).find() && (SEEKS.matcher(c).find() || nothingShown && NAMES_ONE.matcher(c).find()) ? SEARCH_FIRST : null;
    }

    private static String withoutMarks(String s) {
        return s.replaceAll("[\\u064b-\\u0652]", "");
    }

    private static final Pattern OFFERS = Pattern.compile("^(هل|تبي|تبغى|تحب|ودك|إذا|اذا|لو)\\\\b|^(هل|تبي|تبغى|تحب|ودك|إذا|اذا|لو) ");

    private static boolean hasQuestionOffer(String reply) {
        for (String sentence : reply.split("(?<=[.!؟?\\n])")) {
            String s = sentence.trim();
            if ((s.endsWith("؟") || s.endsWith("?")) && HANDOFF_OFFER.matcher(s).find()) return true;
        }
        return false;
    }

    public static Set<String> licensesIn(String text) {
        Set<String> out = new HashSet<>();
        if (text == null) {
            return out;
        }
        Matcher m = LICENSE.matcher(normalizeDigits(text));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    static String normalizeDigits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c >= '٠' && c <= '٩') {
                b.append((char) ('0' + (c - '٠')));
            } else if (c >= '۰' && c <= '۹') {
                b.append((char) ('0' + (c - '۰')));
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}
