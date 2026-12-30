package sa.waslah.agent.ops;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Health}. */
@RestController
class HealthController {

    private final Health health;

    HealthController(Health health) {
        this.health = health;
    }

    @GetMapping("/api/public/health")
    ResponseEntity<Map<String, Object>> health() {
        boolean ok = health.ok();
        return ResponseEntity.status(ok ? 200 : 503).body(Map.of("ok", ok));
    }
}
