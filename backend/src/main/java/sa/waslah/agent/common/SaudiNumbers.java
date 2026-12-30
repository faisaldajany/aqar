package sa.waslah.agent.common;

/** The numbers people type here, checked and brought to one form: mobiles and FAL licences. */
public final class SaudiNumbers {

    /** A Saudi mobile the way WhatsApp writes it. */
    public static final String MOBILE = "9665\\d{8}";

    private SaudiNumbers() {
    }

    public static boolean isMobile(String s) {
        return s != null && s.matches(MOBILE);
    }

    /** 9665XXXXXXXX from 05…, 5…, +966… or 00966…, in Arabic or English digits. */
    public static String mobile(String raw) {
        String d = Digits.latin(raw).replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("05")) d = "966" + d.substring(1);
        else if (d.startsWith("5") && d.length() == 9) d = "966" + d;
        if (!isMobile(d)) throw ApiException.badRequest("bad_phone", "رقم الجوال غير صحيح. مثال: 0551234567");
        return d;
    }

    /** 9665XXXXXXXX as 05XXXXXXXX; anything else as +international, and a name stays as it is. */
    public static String forReading(String waId) {
        if (waId == null) return null;
        if (isMobile(waId)) return "0" + waId.substring(3);
        return waId.matches("\\d{6,15}") ? "+" + waId : waId;
    }

    /**
     * FAL brokerage license numbers are numeric. We check the shape only; a person on our side confirms
     * it against REGA's register (the office keeps working meanwhile, flagged as under review).
     */
    public static String fal(String raw) {
        String d = raw == null ? "" : Digits.latin(raw).replaceAll("\\D", "");
        if (d.length() < 7 || d.length() > 12) {
            throw ApiException.badRequest("bad_fal", "«رقم رخصة فال»: أرقام فقط، من 7 إلى 12 رقماً.");
        }
        return d;
    }
}
