package sa.waslah.agent.admin;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import sa.waslah.agent.billing.Cycle;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.SubscriptionStatus;

/** {@code internal}: a Hidaa team account (confirmed company email, pays in test mode); left out of revenue and the funnel. */
record OfficeOnBooks(UUID id, String name, SubscriptionStatus status, PlanLimits.Plan plan, Cycle cycle, boolean suspended, Instant createdAt,
              boolean internal) {

    /** What the office pays per month on its plan now: 0 unless subscribed (annual counts as a twelfth), or internal. */
    BigDecimal monthlyRevenue() {
        return internal || suspended || !status.subscribed() ? BigDecimal.ZERO : plan.perMonth(cycle);
    }
}
