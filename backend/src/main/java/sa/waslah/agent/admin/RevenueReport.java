package sa.waslah.agent.admin;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.BillingService;
import sa.waslah.agent.billing.Invoice;
import sa.waslah.agent.billing.Invoices;
import sa.waslah.agent.billing.PaymentGateways;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;

/** Money collected, money owed, and every invoice. Amounts are SAR. */
@Service
public class RevenueReport {

    public record ManualPayment(UUID officeId, String note) {
    }

    private final JdbcClient jdbc;
    private final OfficeBooks books;
    private final OpsAudit audit;
    private final BillingService billing;
    private final Invoices invoices;

    public RevenueReport(JdbcClient jdbc, OfficeBooks books, OpsAudit audit, BillingService billing, Invoices invoices) {
        this.jdbc = jdbc;
        this.books = books;
        this.audit = audit;
        this.billing = billing;
        this.invoices = invoices;
    }

    /** Revenue collected per month (12 months, excluding VAT), monthly recurring revenue, unpaid invoices, and every invoice. */
    Map<String, Object> revenue() {
        YearMonth now = YearMonth.now(Riyadh.ZONE);
        Map<YearMonth, Map<String, BigDecimal>> months = new LinkedHashMap<>();
        for (int i = 11; i >= 0; i--) {
            Map<String, BigDecimal> m = new LinkedHashMap<>();
            for (String k : List.of("SUBSCRIPTION", "OVERAGE", "SETUP", "vat", "refunds")) m.put(k, BigDecimal.ZERO);
            months.put(now.minusMonths(i), m);
        }
        Instant since = now.minusMonths(11).atDay(1).atStartOfDay(Riyadh.ZONE).toInstant();
        List<Map<String, Object>> invoices = new ArrayList<>();
        BigDecimal mrr = BigDecimal.ZERO, unpaid = BigDecimal.ZERO;
        int paying = 0, unpaidCount = 0;

        for (OfficeOnBooks o : books.all()) {
            if (o.monthlyRevenue().signum() > 0) paying++;
            mrr = mrr.add(o.monthlyRevenue());
            List<Map<String, Object>> rows = TenantContext.call(o.id(), () -> jdbc.sql("""
                            select id, number, kind, plan, cycle, description, subtotal_halalas, vat_halalas, total_halalas,
                                   status, provider, created_at, paid_at, discount_halalas, promo_code,
                                   refunded_halalas, refunded_at, last_failure_reason, last_failure_at
                            from invoices order by created_at desc limit 200""")
                    .query((rs, n) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("id", rs.getObject(1, UUID.class));
                        m.put("officeId", o.id());
                        m.put("office", o.name());
                        m.put("number", rs.getString(2));
                        m.put("kind", rs.getString(3));
                        m.put("plan", rs.getString(4));
                        m.put("cycle", rs.getString(5));
                        m.put("description", rs.getString(6));
                        m.put("subtotal", sar(rs.getLong(7)));
                        m.put("vat", sar(rs.getLong(8)));
                        m.put("total", sar(rs.getLong(9)));
                        m.put("status", Invoice.Status.valueOf(rs.getString(10)));
                        m.put("provider", rs.getString(11));
                        m.put("createdAt", iso(rs.getTimestamp(12)));
                        m.put("paidAt", iso(rs.getTimestamp(13)));
                        m.put("discount", sar(rs.getLong(14)));
                        m.put("promoCode", rs.getString(15));
                        m.put("refunded", sar(rs.getLong(16)));
                        m.put("refundedAt", iso(rs.getTimestamp(17)));
                        // Ex-VAT part of the refund, for the month it was refunded in.
                        long total = rs.getLong(9);
                        long refundedSub = total <= 0 ? 0 : Math.round(rs.getLong(16) * (double) rs.getLong(7) / total);
                        m.put("refundedSubtotal", sar(refundedSub));
                        m.put("refundedVat", sar(rs.getLong(16) - refundedSub));
                        m.put("lastFailureReason", rs.getString(18));
                        m.put("lastFailureAt", iso(rs.getTimestamp(19)));
                        // Paid with Moyasar test cards (an internal office): shown, never counted as revenue.
                        m.put("test", PaymentGateways.TEST.equals(rs.getString(11)) || o.internal());
                        return m;
                    }).list());
            for (Map<String, Object> r : rows) {
                if (Boolean.TRUE.equals(r.get("test"))) continue;
                if (r.get("status") == Invoice.Status.DUE) {
                    unpaid = unpaid.add((BigDecimal) r.get("total"));
                    unpaidCount++;
                }
                // Collected in the month it was paid; a refund comes off in the month it was refunded (a credit note).
                if (((Invoice.Status) r.get("status")).collected() && r.get("paidAt") != null) {
                    Instant paid = Instant.parse((String) r.get("paidAt"));
                    Map<String, BigDecimal> m = paid.isBefore(since) ? null : months.get(YearMonth.from(paid.atZone(Riyadh.ZONE)));
                    if (m != null) {
                        String kind = (String) r.get("kind");
                        if (m.containsKey(kind)) m.merge(kind, (BigDecimal) r.get("subtotal"), BigDecimal::add);
                        m.merge("vat", (BigDecimal) r.get("vat"), BigDecimal::add);
                    }
                }
                if (r.get("refundedAt") != null) {
                    Instant at = Instant.parse((String) r.get("refundedAt"));
                    Map<String, BigDecimal> m = at.isBefore(since) ? null : months.get(YearMonth.from(at.atZone(Riyadh.ZONE)));
                    if (m != null) {
                        m.merge("refunds", (BigDecimal) r.get("refundedSubtotal"), BigDecimal::add);
                        m.merge("vat", ((BigDecimal) r.get("refundedVat")).negate(), BigDecimal::add);
                    }
                }
            }
            invoices.addAll(rows);
        }
        invoices.sort(Comparator.comparing((Map<String, Object> r) -> (String) r.get("createdAt")).reversed());

        List<Map<String, Object>> monthList = new ArrayList<>();
        months.forEach((ym, m) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", ym.toString());
            row.put("subscriptions", m.get("SUBSCRIPTION"));
            row.put("overage", m.get("OVERAGE"));
            row.put("setup", m.get("SETUP"));
            row.put("refunds", m.get("refunds"));
            row.put("total", m.get("SUBSCRIPTION").add(m.get("OVERAGE")).add(m.get("SETUP")).subtract(m.get("refunds")));
            row.put("vat", m.get("vat"));
            monthList.add(row);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mrr", mrr);
        out.put("arr", mrr.multiply(BigDecimal.valueOf(12)));
        out.put("payingOffices", paying);
        out.put("unpaidTotal", unpaid);
        out.put("unpaidCount", unpaidCount);
        out.put("months", monthList);
        out.put("invoices", invoices.size() > 500 ? invoices.subList(0, 500) : invoices);
        return out;
    }

    /** A payment that came outside the payment page (bank transfer): the invoice is paid and applied, and audited. */
    Map<String, Object> markPaid(UUID id, ManualPayment p) {
        if (p == null || p.officeId() == null) throw ApiException.badRequest("no_office", "المكتب مطلوب.");
        String note = p.note() == null || p.note().isBlank() ? null : p.note().trim();
        if (note == null) throw ApiException.badRequest("no_note", "اكتب مرجع التحويل أو ملاحظة للسجل.");
        boolean changed = TenantContext.call(p.officeId(), () -> billing.markPaidByOperator(id, note));
        Invoice inv = TenantContext.call(p.officeId(), () -> invoices.find(id)).orElseThrow();
        if (changed) {
            audit.record("INVOICE_PAID", p.officeId(), inv.number(), note);
        }
        return Map.of("id", id, "status", inv.status(), "changed", changed);
    }

    static BigDecimal sar(long halalas) {
        return BigDecimal.valueOf(halalas, 2);
    }

    private static String iso(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
