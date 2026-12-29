package sa.waslah.agent.admin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.auth.PasswordResetService;
import sa.waslah.agent.auth.SessionGuard;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Email;
import sa.waslah.agent.common.Mailer;

/** The people of any office: shut one out, let them back in, or give them a link to set a new password. */
@Service
public class UserAdmin {

    public record ResetLink(Boolean sendEmail) {
    }

    private final JdbcClient jdbc;
    private final OpsAudit audit;
    private final SessionGuard sessions;
    private final PasswordResetService resets;
    private final Mailer mailer;

    public UserAdmin(JdbcClient jdbc, OpsAudit audit, SessionGuard sessions, PasswordResetService resets, Mailer mailer) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.sessions = sessions;
        this.resets = resets;
        this.mailer = mailer;
    }

    Map<String, Object> disableUser(UUID id) {
        return setDisabled(id, true);
    }

    Map<String, Object> enableUser(UUID id) {
        return setDisabled(id, false);
    }

    private Map<String, Object> setDisabled(UUID id, boolean disabled) {
        UUID office = userOffice(id);
        jdbc.sql("update users set disabled_at = " + (disabled ? "now()" : "null") + " where id = ?").param(id).update();
        sessions.evictUser(id);
        audit.record(disabled ? "USER_DISABLED" : "USER_ENABLED", office, id.toString(), null);
        return Map.of("id", id, "disabled", disabled);
    }

    /** A 24-hour reset link to send the user (WhatsApp, or email when mail is set up). */
    Map<String, Object> resetLink(UUID id, ResetLink r) {
        UUID office = userOffice(id);
        PasswordResetService.Link link = resets.create(id, true);
        boolean emailed = false;
        if (r != null && Boolean.TRUE.equals(r.sendEmail())) {
            record Who(String email, String fullName) {
            }
            Who who = jdbc.sql("select email, full_name from users where id = ?").param(id)
                    .query((rs, n) -> new Who(rs.getString(1), rs.getString(2))).single();
            emailed = mailer.send(who.email(), PasswordResetService.SUBJECT, new Email(
                    "رابط من فريق حداء لتعيين كلمة مرور جديدة، صالح لمدة 24 ساعة.",
                    Email.greet(who.fullName()),
                    List.of("أرسل لك فريق حداء رابطاً لتعيين كلمة مرور جديدة لحسابك. الرابط صالح لمدة 24 ساعة ويُستخدم مرة واحدة."),
                    new Email.Button("تعيين كلمة مرور جديدة", link.url()),
                    "إذا لم تطلب ذلك من فريق حداء فتواصل معنا على support@hidaaco.com."));
        }
        audit.record("RESET_LINK", office, id.toString(), emailed ? "emailed" : "shown");
        return Map.of("url", link.url(), "expiresAt", link.expiresAt().toString(), "emailed", emailed);
    }

    private UUID userOffice(UUID userId) {
        return jdbc.sql("select office_id from users where id = ?").param(userId).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("no_user", "المستخدم غير موجود."));
    }
}
