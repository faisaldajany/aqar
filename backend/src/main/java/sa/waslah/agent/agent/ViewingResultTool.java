package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.BookingStatus;
import sa.waslah.agent.booking.BookingStore;

/** How a viewing went. */
@Component
class ViewingResultTool implements AssistantTool {

    private final BookingStore bookings;

    ViewingResultTool(BookingStore bookings) {
        this.bookings = bookings;
    }

    @Override
    public String name() {
        return AssistantTools.RESULT;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        UUID id = a.id("booking_id");
        BookingStore.Booking b = id == null ? null : bookings.find(id).orElse(null);
        if (b == null) return AgentTool.error("booking_id must be an id returned by my_viewings");
        if (b.startsAt().isAfter(Instant.now())) return AgentTool.error("الموعد ما جاء وقته بعد");
        BookingStatus result = "NO_SHOW".equals(a.text("result")) ? BookingStatus.NO_SHOW : BookingStatus.DONE;
        bookings.setStatus(id, result);
        return AgentTool.result().put("saved", true).put("listing", b.listingTitle()).put("result", result.name());
    }
}
