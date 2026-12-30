package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.BookingService;
import sa.waslah.agent.booking.BookingStore;

/** Cancels a viewing, which need not be named when there is only one. */
@Component
class CancelTool implements AgentTool {

    private final BookingService bookings;
    private final BookingStore bookingStore;

    CancelTool(BookingService bookings, BookingStore bookingStore) {
        this.bookings = bookings;
        this.bookingStore = bookingStore;
    }

    @Override
    public String name() {
        return AgentTools.CANCEL;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("booking_id");
        try {
            if (id == null) {
                var upcoming = bookingStore.forConversation(run.conversation);
                if (upcoming.size() != 1) return AgentTool.error(upcoming.isEmpty() ? "لا يوجد موعد قادم" : "للعميل أكثر من موعد؛ اسأله أيها");
                id = upcoming.get(0).id();
            }
            bookings.cancelByCustomer(run.conversation, id);
            return AgentTool.result().put("cancelled", true);
        } catch (BookingService.BookingRefused e) {
            return AgentTool.error(e.getMessage());
        }
    }
}
