package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Digits;
import sa.waslah.agent.listing.MarketerListings;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.listing.importing.ListingRowParser;

/** A new property, from a few words and photos. */
@Component
class AddListingTool implements AssistantTool {

    private final MarketerListings listings;

    AddListingTool(MarketerListings listings) {
        this.listings = listings;
    }

    @Override
    public String name() {
        return AssistantTools.ADD;
    }

    @Override
    public boolean readsThisChat() {
        return true;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        String license = a.text("ad_license"), expiry = a.text("license_expiry"), pricing = a.text("price_type");
        BigDecimal rooms = a.positive("rooms", 3);
        LocalDate ends = expiry == null ? null : ListingRowParser.date(expiry);
        MarketerListings.Added n = listings.add(staff.marketer(), new MarketerListings.Draft(a.text("property_type"), a.text("district"), Purpose.of(a.text("purpose")),
                a.positive("price", 12), pricing == null ? null : PriceType.of(pricing), a.positive("area_sqm", 8), rooms == null ? null : rooms.intValue(),
                license == null ? null : Digits.latin(license).replaceAll("\\D", ""), ends, a.text("details")), staff.conversation());
        return AgentTool.result().put("added", true).put("listing_id", MarketerListings.shortId(n.id())).put("title", n.title()).put("photos_added", n.photos())
                .put("license_expiry", String.valueOf(ends)).put("public_page", n.url());
    }
}
