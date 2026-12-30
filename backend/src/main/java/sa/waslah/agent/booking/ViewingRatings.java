package sa.waslah.agent.booking;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Digits;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;

/**
 * The customer's answer to «كيف كانت زيارتك؟ قيّمها من 1 إلى 5». Only their first message after that question counts, and
 * only if it starts with the number, so «5 العصر» or «3 غرف» is not taken for a rating.
 */
@Component
public class ViewingRatings implements IncomingText {

    public record Rating(int stars, String note, String listing) {
    }

    private static final Pattern STARS = Pattern.compile("^\\s*([1-5])\\s*(?:(?:/|من)\\s*5)?\\s*(?:نجوم|نجمات|نجمة|stars?)?(?=$|[\\s،,.!:؛-])[\\s،,.!:؛-]*(.*)$",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_A_NOTE = Pattern.compile("^(?:\\d|غرف|ملايين|مليون|الاف|آلاف|ألف|الف|ايام|أيام|يوم|شهور|أشهر|سنوات|العصر|المغرب|العشاء|الصباح|الظهر|الليل|مساء|صباح|(?:ص|م|pm|am)(?=$|\\s)|rooms?|bed).*",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private final JdbcClient jdbc;
    private final OfficeAlerts alerts;

    public ViewingRatings(JdbcClient jdbc, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.alerts = alerts;
    }

    static Optional<Rating> read(String text) {
        if (text == null) return Optional.empty();
        Matcher m = STARS.matcher(Digits.latin(text));
        if (!m.matches()) return Optional.empty();
        String note = m.group(2).trim();
        if (NOT_A_NOTE.matcher(note).matches()) return Optional.empty();
        return Optional.of(new Rating(Integer.parseInt(m.group(1)), note.isEmpty() ? null : note.length() > 1000 ? note.substring(0, 1000) : note, null));
    }

    /** Keeps the rating if this message is one. Runs as the office, whether or not the agent is answering in the chat. */
    @Override
    public void received(Text t) {
        Rating r = read(t.body()).orElse(null);
        if (r == null) return;
        jdbc.sql("""
                        update bookings b set rating = ?, rating_note = ?, rated_at = now(), rating_message_id = ?
                        from listings l
                        where l.id = b.listing_id and b.id = (
                            select x.id from bookings x where x.conversation_id = ? and x.follow_up_at > now() - interval '3 days' and x.rating is null
                              and not exists (select 1 from messages m where m.conversation_id = x.conversation_id and m.direction = 'IN'
                                              and m.id <> ? and m.created_at > x.follow_up_at)
                            order by x.follow_up_at desc limit 1)
                        returning b.id, l.title, coalesce((select m.name from marketers m where m.id = b.marketer_id), '')""")
                .params(r.stars(), r.note(), t.message(), t.conversation(), t.message())
                .query((rs, n) -> {
                    if (r.stars() <= 2) {
                        String with = rs.getString(3).isEmpty() ? "" : " مع " + rs.getString(3);
                        alerts.raise(t.office(), "LOW_RATING", t.conversation(), "عميل قيم معاينة «" + rs.getString(2) + "»" + with + " بـ" + r.stars() + " من 5"
                                + (r.note() == null ? "" : ": " + r.note()), "rating-" + rs.getString(1));
                    }
                    return null;
                }).list();
    }

    /** The rating this message gave, if it did. */
    public Optional<Rating> of(UUID message) {
        return jdbc.sql("select b.rating, b.rating_note, l.title from bookings b join listings l on l.id = b.listing_id where b.rating_message_id = ?")
                .param(message).query((rs, n) -> new Rating(rs.getInt(1), rs.getString(2), rs.getString(3))).optional();
    }
}
