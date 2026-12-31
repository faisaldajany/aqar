package sa.waslah.agent.listing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;

/**
 * القسط التقريبي: about how much a month, on the rate, years and down payment the office wrote. The office is not a lender, so it
 * is never an offer: every estimate carries what it is based on and who decides the real one, and there is none until the
 * office fills its numbers. Runs as the office.
 */
@Service
public class Installments {

    /** @param rate yearly profit rate in percent; @param down the least down payment in percent */
    public record Terms(BigDecimal rate, int years, int down) {
    }

    public record Estimate(BigDecimal price, BigDecimal down, int years, BigDecimal rate, BigDecimal monthly) {
    }

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100), MAX_RATE = BigDecimal.valueOf(30);

    private final JdbcClient jdbc;
    private final PlanLimits plans;

    Installments(JdbcClient jdbc, PlanLimits plans) {
        this.jdbc = jdbc;
        this.plans = plans;
    }

    /** What the office wrote; empty when it gives no estimates. */
    public Optional<Terms> terms() {
        return plans.has(PlanLimits.Feature.INSTALLMENTS) ? stored() : Optional.empty();
    }

    private Optional<Terms> stored() {
        return jdbc.sql("select finance_rate, finance_years, finance_down from offices where finance_rate is not null and finance_years is not null and finance_down is not null")
                .query((rs, n) -> new Terms(rs.getBigDecimal(1), rs.getInt(2), rs.getInt(3))).optional();
    }

    /** @param t null: no more estimates */
    void set(Terms t) {
        if (t != null) {
            plans.require(PlanLimits.Feature.INSTALLMENTS);
            if (t.rate() == null || t.rate().signum() <= 0 || t.rate().compareTo(MAX_RATE) > 0) throw ApiException.badRequest("bad_rate", "نسبة الربح السنوية أكبر من 0 وحتى 30");
            if (t.years() < 1 || t.years() > 30) throw ApiException.badRequest("bad_years", "المدة من سنة إلى 30 سنة");
            if (t.down() < 0 || t.down() > 90) throw ApiException.badRequest("bad_down", "الدفعة الأولى من 0 إلى 90%");
        }
        jdbc.sql("update offices set finance_rate = ?::numeric, finance_years = ?::int, finance_down = ?::int")
                .params(t == null ? null : t.rate(), t == null ? null : t.years(), t == null ? null : t.down()).update();
    }

    /** @param down what the customer would pay first, or null; never less than the office's least */
    public static Estimate estimate(BigDecimal price, Terms t, BigDecimal down, Integer years) {
        BigDecimal least = price.multiply(BigDecimal.valueOf(t.down())).divide(HUNDRED, 0, RoundingMode.HALF_UP);
        BigDecimal first = down == null || down.compareTo(least) < 0 ? least : down.min(price);
        int y = years == null || years < 1 ? t.years() : Math.min(years, 30);
        double r = t.rate().doubleValue() / 1200, loan = price.subtract(first).doubleValue();
        double monthly = loan * r / (1 - Math.pow(1 + r, -12 * y));
        // To the nearest 10: an exact riyal would look like an offer.
        return new Estimate(price, first, y, t.rate(), BigDecimal.valueOf(Math.round(monthly / 10) * 10));
    }

    /** What the model is told, and the words that go under its reply whatever it writes. */
    public static ObjectNode forAgent(ObjectMapper json, Estimate e) {
        String rate = e.rate().stripTrailingZeros().toPlainString();
        return json.createObjectNode().put("price_sar", e.price()).put("down_payment_sar", e.down()).put("years", e.years()).put("monthly_sar", e.monthly())
                .put("note", "اذكر القسط بكلمة «تقريبا» مع الدفعة الأولى والمدة. التنبيه يضاف تحت ردك تلقائيا، فلا تكتبه. لا تقل إنه مناسب له ولا إنه سيُقبل.")
                .put("notice", "القسط تقدير من المكتب على ربح " + rate + "% سنويا، وليس عرض تمويل. القسط النهائي والقبول عند جهة التمويل")
                .put("notice_en", "This is the office's estimate at " + rate + "% a year, not a financing offer. The lender decides the final instalment and approval");
    }

    /** For the office's page: what a property of this price would show. */
    String example(Terms t) {
        Estimate e = estimate(BigDecimal.valueOf(1_000_000), t, null, null);
        return "عقار بـ1,000,000 ريال: دفعة أولى " + Money.riyals(e.down()) + " وقسط شهري تقريبا " + Money.riyals(e.monthly());
    }

    Optional<Terms> forPage() {
        return stored();
    }
}
