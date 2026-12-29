package sa.waslah.agent.report;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/**
 * A short weekly WhatsApp message to a property's owner: how many customers saw it, how many got its photos, how many
 * viewings were booked. One message per owner covering all their active properties, Sunday from 10 in the morning, and
 * none in a week when nothing happened. It never says who the customers are. Everything but {@link #hourly} runs as the office.
 */
@Component
public class OwnerReports {

    private static final Logger log = LoggerFactory.getLogger(OwnerReports.class);
    static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    /** How long after a report a message from that phone counts as an answer to it. */
    static final Duration ANSWER = Duration.ofHours(72);

    public record Report(String name, String label, int customers, int cards, int viewings) {
        List<String> params() {
            return List.of(name, label, String.valueOf(customers), String.valueOf(cards), String.valueOf(viewings));
        }

        boolean empty() {
            return customers + cards + viewings == 0;
        }

        /** The message as the owner reads it. */
        public String text() {
            String t = WaTemplates.Kind.OWNER_REPORT.body;
            List<String> p = params();
            for (int i = 0; i < p.size(); i++) t = t.replace("{{" + (i + 1) + "}}", p.get(i));
            return t;
        }
    }

    record Owned(UUID id, String title, String ownerName) {
    }

    private final JdbcClient jdbc;
    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;
    private final WaTemplates templates;
    private final Subscription subscription;
    private final sa.waslah.agent.billing.PlanLimits plans;

    public OwnerReports(JdbcClient jdbc, WaAccounts accounts, WhatsAppClient whatsapp, WaTemplates templates, Subscription subscription,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.whatsapp = whatsapp;
        this.templates = templates;
        this.subscription = subscription;
    }

    /** Cloud Scheduler: the daily-report job. */
    @Scheduled(cron = "0 5 * * * *", zone = "Asia/Riyadh")
    public void hourly() {
        ZonedDateTime now = ZonedDateTime.now(RIYADH);
        if (now.getDayOfWeek() != DayOfWeek.SUNDAY || now.getHour() < 10 || now.getHour() >= 20) return;
        // The offices table shows nothing outside an office, so the list comes from users.
        for (UUID office : jdbc.sql("select distinct office_id from users").query(UUID.class).list()) {
            try {
                TenantContext.run(office, () -> weekly(now.toLocalDate()));
            } catch (RuntimeException e) {
                log.warn("Owner reports failed for office {}: {}", office, e.getMessage());
            }
        }
    }

    /** Sends this week's reports not sent yet. Returns how many went out. */
    int weekly(LocalDate day) {
        List<String> phones = jdbc.sql("""
                        select distinct owner_phone from listings
                        where owner_weekly and owner_phone is not null and status = 'ACTIVE' order by 1""").query(String.class).list();
        if (phones.isEmpty() || !subscription.state().serving(Instant.now()) || !plans.has(sa.waslah.agent.billing.PlanLimits.Feature.OWNER_REPORTS)) return 0;
        int sent = 0;
        for (String phone : phones) {
            Report r = build(phone);
            if (r.empty()) continue;
            if (deliver(phone, r, week(day), false) == null) sent++;
        }
        return sent;
    }

    /** The office sends it now, at most once a day per owner. Returns why it did not go out, or null. */
    public String sendNow(UUID listing) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.OWNER_REPORTS);
        String phone = jdbc.sql("select owner_phone from listings where id = ?").param(listing).query(String.class).optional().orElse(null);
        if (phone == null) throw ApiException.badRequest("no_owner", "أضف جوال المالك أولا");
        boolean today = jdbc.sql("""
                        select exists(select 1 from owner_reports where owner_phone = ? and status = 'SENT'
                                      and created_at > now() - interval '20 hours')""").param(phone).query(Boolean.class).single();
        if (today) throw ApiException.conflict("sent_today", "وصل المالك تقرير اليوم. أرسل التالي غدا");
        return deliver(phone, build(phone), week(LocalDate.now(RIYADH)), true);
    }

    static LocalDate week(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }

    /** Claims the owner's week first, so two runs at once send one message; a failed one may be tried again. */
    private String deliver(String phone, Report r, LocalDate week, boolean again) {
        Optional<UUID> claim = jdbc.sql("""
                        insert into owner_reports (office_id, owner_phone, week, status, body) values (?, ?, ?, 'SENDING', ?)
                        on conflict (office_id, owner_phone, week) do update
                            set status = 'SENDING', body = excluded.body, error = null, created_at = now()
                            where owner_reports.status = 'FAILED' or (?::boolean and owner_reports.status = 'SENT')
                        returning id""")
                .params(TenantContext.require(), phone, Date.valueOf(week), r.text(), again).query(UUID.class).optional();
        if (claim.isEmpty()) return "أرسل هذا الأسبوع";
        String error = null;
        try {
            WaAccounts.Account a = accounts.main().orElse(null);
            Optional<WaTemplates.Resolved> t = a == null ? Optional.empty() : templates.resolve(a.id(), WaTemplates.Kind.OWNER_REPORT);
            if (a == null) error = "اربط رقم واتساب أولا";
            else if (t.isEmpty()) error = "قالب «تقرير المالك» لم تعتمده Meta بعد";
            else whatsapp.sendTemplate(accounts.credentials(a), phone, t.get().name(), t.get().language(), r.params());
        } catch (RuntimeException e) {
            log.warn("Owner report not sent for office {}: {}", TenantContext.require(), e.getMessage());
            error = "رفض واتساب الإرسال";
        }
        jdbc.sql("update owner_reports set status = ?, error = ? where id = ?")
                .params(error == null ? "SENT" : "FAILED", error, claim.get()).update();
        return error;
    }

    /** The last 7 days over all this owner's active properties. */
    Report build(String phone) {
        List<Owned> owned = jdbc.sql("""
                        select id, title, owner_name from listings where owner_phone = ? and status = 'ACTIVE' order by created_at""")
                .param(phone).query((rs, n) -> new Owned(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
        Counts n = counts(owned.stream().map(Owned::id).toList(), 7);
        String name = owned.stream().map(Owned::ownerName).filter(x -> x != null && !x.isBlank()).findFirst().orElse("مالكنا العزيز");
        String label = owned.isEmpty() ? "" : owned.size() == 1 ? "«" + oneLine(owned.get(0).title()) + "»"
                : "«" + oneLine(owned.get(0).title()) + "» و" + (owned.size() == 2 ? "عقار آخر" : (owned.size() - 1) + " عقارات أخرى");
        return new Report(oneLine(name), label, n.customers(), n.cards(), n.viewings());
    }

    /** Customers the agent showed these listings to, customers who got their photos or location, and viewings booked. */
    public record Counts(int customers, int cards, int viewings) {
    }

    public Counts counts(List<UUID> listings, int days) {
        String ids = "{" + String.join(",", listings.stream().map(UUID::toString).toList()) + "}";
        Timestamp since = Timestamp.from(Instant.now().minus(Duration.ofDays(days)));
        String real = " join conversations c on c.id = r.conversation_id join contacts k on k.id = c.contact_id and k.wa_id <> ? ";
        int customers = jdbc.sql("""
                        select count(distinct r.conversation_id) from agent_runs r""" + real + """
                        , jsonb_array_elements(r.tool_calls) t,
                             jsonb_array_elements(coalesce(t.value->'result'->'listings', '[]')) x
                        where t.value->>'name' = 'search_listings' and r.created_at >= ? and x.value->>'id' = any(?::text[])""")
                .params(ConversationStore.SANDBOX, since, ids).query(Integer.class).single();
        int cards = jdbc.sql("""
                        select count(distinct r.conversation_id) from agent_runs r""" + real + """
                        , jsonb_array_elements(r.tool_calls) t
                        where t.value->>'name' = 'send_listing_card' and r.created_at >= ?
                          and t.value->'args'->>'listing_id' = any(?::text[])
                          and (coalesce((t.value->'result'->>'photos_sent')::int, 0) > 0 or t.value->'result'->>'sent_location' = 'true')""")
                .params(ConversationStore.SANDBOX, since, ids).query(Integer.class).single();
        int viewings = jdbc.sql("""
                        select count(*) from bookings r""" + real + """
                        where r.listing_id = any(?::uuid[]) and r.created_at >= ? and r.status not in ('REJECTED', 'CANCELLED')""")
                .params(ConversationStore.SANDBOX, ids, since).query(Integer.class).single();
        return new Counts(customers, cards, viewings);
    }

    /** Meta refuses a parameter with a line break. */
    private static String oneLine(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    /** The property, if this phone belongs to an owner who got a report lately. */
    public Optional<String> answeredBy(String waId) {
        return jdbc.sql("""
                        select l.title from owner_reports r join listings l on l.owner_phone = r.owner_phone
                        where r.owner_phone = ? and r.status = 'SENT' and r.created_at > ? order by l.created_at limit 1""")
                .params(waId, Timestamp.from(Instant.now().minus(ANSWER))).query(String.class).optional();
    }

    // ---- The owner's box on a listing ----

    public Map<String, Object> owner(UUID listing) {
        record Row(String name, String phone, boolean weekly, String status) {
        }
        Row o = jdbc.sql("select owner_name, owner_phone, owner_weekly, status from listings where id = ?").param(listing)
                .query((rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4))).optional()
                .orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", o.name());
        out.put("phone", o.phone());
        out.put("weekly", o.weekly());
        out.put("preview", null);
        out.put("last", null);
        if (o.phone() != null) {
            if ("ACTIVE".equals(o.status())) {
                Report r = build(o.phone());
                out.put("preview", Map.of("text", r.text(), "empty", r.empty()));
            }
            jdbc.sql("select status, error, created_at from owner_reports where owner_phone = ? order by created_at desc limit 1")
                    .param(o.phone()).query((rs, n) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("status", rs.getString(1));
                        m.put("error", rs.getString(2));
                        m.put("at", rs.getTimestamp(3).toInstant().toString());
                        return m;
                    }).optional().ifPresent(m -> out.put("last", m));
        }
        return out;
    }

    public Map<String, Object> setOwner(UUID listing, String name, String phone, boolean weekly) {
        String n = name == null || name.isBlank() ? null : name.trim();
        String p = phone == null || phone.isBlank() ? null : phone.trim();
        if (n != null && n.length() > 80) throw ApiException.badRequest("bad_name", "اسم المالك حتى 80 حرفا");
        if (p != null && !p.matches("9665\\d{8}")) throw ApiException.badRequest("bad_phone", "جوال المالك يبدأ بـ05 ويتكون من 10 أرقام");
        if (weekly) plans.require(sa.waslah.agent.billing.PlanLimits.Feature.OWNER_REPORTS);
        if (weekly && p == null) throw ApiException.badRequest("no_owner", "أضف جوال المالك أولا");
        int done = jdbc.sql("update listings set owner_name = ?, owner_phone = ?, owner_weekly = ? where id = ?")
                .params(n, p, weekly, listing).update();
        if (done == 0) throw ApiException.notFound("no_listing", "العقار غير موجود");
        return owner(listing);
    }
}
