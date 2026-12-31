package sa.waslah.agent.admin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.auth.SessionGuard;
import sa.waslah.agent.billing.BillingService;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.SubscriptionStatus;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.office.FalStatus;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WaTemplates;

/** What the Hidaa team can change in an office. Offices are tenant data, so each one is changed under its own tenant. */
@Service
public class OfficeAdmin {

    public record FalDecision(FalStatus status, String note) {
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

    private final JdbcClient jdbc;
    private final OfficeOverview overview;
    private final OpsAudit audit;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;
    private final BillingService billing;
    private final SessionGuard sessions;
    private final WaTemplates templates;
    private final EmbeddedSignupService signup;
    private final OfficeDeletion deletion;

    public OfficeAdmin(JdbcClient jdbc, OfficeOverview overview, OpsAudit audit, PlanLimits plans, OfficeAlerts alerts,
                       BillingService billing, SessionGuard sessions, WaTemplates templates,
                       EmbeddedSignupService signup, OfficeDeletion deletion) {
        this.jdbc = jdbc;
        this.overview = overview;
        this.audit = audit;
        this.plans = plans;
        this.alerts = alerts;
        this.billing = billing;
        this.sessions = sessions;
        this.templates = templates;
        this.signup = signup;
        this.deletion = deletion;
    }

    /**
     * Deletes the office and everything it owns, for good. The body repeats the office's name, so a slip or a
     * replayed request cannot delete one. Refused for an office with paid invoices.
     */
    Map<String, Object> delete(UUID id, DeleteOffice d) {
        Map<String, Object> o = overview.require(id);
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

    /** Frees a number, so another office can connect it. The office's conversations stay. */
    Map<String, Object> freeNumber(UUID id, String phoneNumberId) {
        String shown = TenantContext.call(id, () -> signup.disconnect(phoneNumberId));
        audit.record("WA_DISCONNECTED", id, phoneNumberId, shown);
        return Map.of("disconnected", true);
    }

    Map<String, Object> fal(UUID id, FalDecision d) {
        if (d == null || (d.status() != FalStatus.VERIFIED && d.status() != FalStatus.REJECTED)) {
            throw ApiException.badRequest("bad_status", "VERIFIED or REJECTED");
        }
        int n = TenantContext.call(id, () -> {
            int u = jdbc.sql("update offices set fal_status = ?, fal_note = ?").params(d.status().name(), d.note()).update();
            if (u == 1 && d.status() == FalStatus.REJECTED) {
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
        return overview.require(id);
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
        return overview.require(id);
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
        Map<String, Object> out = overview.require(id);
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
        return overview.require(id);
    }

    Map<String, Object> reactivate(UUID id) {
        requireOffice(id);
        TenantContext.run(id, () -> jdbc.sql("update offices set suspended_at = null, suspended_reason = null").update());
        sessions.evictAll();
        audit.record("REACTIVATED", id, null, null);
        return overview.require(id);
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
}
