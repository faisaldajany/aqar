package sa.waslah.agent.customers;

import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link AfterDeal}. */
@RestController
class AfterDealController {

    private final AfterDeal afterDeal;

    AfterDealController(AfterDeal afterDeal) {
        this.afterDeal = afterDeal;
    }

    @GetMapping("/api/after-deal")
    Map<String, Object> get() {
        return afterDeal.get();
    }

    @PutMapping("/api/after-deal")
    Map<String, Object> set(@RequestBody AfterDeal.Link l) {
        return afterDeal.set(l.url() == null ? "" : l.url());
    }

    @DeleteMapping("/api/after-deal")
    Map<String, Object> stop() {
        return afterDeal.set(null);
    }
}
