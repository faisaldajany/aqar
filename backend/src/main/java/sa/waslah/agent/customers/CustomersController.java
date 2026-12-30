package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.listing.Purpose;

/** The web address of {@link Customers}. */
@RestController
class CustomersController {

    private final Customers customers;

    CustomersController(Customers customers) {
        this.customers = customers;
    }

    @GetMapping("/api/customers")
    Map<String, Object> list(@RequestParam(required = false) String q,
                             @RequestParam(required = false) Temperature temperature,
                             @RequestParam(required = false) Purpose purpose,
                             @RequestParam(required = false) String type,
                             @RequestParam(required = false) String district,
                             @RequestParam(required = false) String marketer,
                             @RequestParam(required = false) BigDecimal minBudget,
                             @RequestParam(required = false) BigDecimal maxBudget,
                             @RequestParam(required = false) String stage) {
        return customers.list(q, temperature, purpose, type, district, marketer, minBudget, maxBudget, stage);
    }

    @GetMapping("/api/customers/export")
    ResponseEntity<byte[]> export(@RequestParam(required = false) String q,
                                  @RequestParam(required = false) Temperature temperature,
                                  @RequestParam(required = false) Purpose purpose,
                                  @RequestParam(required = false) String type,
                                  @RequestParam(required = false) String district,
                                  @RequestParam(required = false) String marketer,
                                  @RequestParam(required = false) BigDecimal minBudget,
                                  @RequestParam(required = false) BigDecimal maxBudget,
                                  @RequestParam(required = false) String stage) {
        return customers.export(q, temperature, purpose, type, district, marketer, minBudget, maxBudget, stage).response();
    }

    @PostMapping("/api/customers/{id}/stage")
    Customers.Customer setStage(@PathVariable UUID id, @RequestBody Customers.StageChange s) {
        return customers.setStage(id, s);
    }

    @GetMapping("/api/customers/summary")
    Map<String, Object> summary() {
        return customers.summary();
    }
}
