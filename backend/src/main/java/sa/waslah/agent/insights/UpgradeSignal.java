package sa.waslah.agent.insights;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.customers.NewListings;
import sa.waslah.agent.customers.PriceDrops;

/**
 * The one thing on the dashboard the next plan would do something about, from the office's own numbers, or nothing when
 * there is none. Never a made-up figure, never during the trial (it has everything), and never a countdown.
 */
@Service
public class UpgradeSignal {

    private final PlanLimits plans;
    private final NewListings newListings;
    private final PriceDrops priceDrops;
    private final JdbcClient jdbc;

    public UpgradeSignal(PlanLimits plans, NewListings newListings, PriceDrops priceDrops, JdbcClient jdbc) {
        this.plans = plans;
        this.newListings = newListings;
        this.priceDrops = priceDrops;
        this.jdbc = jdbc;
    }

    Map<String, Object> signal() {
        PlanLimits.Access a = plans.access();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", null);
        if (a.trial() || a.all() || a.plan() == PlanLimits.Plan.GROWTH) return out;
        if (a.plan() == PlanLimits.Plan.STARTER) {
            int price = priceDrops.counts().values().stream().mapToInt(m -> ((Number) m.get("waiting")).intValue()).sum();
            if (price > 0) return say(out, "PRICE_WAITING", price, PlanLimits.Plan.BASIC);
            int fresh = newListings.counts().values().stream().mapToInt(Integer::intValue).sum();
            if (fresh > 0) return say(out, "LISTINGS_WAITING", fresh, PlanLimits.Plan.BASIC);
            PlanLimits.Usage u = plans.usageThisMonth();
            return u.percent() >= 80 ? say(out, "NEAR_LIMIT", u.conversations(), PlanLimits.Plan.BASIC) : out;
        }
        int slow = slowThisWeek();
        return slow > 0 ? say(out, "SLOW_REPLIES", slow, PlanLimits.Plan.GROWTH) : out;
    }

    /** Customers handed to the office in the last 7 days who waited over an hour for a person. */
    int slowThisWeek() {
        return jdbc.sql("select count(distinct h.conversation_id) from handoffs h join conversations c on c.id = h.conversation_id" + ConversationStore.CUSTOMERS + """
                        where h.created_at > now() - interval '7 days' and h.created_at < now() - interval '1 hour'
                          and (h.claimed_at is null or h.claimed_at > h.created_at + interval '1 hour')
                          and not exists (select 1 from messages m where m.conversation_id = h.conversation_id and m.sender = 'HUMAN'
                                          and m.created_at between h.created_at and h.created_at + interval '1 hour')""")
                .query(Integer.class).single();
    }

    private static Map<String, Object> say(Map<String, Object> out, String kind, int count, PlanLimits.Plan next) {
        out.put("kind", kind);
        out.put("count", count);
        out.put("plan", next.name());
        out.put("planName", next.arabicName);
        return out;
    }
}
