package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.listing.ListingStatus;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerListings;

/** «الفيلا انباعت». */
@Component
class ListingStatusTool implements AssistantTool {

    private final MarketerListings listings;

    ListingStatusTool(MarketerListings listings) {
        this.listings = listings;
    }

    @Override
    public String name() {
        return AssistantTools.STATUS;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        UUID id = listings.named(staff.marketer(), a.text("listing_id")).orElse(null);
        String to = a.text("status");
        if (id == null) return AgentTool.error("listing_id must be an id returned by find_listings");
        if (to == null) return AgentTool.error("status is SOLD, HIDDEN or ACTIVE");
        ListingStore.Listing l = listings.setStatus(staff.marketer(), id, Stored.as(ListingStatus.class, to));
        return AgentTool.result().put("saved", true).put("title", l.title()).put("status", l.status().name()).put("shown_to_customers", l.available());
    }
}
