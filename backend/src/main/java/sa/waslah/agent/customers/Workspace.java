package sa.waslah.agent.customers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.tenant.TenantContext;

/** What the office sees around a conversation: the lead card, handoffs, and today's numbers. */
@Service
public class Workspace {

    public record Assign(UUID marketerId, String note) {
    }

    private final JdbcClient jdbc;
    private final ConversationStore conversations;
    private final MarketerStore marketers;

    public Workspace(JdbcClient jdbc, ConversationStore conversations, MarketerStore marketers) {
        this.jdbc = jdbc;
        this.conversations = conversations;
        this.marketers = marketers;
    }

    Map<String, Object> details(UUID id) {
        ConversationStore.ConversationRef c = conversations.find(id)
                .orElseThrow(() -> ApiException.notFound("no_conversation", "المحادثة غير موجودة."));
        Map<String, Object> lead = jdbc.sql("""
                        select customer_name, purpose, property_type, districts, budget_min, budget_max, payment, timeline, notes
                        from leads where conversation_id = ?""")
                .param(id)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("customerName", rs.getString(1));
                    m.put("purpose", rs.getString(2));
                    m.put("propertyType", rs.getString(3));
                    m.put("districts", rs.getString(4));
                    m.put("budgetMin", rs.getBigDecimal(5));
                    m.put("budgetMax", rs.getBigDecimal(6));
                    m.put("payment", rs.getString(7));
                    m.put("timeline", rs.getString(8));
                    m.put("notes", rs.getString(9));
                    m.put("temperature", Temperature.of(Stored.as(Purpose.class, rs.getString(2)), rs.getBigDecimal(6), Payment.of(rs.getString(7)), rs.getString(8)));
                    return m;
                }).optional().orElse(Map.of());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("waId", c.waId());
        out.put("agentActive", c.agentActive(Instant.now()));
        out.put("lead", lead);
        out.put("bookings", jdbc.sql("""
                        select b.id, b.mode, b.starts_at, b.status, l.title from bookings b join listings l on l.id = b.listing_id
                        where b.conversation_id = ? order by b.starts_at desc limit 10""")
                .param(id)
                .query((rs, n) -> Map.of("id", rs.getObject(1, UUID.class), "mode", rs.getString(2),
                        "startsAt", rs.getTimestamp(3).toInstant().toString(), "status", rs.getString(4), "listing", rs.getString(5)))
                .list());
        out.put("handoffs", handoffs("where h.conversation_id = ?", id));
        return out;
    }

    /** Hands the conversation to a marketer from the portal; the agent goes quiet in it. */
    Map<String, Object> assign(UUID id, Assign a) {
        conversations.find(id).orElseThrow(() -> ApiException.notFound("no_conversation", "المحادثة غير موجودة."));
        MarketerStore.Marketer m = marketers.find(a.marketerId())
                .orElseThrow(() -> ApiException.notFound("no_marketer", "المسوّق غير موجود."));
        // Handed over by a person who is already on it: claimed from the start.
        UUID handoff = jdbc.sql("""
                insert into handoffs (office_id, conversation_id, marketer_id, reason, summary, status, assigned_at, claimed_at)
                values (?, ?, ?, 'ASSIGNED', ?, 'CLAIMED', now(), now()) returning id""")
                .params(TenantContext.require(), id, m.id(), a.note() == null || a.note().isBlank() ? "حوّلها المكتب يدوياً" : a.note())
                .query(UUID.class).single();
        jdbc.sql("insert into handoff_assignments (office_id, handoff_id, marketer_id) values (?, ?, ?)")
                .params(TenantContext.require(), handoff, m.id()).update();
        jdbc.sql("update conversations set assigned_marketer_id = ? where id = ?").params(m.id(), id).update();
        conversations.pauseAgent(id, ConversationStore.TAKEN_OVER);
        return Map.of("assigned", m.name());
    }

    List<Map<String, Object>> handoffList(String status) {
        return handoffs("where h.status = ?", HandoffStatus.of(status).name());
    }

    Map<String, Object> handoffAction(UUID id, String action) {
        HandoffStatus status = switch (action) {
            case "claim" -> HandoffStatus.CLAIMED;
            case "close" -> HandoffStatus.CLOSED;
            default -> throw ApiException.badRequest("bad_action", "إجراء غير معروف.");
        };
        int n = jdbc.sql("""
                        update handoffs set status = ?,
                            claimed_at = coalesce(claimed_at, now()),
                            closed_at = case when ?::text = 'CLOSED' then coalesce(closed_at, now()) else closed_at end
                        where id = ?""").params(status.name(), status.name(), id).update();
        if (n == 0) throw ApiException.notFound("no_handoff", "التحويل غير موجود.");
        return Map.of("status", status);
    }

    /** Numbers for the dashboard: today (Riyadh) and the last 7 days. */
    Map<String, Object> stats() {
        Instant today = Riyadh.today().atStartOfDay(Riyadh.ZONE).toInstant();
        Instant week = today.minusSeconds(6 * 86400L);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("inquiriesToday", count("select count(*) from conversations c" + ConversationStore.CUSTOMERS + "where c.created_at >= ?", today));
        out.put("inquiriesWeek", count("select count(*) from conversations c" + ConversationStore.CUSTOMERS + "where c.created_at >= ?", week));
        out.put("qualifiedWeek", count("select count(*) from leads l join conversations c on c.id = l.conversation_id" + ConversationStore.CUSTOMERS
                + "where c.created_at >= ? and l.budget_max is not null and l.payment is not null", week));
        out.put("bookingsToday", count("""
                select count(*) from bookings where status in ('CONFIRMED','PENDING_APPROVAL','DONE')
                and starts_at >= ? and starts_at < cast(? as timestamptz) + interval '1 day'""", today, today));
        out.put("bookedWeek", count("select count(*) from bookings b join conversations c on c.id = b.conversation_id" + ConversationStore.CUSTOMERS + "where b.created_at >= ?", week));
        out.put("openHandoffs", jdbc.sql("select count(*) from handoffs where status = 'OPEN'").query(Integer.class).single());
        out.put("afterHoursWeek", count("select count(*) from messages m join conversations c on c.id = m.conversation_id" + ConversationStore.CUSTOMERS + """
                where m.direction = 'IN' and m.created_at >= ?
                and (extract(hour from m.created_at at time zone 'Asia/Riyadh') >= 22 or extract(hour from m.created_at at time zone 'Asia/Riyadh') < 8)""", week));
        List<Integer> p50 = jdbc.sql("select percentile_cont(0.5) within group (order by r.latency_ms)::int from agent_runs r join conversations c on c.id = r.conversation_id"
                + ConversationStore.CUSTOMERS + "where r.outcome = 'replied' and r.created_at >= ?").param(Timestamp.from(week)).query(Integer.class).list();
        out.put("medianReplyMs", p50.isEmpty() ? null : p50.get(0));
        return out;
    }

    private int count(String sql, Instant... params) {
        Object[] p = new Object[params.length];
        for (int i = 0; i < params.length; i++) p[i] = Timestamp.from(params[i]);
        return jdbc.sql(sql).params(p).query(Integer.class).single();
    }

    /** Handed over and not dealt with yet. For a marketer, only theirs. */
    public List<Map<String, Object>> waiting() {
        return handoffs("where h.status = ?", HandoffStatus.OPEN.name());
    }

    private List<Map<String, Object>> handoffs(String where, Object param) {
        return jdbc.sql("""
                        select h.id, h.conversation_id, h.reason, h.summary, h.status, h.created_at, m.name, k.profile_name, k.wa_id
                        from handoffs h
                        join conversations c on c.id = h.conversation_id
                        join contacts k on k.id = c.contact_id
                        left join marketers m on m.id = h.marketer_id
                        """ + where + " order by h.created_at desc limit 100")
                .param(param)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("conversationId", rs.getObject(2, UUID.class));
                    m.put("reason", rs.getString(3));
                    m.put("summary", rs.getString(4));
                    m.put("status", rs.getString(5));
                    m.put("createdAt", rs.getTimestamp(6).toInstant().toString());
                    m.put("marketer", rs.getString(7));
                    m.put("phone", SaudiNumbers.forReading(rs.getString(9)));
                    m.put("customer", rs.getString(8) == null || rs.getString(8).isBlank() ? rs.getString(9) : rs.getString(8));
                    return m;
                }).list();
    }
}
