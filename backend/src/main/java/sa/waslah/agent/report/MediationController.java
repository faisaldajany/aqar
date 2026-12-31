package sa.waslah.agent.report;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Mediation}. */
@RestController
class MediationController {

    private final Mediation mediation;

    MediationController(Mediation mediation) {
        this.mediation = mediation;
    }

    @GetMapping("/api/listings/{id}/mediation")
    Map<String, Object> of(@PathVariable UUID id) {
        return mediation.of(id);
    }

    @PutMapping("/api/listings/{id}/mediation")
    Map<String, Object> set(@PathVariable UUID id, @RequestBody Mediation.Ends e) {
        return mediation.set(id, e.endsOn());
    }

    @PostMapping("/api/listings/{id}/mediation/ask")
    Map<String, Object> ask(@PathVariable UUID id) {
        return mediation.ask(id);
    }
}
