package sa.waslah.agent.listing;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;

/** A marketer stops working for the office: their login ends, and the office hears what they leave behind. */
@Service
class MarketerLeaving {

    private final MarketerStore marketers;
    private final MarketerLogins logins;
    private final OfficeAlerts alerts;
    private final JdbcClient jdbc;

    MarketerLeaving(MarketerStore marketers, MarketerLogins logins, OfficeAlerts alerts, JdbcClient jdbc) {
        this.marketers = marketers;
        this.logins = logins;
        this.alerts = alerts;
        this.jdbc = jdbc;
    }

    void stop(UUID id) {
        marketers.deactivate(id);
        logins.revoke(id);
        List<String> left = new ArrayList<>();
        int viewings = count("select count(*) from bookings where marketer_id = ? and status in ('CONFIRMED', 'PENDING_APPROVAL') and starts_at > now()", id);
        int waiting = count("select count(*) from handoffs where marketer_id = ? and status = 'OPEN'", id);
        if (viewings > 0) left.add("معاينات قادمة: " + viewings);
        if (waiting > 0) left.add("عملاء ينتظرون رده: " + waiting);
        if (left.isEmpty()) return;
        marketers.find(id).ifPresent(m -> alerts.raise(TenantContext.require(), viewings > 0 ? "MARKETER_LEFT_VIEWINGS" : "MARKETER_LEFT_CUSTOMERS", id,
                "أوقفت " + m.name() + " وباقي معه " + String.join("، ", left) + ". حولها لغيره", "left-" + id));
    }

    private int count(String sql, UUID marketer) {
        return jdbc.sql(sql).param(marketer).query(Integer.class).single();
    }
}
