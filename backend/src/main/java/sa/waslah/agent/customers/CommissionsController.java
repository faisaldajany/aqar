package sa.waslah.agent.customers;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Commissions}. */
@RestController
class CommissionsController {

    private final Commissions commissions;

    CommissionsController(Commissions commissions) {
        this.commissions = commissions;
    }

    @GetMapping("/api/commissions")
    Map<String, Object> month(@RequestParam(required = false) String month) {
        return commissions.month(month);
    }

    @PutMapping("/api/commissions/{conversation}")
    Map<String, Object> edit(@PathVariable UUID conversation, @RequestParam(required = false) String month, @RequestBody Commissions.Edit e) {
        return commissions.edit(conversation, month, e);
    }

    @PutMapping("/api/commissions/rates")
    Map<String, Object> rates(@RequestParam(required = false) String month, @RequestBody Commissions.Rates r) {
        return commissions.rates(month, r);
    }
}
