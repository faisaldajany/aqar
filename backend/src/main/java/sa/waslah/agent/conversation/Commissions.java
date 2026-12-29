package sa.waslah.agent.conversation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;

/**
 * The office's commission on each deal it closed, and the marketer's share of it. Worked out from the deal's value and the
 * percents until the office writes the real amounts; what is written, or paid, no longer changes with the percents.
 */
@RestController
public class Commissions {

    private static final BigDecimal HUNDRED = new BigDecimal("100"), MAX = new BigDecimal("1000000000");

    /** Amounts null: back to the percents. */
    public record Edit(UUID marketerId, BigDecimal commission, BigDecimal share, boolean paid) {
    }

    public record Rates(BigDecimal office, Map<UUID, BigDecimal> marketers) {
    }

    private final JdbcClient jdbc;
    private final PlanLimits plans;
    private final TransactionTemplate tx;

    public Commissions(JdbcClient jdbc, PlanLimits plans, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.tx = tx;
    }

    @GetMapping("/api/commissions")
    Map<String, Object> month(@RequestParam(required = false) String month) {
        YearMonth m;
        try {
            m = month == null || month.isBlank() ? YearMonth.now(CustomersController.RIYADH) : YearMonth.parse(month);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("bad_month", "اختر الشهر");
        }
        BigDecimal rate = jdbc.sql("select commission_percent from offices").query(BigDecimal.class).single();
        Map<UUID, BigDecimal> shares = new LinkedHashMap<>();
        List<Map<String, Object>> marketers = new ArrayList<>();
        jdbc.sql("select id, name, commission_percent, active from marketers order by active desc, created_at").query((rs, n) -> {
            UUID id = rs.getObject(1, UUID.class);
            shares.put(id, rs.getBigDecimal(3));
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", id);
            x.put("name", rs.getString(2));
            x.put("percent", rs.getBigDecimal(3));
            x.put("active", rs.getBoolean(4));
            marketers.add(x);
            return null;
        }).list();
        List<Map<String, Object>> deals = jdbc.sql("""
                        select l.conversation_id, coalesce(nullif(trim(l.customer_name), ''), nullif(trim(k.profile_name), '')), l.deal_value, l.stage_at,
                               coalesce(d.marketer_id, c.assigned_marketer_id,
                                        (select h.marketer_id from handoffs h where h.conversation_id = c.id and h.marketer_id is not null
                                         order by h.created_at desc limit 1)),
                               d.commission, d.share, d.paid_at
                        from leads l join conversations c on c.id = l.conversation_id join contacts k on k.id = c.contact_id
                        left join deal_commissions d on d.conversation_id = l.conversation_id
                        where l.stage = 'WON' and l.stage_at >= ? and l.stage_at < ? and k.erased_at is null
                        order by l.stage_at desc""")
                .params(Timestamp.from(m.atDay(1).atStartOfDay(CustomersController.RIYADH).toInstant()),
                        Timestamp.from(m.plusMonths(1).atDay(1).atStartOfDay(CustomersController.RIYADH).toInstant()))
                .query((rs, n) -> {
                    UUID marketer = rs.getObject(5, UUID.class);
                    BigDecimal value = rs.getBigDecimal(3), commission = rs.getBigDecimal(6), share = rs.getBigDecimal(7);
                    boolean written = commission != null || share != null;
                    if (commission == null && value != null) commission = percent(value, rate);
                    BigDecimal p = marketer == null ? null : shares.get(marketer);
                    if (share == null && commission != null && p != null) share = percent(commission, p);
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("conversationId", rs.getObject(1, UUID.class));
                    x.put("customer", rs.getString(2));
                    x.put("value", value);
                    x.put("at", rs.getTimestamp(4).toInstant().toString());
                    x.put("marketerId", marketer);
                    x.put("commission", commission);
                    x.put("share", share);
                    x.put("written", written);
                    x.put("paid", rs.getTimestamp(8) != null);
                    return x;
                }).list();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("month", m.toString());
        out.put("officePercent", rate);
        out.put("marketers", marketers);
        out.put("deals", deals);
        return out;
    }

    static BigDecimal percent(BigDecimal of, BigDecimal p) {
        return of.multiply(p).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    @PutMapping("/api/commissions/{conversation}")
    Map<String, Object> edit(@PathVariable UUID conversation, @RequestParam(required = false) String month, @RequestBody Edit e) {
        plans.require(PlanLimits.Feature.COMMISSIONS);
        if (bad(e.commission()) || bad(e.share())) throw ApiException.badRequest("bad_amount", "اكتب المبلغ بالريال");
        if (e.commission() != null && e.share() != null && e.share().compareTo(e.commission()) > 0) {
            throw ApiException.badRequest("bad_share", "نصيب المسوق أكبر من العمولة");
        }
        if (e.paid() && e.share() == null) throw ApiException.badRequest("no_share", "حدد نصيب المسوق قبل تسجيل دفعه");
        if (!jdbc.sql("select exists(select 1 from leads where conversation_id = ? and stage = 'WON')").param(conversation).query(Boolean.class).single()) {
            throw ApiException.notFound("no_deal", "الصفقة غير موجودة");
        }
        if (e.marketerId() != null && !jdbc.sql("select exists(select 1 from marketers where id = ?)").param(e.marketerId()).query(Boolean.class).single()) {
            throw ApiException.notFound("no_marketer", "المسوق غير موجود");
        }
        jdbc.sql("""
                        insert into deal_commissions (conversation_id, office_id, marketer_id, commission, share, paid_at)
                        values (?, ?, ?::uuid, ?, ?, case when ?::boolean then now() end)
                        on conflict (conversation_id) do update set marketer_id = excluded.marketer_id, commission = excluded.commission,
                            share = excluded.share, updated_at = now(),
                            paid_at = case when excluded.paid_at is null then null else coalesce(deal_commissions.paid_at, excluded.paid_at) end""")
                .params(conversation, TenantContext.require(), e.marketerId(), e.commission(), e.share(), e.paid()).update();
        return month(month);
    }

    @PutMapping("/api/commissions/rates")
    Map<String, Object> rates(@RequestParam(required = false) String month, @RequestBody Rates r) {
        plans.require(PlanLimits.Feature.COMMISSIONS);
        if (r.office() == null || badPercent(r.office()) || (r.marketers() != null && r.marketers().values().stream().anyMatch(p -> p != null && badPercent(p)))) {
            throw ApiException.badRequest("bad_percent", "النسبة من 0 إلى 100");
        }
        tx.executeWithoutResult(s -> {
            jdbc.sql("update offices set commission_percent = ?").param(r.office()).update();
            if (r.marketers() != null) {
                r.marketers().forEach((id, p) -> jdbc.sql("update marketers set commission_percent = ?::numeric where id = ?").params(p, id).update());
            }
        });
        return month(month);
    }

    private static boolean bad(BigDecimal v) {
        return v != null && (v.signum() < 0 || v.compareTo(MAX) > 0);
    }

    private static boolean badPercent(BigDecimal v) {
        return v.signum() < 0 || v.compareTo(HUNDRED) > 0;
    }
}
