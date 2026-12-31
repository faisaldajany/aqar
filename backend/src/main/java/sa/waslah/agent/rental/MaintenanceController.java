package sa.waslah.agent.rental;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Maintenance}. */
@RestController
class MaintenanceController {

    private final Maintenance maintenance;

    MaintenanceController(Maintenance maintenance) {
        this.maintenance = maintenance;
    }

    @GetMapping("/api/maintenance")
    List<Map<String, Object>> list() {
        return maintenance.list();
    }

    @PostMapping("/api/maintenance/{id}/status")
    Map<String, Object> move(@PathVariable UUID id, @RequestBody Maintenance.Change c) {
        return Map.of("told", maintenance.move(id, c.status()), "reports", maintenance.list());
    }

    @PostMapping("/api/maintenance/{id}/owner")
    Map<String, Object> tellOwner(@PathVariable UUID id) {
        maintenance.tellOwner(id);
        return Map.of("told", true, "reports", maintenance.list());
    }
}
