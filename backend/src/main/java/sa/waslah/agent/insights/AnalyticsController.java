package sa.waslah.agent.insights;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Analytics}. */
@RestController
class AnalyticsController {

    private final Analytics analytics;

    AnalyticsController(Analytics analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/api/analytics")
    Map<String, Object> analytics(@RequestParam(defaultValue = "30") int days) {
        return analytics.analytics(days);
    }
}
