package sa.waslah.agent.insights;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.Median;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.customers.Stage;

/**
 * The analytics page, about the customers who first wrote in the last 7, 30 or 90 days: how far they got (serious, a
 * viewing, a deal) against the period before, which WhatsApp number brought them, why deals were lost, how long things
 * take, and what they asked for that the office cannot offer. The dashboard ({@link Insights}) counts what
 * happened each day instead. The office's test chat is left out. Runs under the office's tenant.
 */
@Service
public class Analytics {

    /** A listing up to 10% over a customer's budget still counts as one for them, as when they are matched to it. */
    static final BigDecimal STRETCH = new BigDecimal("1.10");
    static final int GAPS = 10, REASONS = 6;
    private static final Pattern BETWEEN = Pattern.compile("[,،/]|\\s+و\\s+|\\s+و(?=ال)");

    private final JdbcClient jdbc;

    private final PlanLimits plans;

    public Analytics(JdbcClient jdbc, PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
    }

    record Row(Instant createdAt, UUID number, String purpose, String type, String districts, BigDecimal budget, String payment,
               Stage stage, Instant stageAt, BigDecimal dealValue, String lostReason, Instant bookedAt, UUID source) {

        boolean won() {
            return stage == Stage.WON;
        }

        boolean viewing() {
            return bookedAt != null || stage == Stage.VIEWING || won();
        }

        /** Said a budget and how they pay (as on the dashboard), or got further than that. */
        boolean serious() {
            return (budget != null && payment != null) || viewing();
        }
    }

    record Listed(String district, String type, String purpose, BigDecimal price) {
    }

    Map<String, Object> analytics(int days) {
        int n = days <= 7 ? 7 : days <= 30 ? 30 : 90;
        LocalDate first = Riyadh.today().minusDays(n - 1L);
        Instant from = first.atStartOfDay(Riyadh.ZONE).toInstant();
        Instant before = first.minusDays(n).atStartOfDay(Riyadh.ZONE).toInstant();
        List<Row> all = rows(before);
        List<Row> now = all.stream().filter(r -> !r.createdAt().isBefore(from)).toList();
        List<Row> then = all.stream().filter(r -> r.createdAt().isBefore(from)).toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", n);
        out.put("funnel", funnel(now));
        out.put("previous", funnel(then));
        List<Map<String, Object>> gaps = gaps(now, listed());
        boolean full = plans.has(PlanLimits.Feature.ANALYTICS);
        out.put("full", full);
        if (!full) {
            // What is behind النمو is counted, not hidden: customers who asked for what the office does not have.
            out.put("gapCustomers", gaps.stream().mapToInt(g -> ((Number) g.get("customers")).intValue()).sum());
            return out;
        }
        out.put("numbers", numbers(now));
        out.put("lostReasons", lostReasons(now));
        out.put("hoursToViewing", Median.of(now.stream().filter(r -> r.bookedAt() != null)
                .map(r -> BigDecimal.valueOf(Math.max(0, Duration.between(r.createdAt(), r.bookedAt()).toMinutes()) / 60.0)).toList()));
        out.put("daysToDeal", Median.of(now.stream().filter(r -> r.won() && r.stageAt() != null)
                .map(r -> BigDecimal.valueOf(Math.max(0, Duration.between(r.createdAt(), r.stageAt()).toHours()) / 24.0)).toList()));
        out.put("gaps", gaps);
        return out;
    }

    /** What customers of these days asked for and the office has nothing for, most asked for first. */
    List<Map<String, Object>> unmet(int days) {
        return gaps(rows(Riyadh.today().minusDays(days - 1L).atStartOfDay(Riyadh.ZONE).toInstant()), listed());
    }

    /** The steps of everyone who ever came from each ad. */
    Map<UUID, Map<String, Object>> bySource() {
        Map<UUID, Map<String, Object>> out = new HashMap<>();
        rows(Instant.EPOCH, " and c.source_id is not null").stream().collect(Collectors.groupingBy(Row::source)).forEach((id, r) -> out.put(id, funnel(r)));
        return out;
    }

    private List<Row> rows(Instant since) {
        return rows(since, "");
    }

    private List<Row> rows(Instant since, String only) {
        return jdbc.sql("""
                        select c.created_at, c.first_wa_account_id, l.purpose, l.property_type, l.districts, l.budget_max, l.payment,
                               coalesce(l.stage, 'NEW'), l.stage_at, l.deal_value, l.lost_reason,
                               (select min(b.created_at) from bookings b where b.conversation_id = c.id
                                       and b.status not in ('REJECTED', 'CANCELLED')),
                               c.source_id
                        from conversations c""" + ConversationStore.CUSTOMERS + """
                        left join leads l on l.conversation_id = c.id
                        where c.created_at >= ?""" + only)
                .param(Timestamp.from(since))
                .query((rs, i) -> new Row(rs.getTimestamp(1).toInstant(), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getBigDecimal(6), rs.getString(7), Stage.valueOf(rs.getString(8)), instant(rs.getTimestamp(9)),
                        rs.getBigDecimal(10), rs.getString(11), instant(rs.getTimestamp(12)), rs.getObject(13, UUID.class)))
                .list();
    }

    /** Each step includes the ones after it, so a step is never larger than the one before. */
    static Map<String, Object> funnel(List<Row> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("customers", rows.size());
        m.put("serious", (int) rows.stream().filter(Row::serious).count());
        m.put("viewings", (int) rows.stream().filter(Row::viewing).count());
        m.put("deals", (int) rows.stream().filter(Row::won).count());
        m.put("value", rows.stream().filter(Row::won).map(Row::dealValue).filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add));
        return m;
    }

    /** The same steps for each number, counting a customer for the number they first wrote to. */
    private List<Map<String, Object>> numbers(List<Row> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<UUID, List<Row>> byNumber = rows.stream().filter(r -> r.number() != null).collect(Collectors.groupingBy(Row::number));
        jdbc.sql("""
                        select id, coalesce(label, display_phone, 'واتساب'), display_phone, disconnected_at is null from wa_accounts
                        order by is_main desc, connected_at""")
                .query((rs, i) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    List<Row> mine = byNumber.getOrDefault(id, List.of());
                    boolean connected = rs.getBoolean(4);
                    if (!connected && mine.isEmpty()) return null;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", id);
                    m.put("name", rs.getString(2));
                    m.put("phone", rs.getString(3));
                    m.put("connected", connected);
                    m.putAll(funnel(mine));
                    out.add(m);
                    return null;
                }).list();
        return out;
    }

    static List<Map<String, Object>> lostReasons(List<Row> rows) {
        Insights.Tally tally = new Insights.Tally();
        int unsaid = 0;
        for (Row r : rows) {
            if (r.stage() != Stage.LOST) continue;
            if (r.lostReason() == null || r.lostReason().isBlank()) unsaid++;
            else tally.add(r.lostReason());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : tally.top(REASONS, Map.of())) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("reason", t.get("name"));
            m.put("count", t.get("requests"));
            out.add(m);
        }
        if (unsaid > 0) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("reason", null);
            m.put("count", unsaid);
            out.add(m);
        }
        return out;
    }

    private List<Listed> listed() {
        return jdbc.sql("select district, property_type, purpose, price from listings where status = 'ACTIVE' and license_expiry >= ?")
                .param(Date.valueOf(Riyadh.today()))
                .query((rs, i) -> new Listed(Insights.norm(rs.getString(1)), Insights.norm(rs.getString(2)),
                        rs.getString(3), rs.getBigDecimal(4)))
                .list();
    }

    /**
     * What customers asked for and the office has nothing for: no listing of that type and purpose in that district, or
     * only ones over their budget. Most asked for first, with the middle budget, so the office knows what to look for.
     */
    static List<Map<String, Object>> gaps(List<Row> rows, List<Listed> listed) {
        record Key(String district, String type, String purpose) {
        }
        // The cheapest there answers both questions: is anything within a budget, and how far off is the nearest.
        Map<Key, BigDecimal> cheapest = new HashMap<>();
        for (Listed l : listed) cheapest.merge(new Key(l.district(), l.type(), l.purpose()), l.price(), BigDecimal::min);
        Map<Key, List<BigDecimal>> budgets = new HashMap<>();
        Map<Key, Integer> asked = new HashMap<>();
        Map<Key, String[]> names = new HashMap<>();
        for (Row r : rows) {
            if (r.won() || r.districts() == null || r.type() == null || r.purpose() == null) continue;
            Set<String> seen = new HashSet<>();
            String type = Insights.norm(r.type());
            for (String raw : BETWEEN.split(r.districts())) {
                String shown = raw.trim().replaceFirst("^حي\\s+", "");
                Key k = new Key(Insights.norm(shown), type, r.purpose());
                if (k.district().length() < 2 || k.type().length() < 2 || !seen.add(k.district())) continue;
                BigDecimal least = cheapest.get(k);
                boolean served = least != null && (r.budget() == null || least.compareTo(r.budget().multiply(STRETCH)) <= 0);
                if (served) continue;
                asked.merge(k, 1, Integer::sum);
                names.putIfAbsent(k, new String[] {shown, r.type().trim()});
                if (r.budget() != null) budgets.computeIfAbsent(k, x -> new ArrayList<>()).add(r.budget());
            }
        }
        return asked.entrySet().stream()
                .sorted(Map.Entry.<Key, Integer>comparingByValue().reversed()
                        .thenComparing(e -> e.getKey().district()).thenComparing(e -> e.getKey().type()))
                .limit(GAPS)
                .map(e -> {
                    Key k = e.getKey();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("district", names.get(k)[0]);
                    m.put("type", names.get(k)[1]);
                    m.put("purpose", k.purpose());
                    m.put("customers", e.getValue());
                    m.put("budget", Median.of(budgets.getOrDefault(k, List.of())));
                    // Set when the office has some there, all too expensive for these customers.
                    m.put("cheapest", cheapest.get(k));
                    return m;
                }).toList();
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
