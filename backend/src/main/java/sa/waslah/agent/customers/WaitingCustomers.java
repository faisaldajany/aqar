package sa.waslah.agent.customers;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.Purpose;

/** Customers who said what they want and did not answer «إيقاف». Whether one may be written to is on each: not someone from the old list who has not agreed. Runs as the office. */
@Component
class WaitingCustomers {

    private static final String CANDIDATES = """
            select c.id, coalesce(nullif(trim(l.customer_name), ''), nullif(trim(k.profile_name), '')), k.wa_id,
                   l.purpose, l.property_type, l.districts, l.budget_min, l.budget_max, l.payment, l.timeline,
                   c.last_inbound_at, c.wa_account_id,
                   (select max(a.created_at) from listing_alerts a where a.conversation_id = c.id and a.status = 'SENT'),
                   k.may_write or c.last_inbound_at is not null
            from leads l
            join conversations c on c.id = l.conversation_id
            join contacts k on k.id = c.contact_id
            where k.wa_id <> :sandbox and c.origin <> 'STAFF' and k.erased_at is null and k.marketing_opt_out_at is null
              and l.purpose is not null and l.property_type is not null and l.districts is not null
            """;

    private final JdbcClient jdbc;

    WaitingCustomers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Those without a deal yet who wrote in the last half year, ready to be held against listings. */
    Matching.Waiting all() {
        return new Matching.Waiting(jdbc.sql(CANDIDATES + """
                          and l.stage not in ('WON', 'LOST')
                          and coalesce(c.last_message_at, c.created_at) > now() - interval '180 days'
                        order by coalesce(c.last_message_at, c.created_at) desc limit 5000""")
                .param("sandbox", ConversationStore.SANDBOX).query(WaitingCustomers::candidate).list());
    }

    /** Those whose last message is this many days old, whom nobody is handling and who have no viewing coming; once per quiet spell. */
    List<Matching.Candidate> quietFor(int days, int max) {
        return jdbc.sql(CANDIDATES + """
                          and l.stage in ('NEW', 'CONTACTED', 'VIEWING')
                          and c.last_inbound_at < now() - make_interval(days => :d)
                          and c.last_inbound_at > now() - make_interval(days => :d + 14)
                          and (c.checked_in_at is null or c.checked_in_at < c.last_inbound_at)
                          and (c.agent_paused_until is null or c.agent_paused_until < now())
                          and not exists (select 1 from bookings b where b.conversation_id = c.id
                                          and b.status in ('PENDING_APPROVAL', 'CONFIRMED') and b.starts_at > now())
                        order by c.last_inbound_at desc limit :max""")
                .param("sandbox", ConversationStore.SANDBOX).param("d", days).param("max", max)
                .query(WaitingCustomers::candidate).list();
    }

    /** Chats a person from the office is handling now. */
    Set<UUID> withPerson() {
        return Set.copyOf(jdbc.sql("select id from conversations where agent_paused_until > now()").query(UUID.class).list());
    }

    private static Matching.Candidate candidate(ResultSet rs, int n) throws SQLException {
        Timestamp in = rs.getTimestamp(11), alert = rs.getTimestamp(13);
        return new Matching.Candidate(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), Purpose.valueOf(rs.getString(4)), rs.getString(5),
                rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8), Payment.of(rs.getString(9)), rs.getString(10),
                in == null ? null : in.toInstant(), rs.getObject(12, UUID.class), alert == null ? null : alert.toInstant(), rs.getBoolean(14));
    }
}
