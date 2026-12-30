package sa.waslah.agent.listing;

import java.util.Locale;

/** What a listing's price is, in the market's own words. */
public enum PriceType {
    /** سعر: what the owner asks. */
    FIXED("السعر"),
    /** السوم: the bid reached so far. Customers bid over it. Sales only. */
    BID("السوم"),
    /** الحد: the owner's last price. */
    FINAL("الحد");

    public final String label;

    PriceType(String label) {
        this.label = label;
    }

    public static PriceType of(String s) {
        if (s == null || s.isBlank()) return FIXED;
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return FIXED;
        }
    }

    /** From an ad or a sheet: «على السوم», «واصل سومها مليون», «الحد مليونين». Null when the text says neither. */
    public static PriceType read(String text) {
        if (text == null) return null;
        String t = text.replaceAll("[\\u064b-\\u0652\\u0640]", "");
        if (t.matches("(?s).*(^|[^\\p{L}])(ال|لل|بال)?(سوم|سومه|سومة|سومها|مزاد)($|[^\\p{L}]).*")) return BID;
        if (t.matches("(?s).*(^|[^\\p{L}])(ال|وال)?(حد|حده|حدها)($|[^\\p{L}]).*") || t.contains("سعر نهائي") || t.contains("السعر النهائي")) return FINAL;
        return null;
    }

    /** Inside a sentence, after the property: «بسعر 1,900,000 ريال». */
    public String phrase(String money) {
        return switch (this) {
            case FIXED -> "بسعر " + money;
            case BID -> "على السوم، وواصل " + money;
            case FINAL -> "والحد " + money;
        };
    }

    /** Where the sentence already says «بسعر» (WhatsApp templates Meta approved). */
    public String amount(String money) {
        return switch (this) {
            case FIXED -> money;
            case BID -> money + " (السوم الحالي)";
            case FINAL -> money + " (الحد)";
        };
    }
}
