package sa.waslah.agent.conversation;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Contacts, conversations and messages. Every method runs under the caller's tenant (RLS);
 * write methods must be called inside a transaction opened after TenantContext was set.
 */
@Repository
public class ConversationStore {

    public enum Sender {
        CUSTOMER, AGENT, HUMAN, SYSTEM;

        /** Only customers write to the office; everyone else writes to them. */
        public String direction() {
            return this == CUSTOMER ? "IN" : "OUT";
        }
    }

    /** Where a chat began: a customer who wrote, one from the office's old list who has not yet, or one of its marketers. */
    public enum Origin { CHAT, IMPORT, STAFF }

    public record Inbound(String waId, String profileName, String waMessageId, String type, String body,
                          String mediaId, Instant sentAt) {
    }

    public record ConversationRef(UUID id, UUID waAccountId, String waId, Instant lastInboundAt, Instant agentPausedUntil) {
        public boolean agentActive(Instant now) {
            return agentPausedUntil == null || !agentPausedUntil.isAfter(now);
        }
    }

    /** Far-future pause used when an office takes over a conversation from the portal. */
    /** WhatsApp id of the office's own test chat ("جرّب الوكيل"): replies are stored, never sent to WhatsApp. */
    public static final String SANDBOX = "sandbox";
    /** After "conversations c": only real customers who wrote, not the office's try-out, its marketers or its imported list. */
    public static final String CUSTOMERS = " join contacts k on k.id = c.contact_id and k.wa_id <> '" + SANDBOX + "' and c.origin = 'CHAT' ";

    public static final Instant TAKEN_OVER = Instant.parse("2999-01-01T00:00:00Z");

    private final JdbcClient jdbc;

    public ConversationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID upsertContact(UUID officeId, String waId, String profileName) {
        return jdbc.sql("""
                insert into contacts (office_id, wa_id, profile_name) values (?, ?, ?)
                on conflict (office_id, wa_id)
                do update set profile_name = coalesce(excluded.profile_name, contacts.profile_name)
                returning id""")
                .params(officeId, waId, profileName)
                .query(UUID.class).single();
    }

    /**
     * Creates or updates the conversation for a contact. Pass lastInboundAt only for customer messages. A customer who
     * writes to several of the office's numbers has one conversation: replies go out from the number they wrote to last
     * (WhatsApp's 24-hour window belongs to that number), and a marketer writing from another one does not move it. The
     * first number is remembered, to credit it with the customer.
     */
    public ConversationRef upsertConversation(UUID officeId, UUID contactId, UUID waAccountId, Instant messageAt, boolean inbound) {
        Timestamp at = Timestamp.from(messageAt);
        return jdbc.sql("""
                insert into conversations (id, office_id, contact_id, wa_account_id, first_wa_account_id, last_inbound_at, last_message_at)
                values (?, ?, ?, ?::uuid, ?::uuid, ?::timestamptz, ?)
                on conflict (office_id, contact_id) do update set
                    wa_account_id   = case when conversations.wa_account_id is null
                                             or excluded.last_inbound_at >= coalesce(conversations.last_inbound_at, '-infinity')
                                           then coalesce(excluded.wa_account_id, conversations.wa_account_id)
                                           else conversations.wa_account_id end,
                    first_wa_account_id = coalesce(conversations.first_wa_account_id, excluded.first_wa_account_id),
                    last_inbound_at = greatest(conversations.last_inbound_at, excluded.last_inbound_at),
                    last_message_at = greatest(conversations.last_message_at, excluded.last_message_at)
                returning id, wa_account_id, last_inbound_at, agent_paused_until""")
                .params(UUID.randomUUID(), officeId, contactId, waAccountId, waAccountId, inbound ? at : null, at)
                .query((rs, n) -> new ConversationRef(
                        rs.getObject("id", UUID.class),
                        rs.getObject("wa_account_id", UUID.class),
                        null,
                        toInstant(rs.getTimestamp("last_inbound_at")),
                        toInstant(rs.getTimestamp("agent_paused_until"))))
                .single();
    }

    /** Who is writing in this chat now. Someone from the old list becomes a customer, new today, the first time they write.
     *  A marketer who gets the assistant finds it answering, whatever the chat was before. @return whether this changed */
    public boolean writtenBy(UUID conversationId, boolean staff) {
        Origin origin = staff ? Origin.STAFF : Origin.CHAT;
        return jdbc.sql("""
                        update conversations set origin = ?, created_at = case when origin = 'IMPORT' then now() else created_at end,
                               agent_paused_until = case when ? then null else agent_paused_until end
                        where id = ? and origin <> ?""").params(origin.name(), staff, conversationId, origin.name()).update() > 0;
    }

    /** Inserts a message; returns empty when this wa_message_id was already stored (webhook retry). */
    /** WhatsApp dates messages to the second: those of the same second keep the order they came in. */
    public Optional<UUID> insertMessage(UUID officeId, UUID conversationId, String waMessageId,
                                        Sender sender, String type, String body, String mediaId, String status, Instant at) {
        return jdbc.sql("""
                insert into messages (office_id, conversation_id, wa_message_id, direction, sender, type, body, media_id, status, created_at)
                values (:office, :conversation, :wa, :direction, :sender, :type, :body, :media, :status, coalesce((
                    select max(m.created_at) + interval '1 millisecond' from messages m
                    where m.conversation_id = :conversation and m.direction = 'IN' and :direction = 'IN'
                      and m.created_at >= cast(:at as timestamptz) and m.created_at < cast(:at as timestamptz) + interval '1 second'), cast(:at as timestamptz)))
                on conflict (office_id, wa_message_id) do nothing
                returning id""")
                .param("office", officeId).param("conversation", conversationId).param("wa", waMessageId).param("direction", sender.direction())
                .param("sender", sender.name()).param("type", type).param("body", body).param("media", mediaId).param("status", status)
                .param("at", Timestamp.from(at))
                .query(UUID.class).optional();
    }

    public void pauseAgent(UUID conversationId, Instant until) {
        jdbc.sql("update conversations set agent_paused_until = ? where id = ?")
                .params(Timestamp.from(until), conversationId).update();
    }

    public void resumeAgent(UUID conversationId) {
        jdbc.sql("update conversations set agent_paused_until = null where id = ?").param(conversationId).update();
    }

    /** The customer answered «إيقاف»: no more listing messages or check-ins (replies to them still work). */
    public void optOut(UUID contactId) {
        jdbc.sql("update contacts set marketing_opt_out_at = coalesce(marketing_opt_out_at, now()) where id = ?").param(contactId).update();
    }

    public void touchOutbound(UUID conversationId, Instant at) {
        jdbc.sql("update conversations set last_message_at = greatest(last_message_at, ?) where id = ?")
                .params(Timestamp.from(at), conversationId).update();
    }

    public int updateStatus(String waMessageId, String status, String error) {
        return jdbc.sql("update messages set status = ?, error = coalesce(?, error) where wa_message_id = ?")
                .params(status, error, waMessageId).update();
    }

    public Optional<ConversationRef> find(UUID conversationId) {
        return jdbc.sql("""
                select c.id, c.wa_account_id, k.wa_id, c.last_inbound_at, c.agent_paused_until
                from conversations c join contacts k on k.id = c.contact_id
                where c.id = ?""")
                .param(conversationId)
                .query((rs, n) -> new ConversationRef(
                        rs.getObject("id", UUID.class),
                        rs.getObject("wa_account_id", UUID.class),
                        rs.getString("wa_id"),
                        toInstant(rs.getTimestamp("last_inbound_at")),
                        toInstant(rs.getTimestamp("agent_paused_until"))))
                .optional();
    }

    /** Newest first, without the marketers' chats and the imported customers nobody has written to. */
    public List<Map<String, Object>> list(int limit) {
        return rows("c.origin = 'CHAT' or (c.origin = 'IMPORT' and c.last_message_at is not null)", null, limit);
    }

    /** One chat as in the list, however old it is and whether or not anything was said in it. */
    public Optional<Map<String, Object>> one(UUID id) {
        return rows("c.id = :id and c.origin <> 'STAFF'", id, 1).stream().findFirst();
    }

    private List<Map<String, Object>> rows(String which, UUID id, int limit) {
        return jdbc.sql("""
                select c.id, k.wa_id, k.profile_name, c.last_message_at, c.last_inbound_at, c.agent_paused_until,
                       (select m.body from messages m where m.conversation_id = c.id order by m.created_at desc limit 1) as last_body,
                       (select m.sender from messages m where m.conversation_id = c.id order by m.created_at desc limit 1) as last_sender,
                       a.id as number_id, coalesce(a.label, a.display_phone) as number_label
                from conversations c join contacts k on k.id = c.contact_id
                left join wa_accounts a on a.id = c.wa_account_id
                where %s
                order by c.last_message_at desc nulls last
                limit :limit""".formatted(which))
                .param("id", id).param("limit", limit)
                .query((rs, n) -> {
                    Instant paused = toInstant(rs.getTimestamp("agent_paused_until"));
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject("id", UUID.class));
                    m.put("waId", rs.getString("wa_id"));
                    m.put("name", rs.getString("profile_name"));
                    m.put("lastMessageAt", iso(rs.getTimestamp("last_message_at")));
                    m.put("lastInboundAt", iso(rs.getTimestamp("last_inbound_at")));
                    m.put("agentActive", paused == null || !paused.isAfter(Instant.now()));
                    m.put("takenOver", paused != null && paused.equals(TAKEN_OVER));
                    m.put("lastBody", rs.getString("last_body"));
                    m.put("lastSender", rs.getString("last_sender"));
                    m.put("numberId", rs.getObject("number_id", UUID.class));
                    m.put("numberLabel", rs.getString("number_label"));
                    return m;
                })
                .list();
    }

    public List<Map<String, Object>> messages(UUID conversationId, int limit) {
        return jdbc.sql("""
                select id, direction, sender, type, body, media_id, status, created_at
                from (select * from messages where conversation_id = ? order by created_at desc limit ?) recent
                order by created_at""")
                .params(conversationId, limit)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject("id", UUID.class));
                    m.put("direction", rs.getString("direction"));
                    m.put("sender", rs.getString("sender"));
                    m.put("type", rs.getString("type"));
                    m.put("body", rs.getString("body"));
                    m.put("mediaId", rs.getString("media_id"));
                    m.put("status", rs.getString("status"));
                    m.put("createdAt", iso(rs.getTimestamp("created_at")));
                    return m;
                })
                .list();
    }

    public static Instant humanPauseUntil(Instant now, int hours) {
        return now.plus(Duration.ofHours(Math.max(1, hours)));
    }

    private static Instant toInstant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static String iso(Timestamp t) {
        return t == null ? null : OffsetDateTime.ofInstant(t.toInstant(), ZoneOffset.UTC).toString();
    }
}
