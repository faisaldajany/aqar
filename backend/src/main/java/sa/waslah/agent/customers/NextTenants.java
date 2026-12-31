package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.rental.TenantAnswers;

/** For each home whose tenant is leaving: its next ad, filled with what the contract says, and how many customers want one like it. */
@Service
class NextTenants {

    /** @param waiting null when the contract's title does not say the type and the district */
    record Next(String title, String propertyType, String district, BigDecimal price, String endsOn, Integer waiting) {
    }

    private final TenantAnswers tenants;
    private final WaitingFor customers;
    private final PlanLimits plans;

    NextTenants(TenantAnswers tenants, WaitingFor customers, PlanLimits plans) {
        this.tenants = tenants;
        this.customers = customers;
        this.plans = plans;
    }

    Map<UUID, Next> all() {
        Map<UUID, Next> out = new LinkedHashMap<>();
        List<TenantAnswers.Leaving> leaving = tenants.leaving();
        if (leaving.isEmpty() || !plans.has(PlanLimits.Feature.RENTALS)) return out;
        WaitingFor.Count count = customers.count();
        for (TenantAnswers.Leaving l : leaving) {
            WantedWords w = WantedWords.in(l.title());
            String district = w.districts().size() == 1 ? w.districts().get(0) : null;
            Integer waiting = w.type() == null || district == null ? null : count.of(Purpose.RENT, w.type(), district, l.annualRent(), PriceType.FIXED);
            out.put(l.rental(), new Next(l.title(), w.type(), district, l.annualRent(), l.endsOn().toString(), waiting));
        }
        return out;
    }

    void advertised(UUID rental, UUID listing) {
        plans.require(PlanLimits.Feature.RENTALS);
        tenants.advertised(rental, listing);
    }
}
