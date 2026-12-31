package sa.waslah.agent.privacy;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;

/**
 * PDPL: erase one customer's personal data on request, and delete old chat content on a schedule.
 * Counts the office relies on (conversations, bookings, billing replies) survive without personal content.
 */
@Service
public class PrivacyService {

    private static final Logger log = LoggerFactory.getLogger(PrivacyService.class);

    private final Offices offices;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final int messageDays;
    private final int webhookDays;

    public PrivacyService(Offices offices, JdbcClient jdbc, TransactionTemplate tx,
                          @Value("${waslah.privacy.message-retention-days:730}") int messageDays,
                          @Value("${waslah.privacy.webhook-retention-days:30}") int webhookDays) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.tx = tx;
        this.messageDays = messageDays;
        this.webhookDays = webhookDays;
    }

    /** The office erases a customer (e.g. the customer asked on WhatsApp). Must run under the office's tenant. */
    public Map<String, Object> erase(UUID id) {
        UUID contact = jdbc.sql("select contact_id from conversations where id = ?").param(id).query(UUID.class)
                .optional().orElseThrow(() -> ApiException.notFound("no_conversation", "المحادثة غير موجودة."));
        tx.executeWithoutResult(s -> {
            Map<String, Object> who = jdbc.sql("""
                            select k.wa_id, coalesce(k.profile_name, '') as name, coalesce((select l.customer_name from leads l join conversations c on c.id = l.conversation_id
                                                                      where c.contact_id = k.id limit 1), '') as given from contacts k where k.id = ?""")
                    .param(contact).query().singleRow();
            List<UUID> convs = jdbc.sql("select id from conversations where contact_id = ?").param(contact).query(UUID.class).list();
            for (UUID c : convs) {
                forgetNotices(c, List.of((String) who.get("name"), (String) who.get("given")));
                jdbc.sql("delete from messages where conversation_id = ?").param(c).update();
                jdbc.sql("delete from leads where conversation_id = ?").param(c).update();
                jdbc.sql("delete from agent_reviews where conversation_id = ?").param(c).update();
                jdbc.sql("delete from listing_bids where conversation_id = ?").param(c).update();
                jdbc.sql("delete from open_house_guests where conversation_id = ?").param(c).update();
                jdbc.sql("delete from shortlists where conversation_id = ?").param(c).update(); // with what their family said
                jdbc.sql("update maintenance set details = 'محذوف بطلب العميل' where conversation_id = ?").param(c).update();
                jdbc.sql("delete from listing_views where conversation_id = ?").param(c).update();
                jdbc.sql("delete from property_offers where conversation_id = ?").param(c).update(); // and its photos
                jdbc.sql("update agent_runs set tool_calls = '[]'::jsonb, error = null where conversation_id = ?").param(c).update();
                // Nobody can follow up an erased customer: close what was open so it leaves the office's list.
                jdbc.sql("""
                        update handoffs set summary = 'محذوف بطلب العميل',
                               closed_at = case when status <> 'CLOSED' then now() else closed_at end, status = 'CLOSED'
                        where conversation_id = ?""").param(c).update();
                jdbc.sql("update bookings set customer_name = null, note = null, confirmation = null, rating_note = null where conversation_id = ?").param(c).update();
                jdbc.sql("update conversations set agent_paused_until = ? where id = ?")
                        .params(Timestamp.from(Instant.parse("2999-01-01T00:00:00Z")), c).update();
            }
            // What Meta sent us, kept for a month to trace faults, holds their number and their words.
            jdbc.sql("delete from webhook_events where office_id = ? and position(? in payload::text) > 0").params(TenantContext.require(), who.get("wa_id")).update();
            jdbc.sql("update contacts set profile_name = null, wa_id = 'erased-' || id::text, erased_at = now() where id = ?")
                    .param(contact).update();
        });
        return Map.of("erased", true);
    }

    /** The office's notices name customers: «أبو فهد ألغى معاينة…». */
    private void forgetNotices(UUID conversation, List<String> names) {
        jdbc.sql("""
                        delete from office_alerts where subject_id = :c
                           or subject_id in (select id from bookings where conversation_id = :c)
                           or subject_id in (select id from property_offers where conversation_id = :c)""").param("c", conversation).update();
        for (String name : names) {
            // Notices about a listing name the customer too. A very short name would match other words.
            if (name.trim().length() >= 4) jdbc.sql("delete from office_alerts where position(? in message) > 0").param(name.trim()).update();
        }
    }

    @Scheduled(cron = "0 30 3 * * *", zone = Riyadh.ID)
    public void retention() {
        Timestamp webhookCutoff = Timestamp.from(Instant.now().minus(Duration.ofDays(webhookDays)));
        int raw = jdbc.sql("delete from webhook_events where received_at < ?").param(webhookCutoff).update();
        AtomicInteger msgs = new AtomicInteger();
        offices.each("Retention", office -> msgs.addAndGet(purge(Instant.now())));
        log.info("Retention: {} webhook payloads and {} messages deleted", raw, msgs);
    }

    /** Must run under the office's tenant. */
    public int purge(Instant now) {
        Timestamp cutoff = Timestamp.from(now.minus(Duration.ofDays(messageDays)));
        int n = jdbc.sql("delete from messages where created_at < ?").param(cutoff).update();
        jdbc.sql("update agent_runs set tool_calls = '[]'::jsonb where created_at < ? and tool_calls <> '[]'::jsonb").param(cutoff).update();
        jdbc.sql("delete from listing_views where greatest(last_shown_at, last_card_at) < ?").param(cutoff).update();
        jdbc.sql("delete from daily_reports where report_date < cast(? as date)").param(cutoff).update();
        jdbc.sql("delete from agent_reviews where created_at < ?").param(cutoff).update();
        return n;
    }
}
