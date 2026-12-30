package sa.waslah.agent.booking;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.MarketerAssistants;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * يوم المسوق: in the morning, each marketer with a viewing today gets the day on their own WhatsApp. Only those the office lets
 * use the assistant, because the button under it asks the assistant for the details.
 */
@Service
public class MarketerDay {

    /** More than this does not read as a message; the rest are in the details. */
    static final int LISTED = 4;

    private record Due(UUID id, String name, String phone, int waiting) {
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final BookingStore bookings;
    private final MarketerAssistants assistants;
    private final WhatsAppSender sender;
    private final Subscription subscription;
    private final PlanLimits plans;

    MarketerDay(Offices offices, JdbcClient jdbc, BookingStore bookings, MarketerAssistants assistants, WhatsAppSender sender, Subscription subscription,
                PlanLimits plans) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.bookings = bookings;
        this.assistants = assistants;
        this.sender = sender;
        this.subscription = subscription;
        this.plans = plans;
    }

    /** Cloud Scheduler: the daily-report job. The later hours are for a server that was down at eight. */
    @Scheduled(cron = "0 10 * * * *", zone = Riyadh.ID)
    public void hourly() {
        int hour = Riyadh.now().getHour();
        if (hour >= 8 && hour < 11) offices.each("Marketers' day", office -> send(Riyadh.today()));
    }

    /** Runs as the office. Returns how many marketers were told. */
    int send(LocalDate today) {
        if (!on() || !subscription.state().serving(Instant.now()) || !plans.has(PlanLimits.Feature.MARKETER_DAY) || !sender.ready(WaTemplates.Kind.MARKETER_DAY)) return 0;
        List<Due> due = jdbc.sql("""
                        select m.id, m.name, m.wa_phone,
                               (select count(distinct h.conversation_id) from handoffs h where h.marketer_id = m.id and h.status = 'OPEN' and h.created_at > now() - interval '14 days')
                        from marketers m where m.active and m.assistant and (m.day_sent_on is null or m.day_sent_on < ?)""").param(Date.valueOf(today))
                .query((rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4))).list();
        if (due.isEmpty()) return 0;
        Instant now = Instant.now();
        List<BookingStore.Booking> viewings = bookings.between(today.atStartOfDay(Riyadh.ZONE).toInstant(), today.plusDays(1).atStartOfDay(Riyadh.ZONE).toInstant())
                .stream().filter(b -> b.status() == BookingStatus.CONFIRMED && b.startsAt().isAfter(now)).toList();
        int sent = 0;
        for (Due d : due) {
            List<BookingStore.Booking> mine = viewings.stream().filter(b -> d.id().equals(b.marketerId())).toList();
            // Two marketers may share a phone; the assistant answers one of them.
            if (mine.isEmpty() || assistants.of(d.phone()).filter(m -> m.id().equals(d.id())).isEmpty()) continue;
            // Marked first: missed once rather than sent twice.
            if (jdbc.sql("update marketers set day_sent_on = ? where id = ? and (day_sent_on is null or day_sent_on < ?)")
                    .params(Date.valueOf(today), d.id(), Date.valueOf(today)).update() == 0) continue;
            if (sender.toPhone(d.phone(), WaTemplates.Kind.MARKETER_DAY, List.of(d.name(), count(mine.size()), list(mine), String.valueOf(d.waiting()))).ok()) sent++;
        }
        return sent;
    }

    static String count(int n) {
        return n == 1 ? "معاينة وحدة" : n == 2 ? "معاينتان" : n <= 10 ? n + " معاينات" : n + " معاينة";
    }

    private static String list(List<BookingStore.Booking> mine) {
        String first = mine.stream().limit(LISTED).map(b -> SlotEngine.time(b.startsAt().atZone(Riyadh.ZONE).toLocalTime()) + " " + b.listingTitle() + " في " + b.listingDistrict()
                + (b.customerName() == null || b.customerName().isBlank() ? "" : " مع " + b.customerName()) + (b.comingAt() == null ? "" : " (أكد)")).collect(Collectors.joining("، "));
        return mine.size() > LISTED ? first + "، وغيرها" : first;
    }

    boolean on() {
        return jdbc.sql("select marketer_day from offices").query(Boolean.class).optional().orElse(false);
    }

    void turn(boolean on) {
        if (on) plans.require(PlanLimits.Feature.MARKETER_DAY);
        jdbc.sql("update offices set marketer_day = ?").param(on).update();
    }
}
