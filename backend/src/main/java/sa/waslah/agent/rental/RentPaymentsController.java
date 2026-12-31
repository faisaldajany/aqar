package sa.waslah.agent.rental;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.Riyadh;

/** The web address of {@link RentPayments}. */
@RestController
class RentPaymentsController {

    private final RentPayments payments;

    RentPaymentsController(RentPayments payments) {
        this.payments = payments;
    }

    @GetMapping("/api/rent-payments")
    List<Map<String, Object>> list() {
        return payments.list();
    }

    @PutMapping("/api/rentals/{id}/payments")
    List<Map<String, Object>> plan(@PathVariable UUID id, @RequestBody RentPayments.PerYear p) {
        return payments.plan(id, p.perYear(), Riyadh.today());
    }

    @PostMapping("/api/rent-payments/{id}/paid")
    Map<String, Object> paid(@PathVariable UUID id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ownerTold", payments.paid(id));
        out.put("payments", payments.list());
        return out;
    }

    @PostMapping("/api/rent-payments/{id}/remind")
    Map<String, Object> remind(@PathVariable UUID id) {
        payments.remindAgain(id);
        return Map.of("payments", payments.list());
    }
}
