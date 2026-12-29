package sa.waslah.agent.rental;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/**
 * Rent contracts: some days before one ends (60 unless the office chose otherwise) the tenant, and the owner if the office
 * gave a number, get one WhatsApp message asking whether to renew. Their answer goes to the office, not to the agent.
 */
@RestController
public class Rentals {

    private static final Logger log = LoggerFactory.getLogger(Rentals.class);
    static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ar"));

    public record Input(String title, String tenantName, String tenantPhone, String ownerName, String ownerPhone,
                        LocalDate endsOn, BigDecimal annualRent, Integer remindDays) {
    }

    public record Renew(LocalDate endsOn) {
    }

    record Due(UUID id, String title, String name, String phone, LocalDate endsOn) {
    }

    private final JdbcClient jdbc;
    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;
    private final WaTemplates templates;
    private final Subscription subscription;
    private final OfficeAlerts alerts;
    private final sa.waslah.agent.billing.PlanLimits plans;

    public Rentals(JdbcClient jdbc, WaAccounts accounts, WhatsAppClient whatsapp, WaTemplates templates, Subscription subscription, OfficeAlerts alerts,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.whatsapp = whatsapp;
        this.templates = templates;
        this.subscription = subscription;
        this.alerts = alerts;
    }

    /** Cloud Scheduler: the daily-report job. */
    @Scheduled(cron = "0 15 * * * *", zone = "Asia/Riyadh")
    public void hourly() {
        int hour = ZonedDateTime.now(RIYADH).getHour();
        if (hour < 10 || hour >= 20) return;
        for (UUID office : jdbc.sql("select distinct office_id from users").query(UUID.class).list()) {
            try {
                TenantContext.run(office, () -> remind(LocalDate.now(RIYADH)));
            } catch (RuntimeException e) {
                log.warn("Rent reminders failed for office {}: {}", office, e.getMessage());
            }
        }
    }

    /** Runs as the office. Returns how many messages went out. */
    int remind(LocalDate today) {
        List<Due> tenants = due("tenant", today), owners = due("owner", today);
        if (tenants.isEmpty() && owners.isEmpty() || !subscription.state().serving(Instant.now()) || !plans.has(sa.waslah.agent.billing.PlanLimits.Feature.RENTALS)) return 0;
        WaAccounts.Account a = accounts.main().orElse(null);
        WaTemplates.Resolved t = a == null ? null : templates.resolve(a.id(), WaTemplates.Kind.RENEWAL).orElse(null);
        if (t == null) return 0; // the page says why; tried again next hour
        int sent = 0;
        for (Due d : tenants) sent += send(a, t, d, "tenant");
        for (Due d : owners) sent += send(a, t, d, "owner");
        return sent;
    }

    /** @param who tenant or owner: which columns to read, never input */
    private List<Due> due(String who, LocalDate today) {
        return jdbc.sql("select id, title, coalesce(" + who + "_name, 'مالكنا العزيز'), " + who + "_phone, ends_on from rentals"
                        + " where ended_at is null and " + who + "_reminded_at is null and " + who + "_phone is not null"
                        + " and ends_on >= ? and ends_on - remind_days <= ? order by ends_on limit 50")
                .params(Date.valueOf(today), Date.valueOf(today))
                .query((rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate())).list();
    }

    private int send(WaAccounts.Account a, WaTemplates.Resolved t, Due d, String who) {
        // Marked first: if the server stops in between, one reminder is missed rather than sent twice.
        int mine = jdbc.sql("update rentals set " + who + "_reminded_at = now(), last_error = null where id = ? and " + who + "_reminded_at is null")
                .param(d.id()).update();
        if (mine == 0) return 0;
        try {
            whatsapp.sendTemplate(accounts.credentials(a), d.phone(), t.name(), t.language(),
                    List.of(oneLine(d.name()), oneLine(d.title()), DAY.format(d.endsOn())));
            if ("tenant".equals(who)) {
                alerts.raise(TenantContext.require(), "RENEWAL_SENT", d.id(), "ذكرنا " + d.name() + " بتجديد عقد «" + d.title() + "» قبل انتهائه في "
                        + DAY.format(d.endsOn()), "renewal-" + d.id() + "-" + d.endsOn());
            }
            return 1;
        } catch (RuntimeException e) {
            log.warn("Rent reminder not sent: {}", e.getMessage());
            jdbc.sql("update rentals set last_error = ? where id = ?")
                    .params("ما وصل التذكير " + ("tenant".equals(who) ? "للمستأجر" : "للمالك") + ". تأكد من رقمه", d.id()).update();
            return 0;
        }
    }

    private static String oneLine(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    /** Who this is, if they were reminded in the last 7 days: «المستأجر سعد رد على تذكير تجديد عقد …». */
    public Optional<String> answeredBy(String waId) {
        return jdbc.sql("""
                        select case when tenant_phone = :p then 'المستأجر ' || tenant_name else 'المالك ' || coalesce(owner_name, '') end
                               || ' رد على تذكير تجديد عقد «' || title || '»'
                        from rentals
                        where ended_at is null and ((tenant_phone = :p and tenant_reminded_at > now() - interval '7 days')
                                                 or (owner_phone = :p and owner_reminded_at > now() - interval '7 days'))
                        order by greatest(tenant_reminded_at, owner_reminded_at) desc limit 1""")
                .param("p", waId).query(String.class).optional();
    }

    // ---- The office's page ----

    @GetMapping("/api/rentals")
    Map<String, Object> list() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("templateStatus", templates.statuses().stream().filter(r -> "RENEWAL".equals(r.get("kind"))).map(r -> r.get("status")).findFirst().orElse(null));
        out.put("rentals", jdbc.sql("""
                        select id, title, tenant_name, tenant_phone, owner_name, owner_phone, ends_on, annual_rent, remind_days,
                               tenant_reminded_at, owner_reminded_at, last_error, ended_at is not null
                        from rentals where ended_at is null or ended_at > now() - interval '30 days'
                        order by (ended_at is not null), ends_on limit 1000""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("title", rs.getString(2));
                    m.put("tenantName", rs.getString(3));
                    m.put("tenantPhone", rs.getString(4));
                    m.put("ownerName", rs.getString(5));
                    m.put("ownerPhone", rs.getString(6));
                    m.put("endsOn", rs.getDate(7).toLocalDate().toString());
                    m.put("annualRent", rs.getBigDecimal(8));
                    m.put("remindDays", rs.getInt(9));
                    m.put("tenantRemindedAt", rs.getTimestamp(10) == null ? null : rs.getTimestamp(10).toInstant().toString());
                    m.put("ownerRemindedAt", rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toInstant().toString());
                    m.put("lastError", rs.getString(12));
                    m.put("ended", rs.getBoolean(13));
                    return m;
                }).list());
        return out;
    }

    @PostMapping("/api/rentals")
    Map<String, Object> add(@RequestBody Input i) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.RENTALS);
        check(i);
        jdbc.sql("""
                        insert into rentals (office_id, title, tenant_name, tenant_phone, owner_name, owner_phone, ends_on, annual_rent, remind_days)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(TenantContext.require(), i.title().trim(), i.tenantName().trim(), i.tenantPhone(), blank(i.ownerName()), blank(i.ownerPhone()),
                        Date.valueOf(i.endsOn()), i.annualRent(), days(i)).update();
        return list();
    }

    /** A changed phone or end date starts its reminder over. */
    @PutMapping("/api/rentals/{id}")
    Map<String, Object> update(@PathVariable UUID id, @RequestBody Input i) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.RENTALS);
        check(i);
        int n = jdbc.sql("""
                        update rentals set
                            tenant_reminded_at = case when tenant_phone = :tp and ends_on = :ends then tenant_reminded_at end,
                            owner_reminded_at  = case when owner_phone = :op and ends_on = :ends then owner_reminded_at end,
                            title = :title, tenant_name = :tn, tenant_phone = :tp, owner_name = :on, owner_phone = :op, ends_on = :ends,
                            annual_rent = :rent, remind_days = :days, last_error = null
                        where id = :id and ended_at is null""")
                .param("tp", i.tenantPhone()).param("ends", Date.valueOf(i.endsOn())).param("op", blank(i.ownerPhone())).param("title", i.title().trim())
                .param("tn", i.tenantName().trim()).param("on", blank(i.ownerName())).param("rent", i.annualRent()).param("days", days(i)).param("id", id).update();
        if (n == 0) throw none();
        return list();
    }

    @PostMapping("/api/rentals/{id}/renew")
    Map<String, Object> renew(@PathVariable UUID id, @RequestBody Renew r) {
        LocalDate ends = jdbc.sql("select ends_on from rentals where id = ? and ended_at is null").param(id).query(Date.class).optional()
                .orElseThrow(Rentals::none).toLocalDate();
        LocalDate to = r == null || r.endsOn() == null ? ends.plusYears(1) : r.endsOn();
        if (!to.isAfter(ends)) throw ApiException.badRequest("bad_date", "تاريخ النهاية الجديد يكون بعد " + DAY.format(ends));
        jdbc.sql("update rentals set ends_on = ?, tenant_reminded_at = null, owner_reminded_at = null, last_error = null where id = ?")
                .params(Date.valueOf(to), id).update();
        return list();
    }

    /** The tenant is leaving, or the office no longer follows it. */
    @DeleteMapping("/api/rentals/{id}")
    Map<String, Object> end(@PathVariable UUID id) {
        if (jdbc.sql("update rentals set ended_at = now() where id = ? and ended_at is null").param(id).update() == 0) throw none();
        return list();
    }

    private static ApiException none() {
        return ApiException.notFound("no_rental", "العقد غير موجود");
    }

    private static int days(Input i) {
        return i.remindDays() == null ? 60 : i.remindDays();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static void check(Input i) {
        if (blank(i.title()) == null || i.title().length() > 120) throw ApiException.badRequest("bad_title", "اكتب وصف العقار، حتى 120 حرفا");
        if (blank(i.tenantName()) == null || i.tenantName().length() > 80) throw ApiException.badRequest("bad_tenant", "اكتب اسم المستأجر");
        if (i.tenantPhone() == null || !i.tenantPhone().matches("9665\\d{8}")) throw ApiException.badRequest("bad_phone", "جوال المستأجر يبدأ بـ05 ويتكون من 10 أرقام");
        if (blank(i.ownerPhone()) != null && !i.ownerPhone().trim().matches("9665\\d{8}")) throw ApiException.badRequest("bad_phone", "جوال المالك يبدأ بـ05 ويتكون من 10 أرقام");
        if (i.ownerName() != null && i.ownerName().length() > 80) throw ApiException.badRequest("bad_owner", "اسم المالك حتى 80 حرفا");
        if (i.endsOn() == null) throw ApiException.badRequest("bad_date", "اختر تاريخ نهاية العقد");
        if (i.annualRent() != null && (i.annualRent().signum() < 0 || i.annualRent().compareTo(new BigDecimal("1000000000")) > 0)) throw ApiException.badRequest("bad_rent", "الإيجار السنوي رقم بالريال");
        if (days(i) < 7 || days(i) > 180) throw ApiException.badRequest("bad_days", "التذكير من 7 إلى 180 يوم قبل النهاية");
    }
}
