package sa.waslah.agent.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import sa.waslah.agent.common.Money;

/** A promo code: what it gives and to whom. */
public record Promo(UUID id, String code, Kind kind, Integer percentOff, Long amountOffHalalas, Integer trialDays,
                    Integer durationPeriods, List<String> plans, List<String> cycles, boolean newCustomersOnly,
                    Integer maxRedemptions, int redemptions, Instant startsAt, Instant expiresAt, boolean active,
                    String note, Instant createdAt, UUID affiliateId) {

    /** A discount, or extra trial days. */
    public enum Kind { PERCENT, FIXED, TRIAL_DAYS }

    public boolean discount() {
        return kind != Kind.TRIAL_DAYS;
    }

    /** What it takes off this much; never more than all of it. */
    long off(long grossHalalas) {
        long off = switch (kind) {
            case PERCENT -> BigDecimal.valueOf(grossHalalas).multiply(BigDecimal.valueOf(percentOff))
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
            case FIXED -> amountOffHalalas;
            case TRIAL_DAYS -> 0;
        };
        return Math.min(off, grossHalalas);
    }

    /** Arabic one-liner for the portal and the admin page, e.g. "خصم 30٪ لأول 3 دفعات على باقة النمو". */
    public String summary() {
        String what = switch (kind) {
            case PERCENT -> "خصم " + percentOff + "٪";
            case FIXED -> "خصم " + Money.plain(amountOffHalalas) + " ريال";
            case TRIAL_DAYS -> trialDays + " يوماً إضافية في التجربة المجانية";
        };
        if (discount()) {
            what += durationPeriods == null ? " على كل الدفعات"
                    : durationPeriods == 1 ? " على أول دفعة" : " لأول " + durationPeriods + " دفعات";
            if (!plans.isEmpty()) {
                what += " على باقة " + String.join(" أو ", plans.stream()
                        .map(p -> PlanLimits.Plan.valueOf(p).arabicName).toList());
            }
            if (cycles.size() == 1) what += " (الدفع ال" + Cycle.valueOf(cycles.get(0)).arabic + ")";
        }
        return what;
    }

    /** The office's discount and how many invoices it has been used on. */
    public record Applied(Promo promo, int periodsUsed) {

        public Integer remainingPeriods() {
            return promo.durationPeriods() == null ? null : Math.max(0, promo.durationPeriods() - periodsUsed);
        }

        public boolean usedUp() {
            return promo.durationPeriods() != null && periodsUsed >= promo.durationPeriods();
        }
    }

    /** Uppercase, no spaces: " launch30 " is LAUNCH30. */
    public static String normalize(String code) {
        return code == null ? "" : code.trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}
