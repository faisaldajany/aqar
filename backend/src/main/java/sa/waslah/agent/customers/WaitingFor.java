package sa.waslah.agent.customers;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.Purpose;

/** How many of the office's customers a property would suit, for a property that is not the office's own. Runs as the office. */
@Component
public class WaitingFor {

    /** The customers as they were when it was made: good for a list of properties, not to keep. */
    @FunctionalInterface
    public interface Count {
        int of(Purpose purpose, String propertyType, String district, BigDecimal price, PriceType pricing);
    }

    private final WaitingCustomers customers;

    WaitingFor(WaitingCustomers customers) {
        this.customers = customers;
    }

    public Count count() {
        Matching.Waiting waiting = customers.all();
        return (purpose, type, district, price, pricing) -> (int) waiting.wanting(purpose, type, district).customers().stream()
                .filter(c -> Matching.affords(c, price, pricing)).count();
    }
}
