package sa.waslah.agent.listing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What customers who saw a property gave as the reason they did not go ahead (booking.WhyNot asks them). Runs as the office. */
@Component
public class WhyNotCounts {

    /** Fewer answers than this could point at one person, so the owner does not see them. */
    public static final int ENOUGH = 3;

    /** @param answers customers who gave a reason, each once with their latest */
    public record Counts(int answers, int price, int place, int home) {
    }

    private final JdbcClient jdbc;

    WhyNotCounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, Counts> all() {
        Map<UUID, Counts> out = new LinkedHashMap<>();
        jdbc.sql("""
                        select listing_id, count(*), count(*) filter (where reason = 'PRICE'), count(*) filter (where reason = 'PLACE'), count(*) filter (where reason = 'HOME')
                        from (select distinct on (listing_id, conversation_id) listing_id, reason from bookings
                              where reason is not null and reasoned_at > now() - interval '180 days' order by listing_id, conversation_id, reasoned_at desc) r
                        group by listing_id""")
                .query((rs, n) -> out.put(rs.getObject(1, UUID.class), new Counts(rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)))).list();
        return out;
    }

    public Counts of(UUID listing) {
        return all().getOrDefault(listing, new Counts(0, 0, 0, 0));
    }
}
