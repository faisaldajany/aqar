package sa.waslah.agent.support;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.auth.SecurityConfig;
import sa.waslah.agent.common.ClientIp;

/** The web address of {@link SupportService}. */
@RestController
class SupportController {

    private final SupportService supportService;

    SupportController(SupportService supportService) {
        this.supportService = supportService;
    }

    @GetMapping("/api/public/support/topics")
    List<String> topics() {
        return supportService.topics();
    }

    @PostMapping("/api/public/support")
    Map<String, Object> submit(@RequestBody SupportService.Request r, HttpServletRequest http) {
        return supportService.submit(r, ClientIp.hash(http, "hidaa-support"));
    }

    @PostMapping("/api/public/support/error-report")
    Map<String, Object> errorReport(@RequestBody SupportService.ErrorReport r, HttpServletRequest http,
                                    @CookieValue(value = SecurityConfig.SESSION_COOKIE, required = false) String session) {
        return supportService.errorReport(r, ClientIp.hash(http, "hidaa-support"), session, http.getHeader("User-Agent"));
    }
}
