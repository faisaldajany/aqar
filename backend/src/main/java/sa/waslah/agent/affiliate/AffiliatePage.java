package sa.waslah.agent.affiliate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PromoCodes;
import sa.waslah.agent.billing.SubscriptionStatus;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Hidaa's marketers: created by the team, each with a commission rate and their own promo codes. What a marketer sees
 * on their page: their codes, their earnings (pending and paid out), and their clients — only while the client's code
 * is switched on and is still the code the client uses. A client that left (another code, or the code was switched
 * off) shows in their history as «عميل سابق», without its name. Business details only: no contacts, no conversations.
 */
@Service
public class AffiliatePage {

    /** An office whose code is this marketer's. */
    private record Client(UUID office, String code, boolean codeActive, Instant since) {
    }

    /** @param names the clients the marketer may see by name  @param paying how many of those pay now */
    private record Clients(List<Map<String, Object>> rows, Map<UUID, String> names, int paying) {
    }

    record Entry(Instant at, String entry, String kind, UUID office, long base, BigDecimal percent, long amount, boolean paid,
                 Instant paidAt) {
    }

    private final JdbcClient jdbc;
    private final Affiliates affiliates;
    private final PromoCodes codes;

    public AffiliatePage(JdbcClient jdbc, Affiliates affiliates, PromoCodes codes) {
        this.jdbc = jdbc;
        this.affiliates = affiliates;
        this.codes = codes;
    }

    /**
     * Everything on a marketer's page. The team's view ({@code team}) adds the private fields (IBAN, note) and the
     * marketer's former clients, by name.
     */
    public Map<String, Object> of(UUID id, boolean team) {
        Clients clients = clients(id, team);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("affiliate", profile(id, team));
        out.put("clients", clients.rows());
        out.put("totals", totals(id, clients));
        out.put("codes", codes(id, team));
        out.put("ledger", ledger(id, clients, team));
        out.put("payouts", payouts(id, team));
        return out;
    }

    private Map<String, Object> profile(UUID id, boolean team) {
        Map<String, Object> a = affiliates.require(id), me = new LinkedHashMap<>();
        for (String k : team ? List.of("id", "fullName", "email", "phone", "commissionPercent", "active", "hasPassword", "lastLoginAt",
                "createdAt", "iban", "note") : List.of("fullName", "email", "commissionPercent")) {
            me.put(k, a.get(k));
        }
        return me;
    }

    /** Shown to the marketer only while their code is on. */
    private Clients clients(UUID id, boolean team) {
        List<Client> attributed = jdbc.sql("""
                        select ac.office_id, p.code, p.active, ac.since from affiliate_clients ac
                        join promo_codes p on p.id = ac.promo_code_id where ac.affiliate_id = ? order by ac.since desc""")
                .param(id).query((rs, n) -> new Client(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3),
                        rs.getTimestamp(4).toInstant())).list();
        Map<UUID, long[]> perOffice = new HashMap<>();
        jdbc.sql("""
                        select office_id, coalesce(sum(base_halalas), 0), coalesce(sum(amount_halalas), 0)
                        from affiliate_commissions where affiliate_id = ? group by office_id""")
                .param(id).query((rs, n) -> perOffice.put(rs.getObject(1, UUID.class), new long[]{rs.getLong(2), rs.getLong(3)})).list();
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<UUID, String> names = new HashMap<>();
        int paying = 0;
        for (Client c : attributed) {
            if (!c.codeActive() && !team) continue;
            Map<String, Object> o = TenantContext.call(c.office(), () -> jdbc.sql("""
                            select name, plan, billing_cycle, subscription_status, paid_until, trial_ends_at from offices""")
                    .query((rs, n) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("name", rs.getString(1));
                        m.put("plan", rs.getString(2));
                        m.put("cycle", rs.getString(3));
                        m.put("status", rs.getString(4));
                        m.put("paidUntil", iso(rs.getTimestamp(5)));
                        m.put("trialEndsAt", iso(rs.getTimestamp(6)));
                        return m;
                    }).optional().orElse(null));
            if (o == null) continue;
            if (c.codeActive()) {
                names.put(c.office(), (String) o.get("name"));
                if (SubscriptionStatus.ACTIVE.name().equals(o.get("status"))) paying++;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            if (team) m.put("officeId", c.office());
            m.putAll(o);
            m.put("code", c.code());
            m.put("since", c.since().toString());
            long[] sums = perOffice.getOrDefault(c.office(), new long[2]);
            m.put("paidHalalas", sums[0]);
            m.put("commissionHalalas", sums[1]);
            if (team) m.put("visibleToMarketer", c.codeActive());
            rows.add(m);
        }
        return new Clients(rows, names, paying);
    }

    private Map<String, Object> totals(UUID id, Clients clients) {
        Instant monthStart = Riyadh.today().withDayOfMonth(1).atStartOfDay(Riyadh.ZONE).toInstant();
        long[] t = jdbc.sql("""
                        select coalesce(sum(amount_halalas) filter (where payout_id is null), 0),
                               coalesce(sum(amount_halalas) filter (where payout_id is not null), 0),
                               coalesce(sum(amount_halalas), 0),
                               coalesce(sum(amount_halalas) filter (where created_at >= ?), 0)
                        from affiliate_commissions where affiliate_id = ?""")
                .params(Timestamp.from(monthStart), id)
                .query((rs, n) -> new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)}).single();
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("pendingHalalas", t[0]);
        totals.put("paidHalalas", t[1]);
        totals.put("earnedHalalas", t[2]);
        totals.put("thisMonthHalalas", t[3]);
        totals.put("clients", clients.names().size());
        totals.put("payingClients", clients.paying());
        return totals;
    }

    private List<Map<String, Object>> codes(UUID id, boolean team) {
        return codes.forAffiliate(id).stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            if (team) m.put("id", p.id());
            m.put("code", p.code());
            m.put("summary", p.summary());
            m.put("newCustomersOnly", p.newCustomersOnly());
            m.put("active", p.active());
            m.put("expiresAt", p.expiresAt() == null ? null : p.expiresAt().toString());
            // The last day it can be used (expiresAt is the start of the day after).
            m.put("expiresOn", p.expiresAt() == null ? null : p.expiresAt().atZone(Riyadh.ZONE).toLocalDate().minusDays(1).toString());
            m.put("redemptions", p.redemptions());
            m.put("maxRedemptions", p.maxRedemptions());
            return m;
        }).toList();
    }

    /** A former client's entries stay, without the client's name (unless it's the team looking). */
    private List<Map<String, Object>> ledger(UUID id, Clients clients, boolean team) {
        List<Entry> entries = jdbc.sql("""
                        select c.created_at, c.entry, c.invoice_kind, c.office_id, c.base_halalas, c.percent, c.amount_halalas,
                               c.payout_id is not null, p.created_at
                        from affiliate_commissions c left join affiliate_payouts p on p.id = c.payout_id
                        where c.affiliate_id = ? order by c.created_at desc limit 200""")
                .param(id).query((rs, n) -> new Entry(rs.getTimestamp(1).toInstant(), rs.getString(2), rs.getString(3),
                        rs.getObject(4, UUID.class), rs.getLong(5), rs.getBigDecimal(6), rs.getLong(7), rs.getBoolean(8),
                        rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant())).list();
        Map<UUID, String> teamNames = new HashMap<>();
        List<Map<String, Object>> ledger = new ArrayList<>();
        for (Entry e : entries) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("at", e.at().toString());
            m.put("entry", e.entry());
            m.put("invoiceKind", e.kind());
            m.put("client", clients.names().containsKey(e.office()) ? clients.names().get(e.office())
                    : team ? teamNames.computeIfAbsent(e.office(), this::officeName) : null);
            m.put("baseHalalas", e.base());
            m.put("percent", e.percent());
            m.put("amountHalalas", e.amount());
            m.put("paid", e.paid());
            m.put("paidAt", e.paidAt() == null ? null : e.paidAt().toString());
            ledger.add(m);
        }
        return ledger;
    }

    private List<Map<String, Object>> payouts(UUID id, boolean team) {
        return jdbc.sql("""
                        select created_at, amount_halalas, reference, note from affiliate_payouts where affiliate_id = ?
                        order by created_at desc""")
                .param(id).query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("at", iso(rs.getTimestamp(1)));
                    m.put("amountHalalas", rs.getLong(2));
                    m.put("reference", rs.getString(3));
                    if (team) m.put("note", rs.getString(4));
                    return m;
                }).list();
    }

    private String officeName(UUID office) {
        return TenantContext.call(office, () -> jdbc.sql("select name from offices").query(String.class).optional().orElse(null));
    }

    private static String iso(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
