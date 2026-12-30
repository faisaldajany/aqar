package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerListings;

/** A new price. */
@Component
class ListingPriceTool implements AssistantTool {

    /** A price that looked wrong, and was asked about. */
    private record Asked(UUID listing, BigDecimal price) {
    }

    /** One a chat. Lost on a restart, which only means asking once more. */
    private final Map<UUID, Asked> asked = new ConcurrentHashMap<>();
    private final MarketerListings listings;

    ListingPriceTool(MarketerListings listings) {
        this.listings = listings;
    }

    @Override
    public String name() {
        return AssistantTools.PRICE;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        UUID id = listings.named(staff.marketer(), a.text("listing_id")).orElse(null);
        if (id == null) return AgentTool.error("listing_id must be an id returned by find_listings");
        BigDecimal price = a.positive("price", 12);
        Asked now = new Asked(id, price == null ? null : price.stripTrailingZeros());
        // The model's word that they are sure counts only for a price they were asked about.
        boolean sure = a.yes("sure") && now.equals(asked.remove(staff.conversation()));
        ListingStore.Listing l;
        try {
            l = listings.setPrice(staff.marketer(), id, price, sure);
        } catch (ApiException e) {
            if (MarketerListings.UNLIKELY.equals(e.code())) asked.put(staff.conversation(), now);
            throw e;
        }
        return AgentTool.result().put("saved", true).put("title", l.title()).put("price_sar", l.price());
    }
}
