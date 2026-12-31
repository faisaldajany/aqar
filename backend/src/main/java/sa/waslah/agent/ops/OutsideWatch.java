package sa.waslah.agent.ops;

import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.Mailer;
import sa.waslah.agent.outside.Outside;

/**
 * Keeps what {@link Outside} reports, and tells the team by email what will not fix itself: a refused key or a reached limit
 * at once, a service that is down after several failures. Once a day for each.
 */
@Service
public class OutsideWatch implements Outside.Listener {

    private static final Logger log = LoggerFactory.getLogger(OutsideWatch.class);
    static final int DOWN_ENOUGH = 5;

    public record Trouble(Outside.Service service, String serviceName, Outside.Cause cause, String meaning, String toDo, String day, String detail, int times, String lastAt) {
    }

    private final JdbcClient jdbc;
    private final Mailer mailer;
    private final String team;
    private final TransactionTemplate own;

    OutsideWatch(JdbcClient jdbc, Mailer mailer, @Value("${waslah.support.forward-to:}") String team, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.mailer = mailer;
        this.team = team;
        // The work that saw the failure is often rolled back; this is not.
        this.own = new TransactionTemplate(transactions);
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Outside.listen(this);
    }

    @Override
    public void failed(Outside.Service service, Outside.Cause cause, String detail) {
        String said = detail.length() > 500 ? detail.substring(0, 500) : detail;
        Boolean tell = own.execute(s -> {
            int times = jdbc.sql("""
                            insert into outside_errors (service, cause, detail) values (?, ?, ?)
                            on conflict (service, cause, day) do update set times = outside_errors.times + 1, last_at = now(), detail = excluded.detail
                            returning times""").params(service.name(), cause.name(), said).query(Integer.class).single();
            if (times == 1) jdbc.sql("delete from outside_errors where day < current_date - 30").update();
            if (cause == Outside.Cause.REFUSED || (cause == Outside.Cause.DOWN && times < DOWN_ENOUGH)) return false;
            return jdbc.sql("update outside_errors set told_at = now() where service = ? and cause = ? and day = current_date and told_at is null")
                    .params(service.name(), cause.name()).update() == 1;
        });
        if (!Boolean.TRUE.equals(tell)) return;
        log.error("{} {}: {}", service, cause, said); // an error, so it reaches Sentry too
        if (service != Outside.Service.EMAIL && team != null && !team.isBlank()) {
            mailer.send(team, "حداء: " + name(service) + "، " + meaning(cause), name(service) + ": " + meaning(cause) + "\n\n" + toDo(service, cause)
                    + "\n\nما قالته الخدمة:\n" + said + "\n\nالتفاصيل في /ops\n");
        }
    }

    public List<Trouble> recent() {
        return jdbc.sql("select service, cause, day, detail, times, last_at from outside_errors where last_at > now() - make_interval(days => ?) order by last_at desc")
                .param((int) Duration.ofDays(7).toDays())
                .query((rs, n) -> {
                    Outside.Service s = Outside.Service.valueOf(rs.getString(1));
                    Outside.Cause c = Outside.Cause.valueOf(rs.getString(2));
                    return new Trouble(s, name(s), c, meaning(c), toDo(s, c), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getTimestamp(6).toInstant().toString());
                }).list();
    }

    static String name(Outside.Service s) {
        return switch (s) {
            case META -> "واتساب (Meta)";
            case GEMINI -> "الذكاء الاصطناعي (Gemini)";
            case MOYASAR -> "الدفع (Moyasar)";
            case EMAIL -> "البريد";
        };
    }

    static String meaning(Outside.Cause c) {
        return switch (c) {
            case KEY -> "المفتاح مرفوض";
            case LIMIT -> "وصل الحد";
            case DOWN -> "ما يرد";
            case REFUSED -> "رفض طلبا";
        };
    }

    static String toDo(Outside.Service s, Outside.Cause c) {
        return switch (c) {
            case KEY -> switch (s) {
                case GEMINI -> "حدث gemini-api-key في Secret Manager، والوكيل يحول العملاء للمكاتب حتى ذلك.";
                case MOYASAR -> "حدث مفتاح ميسر في Secret Manager، وما تفتح صفحة الدفع حتى ذلك.";
                case META -> "راجع التطبيق والصلاحيات في developers.facebook.com.";
                case EMAIL -> "راجع MAIL_USERNAME و MAIL_PASSWORD.";
            };
            case LIMIT -> s == Outside.Service.GEMINI ? "ارفع حد الصرف لمشروع Gemini من Google AI Studio، والوكيل يحول العملاء للمكاتب حتى ذلك." : "راجع حدود الحساب عند الخدمة.";
            case DOWN -> "غالبا يرجع لحاله. إذا طال، راجع صفحة حالة الخدمة.";
            case REFUSED -> "طلب واحد ما انقبل.";
        };
    }
}
