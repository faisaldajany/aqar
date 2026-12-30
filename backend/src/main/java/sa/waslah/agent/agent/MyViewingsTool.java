package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.BookingStatus;
import sa.waslah.agent.booking.BookingStore;
import sa.waslah.agent.booking.SlotEngine;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.listing.ListingStore;

/** Their day, or the next ones. */
@Component
class MyViewingsTool implements AssistantTool {

    private final BookingStore bookings;
    private final ListingStore listings;

    MyViewingsTool(BookingStore bookings, ListingStore listings) {
        this.listings = listings;
        this.bookings = bookings;
    }

    @Override
    public String name() {
        return AssistantTools.VIEWINGS;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        LocalDate today = Riyadh.today();
        String when = a.text("when");
        LocalDate from = "TOMORROW".equals(when) ? today.plusDays(1) : today;
        LocalDate to = "WEEK".equals(when) ? today.plusDays(7) : from.plusDays(1);
        ObjectNode out = AgentTool.result();
        ArrayNode list = out.putArray("viewings");
        for (BookingStore.Booking b : bookings.between(from.atStartOfDay(Riyadh.ZONE).toInstant(), to.atStartOfDay(Riyadh.ZONE).toInstant())) {
            if (b.status() == BookingStatus.CANCELLED || b.status() == BookingStatus.REJECTED) continue;
            ZonedDateTime at = b.startsAt().atZone(Riyadh.ZONE);
            ObjectNode v = list.addObject();
            listings.find(b.listingId()).filter(ListingStore.Listing::hasLocation)
                    .ifPresent(l -> v.put("map", "https://maps.google.com/?q=" + l.latitude() + "," + l.longitude()));
            v.put("booking_id", b.id().toString().substring(0, 8)).put("day", SlotEngine.dayLabel(b.startsAt(), today)).put("time", SlotEngine.time(at.toLocalTime()))
                    .put("listing", b.listingTitle() + " في " + b.listingDistrict()).put("customer", b.customerName())
                    .put("phone", SaudiNumbers.forReading(b.customerWaId())).put("status", b.status().name()).put("past", b.startsAt().isBefore(Instant.now()))
                    .put("customer_said", b.comingAt() != null ? "COMING" : b.changeAskedAt() != null ? "WANTS_ANOTHER_TIME" : "NOTHING_YET");
        }
        return out.put("count", list.size());
    }
}
