package sa.waslah.agent.insights;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.RateLimiter;
import sa.waslah.agent.listing.AdTag;
import sa.waslah.agent.listing.OfficePage;
import sa.waslah.agent.listing.PublicPages;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Where customers come from: a link for each ad or account, and what became of whoever came through it, up to closed
 * deals. The link's code travels in the customer's first message ({@link AdTag}) and {@link AdArrivals} reads it there; a
 * customer who deletes it from the message counts for no ad.
 */
@Service
public class AdSources {

    private static final int CODE = 6, MOST = 50;

    /** What the link opens. */
    enum Opens { WHATSAPP, PAGE }

    record Edit(String name, Opens opens, BigDecimal cost) {
    }

    /** @param funnel customers, serious, viewings, deals, value */
    record Source(UUID id, String name, Opens opens, String url, BigDecimal cost, int clicks, Instant createdAt, Map<String, Object> funnel) {
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Analytics analytics;
    private final OfficePage page;
    private final PublicPages pages;
    private final PlanLimits plans;
    private final RateLimiter limits;

    AdSources(JdbcClient jdbc, TransactionTemplate tx, Analytics analytics, OfficePage page, PublicPages pages, PlanLimits plans, RateLimiter limits) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.analytics = analytics;
        this.page = page;
        this.pages = pages;
        this.plans = plans;
        this.limits = limits;
    }

    List<Source> list() {
        Map<UUID, Map<String, Object>> reached = analytics.bySource();
        Map<String, Object> nobody = Analytics.funnel(List.of());
        return jdbc.sql("""
                        select s.id, s.name, s.opens, s.code, s.cost, k.clicks, s.created_at
                        from ad_sources s join ad_links k on k.code = s.code where s.archived_at is null order by s.created_at desc""")
                .query((rs, n) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    return new Source(id, rs.getString(2), Opens.valueOf(rs.getString(3)), pages.address("/s/" + rs.getString(4)), rs.getBigDecimal(5),
                            rs.getInt(6), rs.getTimestamp(7).toInstant(), new LinkedHashMap<>(reached.getOrDefault(id, nobody)));
                }).list();
    }

    List<Source> add(Edit e) {
        plans.require(PlanLimits.Feature.SOURCES);
        String name = name(e);
        if (e.opens() == null) throw ApiException.badRequest("opens", "اختر وش يفتح الرابط");
        if (list().size() >= MOST) throw ApiException.conflict("too_many", "حتى " + MOST + " رابط، احذف اللي ما تحتاجه");
        String code = PublicPages.code(CODE);
        tx.executeWithoutResult(s -> {
            jdbc.sql("insert into ad_sources (office_id, code, name, opens, cost) values (?, ?, ?, ?, ?)")
                    .params(TenantContext.require(), code, name, e.opens().name(), cost(e)).update();
            jdbc.sql("insert into ad_links (code, office_id) values (?, ?)").params(code, TenantContext.require()).update();
        });
        return list();
    }

    /** Its name and what was paid for it. What the link opens stays: it is out there already. */
    List<Source> edit(UUID id, Edit e) {
        jdbc.sql("update ad_sources set name = ?, cost = ? where id = ?").params(name(e), cost(e), id).update();
        return list();
    }

    /** Off the list. The link goes on working for whoever still has the ad in front of them. */
    List<Source> archive(UUID id) {
        jdbc.sql("update ad_sources set archived_at = now() where id = ?").param(id).update();
        return list();
    }

    /** Someone clicked. @param visitor the same for one visitor, and nothing about who it is */
    URI open(String code, String visitor) {
        UUID office = code == null || code.length() != CODE ? null
                : jdbc.sql("select office_id from ad_links where code = ?").param(code).query(UUID.class).optional().orElse(null);
        if (office == null) throw ApiException.notFound("link_gone", "الرابط غير صحيح");
        URI to = TenantContext.call(office, () -> jdbc.sql("select opens from ad_sources where code = ?").param(code)
                .query((rs, n) -> Opens.valueOf(rs.getString(1))).single() == Opens.PAGE ? URI.create(page.address() + "?s=" + code) : page.chat(code));
        if (limits.tryAcquire("ad-click:" + code + ":" + visitor, 1, Duration.ofHours(1))) {
            jdbc.sql("update ad_links set clicks = clicks + 1 where code = ?").param(code).update();
        }
        return to;
    }

    private static String name(Edit e) {
        String name = e.name() == null ? "" : e.name().trim();
        if (name.isEmpty() || name.length() > 60) throw ApiException.badRequest("name", "اكتب اسم الإعلان، حتى 60 حرف");
        return name;
    }

    private static BigDecimal cost(Edit e) {
        if (e.cost() != null && (e.cost().signum() < 0 || e.cost().compareTo(BigDecimal.TEN.pow(9)) >= 0)) throw ApiException.badRequest("cost", "المبلغ غير صحيح");
        return e.cost();
    }
}
