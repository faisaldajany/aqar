package sa.waslah.agent.report;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * Feature 8 (تقرير يومي للمدير): at the office's chosen hour, a short summary of the day goes to the owner's
 * WhatsApp from the office's own number (approved template, since the owner has no open 24-hour window),
 * and is kept in the portal.
 */
@Component
public class DailyReport {

    public record Report(LocalDate date, String text, List<String> templateParams, Map<String, Integer> numbers) {
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final PlanLimits plans;
    private final WhatsAppSender sender;

    public DailyReport(Offices offices, JdbcClient jdbc, PlanLimits plans, WhatsAppSender sender) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.plans = plans;
        this.sender = sender;
    }

    @Scheduled(cron = "0 0 * * * *", zone = Riyadh.ID)
    public void hourly() {
        ZonedDateTime now = Riyadh.now();
        offices.each("Daily report", office -> {
            if (due(now.getHour(), now.toLocalDate())) send(office, now.toLocalDate());
        });
    }

    /** At its hour, or up to two hours later when that run did not happen. Must run under the office's tenant. */
    public boolean due(int hour, LocalDate date) {
        Boolean wanted = jdbc.sql("select report_enabled and report_hour between ? and ? and suspended_at is null from offices").params(hour - 2, hour)
                .query(Boolean.class).single();
        if (!Boolean.TRUE.equals(wanted)) return false;
        return !jdbc.sql("select exists(select 1 from daily_reports where report_date = ?)")
                .param(Date.valueOf(date)).query(Boolean.class).single();
    }

    /** Builds, stores and (if possible) sends the report for {@code date}. Must run under the office's tenant. */
    public Report send(UUID office, LocalDate date) {
        Report r = build(date);
        String phone = jdbc.sql("select owner_phone from offices").query(String.class).optional().orElse(null);
        String error = phone == null ? "no owner phone" : problem(sender.toPhone(phone, WaTemplates.Kind.REPORT, r.templateParams()));
        String sentTo = error == null ? phone : null;
        jdbc.sql("""
                insert into daily_reports (office_id, report_date, body, sent_to, sent_at, error)
                values (?, ?, ?, ?, case when cast(? as text) is null then null else now() end, ?)
                on conflict (office_id, report_date) do update
                set body = excluded.body, sent_to = excluded.sent_to, sent_at = excluded.sent_at, error = excluded.error""")
                .params(office, Date.valueOf(date), r.text(), sentTo, sentTo, error).update();
        return r;
    }

    /** Kept with the report for us to read; the office sees only whether it was sent. */
    private static String problem(WhatsAppSender.Sent s) {
        return s.ok() ? null : switch (s.problem()) {
            case NO_NUMBER -> "whatsapp not connected";
            case NO_TEMPLATE -> "no approved report template";
            case REFUSED -> s.error();
        };
    }

    /** Must run under the office's tenant. */
    public Report build(LocalDate date) {
        Timestamp from = Timestamp.from(date.atStartOfDay(Riyadh.ZONE).toInstant());
        Timestamp to = Timestamp.from(date.plusDays(1).atStartOfDay(Riyadh.ZONE).toInstant());
        Timestamp to2 = Timestamp.from(date.plusDays(2).atStartOfDay(Riyadh.ZONE).toInstant());
        int inquiries = count("select count(*) from conversations c" + ConversationStore.CUSTOMERS + "where c.created_at >= ? and c.created_at < ?", from, to);
        int qualified = count("select count(*) from leads x join conversations c on c.id = x.conversation_id" + ConversationStore.CUSTOMERS + "where x.updated_at >= ? and x.updated_at < ? and x.budget_max is not null and x.payment is not null", from, to);
        int booked = count("select count(*) from bookings x join conversations c on c.id = x.conversation_id" + ConversationStore.CUSTOMERS + "where x.created_at >= ? and x.created_at < ?", from, to);
        int tomorrow = count("select count(*) from bookings x join conversations c on c.id = x.conversation_id" + ConversationStore.CUSTOMERS + "where x.status in ('CONFIRMED', 'PENDING_APPROVAL') and x.starts_at >= ? and x.starts_at < ?", to, to2);
        int handoffs = count("select count(*) from handoffs x join conversations c on c.id = x.conversation_id" + ConversationStore.CUSTOMERS + "where x.created_at >= ? and x.created_at < ?", from, to);
        int afterHours = count("select count(*) from messages x join conversations c on c.id = x.conversation_id" + ConversationStore.CUSTOMERS + "where x.direction = 'IN' and x.created_at >= ? and x.created_at < ? " + """
                 and (extract(hour from x.created_at at time zone 'Asia/Riyadh') >= 22 or extract(hour from x.created_at at time zone 'Asia/Riyadh') < 8)
                 and exists (select 1 from messages r where r.conversation_id = x.conversation_id and r.sender = 'AGENT'
                             and r.created_at > x.created_at and r.created_at < x.created_at + interval '10 minutes')""", from, to);
        int pending = jdbc.sql("select count(*) from bookings where status = 'PENDING_APPROVAL' and starts_at > now()")
                .query(Integer.class).single();
        PlanLimits.Usage u = plans.usageThisMonth();
        String office = jdbc.sql("select name from offices").query(String.class).single();
        String day = date.toString();

        StringBuilder t = new StringBuilder();
        t.append("تقرير ").append(office).append(" — ").append(day).append('\n');
        t.append("• استفسارات جديدة: ").append(inquiries).append('\n');
        t.append("• عملاء اكتمل طلبهم (ميزانية وطريقة دفع): ").append(qualified).append('\n');
        t.append("• مواعيد حُجزت اليوم: ").append(booked).append(" — مواعيد الغد: ").append(tomorrow).append('\n');
        t.append("• حُوّلوا لمسوّق: ").append(handoffs).append('\n');
        t.append("• رسائل بعد الدوام ردّ عليها الوكيل: ").append(afterHours).append('\n');
        if (pending > 0) t.append("• زيارات ذاتية بانتظار موافقتك: ").append(pending).append('\n');
        t.append("• المحادثات هذا الشهر: ").append(u.conversations()).append(" من ").append(u.included());
        return new Report(date, t.toString(),
                List.of(office, day, String.valueOf(inquiries), String.valueOf(qualified), String.valueOf(booked),
                        String.valueOf(tomorrow), String.valueOf(handoffs), String.valueOf(afterHours)),
                Map.of("inquiries", inquiries, "qualified", qualified, "booked", booked, "tomorrow", tomorrow,
                        "handoffs", handoffs, "afterHours", afterHours, "pendingApprovals", pending));
    }

    private int count(String sql, Timestamp a, Timestamp b) {
        return jdbc.sql(sql).params(a, b).query(Integer.class).single();
    }
}
