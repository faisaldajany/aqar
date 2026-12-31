package sa.waslah.agent.customers;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link NextTenants}. */
@RestController
class NextTenantsController {

    record Made(@NotNull UUID listingId) {
    }

    private final NextTenants next;

    NextTenantsController(NextTenants next) {
        this.next = next;
    }

    @GetMapping("/api/rentals/next")
    Map<UUID, NextTenants.Next> all() {
        return next.all();
    }

    @PostMapping("/api/rentals/{id}/listing")
    void advertised(@PathVariable UUID id, @Valid @RequestBody Made m) {
        next.advertised(id, m.listingId());
    }
}
