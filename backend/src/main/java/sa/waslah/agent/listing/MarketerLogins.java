package sa.waslah.agent.listing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.auth.PasswordResetService;
import sa.waslah.agent.auth.SessionGuard;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;

/**
 * A marketer's own login: the office gives an email, the marketer gets a link to choose a password, and from then on
 * sees only their own customers (see MarketerAccess and the marketer_scope policies). The users table is outside
 * row-level security, so every query here names the office.
 */
@RestController
public class MarketerLogins {

    public record Invite(@NotBlank @Email @Size(max = 200) String email) {
    }

    private final JdbcClient jdbc;
    private final MarketerStore marketers;
    private final PasswordEncoder passwords;
    private final PasswordResetService links;
    private final SessionGuard sessions;
    private final sa.waslah.agent.billing.PlanLimits plans;
    private final TransactionTemplate tx;

    public MarketerLogins(JdbcClient jdbc, MarketerStore marketers, PasswordEncoder passwords, PasswordResetService links,
                          SessionGuard sessions, TransactionTemplate tx,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.marketers = marketers;
        this.passwords = passwords;
        this.links = links;
        this.sessions = sessions;
        this.tx = tx;
    }

    /** One per marketer that has a login; {@code active} once they have chosen a password. */
    @GetMapping("/api/marketers/logins")
    List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select marketer_id, email, password_changed_at is not null, last_login_at from users
                        where office_id = ? and role = 'MARKETER' and marketer_id is not null""")
                .param(TenantContext.require())
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("marketerId", rs.getObject(1, UUID.class));
                    m.put("email", rs.getString(2));
                    m.put("active", rs.getBoolean(3));
                    m.put("lastLoginAt", rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant().toString());
                    return m;
                }).list();
    }

    /** Invites the marketer, or sends the invitation again (to a new address if it changed before they accepted). */
    @PostMapping("/api/marketers/{id}/login")
    List<Map<String, Object>> invite(@PathVariable UUID id, @Valid @RequestBody Invite r) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.MARKETER_LOGINS);
        UUID office = TenantContext.require();
        MarketerStore.Marketer m = marketers.find(id).filter(MarketerStore.Marketer::active)
                .orElseThrow(() -> ApiException.notFound("no_marketer", "المسوق غير موجود"));
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        String officeName = jdbc.sql("select name from offices").query(String.class).single();
        UUID user;
        try {
            user = tx.execute(s -> {
                if (jdbc.sql("select exists(select 1 from users where marketer_id = ? and office_id = ? and password_changed_at is not null)")
                        .params(id, office).query(Boolean.class).single()) {
                    throw ApiException.conflict("login_active", "لهذا المسوق دخول فعال. أوقف دخوله أولا إذا أردت تغيير بريده");
                }
                remove(id, office);
                UUID u = UUID.randomUUID();
                // Nobody knows this password; the invitation link sets the real one.
                jdbc.sql("""
                                insert into users (id, office_id, email, password_hash, full_name, role, marketer_id)
                                values (?, ?, ?, ?, ?, 'MARKETER', ?)""")
                        .params(u, office, email, passwords.encode(UUID.randomUUID().toString()), m.name(), id).update();
                return u;
            });
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("email_taken", "هذا البريد مسجل في حداء. استخدم بريدا آخر للمسوق");
        }
        links.invite(user, email, m.name(), officeName);
        return list();
    }

    /** Ends the marketer's login at once; the marketer and their customers stay. */
    @DeleteMapping("/api/marketers/{id}/login")
    List<Map<String, Object>> revoke(@PathVariable UUID id) {
        UUID office = TenantContext.require();
        tx.executeWithoutResult(s -> remove(id, office));
        sessions.evictAll();
        return list();
    }

    private void remove(UUID marketer, UUID office) {
        for (String child : List.of("password_resets", "email_confirmations")) {
            jdbc.sql("delete from " + child + " where user_id in (select id from users where marketer_id = ? and office_id = ? and role = 'MARKETER')")
                    .params(marketer, office).update();
        }
        jdbc.sql("delete from users where marketer_id = ? and office_id = ? and role = 'MARKETER'").params(marketer, office).update();
    }
}
