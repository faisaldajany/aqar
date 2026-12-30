package sa.waslah.agent.admin;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Numbers for the Hidaa team (portal /ops). */
@RestController
class OpsReportsController {

    private final RevenueReport revenue;
    private final UsageReport usage;
    private final SignupFunnel funnel;

    OpsReportsController(RevenueReport revenue, UsageReport usage, SignupFunnel funnel) {
        this.revenue = revenue;
        this.usage = usage;
        this.funnel = funnel;
    }

    @GetMapping("/api/ops/revenue")
    Map<String, Object> revenue() {
        return revenue.revenue();
    }

    @PostMapping("/api/ops/invoices/{id}/paid")
    Map<String, Object> markPaid(@PathVariable UUID id, @RequestBody RevenueReport.ManualPayment p) {
        return revenue.markPaid(id, p);
    }

    @GetMapping("/api/ops/usage")
    Map<String, Object> usage(@RequestParam(required = false) String month) {
        return usage.of(month);
    }

    @GetMapping("/api/ops/funnel")
    Map<String, Object> funnel(@RequestParam(defaultValue = "90") int days) {
        return funnel.of(days);
    }
}
