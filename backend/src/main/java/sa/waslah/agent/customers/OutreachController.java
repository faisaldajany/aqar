package sa.waslah.agent.customers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStore;

/** Customers waiting for a listing, and the automatic check-in with quiet ones (see {@link CustomerOutreach}). */
@RestController
public class OutreachController {

    public record Send(List<UUID> conversationIds) {
    }

    public record FollowUps(Integer days) {
    }

    public record AutoListings(boolean on) {
    }

    private final NewListings newListings;
    private final PriceDrops priceDrops;
    private final PriceAdvice advice;
    private final OutreachSettings settings;
    private final ListingStore listings;

    public OutreachController(NewListings newListings, PriceDrops priceDrops, PriceAdvice advice, OutreachSettings settings, ListingStore listings) {
        this.newListings = newListings;
        this.priceDrops = priceDrops;
        this.advice = advice;
        this.settings = settings;
        this.listings = listings;
    }

    /** For the listings page: listing id → customers it fits who have not been told yet. */
    @GetMapping("/api/listings/matches")
    Map<UUID, Integer> counts() {
        return newListings.counts();
    }

    @GetMapping("/api/listings/{id}/matches")
    Map<String, Object> matches(@PathVariable UUID id) {
        ListingStore.Listing l = listings.find(id).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود."));
        Map<String, Object> listing = new LinkedHashMap<>();
        listing.put("id", l.id());
        listing.put("title", l.title());
        listing.put("district", l.district());
        listing.put("propertyType", l.propertyType());
        listing.put("purpose", l.purpose());
        listing.put("price", l.price());
        listing.put("priceType", l.priceType());
        listing.put("status", l.status());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("listing", listing);
        out.put("matches", newListings.matches(id));
        return out;
    }

    @PostMapping("/api/listings/{id}/matches/send")
    Map<String, Object> send(@PathVariable UUID id, @RequestBody Send s) {
        List<ListingAlerts.Result> results = newListings.send(id, s == null ? null : s.conversationIds());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", results.stream().filter(ListingAlerts.Result::sent).count());
        out.put("results", results);
        out.put("matches", newListings.matches(id));
        return out;
    }

    @GetMapping("/api/customers/followups")
    Map<String, Object> followUps() {
        return settings.get();
    }

    /** New listings go to the customers they fit without anyone pressing send. */
    @PutMapping("/api/customers/auto-listings")
    Map<String, Object> setAutoListings(@RequestBody AutoListings a) {
        return settings.setAutoListings(a.on());
    }

    @PutMapping("/api/customers/auto-price-drops")
    Map<String, Object> setAutoPriceDrops(@RequestBody AutoListings a) {
        return settings.setAutoPriceDrops(a.on());
    }

    @GetMapping("/api/listings/price-advice")
    Map<UUID, Map<String, Object>> priceAdvice() {
        return advice.byListing();
    }

    @GetMapping("/api/listings/price-drops")
    Map<UUID, Map<String, Object>> priceDrops() {
        return priceDrops.counts();
    }

    @PostMapping("/api/listings/{id}/price-drop/send")
    Map<String, Object> sendPriceDrop(@PathVariable UUID id) {
        return priceDrops.send(id);
    }

    @PutMapping("/api/customers/followups")
    Map<String, Object> setFollowUps(@RequestBody FollowUps f) {
        return settings.setFollowUpDays(f == null ? null : f.days());
    }
}
