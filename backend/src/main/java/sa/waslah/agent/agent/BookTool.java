package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.BookingService;
import sa.waslah.agent.booking.BookingStatus;
import sa.waslah.agent.booking.VisitMode;

/** Books a viewing. */
@Component
class BookTool implements AgentTool {

    private final BookingService bookings;

    BookTool(BookingService bookings) {
        this.bookings = bookings;
    }

    @Override
    public String name() {
        return AgentTools.BOOK;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("listing_id");
        if (id == null) return AgentTool.error(ToolArgs.NOT_A_LISTING);
        Instant start;
        try {
            start = Instant.parse(a.json().path("start").asText());
        } catch (DateTimeParseException e) {
            return AgentTool.error("start must be the exact 'start' of a slot from get_viewing_slots");
        }
        String name = a.text("customer_name");
        try {
            BookingService.Booked b = bookings.book(run.office, run.conversation, id, start, VisitMode.of(a.json().path("mode").asText()),
                    name, Instant.now());
            ObjectNode out = AgentTool.result().put("booking_id", b.id().toString()).put("status", b.status().name())
                    .put("when", b.label());
            if (b.status() == BookingStatus.PENDING_APPROVAL) {
                out.put("next_step", "طلب الزيارة الذاتية أُرسل للمكتب؛ يصل العميل التأكيد وطريقة الدخول بعد موافقة المكتب.");
            } else {
                out.put("next_step", "وصل العميل تأكيد الموعد برسالة منفصلة؛ لا تكرر تفاصيله كاملة.");
                out.put("marketer_first_name", b.marketerFirstName());
            }
            return out;
        } catch (BookingService.BookingRefused e) {
            return AgentTool.error(e.getMessage());
        }
    }
}
