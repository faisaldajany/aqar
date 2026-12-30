package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerListings;

/** A new price. */
@Component
class ListingPriceTool implements AssistantTool {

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
        ListingStore.Listing l = listings.setPrice(staff.marketer(), id, a.positive("price", 12), a.yes("sure"));
        return AgentTool.result().put("saved", true).put("title", l.title()).put("price_sar", l.price());
    }
}
