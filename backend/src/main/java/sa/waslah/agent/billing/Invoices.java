package sa.waslah.agent.billing;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Stored;

/** The office's invoices as they are kept. Everything except {@link #officeForProviderRef} runs under the office's tenant. */
@Component
public class Invoices {

    private static final String SELECT = """
            select id, number, kind, plan, cycle, description, period_start, period_end, subtotal_halalas, vat_halalas,
                   total_halalas, status, provider, provider_ref, pay_url, created_at, paid_at, discount_halalas,
                   promo_code, refunded_halalas, refunded_at, last_failure_reason, last_failure_at from invoices""";

    private final JdbcClient jdbc;

    public Invoices(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Invoice require(UUID id) {
        return find(id).orElseThrow(() -> ApiException.notFound("no_invoice", "الفاتورة غير موجودة."));
    }

    UUID officeOf(UUID id) {
        return jdbc.sql("select office_id from invoices where id = ?").param(id).query((rs, n) -> rs.getObject(1, UUID.class)).single();
    }

    /** An unpaid subscription invoice for the same choice whose payment page still works. */
    Optional<Invoice> open(PlanLimits.Plan plan, Cycle cycle, long discount, long vat, String provider) {
        return jdbc.sql(SELECT + " where kind = 'SUBSCRIPTION' and status = 'DUE' and plan = ? and cycle = ? "
                        + "and discount_halalas = ? and vat_halalas = ? and provider = ? and " + PayPages.STILL_GOOD + " order by created_at desc limit 1")
                .params(plan.name(), cycle.name(), discount, vat, provider).query(Invoices::map).optional();
    }

    /** The latest few that have a payment page and are not known to be paid; a voided one can still have been paid. */
    List<UUID> unpaidWithPage() {
        return jdbc.sql("select id from invoices where status in ('DUE', 'VOID') and provider_ref is not null and created_at > now() - interval '10 days' order by created_at desc limit 5")
                .query(UUID.class).list();
    }

    public List<Invoice> list() {
        return jdbc.sql(SELECT + " order by created_at desc limit 50").query(Invoices::map).list();
    }

    public Optional<Invoice> find(UUID id) {
        return jdbc.sql(SELECT + " where id = ?").param(id).query(Invoices::map).optional();
    }

    /** Payment notifications arrive without a session; this table maps the provider's id back to the office. */
    public Optional<UUID[]> officeForProviderRef(String providerRef) {
        return jdbc.sql("select office_id, invoice_id from billing_refs where provider_ref = ?").param(providerRef)
                .query((rs, n) -> new UUID[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}).optional();
    }

    private static Invoice map(ResultSet rs, int n) throws SQLException {
        Date ps = rs.getDate("period_start"), pe = rs.getDate("period_end");
        Timestamp paid = rs.getTimestamp("paid_at"), refunded = rs.getTimestamp("refunded_at"),
                failed = rs.getTimestamp("last_failure_at");
        return new Invoice(rs.getObject("id", UUID.class), rs.getString("number"), Invoice.Kind.valueOf(rs.getString("kind")), rs.getString("plan"),
                Stored.as(Cycle.class, rs.getString("cycle")), rs.getString("description"), ps == null ? null : ps.toLocalDate(),
                pe == null ? null : pe.toLocalDate(), rs.getLong("subtotal_halalas"), rs.getLong("vat_halalas"),
                rs.getLong("total_halalas"), Invoice.Status.valueOf(rs.getString("status")), rs.getString("provider"), rs.getString("provider_ref"),
                rs.getString("pay_url"), rs.getTimestamp("created_at").toInstant(), paid == null ? null : paid.toInstant(),
                rs.getLong("discount_halalas"), rs.getString("promo_code"), rs.getLong("refunded_halalas"),
                refunded == null ? null : refunded.toInstant(), rs.getString("last_failure_reason"),
                failed == null ? null : failed.toInstant());
    }
}
