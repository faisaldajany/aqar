package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Digits;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.ListingUnits;

/** Finds listings: the one with a license number, or the closest to what the customer wants. */
@Component
class SearchTool implements AgentTool {

    /** More than these is a table, not a message; the rest are on the listing's page. */
    private static final int UNITS = 6;

    private final ListingStore listings;
    private final ListingUnits units;

    SearchTool(ListingStore listings, ListingUnits units) {
        this.units = units;
        this.listings = listings;
    }

    @Override
    public String name() {
        return AgentTools.SEARCH;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        String license = a.text("ad_license");
        Optional<ListingStore.Listing> exact = license == null ? Optional.empty()
                : listings.byLicense(Digits.latin(license).replaceAll("\\D", ""));
        SearchPlan.Result<ListingStore.Listing> result = exact.isPresent()
                ? new SearchPlan.Result<>(SearchPlan.Match.EXACT, List.of(exact.get()), null, null) : SearchPlan.run(SearchPlan.Request.from(a.json()), listings::search);
        List<ListingStore.Listing> found = result.listings();
        ObjectNode out = AgentTool.result().put("count", found.size()).put("match", result.match().name());
        if (license != null) out.put("license_found", exact.isPresent());
        if (result.area() != null) out.put("area", result.area().arabicName);
        ArrayNode arr = out.putArray("listings");
        for (ListingStore.Listing l : found) {
            run.saw(l);
            ObjectNode o = arr.addObject();
            o.put("id", l.id().toString());
            o.put("title", l.title());
            o.put("district", l.district());
            o.put("property_type", l.propertyType());
            o.put("purpose", l.purpose().name());
            o.put("price_sar", l.price());
            o.put("price_type", l.priceType());
            if (l.areaSqm() != null) o.put("area_sqm", l.areaSqm());
            if (l.rooms() != null) o.put("rooms", l.rooms());
            o.put("ad_license", l.adLicense());
            o.put("license_expiry", l.licenseExpiry().toString());
            o.put("occupied", !l.vacant());
            o.put("has_location", l.hasLocation());
            o.put("photos", l.uploadedPhotos() + l.photoUrls().size());
            o.put("has_video", l.videoUrl() != null);
            List<ListingUnits.Unit> free = units.free(l.id());
            if (!free.isEmpty()) units(o, free);
        }
        if (result.note() != null) {
            out.put("note", result.note());
        }
        return out;
    }

    private static void units(ObjectNode listing, List<ListingUnits.Unit> free) {
        listing.put("free_units", free.size()).put("units_note", ListingUnits.FOR_AGENT);
        ArrayNode arr = listing.putArray("units");
        for (ListingUnits.Unit u : free.subList(0, Math.min(UNITS, free.size()))) {
            ObjectNode o = arr.addObject().put("unit", u.name()).put("price_sar", u.price());
            if (u.rooms() != null) o.put("rooms", u.rooms());
            if (u.areaSqm() != null) o.put("area_sqm", u.areaSqm());
        }
    }
}
