package sa.waslah.agent.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.whatsapp.WaTemplates;

/**
 * «جاي؟»: the customer's answer to a viewing's reminder, from its buttons or typed. Whoever says they are coming shows as
 * confirmed on the marketer's day; whoever wants another time is told to the office before anyone drives there, and the
 * agent goes on to offer them one.
 */
@Component
public class ViewingAnswers implements IncomingText {

    static final List<String> BUTTONS = List.of(WaTemplates.COMING, WaTemplates.ANOTHER_TIME);

    /** The whole message, so «جاي من جدة» or «جاي أسأل» is not taken for a yes. */
    private static final Pattern COMING = Pattern.compile("^\\s*(?:نعم |ايه |إيه |اي |أكيد |اكيد )?(?:انا |أنا )?جا[يى]{1,2}(?:ن)?(?: (?:ان|إن) شاء الله)?[\\s.!،]*$");

    /** @param when the viewing they are coming to */
    public record Yes(String listing, Instant when) {

        /** «اليوم الساعة 5:00 م». */
        public String day() {
            return SlotEngine.dayLabel(when, Riyadh.today()) + " الساعة " + SlotEngine.time(when.atZone(Riyadh.ZONE).toLocalTime());
        }
    }

    private final JdbcClient jdbc;
    private final OfficeAlerts alerts;

    ViewingAnswers(JdbcClient jdbc, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.alerts = alerts;
    }

    static boolean saysComing(String text) {
        return text != null && COMING.matcher(text).matches();
    }

    /** Keeps the answer for their next viewing. Runs as the office, whether or not the agent is answering in the chat. */
    @Override
    public void received(Text t) {
        if (saysComing(t.body())) keep(t, "coming_at = now(), change_asked_at = null");
        else if (WaTemplates.ANOTHER_TIME.equals(t.body().trim())) {
            keep(t, "change_asked_at = now(), coming_at = null").ifPresent(b -> alerts.raise(t.office(), "VIEWING_CHANGE", t.conversation(),
                    (b.customer() == null ? "عميل" : b.customer()) + " يبي وقت ثاني لمعاينة «" + b.listing() + "»"
                            + (b.marketer() == null ? "" : " مع " + b.marketer()), "change-" + b.id()));
        }
    }

    private record Asked(UUID id, String listing, String customer, String marketer) {
    }

    private Optional<Asked> keep(Text t, String answer) {
        return jdbc.sql("update bookings b set answer_message_id = ?, " + answer + """
                         from listings l where l.id = b.listing_id and b.id = (
                            select x.id from bookings x where x.conversation_id = ? and x.status = 'CONFIRMED' and x.starts_at > now()
                            order by x.starts_at limit 1)
                        returning b.id, l.title, b.customer_name, (select m.name from marketers m where m.id = b.marketer_id)""")
                .params(t.message(), t.conversation())
                .query((rs, n) -> new Asked(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4))).optional();
    }

    /** The viewing this message said yes to, if it did. */
    public Optional<Yes> yes(UUID message) {
        return jdbc.sql("select l.title, b.starts_at from bookings b join listings l on l.id = b.listing_id where b.answer_message_id = ? and b.coming_at is not null")
                .param(message).query((rs, n) -> new Yes(rs.getString(1), rs.getTimestamp(2).toInstant())).optional();
    }
}
