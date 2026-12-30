package sa.waslah.agent.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;

/** What each office uses, what the AI costs for it, and what is left of what it pays. */
@Service
public class UsageReport {

    private final BigDecimal inputUsdPerMillion;

    private final BigDecimal outputUsdPerMillion;

    private final BigDecimal usdToSar;

    private final JdbcClient jdbc;
    private final OfficeBooks books;

    public UsageReport(JdbcClient jdbc, OfficeBooks books,
                       @Value("${waslah.ops.llm-input-usd-per-million:0.10}") BigDecimal inputUsdPerMillion,
                       @Value("${waslah.ops.llm-output-usd-per-million:0.40}") BigDecimal outputUsdPerMillion,
                       @Value("${waslah.ops.usd-to-sar:3.75}") BigDecimal usdToSar) {
        this.jdbc = jdbc;
        this.books = books;
        this.inputUsdPerMillion = inputUsdPerMillion;
        this.outputUsdPerMillion = outputUsdPerMillion;
        this.usdToSar = usdToSar;
    }

    /**
     * Per office for a month (default this month): customer conversations, agent replies, tokens and estimated AI cost
     * (list price × tokens, see waslah.ops.*), what the office pays, and the difference.
     */
    Map<String, Object> of(String month) {
        YearMonth ym;
        try {
            ym = month == null || month.isBlank() ? YearMonth.now(Riyadh.ZONE) : YearMonth.parse(month);
        } catch (RuntimeException e) {
            throw ApiException.badRequest("bad_month", "الشهر بصيغة 2026-11.");
        }
        Timestamp from = Timestamp.from(ym.atDay(1).atStartOfDay(Riyadh.ZONE).toInstant());
        Timestamp to = Timestamp.from(ym.plusMonths(1).atDay(1).atStartOfDay(Riyadh.ZONE).toInstant());
        List<Map<String, Object>> rows = new ArrayList<>();
        long conv = 0, replies = 0, errors = 0, in = 0, outTok = 0;
        BigDecimal cost = BigDecimal.ZERO, revenue = BigDecimal.ZERO;
        for (OfficeOnBooks o : books.all()) {
            Map<String, Object> r = TenantContext.call(o.id(), () -> jdbc.sql("""
                            select (select count(*) from agent_sessions where started_at >= :f and started_at < :t),
                                   count(*) filter (where outcome = 'replied'),
                                   count(*) filter (where outcome = 'error'),
                                   coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0)
                            from agent_runs where created_at >= :f and created_at < :t""")
                    .param("f", from).param("t", to)
                    .query((rs, n) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("conversations", rs.getLong(1));
                        m.put("replies", rs.getLong(2));
                        m.put("errors", rs.getLong(3));
                        m.put("inputTokens", rs.getLong(4));
                        m.put("outputTokens", rs.getLong(5));
                        return m;
                    }).single());
            BigDecimal c = aiCost((Long) r.get("inputTokens"), (Long) r.get("outputTokens"));
            BigDecimal rev = o.monthlyRevenue();
            r.put("officeId", o.id());
            r.put("office", o.name());
            r.put("plan", o.plan().name());
            r.put("status", o.suspended() ? "SUSPENDED" : o.status().name());
            r.put("aiCost", c);
            r.put("revenue", rev);
            r.put("margin", rev.subtract(c));
            rows.add(r);
            conv += (Long) r.get("conversations");
            replies += (Long) r.get("replies");
            errors += (Long) r.get("errors");
            in += (Long) r.get("inputTokens");
            outTok += (Long) r.get("outputTokens");
            cost = cost.add(c);
            revenue = revenue.add(rev);
        }
        rows.sort(Comparator.comparing((Map<String, Object> r) -> (BigDecimal) r.get("aiCost")).reversed());
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("conversations", conv);
        totals.put("replies", replies);
        totals.put("errors", errors);
        totals.put("inputTokens", in);
        totals.put("outputTokens", outTok);
        totals.put("aiCost", cost);
        totals.put("revenue", revenue);
        totals.put("margin", revenue.subtract(cost));
        totals.put("costPerReply", replies == 0 ? null : cost.divide(BigDecimal.valueOf(replies), 4, RoundingMode.HALF_UP));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("month", ym.toString());
        out.put("prices", Map.of("inputUsdPerMillion", inputUsdPerMillion, "outputUsdPerMillion", outputUsdPerMillion, "usdToSar", usdToSar));
        out.put("totals", totals);
        out.put("offices", rows);
        return out;
    }

    BigDecimal aiCost(long inputTokens, long outputTokens) {
        BigDecimal usd = inputUsdPerMillion.multiply(BigDecimal.valueOf(inputTokens))
                .add(outputUsdPerMillion.multiply(BigDecimal.valueOf(outputTokens)))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
        return usd.multiply(usdToSar).setScale(2, RoundingMode.HALF_UP);
    }
}
