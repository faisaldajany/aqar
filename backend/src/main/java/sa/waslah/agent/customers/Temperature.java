package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.regex.Pattern;
import sa.waslah.agent.listing.Purpose;

/** How close a customer is to deciding, from what the agent learned about them. */
public enum Temperature {
    HOT("جاد"), WARM("مهتم"), COLD("يستكشف");

    private static final Pattern SOON = Pattern.compile("أسبوع|اسبوع|شهر|فوري|الحين|بكرة|قريب|week|month|asap");

    public final String arabic;

    Temperature(String arabic) {
        this.arabic = arabic;
    }

    /** HOT: knows what, how much and how to pay, and needs it soon. WARM: some of that. COLD: little known. */
    public static Temperature of(Purpose purpose, BigDecimal budget, Payment payment, String timeline) {
        int known = (purpose != null ? 1 : 0) + (budget != null ? 1 : 0) + (payment != null ? 1 : 0)
                + (timeline != null && SOON.matcher(timeline).find() ? 1 : 0);
        return known >= 4 ? HOT : known >= 2 ? WARM : COLD;
    }
}
