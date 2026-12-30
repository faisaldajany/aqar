package sa.waslah.agent.customers;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/** Telling customers about a listing, and the record of who was told what. Runs as the office. */
@Component
public class ListingAlerts {

    /** Why they are told: it is new, or it is cheaper. A customer hears each once per listing. */
    enum Kind { NEW, PRICE }

    static final int MAX_SEND = 100;
    /** What Hidaa sends by itself. */
    static final int AUTO_PER_LISTING = 30, AUTO_PER_DAY = 100;

    public record Result(UUID conversationId, boolean sent, String via, String error) {
    }

    /** A listing whose customers are to be told by the hourly run. */
    record Due(UUID id, String title) {
    }

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;

    ListingAlerts(JdbcClient jdbc, WhatsAppSender sender) {
        this.jdbc = jdbc;
        this.sender = sender;
    }

    Result tell(Kind kind, UUID listing, UUID conversation, WhatsAppSender.Message message) {
        WhatsAppSender.Sent s = sender.toCustomer(conversation, message);
        jdbc.sql("""
                        insert into listing_alerts (office_id, listing_id, conversation_id, kind, status, via, error)
                        values (?, ?, ?, ?, ?, ?, ?)
                        on conflict (listing_id, conversation_id, kind) do update set status = excluded.status, via = excluded.via,
                            error = excluded.error, created_at = now()""")
                .params(TenantContext.require(), listing, conversation, kind.name(), s.ok() ? "SENT" : "FAILED", s.via(), s.error()).update();
        return new Result(conversation, s.ok(), s.via(), s.error());
    }

    /** Whether anyone can be told at all: the office has a number and Meta approved the template. */
    boolean ready(Kind kind) {
        return sender.ready(kind == Kind.NEW ? WaTemplates.Kind.NEW_LISTING : WaTemplates.Kind.PRICE_DROP);
    }

    /** How many more Hidaa may send by itself today, over all listings. */
    int leftToday() {
        return AUTO_PER_DAY - jdbc.sql("select count(*) from listing_alerts where status = 'SENT' and created_at > now() - interval '1 day'")
                .query(Integer.class).single();
    }

    /** How many went out, adding who got one to {@code told}. */
    static int delivered(List<Result> results, Set<UUID> told) {
        int n = 0;
        for (Result x : results) {
            if (!x.sent()) continue;
            told.add(x.conversationId());
            n++;
        }
        return n;
    }
}
