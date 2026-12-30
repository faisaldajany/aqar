package sa.waslah.agent.affiliate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.BackgroundWork;
import sa.waslah.agent.common.Email;
import sa.waslah.agent.common.Mailer;

/** Letting a marketer into their page: the invitation, and a new password. */
@Service
public class AffiliateInvites {

    private static final Logger log = LoggerFactory.getLogger(AffiliateInvites.class);

    public record Invite(String url, boolean emailed) {
    }

    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "partner-mail");
        t.setDaemon(true);
        return t;
    });

    private final JdbcClient jdbc;
    private final Affiliates affiliates;
    private final PartnerAuth auth;
    private final Mailer mailer;

    public AffiliateInvites(JdbcClient jdbc, Affiliates affiliates, PartnerAuth auth, Mailer mailer) {
        this.jdbc = jdbc;
        this.affiliates = affiliates;
        this.auth = auth;
        this.mailer = mailer;
    }

    /** Emails the marketer a link to set their password (valid 7 days); the team also gets the link to send it themselves. */
    public Invite invite(UUID id) {
        Map<String, Object> a = affiliates.require(id);
        if (!Boolean.TRUE.equals(a.get("active"))) throw ApiException.conflict("partner_disabled", "فعّل المسوّق أولاً.");
        PartnerAuth.Link link = auth.link(id, true);
        boolean first = !Boolean.TRUE.equals(a.get("hasPassword"));
        Email email = new Email("دعوة إلى بوابة مسوّقي حداء", Email.greet((String) a.get("fullName")), List.of(
                first ? "أضافك فريق حداء مسوّقاً بالعمولة. من بوابة المسوّقين ترى أكوادك، والمكاتب التي اشتركت بها، وعمولتك من كل دفعة."
                        : "هذا رابط لتعيين كلمة مرور جديدة لبوابة مسوّقي حداء.",
                "عمولتك: " + ((BigDecimal) a.get("commissionPercent")).stripTrailingZeros().toPlainString() + "٪ مما يدفعه المكتب قبل الضريبة، على كل دفعة تتم بكودك."),
                new Email.Button(first ? "أنشئ كلمة المرور" : "عيّن كلمة المرور", link.url()),
                "الرابط صالح لمدة 7 أيام ولمرة واحدة. بعدها تدخل بوابة المسوّقين ببريدك وكلمة المرور.");
        boolean emailed = mailer.configured() && mailer.send((String) a.get("email"), "دعوة إلى بوابة مسوّقي حداء", email);
        return new Invite(link.url(), emailed);
    }

    /** "Forgot password": emails a 1-hour link if the address is an active marketer's. Says nothing either way. */
    public void forgot(String email) {
        String e = PartnerAuth.normalizeEmail(email);
        thread.execute(BackgroundWork.track(() -> {
            try {
                jdbc.sql("select id, full_name from affiliates where email = ? and active").param(e)
                        .query((rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2)}).optional()
                        .ifPresent(r -> {
                            PartnerAuth.Link link = auth.link((UUID) r[0], false);
                            mailer.send(e, "تعيين كلمة مرور بوابة المسوّقين — حداء", new Email(
                                    "رابط تعيين كلمة مرور بوابة مسوّقي حداء، صالح لمدة ساعة.", Email.greet((String) r[1]),
                                    List.of("طلبت تعيين كلمة مرور جديدة لبوابة مسوّقي حداء."),
                                    new Email.Button("عيّن كلمة المرور", link.url()),
                                    "إذا لم تطلب ذلك فتجاهل هذه الرسالة؛ كلمة مرورك الحالية تبقى كما هي."));
                        });
            } catch (RuntimeException ex) {
                log.warn("Partner reset email not sent: {}", ex.getMessage());
            }
        }));
    }
}
