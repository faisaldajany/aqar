package sa.waslah.agent.listing;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Bids}. */
@RestController
class BidsController {

    private final Bids bids;

    BidsController(Bids bids) {
        this.bids = bids;
    }

    @GetMapping("/api/bids")
    List<Map<String, Object>> pending() {
        return bids.pending();
    }

    @PostMapping("/api/bids/{id}/accept")
    Map<String, Object> accept(@PathVariable UUID id) {
        return bids.accept(id);
    }

    @PostMapping("/api/bids/{id}/reject")
    Map<String, Object> reject(@PathVariable UUID id) {
        return bids.reject(id);
    }

    @PostMapping("/api/listings/{id}/bid")
    Map<String, Object> update(@PathVariable UUID id, @RequestBody Bids.Amount a) {
        return bids.update(id, a);
    }
}
