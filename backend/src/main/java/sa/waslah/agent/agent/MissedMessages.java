package sa.waslah.agent.agent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.conversation.InboundMessageEvent;
import sa.waslah.agent.conversation.Unanswered;
import sa.waslah.agent.office.Offices;

/**
 * Messages stored but never answered, because the server stopped or was replaced while the reply was being written. WhatsApp
 * does not send them again, so they are put back in the queue here. One that was answered, refused by a rule or failed has
 * its line in agent_runs and is left alone.
 */
@Component
class MissedMessages implements Unanswered {

    private static final Logger log = LoggerFactory.getLogger(MissedMessages.class);

    private final Offices offices;
    private final Subscription subscription;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final WaslahProperties props;

    MissedMessages(Offices offices, Subscription subscription, JdbcClient jdbc, ApplicationEventPublisher events, WaslahProperties props) {
        this.offices = offices;
        this.subscription = subscription;
        this.jdbc = jdbc;
        this.events = events;
        this.props = props;
    }

    /** Every 5 minutes (Cloud Scheduler: the bookings job). */
    @Override
    @Scheduled(fixedDelay = 300_000, initialDelay = 30_000)
    public void tick() {
        if (props.agent().enabled()) offices.each("Missed messages", this::pickUp);
    }

    /** Runs as the office. Past three hours a reply would surprise more than help: the chat is in the inbox. */
    int pickUp(UUID office) {
        if (!subscription.state().serving(Instant.now())) return 0;
        List<InboundMessageEvent> missed = jdbc.sql("""
                        select c.id, m.id from conversations c
                        join lateral (select x.id, x.direction, x.created_at from messages x where x.conversation_id = c.id
                                      order by x.created_at desc, x.id desc limit 1) m on true
                        where c.last_message_at > now() - interval '3 hours' and m.direction = 'IN'
                          and m.created_at between now() - interval '3 hours' and now() - interval '2 minutes'
                          and (c.agent_paused_until is null or c.agent_paused_until <= now())
                          and not exists (select 1 from agent_runs r where r.conversation_id = c.id and r.trigger_message = m.id)
                        order by m.created_at limit 100""")
                .query((rs, n) -> new InboundMessageEvent(office, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class))).list();
        if (!missed.isEmpty()) log.warn("Office {}: {} messages had no reply, answering them now", office, missed.size());
        missed.forEach(events::publishEvent);
        return missed.size();
    }
}
