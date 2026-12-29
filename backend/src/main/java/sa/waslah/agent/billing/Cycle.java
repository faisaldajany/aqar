package sa.waslah.agent.billing;

import sa.waslah.agent.common.ApiException;

/** How often an office pays. */
public enum Cycle {
    MONTHLY(1, "شهري"), ANNUAL(12, "سنوي");

    /** What one payment buys. */
    public final int months;
    public final String arabic;

    Cycle(int months, String arabic) {
        this.months = months;
        this.arabic = arabic;
    }

    /** From a form. Anything else is told to choose. */
    public static Cycle of(String name) {
        for (Cycle c : values()) if (c.name().equals(name)) return c;
        throw ApiException.badRequest("bad_cycle", "اختر الدفع الشهري أو السنوي.");
    }
}
