package sa.waslah.agent.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.listing.WhyNotCounts;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * «ليش ما أخذه؟»: some days after a viewing, a customer who went quiet is asked once what did not suit them. Several who say
 * the price is what an owner believes when the office asks to lower it.
 */
@Component
public class WhyNot implements IncomingText {

    public enum Reason { PRICE, PLACE, HOME }

    /** @param only the message was the reason and nothing more */
    public record Told(Reason reason, boolean only) {
    }

    private record Ask(UUID booking, UUID conversation, String name, String title) {
    }

    static final List<String> BUTTONS = List.of(WaTemplates.WHY_PRICE, WaTemplates.WHY_PLACE, WaTemplates.WHY_HOME);
    private static final Pattern ASKING = Pattern.compile("[؟?]|(^|\\s)(كم|وين|متى|هل|عندكم|ابي|ابغى)(\\s|$)");
    private static final Pattern PRICE = Pattern.compile("سعر|غالي|ميزاني"), PLACE = Pattern.compile("موقع|بعيد|الحي|الشارع"),
            HOME = Pattern.compile("العقار نفسه|صغير|ضيق|مساح|غرف|تشطيب|قديم|توزيع|حوش|مطبخ");

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;
    private final Subscription subscription;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;
    private final WhyNotCounts counts;

    WhyNot(JdbcClient jdbc, WhatsAppSender sender, Subscription subscription, PlanLimits plans, OfficeAlerts alerts, WhyNotCounts counts) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.subscription = subscription;
        this.plans = plans;
        this.alerts = alerts;
        this.counts = counts;
    }

    static Optional<Told> read(String body) {
        String t = body == null ? "" : Words.plain(body).replaceAll("[أإآ]", "ا").trim();
        if (t.isEmpty() || t.length() > 80 || ASKING.matcher(t).find()) return Optional.empty();
        Reason r = PRICE.matcher(t).find() ? Reason.PRICE : PLACE.matcher(t).find() ? Reason.PLACE : HOME.matcher(t).find() ? Reason.HOME : null;
        return r == null ? Optional.empty() : Optional.of(new Told(r, t.split("\\s+").length <= 3));
    }

    /** Runs as the office, by day. Returns how many were asked. */
    int askDue() {
        int hour = Riyadh.now().getHour();
        return hour < 10 || hour >= 21 ? 0 : askNow();
    }

    int askNow() {
        List<Ask> due = jdbc.sql("""
                        select b.id, b.conversation_id, coalesce(nullif(trim(b.customer_name), ''), 'بك'), l.title from bookings b
                        join listings l on l.id = b.listing_id and l.status = 'ACTIVE'
                        join conversations c on c.id = b.conversation_id join contacts k on k.id = c.contact_id
                        left join leads d on d.conversation_id = b.conversation_id
                        where b.status in ('CONFIRMED', 'DONE') and b.starts_at between now() - interval '10 days' and now() - interval '3 days'
                          and b.reason_asked_at is null and (b.rating is null or b.rating > 2)
                          and k.wa_id <> ? and k.erased_at is null and k.marketing_opt_out_at is null
                          and (c.agent_paused_until is null or c.agent_paused_until <= now()) and c.last_inbound_at < now() - interval '1 day'
                          and coalesce(d.stage, 'NEW') not in ('WON', 'LOST')
                          and not exists (select 1 from bookings x where x.conversation_id = b.conversation_id and x.starts_at > b.starts_at)
                          and not exists (select 1 from listing_bids x where x.conversation_id = b.conversation_id and x.status in ('PENDING', 'ACCEPTED'))
                          and not exists (select 1 from handoffs h where h.conversation_id = b.conversation_id and h.status in ('OPEN', 'CLAIMED') and h.created_at > b.starts_at)
                        order by b.starts_at limit 20""").param(ConversationStore.SANDBOX)
                .query((rs, n) -> new Ask(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4))).list();
        if (due.isEmpty() || !subscription.state().serving(Instant.now()) || !plans.has(PlanLimits.Feature.WHY_NOT)) return 0;
        int sent = 0;
        for (Ask a : due) {
            WhatsAppSender.Sent s = send(a, "");
            if (s.ok()) sent++;
            else if (s.problem() != WhatsAppSender.Problem.REFUSED) break; // the template is not approved yet: tried again while they are due
        }
        return sent;
    }

    /** Right after a middling rating, with the thanks for it. False when the plan has not this, or they were asked. */
    public boolean askAfterRating(UUID message) {
        if (!plans.has(PlanLimits.Feature.WHY_NOT)) return false;
        return jdbc.sql("""
                        select b.id, b.conversation_id, coalesce(nullif(trim(b.customer_name), ''), 'بك'), l.title from bookings b join listings l on l.id = b.listing_id
                        where b.rating_message_id = ? and b.reason_asked_at is null""").param(message)
                .query((rs, n) -> new Ask(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4))).optional()
                .map(a -> send(a, "شكرا على تقييمك. ").ok()).orElse(false);
    }

    private WhatsAppSender.Sent send(Ask a, String before) {
        // Marked first: asked once, whatever happens in between.
        jdbc.sql("update bookings set reason_asked_at = now() where id = ?").param(a.booking()).update();
        List<String> params = List.of(a.name(), a.title());
        WhatsAppSender.Sent s = sender.toCustomer(a.conversation(), new WhatsAppSender.Message(before + "وش أكثر شيء ما ناسبك في " + a.title() + "؟", WaTemplates.Kind.WHY_NOT, params,
                WaTemplates.Kind.WHY_NOT.fill(params), BUTTONS));
        if (!s.ok() && s.problem() != WhatsAppSender.Problem.REFUSED) jdbc.sql("update bookings set reason_asked_at = null where id = ?").param(a.booking()).update();
        return s;
    }

    /** Only their first message after the question, so «السعر» said later about another property is not taken for it. */
    @Override
    public void received(Text t) {
        Told told = read(t.body()).orElse(null);
        if (told == null) return;
        record Kept(UUID listing, String title) {
        }
        jdbc.sql("""
                        update bookings b set reason = ?, reason_message_id = ?, reasoned_at = now() from listings l
                        where l.id = b.listing_id and b.id = (
                            select x.id from bookings x where x.conversation_id = ? and x.reason is null and x.reason_asked_at > now() - interval '5 days'
                              and not exists (select 1 from messages m where m.conversation_id = x.conversation_id and m.direction = 'IN' and m.id <> ? and m.created_at > x.reason_asked_at)
                            order by x.reason_asked_at desc limit 1)
                        returning l.id, l.title""")
                .params(told.reason().name(), t.message(), t.conversation(), t.message())
                .query((rs, n) -> new Kept(rs.getObject(1, UUID.class), rs.getString(2))).optional()
                .filter(k -> told.reason() == Reason.PRICE)
                .ifPresent(k -> {
                    WhyNotCounts.Counts c = counts.of(k.listing());
                    if (c.price() >= WhyNotCounts.ENOUGH) {
                        alerts.raise(TenantContext.require(), "PRICE_HIGH", k.listing(), c.price() + " من " + c.answers() + " عاينوا «" + k.title() + "» وقالوا إن السعر ما ناسبهم. شاركها مع المالك",
                                "price-high-" + k.listing());
                    }
                });
    }

    /** The reason this message gave, if it did. */
    public Optional<Told> of(UUID message) {
        return jdbc.sql("select m.body from bookings b join messages m on m.id = b.reason_message_id where b.reason_message_id = ?").param(message)
                .query(String.class).optional().flatMap(WhyNot::read);
    }
}
