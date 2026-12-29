package sa.waslah.agent.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.auth.SessionGuard;
import sa.waslah.agent.billing.BillingService;
import sa.waslah.agent.billing.Cycle;
import sa.waslah.agent.billing.PaymentGateways;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.PromoService;
import sa.waslah.agent.billing.SubscriptionStatus;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Mailer;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSetup;

/** What the Hidaa team sees of every office and can change in it. Offices are tenant data, so each one is read and changed
 * under its own tenant. */
@Service
public class OfficeAdmin {

    public record FalDecision(String status, String note) {
    }

    public record Days(Integer days) {
    }

    public record Comp(Integer months, String plan, String reason) {
    }

    public record PlanChange(String plan) {
    }

    public record Reason(String reason) {
    }

    public record DeleteOffice(String confirm) {
    }

    record ManualNumber(String wabaId, String phoneNumberId, String accessToken) {
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final OpsAudit audit;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;
    private final BillingService billing;
    private final PromoService promos;
    private final SessionGuard sessions;
    private final Mailer mailer;
    private final WaTemplates templates;
    private final PaymentGateways gateways;
    private final WhatsAppSetup waSetup;
    private final EmbeddedSignupService signup;
    private final OfficeDeletion deletion;

    public OfficeAdmin(Offices offices, JdbcClient jdbc, OpsAudit audit, PlanLimits plans, OfficeAlerts alerts, BillingService billing, PromoService promos,
                       SessionGuard sessions, Mailer mailer, WaTemplates templates, PaymentGateways gateways, WhatsAppSetup waSetup, EmbeddedSignupService signup, OfficeDeletion deletion) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.audit = audit;
        this.plans = plans;
        this.alerts = alerts;
        this.billing = billing;
        this.promos = promos;
        this.sessions = sessions;
        this.mailer = mailer;
        this.templates = templates;
        this.gateways = gateways;
        this.waSetup = waSetup;
        this.signup = signup;
        this.deletion = deletion;
    }

    Map<String, Object> overview() {
        List<Map<String, Object>> all = allOffices();
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for (SubscriptionStatus s : SubscriptionStatus.values()) byStatus.put(s.name(), 0);
        int suspended = 0, falPending = 0, whatsapp = 0, conversations = 0;
        BigDecimal mrr = BigDecimal.ZERO;
        for (Map<String, Object> o : all) {
            byStatus.merge((String) o.get("subscription"), 1, Integer::sum);
            if (Boolean.TRUE.equals(o.get("suspended"))) suspended++;
            if ("PENDING_REVIEW".equals(o.get("falStatus"))) falPending++;
            if (Boolean.TRUE.equals(o.get("whatsappConnected"))) whatsapp++;
            conversations += (Integer) o.get("conversationsThisMonth");
            if (SubscriptionStatus.valueOf((String) o.get("subscription")).subscribed()
                    && !Boolean.TRUE.equals(o.get("suspended")) && !PaymentGateways.Mode.TEST.name().equals(o.get("paymentMode"))) {
                mrr = mrr.add(PlanLimits.Plan.valueOf((String) o.get("plan")).perMonth(Cycle.valueOf((String) o.get("cycle")))
                        .setScale(0, RoundingMode.HALF_UP));
            }
        }
        int unforwarded = jdbc.sql("select count(*) from support_messages where forwarded_at is null and created_at > now() - interval '30 days'")
                .query(Integer.class).single();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("offices", all.size());
        out.put("byStatus", byStatus);
        out.put("suspended", suspended);
        out.put("falPending", falPending);
        out.put("whatsappConnected", whatsapp);
        out.put("conversationsThisMonth", conversations);
        out.put("mrrSar", mrr);
        out.put("supportUnforwarded", unforwarded);
        out.put("mailConfigured", mailer.configured());
        return out;
    }

    List<Map<String, Object>> offices() {
        return allOffices();
    }

    Map<String, Object> office(UUID id) {
        Map<String, Object> o = summary(id).orElseThrow(() -> ApiException.notFound("no_office", "المكتب غير موجود."));
        o.put("users", jdbc.sql("""
                        select id, full_name, email, role, created_at, last_login_at, disabled_at
                        from users where office_id = ? order by created_at""")
                .param(id).query((rs, n) -> {
                    Map<String, Object> u = new LinkedHashMap<>();
                    u.put("id", rs.getObject(1, UUID.class));
                    u.put("fullName", rs.getString(2));
                    u.put("email", rs.getString(3));
                    u.put("role", rs.getString(4));
                    u.put("createdAt", iso(rs.getTimestamp(5)));
                    u.put("lastLoginAt", iso(rs.getTimestamp(6)));
                    u.put("disabled", rs.getTimestamp(7) != null);
                    return u;
                }).list());
        TenantContext.run(id, () -> {
            o.put("invoices", billing.list().stream().limit(20).toList());
            o.put("promo", promos.current().map(a -> Map.of("code", a.promo().code(), "summary", a.promo().summary(),
                    "periodsUsed", a.periodsUsed(), "usedUp", a.usedUp())).orElse(null));
            PlanLimits.Usage u = plans.usageThisMonth();
            o.put("usage", Map.of("conversations", u.conversations(), "included", u.included(), "overage", u.overage()));
            o.put("templates", templates.statuses());
            // Where the office is in the WhatsApp setup, for support calls ("I'm stuck at…").
            o.put("waSetup", waSetup.state());
            o.put("waAccounts", jdbc.sql("""
                            select phone_number_id, waba_id, display_phone, verified_name, connected_at, label, is_main from wa_accounts
                            where disconnected_at is null
                            order by connected_at""")
                    .query((rs, n) -> {
                        Map<String, Object> a = new LinkedHashMap<>();
                        a.put("phoneNumberId", rs.getString(1));
                        a.put("wabaId", rs.getString(2));
                        a.put("displayPhone", rs.getString(3));
                        a.put("verifiedName", rs.getString(4));
                        a.put("connectedAt", iso(rs.getTimestamp(5)));
                        a.put("label", rs.getString(6));
                        a.put("main", rs.getBoolean(7));
                        return a;
                    }).list());
        });
        o.put("audit", audit.latest(id, 50));
        // Why the office cannot be deleted (it has paid invoices), or null.
        o.put("deleteBlocker", deletion.blocker(id));
        return o;
    }

    /**
     * Deletes the office and everything it owns, for good. The body repeats the office's name, so a slip or a
     * replayed request cannot delete one. Refused for an office with paid invoices.
     */
    Map<String, Object> delete(UUID id, DeleteOffice d) {
        Map<String, Object> o = summary(id).orElseThrow(() -> ApiException.notFound("no_office", "المكتب غير موجود."));
        String name = String.valueOf(o.get("name"));
        if (d == null || d.confirm() == null || !d.confirm().trim().equals(name.trim())) {
            throw ApiException.badRequest("confirm_name", "اكتب اسم المكتب كما هو لتأكيد الحذف.");
        }
        Map<String, Integer> counts = deletion.delete(id);
        sessions.evictAll();
        audit.record("OFFICE_DELETED", id, name, o.get("ownerEmail") + " · " + counts);
        return Map.of("deleted", true, "name", name);
    }

    /** Links a WhatsApp number to an office by hand (Meta's test number while the app is in review). */
    EmbeddedSignupService.Result linkNumber(UUID id, ManualNumber m) {
        EmbeddedSignupService.Result r = TenantContext.call(id, () -> signup.connectManually(
                m == null ? null : m.wabaId(), m == null ? null : m.phoneNumberId(), m == null ? null : m.accessToken()));
        audit.record("WA_MANUAL_LINK", id, m.phoneNumberId(), r.displayPhone());
        return r;
    }

    Map<String, Object> fal(UUID id, FalDecision d) {
        if (d == null || (!"VERIFIED".equals(d.status()) && !"REJECTED".equals(d.status()))) {
            throw ApiException.badRequest("bad_status", "VERIFIED or REJECTED");
        }
        int n = TenantContext.call(id, () -> {
            int u = jdbc.sql("update offices set fal_status = ?, fal_note = ?").params(d.status(), d.note()).update();
            if (u == 1 && "REJECTED".equals(d.status())) {
                alerts.raise(id, "FAL_REJECTED", null, "لم نتمكن من التحقق من رخصة فال"
                        + (d.note() == null || d.note().isBlank() ? "" : ": " + d.note())
                        + ". صحّح الرقم من صفحة الإعدادات.", "fal-" + System.currentTimeMillis());
            }
            return u;
        });
        if (n == 0) throw ApiException.notFound("no_office", "المكتب غير موجود.");
        audit.record("FAL_" + d.status(), id, null, d.note());
        return Map.of("status", d.status());
    }

    /** Adds days to a trial (also re-opens an expired trial that never subscribed). */
    Map<String, Object> extendTrial(UUID id, Days d) {
        int days = d == null || d.days() == null ? 0 : d.days();
        if (days < 1 || days > 180) throw ApiException.badRequest("bad_days", "عدد الأيام من 1 إلى 180.");
        requireOffice(id);
        TenantContext.run(id, () -> {
            SubscriptionStatus status = SubscriptionStatus.valueOf(jdbc.sql("select subscription_status from offices").query(String.class).single());
            boolean paid = jdbc.sql("select exists(select 1 from invoices where kind = 'SUBSCRIPTION' and status = 'PAID')")
                    .query(Boolean.class).single();
            if (paid || !status.canExtendTrial()) {
                throw ApiException.conflict("not_trial", "المكتب مشترك. استخدم الأشهر المجانية بدلاً من تمديد التجربة.");
            }
            jdbc.sql("""
                    update offices set subscription_status = 'TRIAL',
                           trial_ends_at = greatest(trial_ends_at, now()) + make_interval(days => ?)""").param(days).update();
            alerts.raise(id, "TRIAL_EXTENDED", null, "مدّد فريق حداء تجربتكم المجانية " + days + " يوماً.",
                    "trial-extended-" + System.currentTimeMillis());
        });
        audit.record("TRIAL_EXTENDED", id, null, days + " days");
        return summary(id).orElseThrow();
    }

    /** Free months on a plan, recorded as a zero invoice. */
    Map<String, Object> comp(UUID id, Comp c) {
        requireOffice(id);
        int months = c == null || c.months() == null ? 0 : c.months();
        String reason = c == null || c.reason() == null || c.reason().isBlank() ? null : c.reason().trim();
        PlanLimits.Plan plan = TenantContext.call(id, () -> c == null || c.plan() == null || c.plan().isBlank()
                ? plans.plan() : parsePlan(c.plan()));
        TenantContext.run(id, () -> {
            billing.comp(id, plan, months, reason);
            alerts.raise(id, "COMP_MONTHS", null, "أضاف فريق حداء " + months + (months == 1 ? " شهراً مجانياً" : " أشهر مجانية")
                    + " على باقة " + plan.arabicName + ".", "comp-" + System.currentTimeMillis());
        });
        audit.record("COMP_MONTHS", id, plan.name(), months + " months" + (reason == null ? "" : ": " + reason));
        return summary(id).orElseThrow();
    }

    Map<String, Object> changePlan(UUID id, PlanChange p) {
        requireOffice(id);
        PlanLimits.Plan plan = parsePlan(p == null ? null : p.plan());
        String warning = TenantContext.call(id, () -> {
            jdbc.sql("update offices set plan = ?").param(plan.name()).update();
            // An unpaid invoice for another plan would switch the plan back when paid.
            jdbc.sql("update invoices set status = 'VOID' where kind = 'SUBSCRIPTION' and status = 'DUE' and plan <> ?")
                    .param(plan.name()).update();
            int active = jdbc.sql("select count(*) from marketers where active").query(Integer.class).single();
            return active > plan.marketers
                    ? "لدى المكتب " + active + " مسوّقين نشطين وباقة " + plan.arabicName + " تسمح بـ " + plan.marketers + "."
                    : null;
        });
        audit.record("PLAN_CHANGED", id, plan.name(), warning);
        Map<String, Object> out = summary(id).orElseThrow();
        out.put("warning", warning);
        return out;
    }

    /** The agent stops and every user of the office is signed out and cannot sign in until reactivated. */
    Map<String, Object> suspend(UUID id, Reason r) {
        requireOffice(id);
        String reason = r == null || r.reason() == null || r.reason().isBlank() ? null : r.reason().trim();
        TenantContext.run(id, () -> jdbc.sql("update offices set suspended_at = now(), suspended_reason = ?").param(reason).update());
        sessions.evictAll();
        audit.record("SUSPENDED", id, null, reason);
        return summary(id).orElseThrow();
    }

    Map<String, Object> reactivate(UUID id) {
        requireOffice(id);
        TenantContext.run(id, () -> jdbc.sql("update offices set suspended_at = null, suspended_reason = null").update());
        sessions.evictAll();
        audit.record("REACTIVATED", id, null, null);
        return summary(id).orElseThrow();
    }

    /** Creates missing WhatsApp templates on the office's account and refreshes Meta's review. */
    Map<String, Object> syncTemplates(UUID id) {
        requireOffice(id);
        List<Map<String, Object>> rows = TenantContext.call(id, () -> {
            templates.syncOffice();
            return templates.statuses();
        });
        audit.record("TEMPLATES_SYNC", id, null, null);
        return Map.of("templates", rows);
    }

    private List<Map<String, Object>> allOffices() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (UUID office : offices.ids()) {
            summary(office).ifPresent(out::add);
        }
        out.sort((a, b) -> String.valueOf(b.get("createdAt")).compareTo(String.valueOf(a.get("createdAt"))));
        return out;
    }

    private Optional<Map<String, Object>> summary(UUID office) {
        Map<String, Object> users = jdbc.sql("""
                        select count(*), max(last_login_at),
                               (select min(email) from users u2 where u2.office_id = ? and u2.role = 'OWNER')
                        from users where office_id = ?""")
                .params(office, office).query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("users", rs.getInt(1));
                    m.put("lastLoginAt", iso(rs.getTimestamp(2)));
                    m.put("ownerEmail", rs.getString(3));
                    return m;
                }).single();
        return TenantContext.call(office, () -> jdbc.sql("""
                        select o.name, o.fal_license, o.fal_status, o.fal_note, o.subscription_status, o.plan, o.billing_cycle,
                               o.trial_ends_at, o.paid_until, o.created_at, o.suspended_at, o.suspended_reason, o.owner_phone,
                               (select count(*) from wa_accounts where disconnected_at is null) as wa, (select count(*) from listings) as listings,
                               (select code from promo_codes p where p.id = o.promo_code_id) as promo
                        from offices o""")
                .query((rs, n) -> {
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("id", office);
                    r.put("name", rs.getString(1));
                    r.put("falLicense", rs.getString(2));
                    r.put("falStatus", rs.getString(3));
                    r.put("falNote", rs.getString(4));
                    r.put("subscription", rs.getString(5));
                    r.put("plan", rs.getString(6));
                    r.put("cycle", rs.getString(7));
                    r.put("trialEndsAt", iso(rs.getTimestamp(8)));
                    r.put("paidUntil", iso(rs.getTimestamp(9)));
                    r.put("createdAt", iso(rs.getTimestamp(10)));
                    r.put("suspended", rs.getTimestamp(11) != null);
                    r.put("suspendedReason", rs.getString(12));
                    r.put("ownerPhone", rs.getString(13));
                    r.put("whatsappConnected", rs.getInt(14) > 0);
                    r.put("listings", rs.getInt(15));
                    r.put("promoCode", rs.getString(16));
                    r.putAll(users);
                    r.put("paymentMode", gateways.mode(office).name());
                    return r;
                })
                .optional()
                .map(r -> {
                    r.put("conversationsThisMonth", plans.usageThisMonth().conversations());
                    return r;
                }));
    }

    private void requireOffice(UUID id) {
        boolean exists = TenantContext.call(id, () -> jdbc.sql("select exists(select 1 from offices)").query(Boolean.class).single());
        if (!exists) throw ApiException.notFound("no_office", "المكتب غير موجود.");
    }

    private static PlanLimits.Plan parsePlan(String p) {
        try {
            return PlanLimits.Plan.valueOf(p == null ? "" : p);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("bad_plan", "باقة غير معروفة.");
        }
    }

    private static String iso(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
