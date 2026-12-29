package sa.waslah.agent.rental;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Rentals}. */
@RestController
class RentalsController {

    private final Rentals rentals;

    RentalsController(Rentals rentals) {
        this.rentals = rentals;
    }

    @GetMapping("/api/rentals")
    Map<String, Object> list() {
        return rentals.list();
    }

    @PostMapping("/api/rentals")
    Map<String, Object> add(@RequestBody Rentals.Input i) {
        return rentals.add(i);
    }

    @PutMapping("/api/rentals/{id}")
    Map<String, Object> update(@PathVariable UUID id, @RequestBody Rentals.Input i) {
        return rentals.update(id, i);
    }

    @PostMapping("/api/rentals/{id}/renew")
    Map<String, Object> renew(@PathVariable UUID id, @RequestBody Rentals.Renew r) {
        return rentals.renew(id, r);
    }

    @DeleteMapping("/api/rentals/{id}")
    Map<String, Object> end(@PathVariable UUID id) {
        return rentals.end(id);
    }
}
