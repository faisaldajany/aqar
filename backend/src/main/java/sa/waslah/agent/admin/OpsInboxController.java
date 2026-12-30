package sa.waslah.agent.admin;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.support.SupportService;

/** What reached the Hidaa team, and what the team did. */
@RestController
class OpsInboxController {

    private final SupportService support;
    private final OpsAudit audit;

    OpsInboxController(SupportService support, OpsAudit audit) {
        this.support = support;
        this.audit = audit;
    }

    @GetMapping({"/api/ops/support", "/admin/support"})
    List<Map<String, Object>> support() {
        return support.latest(200);
    }

    @GetMapping("/api/ops/audit")
    List<Map<String, Object>> audit() {
        return audit.latest(null, 200);
    }
}
