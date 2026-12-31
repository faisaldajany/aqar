package sa.waslah.agent.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.client.RestClientResponseException;
import sa.waslah.agent.outside.Outside.Cause;

/**
 * Why Meta refused something, in the office's words. The one place its error codes are read; every call to Meta and every
 * failed message goes through here. Codes: developers.facebook.com/documentation/business-messaging/whatsapp/support/error-codes
 *
 * @param said   Meta's own reason, for a code we have no words for
 * @param cause  what kind of trouble it is
 * @param office the office must do something at Meta before anything works on this number
 */
record MetaError(int status, int code, String said, Cause cause, boolean office) {

    private static final ObjectMapper JSON = new ObjectMapper();

    static MetaError of(RestClientResponseException e) {
        return of(e.getStatusCode().value(), e.getResponseBodyAsString());
    }

    static MetaError of(int status, String body) {
        try {
            JsonNode err = JSON.readTree(body == null ? "" : body).path("error");
            return of(status, err.path("code").asInt(), err.path("error_user_msg").asText(err.path("message").asText("")));
        } catch (Exception e) {
            return of(status, 0, ""); // a proxy's page, or nothing
        }
    }

    static MetaError of(int status, int code, String said) {
        Cause cause = switch (code) {
            case 0 -> Cause.of(status);
            case 1, 2, 131000, 131016, 133004 -> Cause.DOWN;
            case 4, 80007, 130429, 131048, 131056, 133016 -> Cause.LIMIT;
            default -> Cause.REFUSED;
        };
        boolean office = switch (code) {
            case 3, 10, 190, 200, 368, 131005, 131031, 131037, 131042, 131045, 133010 -> true;
            default -> false;
        };
        if (code == 101 || (said != null && said.contains("client secret"))) return new MetaError(status, code, said == null ? "" : said, Cause.KEY, false); // ours
        // A refused token is the office's connection, not our key: each office has its own.
        if (cause == Cause.KEY) cause = Cause.REFUSED;
        return new MetaError(status, code, said == null ? "" : said.length() > 300 ? said.substring(0, 300) : said, cause, office);
    }

    /** About one customer or one message, so nothing is wrong with the number: the chat says it, and nobody is called. */
    boolean oneMessage() {
        return switch (code) {
            case 130472, 131021, 131026, 131047, 131049, 131050, 131051, 131052, 131053 -> true;
            default -> false;
        };
    }

    /** The connection to the number is gone; see {@link MetaGraphClient#LINK_LOST}. */
    boolean linkLost() {
        return code == 190;
    }

    String words() {
        return switch (code) {
            case 190 -> "انقطع ربط الرقم مع Meta. افصله واربطه من جديد";
            case 3, 10, 200, 131005 -> "حداء ما عنده صلاحية على هذا الرقم. افصله واربطه من جديد ووافق على كل الصلاحيات";
            case 368, 131031 -> "حساب واتساب للأعمال موقوف عند Meta. راجع الحساب في WhatsApp Manager";
            case 131042 -> "فيه مشكلة في طريقة الدفع عند Meta. راجعها في WhatsApp Manager";
            case 131037 -> "اسم الرقم ما اعتمدته Meta بعد. راجعه في WhatsApp Manager";
            case 131045, 133010 -> "الرقم غير مسجل عند Meta. افصله واربطه من جديد";
            case 131047 -> "مضى أكثر من 24 ساعة على آخر رسالة من العميل، ولا يسمح واتساب إلا برسالة قالب معتمد";
            case 131026 -> "رقم العميل ما يستقبل هذي الرسالة على واتساب، أو تطبيقه قديم";
            case 131021 -> "ما يقدر الرقم يراسل نفسه";
            case 131030 -> "رقم Meta التجريبي يراسل الأرقام المضافة في قائمته فقط";
            case 131049, 130472 -> "أوقفت Meta الرسالة عن العميل حتى ما تكثر عليه الرسائل التسويقية";
            case 131050 -> "العميل أوقف الرسائل التسويقية من مكتبك";
            case 131048 -> "أوقفت Meta الإرسال مؤقتا لأن عملاء حظروا الرقم أو أبلغوا عنه";
            case 4, 80007, 130429, 131056, 133016 -> "كثرت الرسائل في وقت قصير. حاول بعد شوي";
            case 131051, 131052, 131053 -> "نوع الملف أو حجمه ما يقبله واتساب";
            case 132001 -> "القالب غير موجود أو ما اعتمدته Meta بعد";
            case 132015, 132016 -> "أوقفت Meta القالب بسبب تقييم العملاء له";
            case 132007 -> "القالب يخالف سياسة واتساب";
            case 1, 2, 131000, 131016, 133004 -> "خلل مؤقت عند Meta. حاول بعد شوي";
            default -> cause == Cause.DOWN ? "خلل مؤقت عند Meta. حاول بعد شوي"
                    : "رفضت Meta الطلب (" + (code == 0 ? status : code) + ")" + (said.isBlank() ? "" : ": \u2068" + said + "\u2069"); // isolate Meta's English inside Arabic
        };
    }
}
