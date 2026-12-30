package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.BookingService;
import sa.waslah.agent.booking.SlotEngine;
import sa.waslah.agent.booking.VisitMode;

/** The times a listing can be viewed. */
@Component
class SlotsTool implements AgentTool {

    private final BookingService bookings;

    SlotsTool(BookingService bookings) {
        this.bookings = bookings;
    }

    @Override
    public String name() {
        return AgentTools.GET_SLOTS;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("listing_id");
        if (id == null) return AgentTool.error(ToolArgs.NOT_A_LISTING);
        LocalDate date = null;
        try {
            if (a.json().hasNonNull("date")) date = LocalDate.parse(a.json().path("date").asText());
        } catch (DateTimeParseException ignored) {
            // treat as no date
        }
        try {
            List<SlotEngine.Slot> free = bookings.slots(run.office, id, VisitMode.of(a.json().path("mode").asText()), date, Instant.now(), run.conversation);
            ObjectNode out = AgentTool.result().put("count", free.size());
            ArrayNode arr = out.putArray("slots");
            free.forEach(sl -> arr.addObject().put("start", sl.start().toString()).put("label", sl.label()));
            if (free.isEmpty()) out.put("note", "لا توجد مواعيد متاحة في هذه الفترة؛ اسأل العميل عن يوم آخر أو حوّله للمسوّق.");
            return out;
        } catch (BookingService.BookingRefused e) {
            return AgentTool.error(e.getMessage());
        }
    }
}
