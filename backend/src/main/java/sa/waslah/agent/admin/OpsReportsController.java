package sa.waslah.agent.admin;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link BusinessReports}. */
@RestController
class OpsReportsController {

    private final BusinessReports businessReports;

    OpsReportsController(BusinessReports businessReports) {
        this.businessReports = businessReports;
    }

    @GetMapping("/api/ops/revenue")
    Map<String, Object> revenue() {
        return businessReports.revenue();
    }

    @PostMapping("/api/ops/invoices/{id}/paid")
    Map<String, Object> markPaid(@PathVariable UUID id, @RequestBody BusinessReports.ManualPayment p) {
        return businessReports.markPaid(id, p);
    }

    @GetMapping("/api/ops/usage")
    Map<String, Object> usage(@RequestParam(required = false) String month) {
        return businessReports.usage(month);
    }

    @GetMapping("/api/ops/funnel")
    Map<String, Object> funnel(@RequestParam(defaultValue = "90") int days) {
        return businessReports.funnel(days);
    }
}
