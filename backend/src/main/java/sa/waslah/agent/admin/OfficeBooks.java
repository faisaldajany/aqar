package sa.waslah.agent.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.Cycle;
import sa.waslah.agent.billing.Invoices;
import sa.waslah.agent.billing.PaymentGateways;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.SubscriptionStatus;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;

/** Every office with what it pays. Invoices and usage are tenant data, so each office is read under its own tenant; with hundreds
 * of offices this is still a few hundred small queries. */
@Component
public class OfficeBooks {

    private final Offices offices;
    private final JdbcClient jdbc;
    private final PaymentGateways gateways;

    public OfficeBooks(Offices offices, JdbcClient jdbc, PaymentGateways gateways) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.gateways = gateways;
    }

    List<OfficeOnBooks> all() {
        List<OfficeOnBooks> out = new ArrayList<>();
        for (UUID id : offices.ids()) {
            TenantContext.call(id, () -> jdbc.sql("""
                            select name, subscription_status, plan, billing_cycle, suspended_at, created_at from offices""")
                    .query((rs, n) -> new OfficeOnBooks(id, rs.getString(1), SubscriptionStatus.valueOf(rs.getString(2)), PlanLimits.Plan.valueOf(rs.getString(3)),
                            Cycle.valueOf(rs.getString(4)), rs.getTimestamp(5) != null, rs.getTimestamp(6).toInstant(),
                            gateways.mode(id) == PaymentGateways.Mode.TEST))
                    .optional()).ifPresent(out::add);
        }
        return out;
    }
}
