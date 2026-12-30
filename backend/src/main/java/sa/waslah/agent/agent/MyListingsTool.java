package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerListings;

/** Which listing they mean. */
@Component
class MyListingsTool implements AssistantTool {

    private final MarketerListings listings;

    MyListingsTool(MarketerListings listings) {
        this.listings = listings;
    }

    @Override
    public String name() {
        return AssistantTools.FIND;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        ObjectNode out = AgentTool.result();
        ArrayNode list = out.putArray("listings");
        for (ListingStore.Listing l : listings.find(staff.marketer(), a.text("words"))) {
            list.addObject().put("listing_id", MarketerListings.shortId(l.id())).put("title", l.title()).put("district", l.district()).put("type", l.propertyType())
                    .put("purpose", l.purpose().name()).put("price_sar", l.price()).put("price_type", l.pricing().name()).put("status", l.status().name())
                    .put("ad_license", l.adLicense()).put("license_expiry", l.licenseExpiry().toString()).put("photos", l.uploadedPhotos() + l.photoUrls().size());
        }
        return out.put("count", list.size());
    }
}
