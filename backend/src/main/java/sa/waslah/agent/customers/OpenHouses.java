package sa.waslah.agent.customers;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.booking.SlotEngine;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * يوم مفتوح: a property open for a few hours, and everyone waiting for one like it invited at once. The office presses; Hidaa never
 * opens one by itself. Whoever says they are coming gets the place, and a word before it starts.
 */
@Service
public class OpenHouses implements IncomingText {

    static final int MOST = 100;
    /** In the evening, the next morning's too: nobody is written to at dawn. */
    static final Duration REMIND = Duration.ofHours(3), OVERNIGHT = Duration.ofHours(17);

    record Plan(LocalDate date, LocalTime from, LocalTime to) {
    }

    /** @param coming whether they said they will be there */
    public record Answer(boolean coming, String when, String map) {
    }

    private record House(UUID id, UUID listing, Instant starts, Instant ends) {
        String when() {
            return SlotEngine.dayLabel(starts, Riyadh.today()) + " من " + time(starts) + " إلى " + time(ends);
        }

        private static String time(Instant t) {
            return SlotEngine.time(t.atZone(Riyadh.ZONE).toLocalTime());
        }
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WaitingCustomers customers;
    private final ListingMatches fits;
    private final WhatsAppSender sender;
    private final PlanLimits plans;
    private final TransactionTemplate tx;

    OpenHouses(JdbcClient jdbc, ListingStore listings, WaitingCustomers customers, ListingMatches fits, WhatsAppSender sender, PlanLimits plans, TransactionTemplate tx) {
        this.tx = tx;
        this.jdbc = jdbc;
        this.listings = listings;
        this.customers = customers;
        this.fits = fits;
        this.sender = sender;
        this.plans = plans;
    }

    Map<String, Object> of(UUID listing) {
        ListingStore.Listing l = listing(listing);
        House h = ahead(listing).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("when", h == null ? null : h.when());
        out.put("canInvite", invitable(l).size());
        out.put("guests", h == null ? List.of() : jdbc.sql("""
                        select g.conversation_id, coalesce(nullif(trim(d.customer_name), ''), nullif(trim(k.profile_name), '')), g.status, g.error
                        from open_house_guests g join conversations c on c.id = g.conversation_id join contacts k on k.id = c.contact_id
                        left join leads d on d.conversation_id = c.id where g.house_id = ?
                        order by case g.status when 'COMING' then 0 when 'INVITED' then 1 when 'DECLINED' then 2 else 3 end, 2""").param(h.id())
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("conversationId", rs.getObject(1, UUID.class));
                    m.put("name", rs.getString(2));
                    m.put("status", rs.getString(3));
                    m.put("error", rs.getString(4));
                    return m;
                }).list());
        return out;
    }

    /** Sets the hours and invites. */
    Map<String, Object> open(UUID listing, Plan p) {
        plans.require(PlanLimits.Feature.OPEN_HOUSES);
        ListingStore.Listing l = listing(listing);
        if (!l.available()) throw ApiException.conflict("not_active", "اليوم المفتوح لعقار معروض وترخيصه ساري");
        if (p.date() == null || p.from() == null || p.to() == null) throw ApiException.badRequest("bad_time", "حدد اليوم والوقت");
        Instant starts = p.date().atTime(p.from()).atZone(Riyadh.ZONE).toInstant(), ends = p.date().atTime(p.to()).atZone(Riyadh.ZONE).toInstant();
        Duration length = Duration.between(starts, ends);
        if (length.toMinutes() < 30 || length.toHours() > 8) throw ApiException.badRequest("bad_time", "المدة من نص ساعة إلى 8 ساعات في نفس اليوم");
        if (starts.isBefore(Instant.now().plus(Duration.ofHours(2))) || starts.isAfter(Instant.now().plus(Duration.ofDays(30)))) {
            throw ApiException.badRequest("bad_time", "يبدأ بعد ساعتين على الأقل وخلال 30 يوم");
        }
        List<ListingMatches.Match> guests = invitable(l);
        if (guests.isEmpty()) throw ApiException.conflict("nobody", "ما فيه عملاء ينتظرون مثل هذا العقار الآن");
        // One at a time: two presses make one.
        UUID id = tx.execute(t -> {
            jdbc.sql("select id from listings where id = ? for update").param(listing).query(UUID.class).single();
            if (ahead(listing).isPresent()) throw ApiException.conflict("has_one", "لهذا العقار يوم مفتوح قادم");
            return jdbc.sql("insert into open_houses (office_id, listing_id, starts_at, ends_at) values (?, ?, ?, ?) returning id")
                    .params(TenantContext.require(), listing, Timestamp.from(starts), Timestamp.from(ends)).query(UUID.class).single();
        });
        House h = new House(id, listing, starts, ends);
        String property = property(l);
        for (ListingMatches.Match g : guests) {
            List<String> params = List.of(name(g.name()), property, h.when());
            String text = WaTemplates.Kind.OPEN_HOUSE.fill(params);
            WhatsAppSender.Sent s = sender.toCustomer(g.conversationId(), new WhatsAppSender.Message(text, WaTemplates.Kind.OPEN_HOUSE, params, text, WaTemplates.Kind.OPEN_HOUSE.buttons));
            jdbc.sql("insert into open_house_guests (house_id, office_id, conversation_id, status, error) values (?, ?, ?, ?, ?)")
                    .params(id, TenantContext.require(), g.conversationId(), s.ok() ? "INVITED" : "FAILED", s.error()).update();
        }
        return of(listing);
    }

    /** Called off: whoever is coming is told. Returns how many of them could not be. */
    int cancel(UUID listing) {
        House h = ahead(listing).orElseThrow(() -> ApiException.notFound("no_house", "ما فيه يوم مفتوح قادم"));
        jdbc.sql("update open_houses set cancelled_at = now() where id = ?").param(h.id()).update();
        String text = "نعتذر منك، انلغى اليوم المفتوح لـ" + property(listing(listing)) + " " + h.when() + ". تبي نحجز لك معاينة بوقت يناسبك؟";
        int missed = 0;
        for (UUID c : coming(h.id())) if (!sender.toCustomer(c, new WhatsAppSender.Message(text, null, List.of(), text)).ok()) missed++;
        return missed;
    }

    private List<ListingMatches.Match> invitable(ListingStore.Listing l) {
        Set<UUID> withPerson = customers.withPerson();
        return fits.of(l, customers.all()).stream().filter(m -> m.mayWrite() && !withPerson.contains(m.conversationId())).limit(MOST).toList();
    }

    private Optional<House> ahead(UUID listing) {
        return jdbc.sql("select id, listing_id, starts_at, ends_at from open_houses where listing_id = ? and cancelled_at is null and ends_at > now() order by starts_at limit 1").param(listing)
                .query((rs, n) -> new House(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant())).optional();
    }

    private List<UUID> coming(UUID house) {
        return jdbc.sql("select conversation_id from open_house_guests where house_id = ? and status = 'COMING'").param(house).query(UUID.class).list();
    }

    @Override
    public void received(Text t) {
        String said = t.body() == null ? "" : t.body().trim();
        boolean coming = WaTemplates.WILL_COME.equals(said);
        if (!coming && !WaTemplates.CANNOT.equals(said)) return;
        jdbc.sql("""
                        update open_house_guests g set status = ?, answer_message_id = ?
                        where g.conversation_id = ? and g.status in ('INVITED', 'COMING', 'DECLINED') and g.house_id = (
                            select h.id from open_houses h join open_house_guests x on x.house_id = h.id and x.conversation_id = g.conversation_id
                            where h.cancelled_at is null and h.ends_at > now() order by x.created_at desc limit 1)""")
                .params(coming ? "COMING" : "DECLINED", t.message(), t.conversation()).update();
    }

    /** What this message answered, if it was an invitation. */
    public Optional<Answer> answered(UUID message) {
        return jdbc.sql("""
                        select g.status = 'COMING', h.id, h.listing_id, h.starts_at, h.ends_at from open_house_guests g join open_houses h on h.id = g.house_id where g.answer_message_id = ?""").param(message)
                .query((rs, n) -> {
                    House h = new House(rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant(), rs.getTimestamp(5).toInstant());
                    return new Answer(rs.getBoolean(1), h.when(), map(listing(h.listing())));
                }).optional();
    }

    /** Some hours before, to whoever said they are coming. */
    int remindDue(Instant now) {
        List<House> soon = jdbc.sql("""
                        update open_houses set reminded_at = now() where reminded_at is null and cancelled_at is null and starts_at > ? and starts_at <= ?
                        returning id, listing_id, starts_at, ends_at""").params(Timestamp.from(now), Timestamp.from(now.plus(now.atZone(Riyadh.ZONE).getHour() >= 18 ? OVERNIGHT : REMIND)))
                .query((rs, n) -> new House(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant())).list();
        int sent = 0;
        for (House h : soon) {
            ListingStore.Listing l = listing(h.listing());
            String text = "تذكير: ننتظرك " + h.when() + " في " + property(l) + (map(l) == null ? "" : ". الموقع: " + map(l));
            for (UUID c : coming(h.id())) if (sender.toCustomer(c, new WhatsAppSender.Message(text, WaTemplates.Kind.REMINDER, List.of("بك", property(l), h.when()), text)).ok()) sent++;
        }
        return sent;
    }

    private ListingStore.Listing listing(UUID id) {
        return listings.find(id).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
    }

    private static String property(ListingStore.Listing l) {
        return l.title() + " في " + l.district();
    }

    private static String map(ListingStore.Listing l) {
        return l.hasLocation() ? "https://maps.google.com/?q=" + l.latitude() + "," + l.longitude() : null;
    }

    private static String name(String full) {
        return full == null || full.isBlank() ? "بك" : full.trim().split("\\s+")[0];
    }
}
