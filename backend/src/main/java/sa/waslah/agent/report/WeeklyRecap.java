package sa.waslah.agent.report;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.BillingProperties;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Email;
import sa.waslah.agent.common.Mailer;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.tenant.TenantContext;

/**
 * What Hidaa did for the office in a week: on the dashboard, and by email on Sunday morning. Only counts of things that
 * happened; a week when nothing did sends nothing. The office can turn the email off.
 */
@RestController
public class WeeklyRecap {

    private static final Logger log = LoggerFactory.getLogger(WeeklyRecap.class);
    static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");

    public record Switch(boolean enabled) {
    }

    /**
     * @param answered       customers the agent replied to
     * @param afterHours     of them, customers who wrote between 10 at night and 8 in the morning
     * @param cameBack       customers who wrote within 3 days of a new-listing, price or check-in message
     */
    public record Recap(int days, int answered, int afterHours, int viewings, int voiceNotes, int reachedOut, int cameBack,
                        int missedCalls, int offers) {
        boolean empty() {
            return answered + viewings + reachedOut + missedCalls + offers == 0;
        }
    }

    private final JdbcClient jdbc;
    private final Mailer mailer;
    private final BillingProperties billing;
    private final Subscription subscription;

    public WeeklyRecap(JdbcClient jdbc, Mailer mailer, BillingProperties billing, Subscription subscription) {
        this.jdbc = jdbc;
        this.mailer = mailer;
        this.billing = billing;
        this.subscription = subscription;
    }

    /** Runs as the office. */
    Recap build(int days) {
        Timestamp since = Timestamp.from(Instant.now().minusSeconds(days * 86400L));
        String real = " join conversations c on c.id = x.conversation_id join contacts k on k.id = c.contact_id and k.wa_id <> :sandbox ";
        return new Recap(days,
                count("select count(distinct x.conversation_id) from messages x" + real + "where x.sender = 'AGENT' and x.created_at >= :since", since),
                count("select count(distinct x.conversation_id) from messages x" + real + """
                        where x.direction = 'IN' and x.created_at >= :since
                          and (extract(hour from x.created_at at time zone 'Asia/Riyadh') >= 22 or extract(hour from x.created_at at time zone 'Asia/Riyadh') < 8)
                          and exists (select 1 from messages r where r.conversation_id = x.conversation_id and r.sender = 'AGENT'
                                      and r.created_at > x.created_at and r.created_at < x.created_at + interval '10 minutes')""", since),
                count("select count(*) from bookings x" + real + "where x.created_at >= :since and x.status not in ('REJECTED', 'CANCELLED')", since),
                count("select count(*) from messages x" + real + "where x.type = 'audio' and x.direction = 'IN' and x.body is not null and x.created_at >= :since", since),
                count("select (select count(*) from listing_alerts x" + real + "where x.status = 'SENT' and x.created_at >= :since)"
                        + " + (select count(*) from conversations where checked_in_at >= :since)", since),
                count("""
                        with told as (select conversation_id, created_at as at from listing_alerts where status = 'SENT' and created_at >= :since
                                      union all select id, checked_in_at from conversations where checked_in_at >= :since)
                        select count(distinct t.conversation_id) from told t where :sandbox <> '' and exists (
                            select 1 from messages m where m.conversation_id = t.conversation_id and m.direction = 'IN'
                              and m.created_at > t.at and m.created_at < t.at + interval '3 days')""", since),
                count("select count(*) from missed_calls where :sandbox <> '' and sent and created_at >= :since", since),
                count("select count(*) from property_offers where :sandbox <> '' and created_at >= :since", since));
    }

    private int count(String sql, Timestamp since) {
        return jdbc.sql(sql).param("sandbox", ConversationStore.SANDBOX).param("since", since).query(Integer.class).single();
    }

    /** Cloud Scheduler: the daily-report job. */
    @Scheduled(cron = "0 25 * * * *", zone = "Asia/Riyadh")
    public void hourly() {
        ZonedDateTime now = ZonedDateTime.now(RIYADH);
        if (now.getDayOfWeek() != DayOfWeek.SUNDAY || now.getHour() < 9 || now.getHour() >= 13 || !mailer.configured()) return;
        for (UUID office : jdbc.sql("select distinct office_id from users").query(UUID.class).list()) {
            try {
                TenantContext.run(office, () -> email(now.toLocalDate()));
            } catch (RuntimeException e) {
                log.warn("Weekly recap failed for office {}: {}", office, e.getMessage());
            }
        }
    }

    /** Runs as the office. Returns whether it was this run that sent the week's email. */
    boolean email(LocalDate sunday) {
        boolean wanted = jdbc.sql("select recap_enabled and suspended_at is null from offices").query(Boolean.class).optional().orElse(false);
        if (!wanted || !subscription.state().serving(Instant.now())) return false;
        Recap r = build(7);
        if (r.empty()) return false;
        UUID office = TenantContext.require();
        if (jdbc.sql("insert into weekly_recaps (office_id, week) values (?, ?) on conflict do nothing").params(office, Date.valueOf(sunday)).update() == 0) return false;
        String base = billing.portalBaseUrl() == null ? "" : billing.portalBaseUrl().trim().replaceAll("/$", "");
        List<Email.Line> lines = lines(r);
        String first = r.answered() > 0 ? "رد حداء على " + people(r.answered()) : "أسبوعك مع حداء";
        jdbc.sql("select email, full_name from users where office_id = ? and role = 'OWNER' and disabled_at is null and email_confirmed_at is not null")
                .param(office).query((rs, n) -> new String[] {rs.getString(1), rs.getString(2)}).list()
                .forEach(u -> mailer.send(u[0], first + " هذا الأسبوع", new Email("ملخص آخر 7 أيام", Email.greet(u[1]),
                        List.of("هذا اللي سواه حداء لمكتبك في آخر 7 أيام"), null, new Email.Button("افتح لوحتك", base + "/dashboard"),
                        "توصلك هذه الرسالة كل أحد. تقدر توقفها من الإعدادات", lines)));
        return true;
    }

    static List<Email.Line> lines(Recap r) {
        List<Email.Line> out = new ArrayList<>();
        add(out, "عملاء رد عليهم", r.answered());
        add(out, "منهم راسلوك بين 10 الليل و8 الصباح", r.afterHours());
        add(out, "معاينات حجزها", r.viewings());
        add(out, "رسائل صوتية كتبها ورد عليها", r.voiceNotes());
        add(out, "رسائل لعملاء سابقين", r.reachedOut());
        add(out, "منهم رجعوا لك", r.cameBack());
        add(out, "مكالمات فائتة رد عليها", r.missedCalls());
        add(out, "ملاك عرضوا عقارهم", r.offers());
        return out;
    }

    private static void add(List<Email.Line> out, String label, int n) {
        if (n > 0) out.add(new Email.Line(label, String.valueOf(n)));
    }

    private static String people(int n) {
        return n == 1 ? "عميل واحد" : n == 2 ? "عميلين" : n <= 10 ? n + " عملاء" : n + " عميل";
    }

    @GetMapping("/api/recap")
    Map<String, Object> recap(@RequestParam(defaultValue = "7") int days) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("recap", build(days == 14 ? 14 : 7));
        out.put("enabled", jdbc.sql("select recap_enabled from offices").query(Boolean.class).single());
        return out;
    }

    @PutMapping("/api/recap")
    Map<String, Object> set(@RequestBody Switch s) {
        jdbc.sql("update offices set recap_enabled = ?").param(s.enabled()).update();
        return recap(7);
    }
}
