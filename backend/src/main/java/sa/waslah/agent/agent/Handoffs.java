package sa.waslah.agent.agent;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore;

/** Giving a chat to a person. The agent stays quiet in it for a while. */
@Component
class Handoffs {

    private final JdbcClient jdbc;
    private final ConversationStore conversations;

    Handoffs(JdbcClient jdbc, ConversationStore conversations) {
        this.jdbc = jdbc;
        this.conversations = conversations;
    }

    /** Nobody in particular: whoever is in the office. */
    void toOffice(Incoming in, String summary) {
        open(in.office(), in.conversation(), "OTHER", summary, null, null, 24);
    }

    /** @param marketerId who gets it, or null; if they do not answer in time it moves on */
    void open(UUID office, UUID conversation, String reason, String summary, UUID marketerId, UUID listingId, int quietHours) {
        UUID id = jdbc.sql("""
                insert into handoffs (office_id, conversation_id, marketer_id, reason, summary, listing_id, assigned_at)
                values (?, ?, ?::uuid, ?, ?, ?::uuid, case when ?::uuid is null then null else now() end) returning id""")
                .params(office, conversation, marketerId, reason, summary, listingId, marketerId)
                .query(UUID.class).single();
        // Who had it and when: marketer performance, and moving it on if nobody answers in time.
        if (marketerId != null) {
            jdbc.sql("insert into handoff_assignments (office_id, handoff_id, marketer_id) values (?, ?, ?)")
                    .params(office, id, marketerId).update();
        }
        conversations.pauseAgent(conversation, ConversationStore.humanPauseUntil(Instant.now(), quietHours));
    }
}
