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
import sa.waslah.agent.billing.Cycle;
import sa.waslah.agent.billing.Invoices;
import sa.waslah.agent.billing.PaymentGateways;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.PromoService;
import sa.waslah.agent.billing.SubscriptionStatus;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Mailer;
import sa.waslah.agent.office.FalStatus;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSetup;

/** What the Hidaa team sees of every office. Offices are tenant data, so each one is read under its own tenant. */
@Service
public class OfficeOverview {

    private final Offices offices;
    private final JdbcClient jdbc;
    private final OpsAudit audit;
    private final PlanLimits plans;
    private final Invoices invoices;
    private final PromoService promos;
    private final Mailer mailer;
    private final WaTemplates templates;
    private final PaymentGateways gateways;
    private final WhatsAppSetup waSetup;
    private final OfficeDeletion deletion;

    public OfficeOverview(Offices offices, JdbcClient jdbc, OpsAudit audit, PlanLimits plans, Invoices invoices,
                          PromoService promos, Mailer mailer, WaTemplates templates, PaymentGateways gateways,
                          WhatsAppSetup waSetup, OfficeDeletion deletion) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.audit = audit;
        this.plans = plans;
        this.invoices = invoices;
        this.promos = promos;
        this.mailer = mailer;
        this.templates = templates;
        this.gateways = gateways;
        this.waSetup = waSetup;
        this.deletion = deletion;
    }

    /** The office in the list's words. */
    Map<String, Object> require(UUID id) {
        return summary(id).orElseThrow(() -> ApiException.notFound("no_office", "المكتب غير موجود."));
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
            if (FalStatus.PENDING_REVIEW.name().equals(o.get("falStatus"))) falPending++;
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
        Map<String, Object> o = require(id);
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
            o.put("invoices", invoices.list().stream().limit(20).toList());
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

    private static String iso(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
