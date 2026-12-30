package sa.waslah.agent.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * اللي ما حضر: a customer who missed a viewing is offered another time the same day, once. Not one who keeps missing them, nor
 * one a person is already talking to. Goes with the office's other messages after a viewing.
 */
@Service
public class NoShows {

    /** @param property as the customer would name it; @param license how the agent finds it */
    public record Missed(UUID booking, UUID conversation, String name, String property, String license) {
    }

    private static final String MISSED = """
            select b.id, b.conversation_id, coalesce(nullif(trim(b.customer_name), ''), 'بك'), l.title || ' في ' || l.district, l.ad_license
            from bookings b join listings l on l.id = b.listing_id
            join conversations c on c.id = b.conversation_id join contacts k on k.id = c.contact_id
            """;

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;
    private final BookingSettings.Store settings;
    private final Subscription subscription;
    private final PlanLimits plans;

    NoShows(JdbcClient jdbc, WhatsAppSender sender, BookingSettings.Store settings, Subscription subscription, PlanLimits plans) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.settings = settings;
        this.subscription = subscription;
        this.plans = plans;
    }

    int askDue() {
        int hour = Riyadh.now().getHour();
        return hour < 9 || hour >= 22 ? 0 : askNow();
    }

    /** An hour after its time, so a marketer who pressed the wrong button can put it right. */
    int askNow() {
        List<Missed> due = jdbc.sql(MISSED + """
                        where b.status = 'NO_SHOW' and b.no_show_asked_at is null and b.starts_at between now() - interval '24 hours' and now() - interval '1 hour'
                          and l.status = 'ACTIVE' and l.license_expiry >= current_date
                          and k.wa_id <> ? and k.erased_at is null and k.marketing_opt_out_at is null
                          and (c.agent_paused_until is null or c.agent_paused_until <= now())
                          and not exists (select 1 from bookings x where x.conversation_id = b.conversation_id and x.listing_id = b.listing_id and x.starts_at > b.starts_at
                                          and x.status in ('PENDING_APPROVAL', 'CONFIRMED', 'DONE'))
                          and (select count(*) from bookings x where x.conversation_id = b.conversation_id and x.status = 'NO_SHOW' and x.starts_at > now() - interval '30 days') < 3
                        order by b.starts_at limit 20""").param(ConversationStore.SANDBOX)
                .query((rs, n) -> new Missed(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5))).list();
        if (due.isEmpty() || !subscription.state().serving(Instant.now()) || !plans.has(PlanLimits.Feature.NO_SHOWS)
                || !settings.get(TenantContext.require()).followUpEnabled()) return 0;
        int sent = 0;
        for (Missed m : due) {
            jdbc.sql("update bookings set no_show_asked_at = now() where id = ?").param(m.booking()).update(); // first, so it is asked once
            String text = WaTemplates.Kind.NO_SHOW.fill(List.of(m.name(), m.property()));
            WhatsAppSender.Sent s = sender.toCustomer(m.conversation(), new WhatsAppSender.Message(text, WaTemplates.Kind.NO_SHOW, List.of(m.name(), m.property()), text,
                    WaTemplates.Kind.NO_SHOW.buttons));
            if (s.ok()) sent++;
            else if (s.problem() != WhatsAppSender.Problem.REFUSED) jdbc.sql("update bookings set no_show_asked_at = null where id = ?").param(m.booking()).update();
        }
        return sent;
    }

    /** The viewing this customer was asked about and has not answered for; from now it is answered. */
    public Optional<Missed> answered(UUID conversation) {
        Optional<Missed> m = jdbc.sql(MISSED + """
                        where b.conversation_id = ? and b.no_show_asked_at > now() - interval '3 days' and b.no_show_answered_at is null
                        order by b.no_show_asked_at desc limit 1""").param(conversation)
                .query((rs, n) -> new Missed(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5))).optional();
        m.ifPresent(x -> jdbc.sql("update bookings set no_show_answered_at = now() where id = ?").param(x.booking()).update());
        return m;
    }
}
