package sa.waslah.agent.customers;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link OpenHouses}. */
@RestController
class OpenHousesController {

    private final OpenHouses houses;

    OpenHousesController(OpenHouses houses) {
        this.houses = houses;
    }

    @GetMapping("/api/listings/{id}/open-house")
    Map<String, Object> of(@PathVariable UUID id) {
        return houses.of(id);
    }

    @PostMapping("/api/listings/{id}/open-house")
    Map<String, Object> open(@PathVariable UUID id, @RequestBody OpenHouses.Plan p) {
        return houses.open(id, p);
    }

    @DeleteMapping("/api/listings/{id}/open-house")
    Map<String, Object> cancel(@PathVariable UUID id) {
        return Map.of("notTold", houses.cancel(id));
    }
}
