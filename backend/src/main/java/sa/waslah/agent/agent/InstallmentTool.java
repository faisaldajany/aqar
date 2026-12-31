package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.Installments;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.Purpose;

/** About how much a month a listing would be, on the office's numbers. */
@Component
class InstallmentTool implements AgentTool {

    private final Installments installments;
    private final ListingStore listings;
    private final ObjectMapper json;

    InstallmentTool(Installments installments, ListingStore listings, ObjectMapper json) {
        this.installments = installments;
        this.listings = listings;
        this.json = json;
    }

    @Override
    public String name() {
        return AgentTools.INSTALLMENT;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("listing_id");
        ListingStore.Listing l = id == null ? null : listings.find(id).filter(ListingStore.Listing::available).orElse(null);
        Installments.Terms t = installments.terms().orElse(null);
        if (l == null) return AgentTool.error(ToolArgs.NOT_A_LISTING);
        if (t == null) return AgentTool.error("المكتب لا يعطي تقديرا للقسط. استدع handoff_to_marketer");
        if (l.purpose() != Purpose.SALE) return AgentTool.error("القسط للشراء فقط، وهذا العقار للإيجار");
        if (l.pricing() == PriceType.BID) return AgentTool.error("العقار على السوم وسعره ما تحدد. قل له إن القسط يُحسب بعد ما يتحدد السعر");
        int years = a.json().path("years").asInt(0);
        return Installments.forAgent(json, Installments.estimate(l.price(), t, a.positive("down_payment", 12), years > 0 ? years : null));
    }
}
