package sa.waslah.agent.partners;

import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.listing.PublicPages;
import sa.waslah.agent.tenant.TenantContext;

/** Another office, as one that works with it may know it: what its ads say, and its WhatsApp number. */
@Component
class PartnerOffices {

    /** @param takesPart open, and its plan has this */
    record Office(String name, String falLicense, String whatsapp, boolean takesPart) {
    }

    private final PublicPages pages;
    private final PlanLimits plans;

    PartnerOffices(PublicPages pages, PlanLimits plans) {
        this.pages = pages;
        this.plans = plans;
    }

    Office of(UUID office) {
        return TenantContext.call(office, () -> {
            PublicPages.Office o = pages.office();
            return new Office(o.name(), o.falLicense(), pages.whatsappNumber().orElse(null), o.open() && plans.has(PlanLimits.Feature.PARTNERS));
        });
    }
}
