package sa.waslah.agent.billing;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One invoice. Amounts are halalas. {@code plan} is empty and {@code cycle} null where they do not apply. */
public record Invoice(UUID id, String number, Kind kind, String plan, Cycle cycle, String description,
                      LocalDate periodStart, LocalDate periodEnd, long subtotalHalalas, long vatHalalas,
                      long totalHalalas, Status status, String provider, String providerRef, String payUrl,
                      Instant createdAt, Instant paidAt, long discountHalalas, String promoCode,
                      long refundedHalalas, Instant refundedAt, String lastFailureReason, Instant lastFailureAt) {

    /** COMP: free months from the Hidaa team. OVERAGE: conversations over the plan's. */
    public enum Kind {
        SUBSCRIPTION, OVERAGE, SETUP, COMP;

        /** A marketer earns a share of it. */
        public boolean earnsCommission() {
            return this == SUBSCRIPTION || this == OVERAGE;
        }
    }

    public enum Status {
        DUE, PAID, VOID, REFUNDED;

        /** Money came in for it, even if it went back later. */
        public boolean collected() {
            return this == PAID || this == REFUNDED;
        }
    }

    /** Recorded by the team, as with a bank transfer: the provider knows nothing about it. */
    static final String BY_HAND = "MANUAL";

    public boolean paid() {
        return status == Status.PAID;
    }

    /** There is something to pay on it now. */
    public boolean payable() {
        return status == Status.DUE && totalHalalas > 0;
    }
}
