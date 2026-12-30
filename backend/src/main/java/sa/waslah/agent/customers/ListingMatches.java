package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.whatsapp.MessagingWindowPolicy;

/** Which customers a listing fits, best first, and why. Runs as the office. */
@Component
public class ListingMatches {

    /** A customer who got a listing message less than this ago is not ticked by default. */
    static final Duration RECENT_ALERT = Duration.ofDays(3);

    private final JdbcClient jdbc;
    private final MessagingWindowPolicy window;

    public ListingMatches(JdbcClient jdbc, MessagingWindowPolicy window) {
        this.jdbc = jdbc;
        this.window = window;
    }

    public record Match(UUID conversationId, String name, String phone, String need, BigDecimal budgetMax,
                        Temperature temperature, List<String> why, boolean alreadySent, Instant lastAlertAt,
                        boolean windowOpen, boolean suggested, boolean mayWrite) {
    }

    List<Match> of(ListingStore.Listing l, Matching.Waiting waiting) {
        List<Matching.Candidate> asked = waiting.wanting(l).customers();
        if (asked.isEmpty()) return List.of();
        Set<UUID> sent = Set.copyOf(jdbc.sql("select conversation_id from listing_alerts where listing_id = ? and status = 'SENT'")
                .param(l.id()).query(UUID.class).list());
        Instant now = Instant.now();
        // Only a dozen ranks exist, so putting each customer with their rank takes the place of a sort.
        Map<Integer, List<Match>> byRank = new TreeMap<>();
        for (Matching.Candidate c : asked) {
            List<String> why = Matching.why(c, l);
            if (why == null) continue;
            boolean already = sent.contains(c.conversationId());
            boolean recent = c.lastAlertAt() != null && c.lastAlertAt().isAfter(now.minus(RECENT_ALERT));
            Match m = new Match(c.conversationId(), c.name(), SaudiNumbers.forReading(c.waId()), OutreachMessages.need(c), c.budgetMax(),
                    Temperature.of(c.purpose(), c.budgetMax(), c.payment(), c.timeline()), why, already,
                    c.lastAlertAt(), window.isOpen(c.lastInboundAt(), now), !already && !recent && c.mayWrite(), c.mayWrite());
            byRank.computeIfAbsent(rank(m), k -> new ArrayList<>()).add(m);
        }
        return byRank.values().stream().flatMap(List::stream).toList();
    }

    private static int rank(Match m) {
        return (m.alreadySent() ? 100 : 0) + (m.suggested() ? 0 : 10) + switch (m.temperature()) {
            case HOT -> 0; case WARM -> 1; case COLD -> 2;
        };
    }
}
