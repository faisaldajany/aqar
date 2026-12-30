package sa.waslah.agent.insights;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.listing.PublicPages;

/**
 * «مطلوب»: what the office's customers want and it does not have, for a post that brings it from owners. The numbers in
 * the post are the office's real ones. An owner who answers it is a chat like any other, and what they offer lands in
 * عروض الملاك.
 */
@Service
public class Wanted {

    static final int DAYS = 60;

    /**
     * @param customers how many are waiting for something the office lacks, for any plan
     * @param wanted    what they want; empty when the plan does not make the posts
     * @param whatsapp  the number owners write to; null before one is linked
     */
    record Page(int days, int customers, List<Map<String, Object>> wanted, String office, String falLicense, String whatsapp) {
    }

    private final Analytics analytics;
    private final PublicPages pages;
    private final PlanLimits plans;

    Wanted(Analytics analytics, PublicPages pages, PlanLimits plans) {
        this.analytics = analytics;
        this.pages = pages;
        this.plans = plans;
    }

    Page page() {
        List<Map<String, Object>> gaps = analytics.unmet(DAYS);
        int customers = gaps.stream().mapToInt(g -> ((Number) g.get("customers")).intValue()).sum();
        PublicPages.Office office = pages.office();
        return new Page(DAYS, customers, plans.has(PlanLimits.Feature.WANTED) ? gaps : List.of(), office.name(), office.falLicense(),
                pages.whatsappNumber().orElse(null));
    }
}
