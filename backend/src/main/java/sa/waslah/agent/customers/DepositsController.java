package sa.waslah.agent.customers;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Deposits}. */
@RestController
class DepositsController {

    record Close(Deposits.End end) {
    }

    private final Deposits deposits;

    DepositsController(Deposits deposits) {
        this.deposits = deposits;
    }

    @GetMapping("/api/deposits")
    List<Map<String, Object>> list() {
        return deposits.list();
    }

    @PostMapping("/api/deposits")
    Map<String, Object> ask(@RequestBody Deposits.Ask a) {
        return Map.of("told", deposits.ask(a), "deposits", deposits.list());
    }

    @PostMapping("/api/deposits/{id}/paid")
    Map<String, Object> paid(@PathVariable UUID id) {
        return Map.of("told", deposits.paid(id), "deposits", deposits.list());
    }

    @PostMapping("/api/deposits/{id}/close")
    Map<String, Object> close(@PathVariable UUID id, @RequestBody Close c) {
        deposits.close(id, c.end() == null ? Deposits.End.CANCELLED : c.end());
        return Map.of("deposits", deposits.list());
    }
}
