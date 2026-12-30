package sa.waslah.agent.customers;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.whatsapp.WaTemplates;

/** What the office lets Hidaa send by itself. */
@Service
public class OutreachSettings {

    private final JdbcClient jdbc;
    private final PlanLimits plans;
    private final WaTemplates templates;

    public OutreachSettings(JdbcClient jdbc, PlanLimits plans, WaTemplates templates) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.templates = templates;
    }

    public Map<String, Object> get() {
        Integer days = jdbc.sql("select quiet_followup_days from offices").query(Integer.class).optional().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("sentLast30Days", jdbc.sql("""
                        select count(*) from conversations where checked_in_at > now() - interval '30 days'""")
                .query(Integer.class).single());
        out.put("templateStatus", templates.status(WaTemplates.Kind.CHECKIN));
        out.put("autoListings", jdbc.sql("select auto_new_listing_since is not null from offices").query(Boolean.class).single());
        out.put("listingsSentLast30Days", jdbc.sql("""
                        select count(*) from listing_alerts where status = 'SENT' and created_at > now() - interval '30 days'""")
                .query(Integer.class).single());
        out.put("listingTemplateStatus", templates.status(WaTemplates.Kind.NEW_LISTING));
        out.put("autoPriceDrops", jdbc.sql("select auto_price_drop_since is not null from offices").query(Boolean.class).single());
        out.put("priceTemplateStatus", templates.status(WaTemplates.Kind.PRICE_DROP));
        return out;
    }

    public Map<String, Object> setFollowUpDays(Integer days) {
        if (days != null) plans.require(PlanLimits.Feature.REACH_OUT);
        if (days != null && (days < 2 || days > 30)) throw ApiException.badRequest("bad_days", "من 2 إلى 30 يوماً.");
        jdbc.sql("update offices set quiet_followup_days = ?").param(days).update();
        return get();
    }

    /** Turning it on covers listings added from now, not the ones already there. */
    public Map<String, Object> setAutoListings(boolean on) {
        if (on) plans.require(PlanLimits.Feature.REACH_OUT);
        jdbc.sql("update offices set auto_new_listing_since = case when ? then coalesce(auto_new_listing_since, now()) end").param(on).update();
        return get();
    }

    public Map<String, Object> setAutoPriceDrops(boolean on) {
        if (on) plans.require(PlanLimits.Feature.REACH_OUT);
        jdbc.sql("update offices set auto_price_drop_since = case when ? then coalesce(auto_price_drop_since, now()) end").param(on).update();
        return get();
    }
}
