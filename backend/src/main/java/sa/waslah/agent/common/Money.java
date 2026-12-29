package sa.waslah.agent.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Amounts as customers and offices read them. */
public final class Money {

    private Money() {
    }

    /** A property's price or a budget, in whole riyals: «1,950,000 ريال». Empty when there is none. */
    public static String riyals(BigDecimal amount) {
        return amount == null ? "" : String.format(Locale.ROOT, "%,d", amount.setScale(0, RoundingMode.HALF_UP).longValue()) + " ريال";
    }

    /** An invoice's amount: «228.85 ريال». */
    public static String fromHalalas(long halalas) {
        return String.format(Locale.ROOT, "%,.2f", halalas / 100.0) + " ريال";
    }
}
