package sa.waslah.agent.report;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.BillingProperties;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStatus;
import sa.waslah.agent.listing.WhyNotCounts;
import sa.waslah.agent.tenant.TenantContext;

/**
 * A property owner's private page: each of their properties with the office, how many customers saw it, and when its
 * viewings are. It never says who the customers are, what they offered or what one of them thought of it. Why several did not go ahead, counted, is there if the office shares it.
 */
@Service
public class OwnerPages {

    private static final String ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final OwnerReports reports;
    private final WhyNotCounts reasons;
    private final PlanLimits plans;
    private final BillingProperties billing;

    public OwnerPages(JdbcClient jdbc, OwnerReports reports, WhyNotCounts reasons, PlanLimits plans, BillingProperties billing) {
        this.jdbc = jdbc;
        this.reports = reports;
        this.reasons = reasons;
        this.plans = plans;
        this.billing = billing;
    }

    /** The owner's link, made the first time. {@code renew}: a new one, and the old one stops working. */
    Map<String, Object> link(UUID id, boolean renew) {
        plans.require(PlanLimits.Feature.OWNER_REPORTS);
        String phone = jdbc.sql("select owner_phone from listings where id = ? and owner_phone is not null").param(id).query(String.class).optional()
                .orElseThrow(() -> ApiException.badRequest("no_owner", "أضف جوال المالك أولا"));
        UUID office = TenantContext.require();
        jdbc.sql("""
                        insert into owner_links (code, office_id, owner_phone) values (?, ?, ?)
                        on conflict (office_id, owner_phone) do update set
                            code = case when ?::boolean then excluded.code else owner_links.code end,
                            last_viewed_at = case when ?::boolean then null else owner_links.last_viewed_at end""")
                .params(code(), office, phone, renew, renew).update();
        String base = billing.portalBaseUrl() == null ? "" : billing.portalBaseUrl().trim().replaceAll("/$", "");
        return jdbc.sql("select code, last_viewed_at from owner_links where office_id = ? and owner_phone = ?").params(office, phone)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("url", base + "/o/" + rs.getString(1));
                    m.put("lastViewedAt", rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant().toString());
                    return m;
                }).single();
    }

    record Link(UUID office, String phone) {
    }

    Map<String, Object> page(String code) {
        Link k = code == null || !code.matches("[a-z0-9]{24}") ? null
                : jdbc.sql("select office_id, owner_phone from owner_links where code = ?").param(code)
                        .query((rs, n) -> new Link(rs.getObject(1, UUID.class), rs.getString(2))).optional().orElse(null);
        if (k == null) throw gone();
        Map<String, Object> body = TenantContext.call(k.office(), () -> build(k.phone()));
        jdbc.sql("update owner_links set last_viewed_at = now() where code = ?").param(code).update();
        return body;
    }

    private Map<String, Object> build(String phone) {
        Map<String, Object> out = new LinkedHashMap<>();
        boolean open = jdbc.sql("select name, suspended_at is null from offices").query((rs, n) -> {
            out.put("office", rs.getString(1));
            return rs.getBoolean(2);
        }).optional().orElse(false);
        if (!open || !plans.has(PlanLimits.Feature.OWNER_REPORTS)) throw gone();
        out.put("name", jdbc.sql("select owner_name from listings where owner_phone = ? and owner_name is not null order by created_at limit 1")
                .param(phone).query(String.class).optional().orElse(null));
        List<Map<String, Object>> list = jdbc.sql("""
                        select id, title, district, purpose, price, status, created_at, license_expiry, price_type, owner_reasons from listings
                        where owner_phone = ? and (status = 'ACTIVE' or (status = 'SOLD' and updated_at > now() - interval '60 days'))
                        order by (status = 'ACTIVE') desc, created_at""")
                .param(phone).query((rs, n) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("title", rs.getString(2));
                    m.put("district", rs.getString(3));
                    m.put("purpose", rs.getString(4));
                    m.put("price", rs.getBigDecimal(5));
                    m.put("priceType", rs.getString(9));
                    m.put("sold", ListingStatus.valueOf(rs.getString(6)) == ListingStatus.SOLD);
                    m.put("since", rs.getTimestamp(7).toInstant().toString());
                    m.put("licenseExpiry", rs.getDate(8).toLocalDate().toString());
                    m.put("reasons", rs.getBoolean(10));
                    m.put("id", id);
                    return m;
                }).list();
        if (list.isEmpty()) throw gone();
        Map<UUID, WhyNotCounts.Counts> whyNot = plans.has(PlanLimits.Feature.WHY_NOT) ? reasons.all() : Map.of();
        for (Map<String, Object> m : list) {
            UUID id = (UUID) m.remove("id");
            WhyNotCounts.Counts why = whyNot.get(id);
            m.put("whyNot", Boolean.TRUE.equals(m.remove("reasons")) && why != null && why.answers() >= WhyNotCounts.ENOUGH ? why : null);
            m.put("week", reports.counts(List.of(id), 7));
            m.put("month", reports.counts(List.of(id), 30));
            m.put("viewings", jdbc.sql("""
                            select starts_at, status = 'DONE' from bookings where listing_id = ? and status in ('CONFIRMED', 'DONE') and starts_at > ?
                            order by starts_at desc limit 12""")
                    .params(id, Timestamp.from(Instant.now().minusSeconds(30 * 86400L)))
                    .query((rs, n) -> Map.<String, Object>of("at", rs.getTimestamp(1).toInstant().toString(), "done", rs.getBoolean(2))).list());
        }
        out.put("properties", list);
        return out;
    }

    private static ApiException gone() {
        return ApiException.notFound("page_gone", "هذه الصفحة لم تعد متاحة");
    }

    private static String code() {
        StringBuilder b = new StringBuilder(24);
        for (int i = 0; i < 24; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return b.toString();
    }
}
