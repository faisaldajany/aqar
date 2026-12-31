package sa.waslah.agent.listing;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link ListingUnits}. */
@RestController
class ListingUnitsController {

    private final ListingUnits units;

    ListingUnitsController(ListingUnits units) {
        this.units = units;
    }

    @GetMapping("/api/listings/{id}/units")
    List<ListingUnits.Unit> of(@PathVariable UUID id) {
        return units.of(id);
    }

    @PostMapping("/api/listings/{id}/units")
    List<ListingUnits.Unit> add(@PathVariable UUID id, @RequestBody List<ListingUnits.Unit> added) {
        return units.add(id, added);
    }

    @PutMapping("/api/listings/{id}/units/{unit}")
    List<ListingUnits.Unit> change(@PathVariable UUID id, @PathVariable UUID unit, @RequestBody ListingUnits.Change c) {
        return units.change(id, unit, c.status());
    }

    @DeleteMapping("/api/listings/{id}/units/{unit}")
    List<ListingUnits.Unit> remove(@PathVariable UUID id, @PathVariable UUID unit) {
        return units.remove(id, unit);
    }
}
