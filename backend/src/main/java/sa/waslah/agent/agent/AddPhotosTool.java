package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.MarketerListings;

/** Photos for a listing that exists. */
@Component
class AddPhotosTool implements AssistantTool {

    private final MarketerListings listings;

    AddPhotosTool(MarketerListings listings) {
        this.listings = listings;
    }

    @Override
    public String name() {
        return AssistantTools.PHOTOS;
    }

    @Override
    public boolean readsThisChat() {
        return true;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        UUID id = listings.named(staff.marketer(), a.text("listing_id")).orElse(null);
        if (id == null) return AgentTool.error("listing_id must be an id returned by find_listings");
        int n = listings.addPhotos(staff.marketer(), id, staff.conversation());
        return n == 0 ? AgentTool.error("ما وصلتني صور جديدة في المحادثة") : AgentTool.result().put("photos_added", n);
    }
}
