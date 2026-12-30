package sa.waslah.agent.agent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.customers.Payment;
import sa.waslah.agent.listing.Purpose;

/** What a customer wants, as far as they have said. */
@Component
class Leads {

    record Lead(Purpose purpose, String propertyType, String districts, BigDecimal budgetMax, Payment payment, String timeline) {

        /** What to ask next, in the words of the tool's answer. */
        List<String> unknown() {
            List<String> out = new ArrayList<>();
            if (purpose == null) out.add("purpose");
            if (propertyType == null) out.add("property_type");
            if (districts == null) out.add("districts");
            if (budgetMax == null) out.add("budget");
            if (payment == null) out.add("payment");
            if (timeline == null) out.add("timeline");
            return out;
        }

        String firstDistrict() {
            return districts == null ? null : districts.split("[,،]")[0].trim();
        }

        /** One line for whoever takes the customer over. */
        String line() {
            List<String> parts = new ArrayList<>();
            if (purpose != null) parts.add(purpose.wants);
            if (propertyType != null) parts.add(propertyType);
            if (districts != null) parts.add(districts);
            if (budgetMax != null) parts.add("حتى " + budgetMax.stripTrailingZeros().toPlainString() + " ريال");
            if (payment != null) parts.add(payment.arabic);
            if (timeline != null) parts.add(timeline);
            return parts.isEmpty() ? "لم تُجمع تفاصيل بعد" : String.join(" · ", parts);
        }
    }

    private final JdbcClient jdbc;

    Leads(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Lead of(UUID conversation) {
        return jdbc.sql("select purpose, property_type, districts, budget_max, payment, timeline from leads where conversation_id = ?")
                .param(conversation)
                .query((rs, n) -> new Lead(Stored.as(Purpose.class, rs.getString(1)), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                        Payment.of(rs.getString(5)), rs.getString(6)))
                .optional()
                .orElse(new Lead(null, null, null, null, null, null));
    }
}
