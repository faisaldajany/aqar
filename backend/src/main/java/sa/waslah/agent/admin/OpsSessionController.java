package sa.waslah.agent.admin;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Mailer;
import sa.waslah.agent.common.RateLimiter;

/** Signing in and out of the operator console. */
@RestController
class OpsSessionController {

    public record Login(String key) {
    }

    private final OpsAuth ops;
    private final OpsAudit audit;
    private final Mailer mailer;

    OpsSessionController(OpsAuth ops, OpsAudit audit, Mailer mailer) {
        this.ops = ops;
        this.audit = audit;
        this.mailer = mailer;
    }

    /** 5 wrong keys per 15 minutes per address (shared with the header); a disabled console is a 404. */
    @PostMapping("/api/ops/login")
    ResponseEntity<Map<String, Object>> login(@RequestBody Login r, HttpServletRequest http) {
        if (!ops.enabled()) throw OpsAuth.notFound();
        switch (ops.check(http, r == null ? null : r.key())) {
            case LIMITED -> throw RateLimiter.tooMany();
            case WRONG -> throw new ApiException(HttpStatus.UNAUTHORIZED, "bad_key", "مفتاح الإدارة غير صحيح.");
            case OK -> { }
        }
        audit.record("LOGIN", null, null, null);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, ops.sessionCookie().toString()).body(Map.of("ok", true));
    }

    @PostMapping("/api/ops/logout")
    ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, ops.clearCookie().toString()).build();
    }

    @GetMapping("/api/ops/session")
    Map<String, Object> session() {
        return Map.of("ok", true, "mailConfigured", mailer.configured());
    }
}
