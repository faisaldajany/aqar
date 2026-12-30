package sa.waslah.agent.customers;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.PriceType;

/** A listing's price next to the budgets of the customers who asked for one like it. */
@Service
public class PriceAdvice {

    /** Fewer budgets than this say nothing about a price. */
    static final int ENOUGH = 5;

    private final ListingStore listings;
    private final WaitingCustomers customers;
    private final PlanLimits plans;

    public PriceAdvice(ListingStore listings, WaitingCustomers customers, PlanLimits plans) {
        this.listings = listings;
        this.customers = customers;
        this.plans = plans;
    }

    /** For every active listing at least {@link #ENOUGH} customers gave a budget for. Without the plan, only how many asked. */
    public Map<UUID, Map<String, Object>> byListing() {
        boolean full = plans.has(PlanLimits.Feature.PRICE_ADVICE);
        Matching.Waiting waiting = customers.all();
        Map<UUID, Map<String, Object>> out = new LinkedHashMap<>();
        for (ListingStore.Listing l : listings.all()) {
            // A bid (سوم) is not what the owner asks, so budgets say nothing about it.
            if (!l.active() || l.price() == null || l.pricing() == PriceType.BID) continue;
            Matching.Advice a = Matching.advice(l, waiting);
            if (a.withBudget() < ENOUGH) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("asked", a.asked());
            m.put("withBudget", full ? a.withBudget() : null);
            m.put("below", full ? a.below() : null);
            m.put("median", full ? a.median() : null);
            out.put(l.id(), m);
        }
        return out;
    }
}
