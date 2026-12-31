package sa.waslah.agent.rental;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.text.Words;

/**
 * المستأجر طالع: the tenant's answer to «تجدد؟». One who is leaving is a home to let again, weeks before it is empty, so the
 * office hears at once and has the next ad ready. Anything that is not plainly one or the other is only passed on.
 */
@Component
public class TenantAnswers implements IncomingText {

    enum Answer { RENEW, LEAVE }

    /** A rental whose tenant is leaving and whose next ad is not made yet. */
    public record Leaving(UUID rental, String title, LocalDate endsOn, BigDecimal annualRent) {
    }

    private static final Pattern LEAVE = Pattern.compile("(?:^|\\s)(?:(?:ما|مو|مب|ماني|لن)\\s*(?:(?:ابي|ابغي|ابغى|ودي|راح|ناوي|بنجدد|بجدد)\\s*)?(?:اجدد|نجدد|بجدد|بنجدد|التجديد|تجديد|مجدد|مجددين)|(?:ب|(?:راح|ناوي|ابي|ابغي|ابغى|ودي)\\s*)(?:اطلع|نطلع|اخلي|نخلي|انتقل|ننتقل)|لا\\s*ارغب|عدم\\s*التجديد)");
    private static final Pattern RENEW = Pattern.compile("(?:نعم|ايه|اي|اكيد|تمام|ان شاء الله)?\\s*(?:ابي|ابغي|ابغى|ودي|راح|بنجدد|بجدد|ارغب)?\\s*(?:في\\s*|ب)?(?:اجدد|نجدد|جددوا|جدد|التجديد|بجدد|بنجدد|نعم)(?:\\s*(?:العقد|سنة|سنه|ان شاء الله))*[\\s.!]*");
    /** «ما أجدد إلا إذا نزل الإيجار» is a negotiation, not a goodbye. */
    private static final Pattern IF = Pattern.compile("(?:^|\\s)(?:الا|اذا|لو|بس|لكن|ممكن|يمكن)(?:\\s|$)|[؟?]");

    private final JdbcClient jdbc;
    private final OfficeAlerts alerts;

    TenantAnswers(JdbcClient jdbc, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.alerts = alerts;
    }

    static Optional<Answer> read(String body) {
        String t = body == null ? "" : Words.plain(body).replaceAll("[أإآ]", "ا").trim();
        if (t.length() > 120 || IF.matcher(t).find()) return Optional.empty();
        if (LEAVE.matcher(t).find()) return Optional.of(Answer.LEAVE);
        return RENEW.matcher(t).matches() ? Optional.of(Answer.RENEW) : Optional.empty();
    }

    /** Kept only when it is clear which contract they mean. */
    @Override
    public void received(Text t) {
        Answer a = read(t.body()).orElse(null);
        if (a == null) return;
        record Rental(UUID id, String title, String tenant) {
        }
        List<Rental> theirs = jdbc.sql("""
                        select id, title, tenant_name from rentals
                        where tenant_phone = ? and ended_at is null and tenant_reminded_at > now() - interval '7 days'""").param(t.from())
                .query((rs, n) -> new Rental(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
        if (theirs.size() != 1) return;
        Rental r = theirs.get(0);
        int changed = jdbc.sql("update rentals set tenant_answer = ?, tenant_answered_at = now() where id = ? and tenant_answer is distinct from ?")
                .params(a.name(), r.id(), a.name()).update();
        if (changed > 0 && a == Answer.LEAVE) {
            alerts.raise(t.office(), "TENANT_LEAVING", r.id(), "المستأجر " + r.tenant() + " ما يبي يجدد «" + r.title() + "». جهزنا لك الإعلان الجديد", "leaving-" + r.id() + "-" + t.message());
        }
    }

    /** Which contracts are ending with nobody after them. Runs as the office. */
    public List<Leaving> leaving() {
        return jdbc.sql("""
                        select id, title, ends_on, annual_rent from rentals
                        where tenant_answer = 'LEAVE' and next_listing_id is null and ended_at is null order by ends_on limit 200""")
                .query((rs, n) -> new Leaving(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4))).list();
    }

    /** The ad for the next tenant was made. */
    public void advertised(UUID rental, UUID listing) {
        if (jdbc.sql("update rentals set next_listing_id = (select id from listings where id = ?) where id = ? and ended_at is null").params(listing, rental).update() == 0) {
            throw ApiException.notFound("no_rental", "العقد غير موجود");
        }
    }
}
