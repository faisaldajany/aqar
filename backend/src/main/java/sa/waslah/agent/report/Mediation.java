package sa.waslah.agent.report;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * عقد الوساطة: the office's contract with the property's owner. Two weeks before it ends the office is told, and may send the owner
 * what it did for the property and ask to go on. Hidaa renews nothing: a new contract is signed as the law wants it.
 */
@Service
public class Mediation {

    static final int BEFORE_DAYS = 14;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ar"));

    enum Answer { RENEW, STOP }

    record Ends(LocalDate endsOn) {
    }

    public record Settled(String reply, String toOffice) {
    }

    private record Contract(String title, String owner, String phone, LocalDate ends, Instant since, Timestamp asked, String answer) {
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final OwnerReports reports;
    private final WhatsAppSender sender;
    private final OfficeAlerts alerts;
    private final PlanLimits plans;

    Mediation(Offices offices, JdbcClient jdbc, OwnerReports reports, WhatsAppSender sender, OfficeAlerts alerts, PlanLimits plans) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.reports = reports;
        this.sender = sender;
        this.alerts = alerts;
        this.plans = plans;
    }

    Map<String, Object> of(UUID listing) {
        Contract c = contract(listing);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("endsOn", c.ends() == null ? null : c.ends().toString());
        out.put("askedAt", c.asked() == null ? null : c.asked().toInstant().toString());
        out.put("answer", c.answer());
        out.put("preview", c.ends() == null || c.phone() == null ? null : WaTemplates.Kind.MEDIATION.fill(params(listing, c)));
        return out;
    }

    /** A new date starts it over. */
    Map<String, Object> set(UUID listing, LocalDate ends) {
        if (ends != null) {
            plans.require(PlanLimits.Feature.MEDIATION);
            if (ends.isAfter(Riyadh.today().plusYears(5))) throw ApiException.badRequest("bad_date", "راجع تاريخ نهاية العقد");
        }
        contract(listing);
        jdbc.sql("update listings set mediation_ends = ?::date, mediation_warned = false, mediation_asked_at = null, mediation_answer = null where id = ? and mediation_ends is distinct from ?::date")
                .params(ends == null ? null : Date.valueOf(ends), listing, ends == null ? null : Date.valueOf(ends)).update();
        return of(listing);
    }

    /** The office asks the owner to go on. */
    Map<String, Object> ask(UUID listing) {
        plans.require(PlanLimits.Feature.MEDIATION);
        Contract c = contract(listing);
        if (c.phone() == null) throw ApiException.badRequest("no_owner", "أضف جوال المالك أولا");
        if (c.ends() == null) throw ApiException.badRequest("no_date", "اكتب نهاية العقد أولا");
        // Claimed first: two presses send one.
        if (jdbc.sql("update listings set mediation_asked_at = now(), mediation_answer = null where id = ? and (mediation_asked_at is null or mediation_asked_at < now() - interval '3 days')").param(listing).update() == 0) {
            throw ApiException.conflict("asked", "وصلت المالك من قبل، وننتظر رده");
        }
        WhatsAppSender.Sent s = sender.toPhone(c.phone(), WaTemplates.Kind.MEDIATION, params(listing, c));
        if (!s.ok()) {
            jdbc.sql("update listings set mediation_asked_at = ? where id = ?").params(c.asked(), listing).update();
            throw ApiException.conflict("not_sent", s.error());
        }
        return of(listing);
    }

    private List<String> params(UUID listing, Contract c) {
        OwnerReports.Counts n = reports.counts(List.of(listing), (int) Math.max(1, Duration.between(c.since(), Instant.now()).toDays() + 1));
        return List.of(c.owner(), c.title(), DAY.format(c.ends()), did(n));
    }

    /** What really happened, and only the parts that did. */
    static String did(OwnerReports.Counts n) {
        List<String> parts = new ArrayList<>();
        if (n.customers() > 0) parts.add("عرضناه على " + n.customers() + (n.customers() <= 10 && n.customers() > 2 ? " عملاء" : " عميل"));
        if (n.cards() > 0) parts.add("وصلت صوره وموقعه " + n.cards());
        if (n.viewings() > 0) parts.add("المعاينات " + n.viewings());
        return parts.isEmpty() ? "سوقنا عقارك مع عقارات المكتب" : String.join("، ", parts);
    }

    private Contract contract(UUID listing) {
        return jdbc.sql("""
                        select title || ' في ' || district, coalesce(nullif(trim(owner_name), ''), 'مالكنا العزيز'), owner_phone, mediation_ends, created_at, mediation_asked_at, mediation_answer
                        from listings where id = ?""").param(listing)
                .query((rs, n) -> new Contract(rs.getString(1), rs.getString(2), rs.getString(3), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate(),
                        rs.getTimestamp(5).toInstant(), rs.getTimestamp(6), rs.getString(7))).optional().orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
    }

    /** Cloud Scheduler: the daily-report job. */
    @Scheduled(cron = "0 35 * * * *", zone = Riyadh.ID)
    public void hourly() {
        int hour = Riyadh.now().getHour();
        if (hour >= 9 && hour < 20) offices.each("Brokerage contracts", office -> warn(Riyadh.today()));
    }

    int warn(LocalDate today) {
        if (!plans.has(PlanLimits.Feature.MEDIATION)) return 0;
        record Near(UUID id, String title, LocalDate ends) {
        }
        List<Near> near = jdbc.sql("""
                        update listings set mediation_warned = true where status = 'ACTIVE' and not mediation_warned and mediation_ends between ? and ?
                        returning id, title, mediation_ends""").params(Date.valueOf(today), Date.valueOf(today.plusDays(BEFORE_DAYS)))
                .query((rs, n) -> new Near(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate())).list();
        for (Near x : near) {
            alerts.raise(TenantContext.require(), "MEDIATION_ENDING", x.id(), "عقد الوساطة على «" + x.title() + "» ينتهي " + DAY.format(x.ends()) + ". أرسل للمالك وش سويت لعقاره واطلب التجديد",
                    "mediation-" + x.id() + "-" + x.ends());
        }
        return near.size();
    }

    /** An owner's answer; empty when they were not asked lately. The office gets everything they say. */
    public Optional<Settled> settle(String phone, String body) {
        record Asked(UUID id, String title) {
        }
        String said = body == null ? "" : body.trim();
        Answer a = WaTemplates.RENEW_CONTRACT.equals(said) ? Answer.RENEW : WaTemplates.STOP_CONTRACT.equals(said) ? Answer.STOP : null;
        List<Asked> asked = jdbc.sql("""
                        select id, title from listings where owner_phone = ? and mediation_answer is null
                          and mediation_asked_at > now() - make_interval(days => ?) order by mediation_asked_at desc""").params(phone, a == null ? 3 : 14)
                .query((rs, n) -> new Asked(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (asked.isEmpty()) return Optional.empty();
        Asked x = asked.get(0);
        // Asked about two at once, a button does not say which: the office asks.
        if (a != null && asked.size() == 1) jdbc.sql("update listings set mediation_answer = ? where id = ?").params(a.name(), x.id()).update();
        String office = "مالك «" + x.title() + "» رد على تجديد عقد الوساطة" + (said.isEmpty() ? "" : ": " + (said.length() > 200 ? said.substring(0, 200) : said));
        alerts.raise(TenantContext.require(), "MEDIATION_REPLY", x.id(), office, "mediation-reply-" + x.id() + "-" + Instant.now().toEpochMilli());
        return Optional.of(new Settled(a == Answer.RENEW ? "الله يعطيك العافية، والمكتب يجهز لك العقد الجديد ويتواصل معك" : "وصلنا ردك، والمكتب يتواصل معك", office));
    }
}
