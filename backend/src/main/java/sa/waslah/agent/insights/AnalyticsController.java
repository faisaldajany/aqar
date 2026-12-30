package sa.waslah.agent.insights;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Analytics} and {@link Wanted}. */
@RestController
class AnalyticsController {

    private final Analytics analytics;
    private final Wanted wanted;

    AnalyticsController(Analytics analytics, Wanted wanted) {
        this.wanted = wanted;
        this.analytics = analytics;
    }

    @GetMapping("/api/analytics")
    Map<String, Object> analytics(@RequestParam(defaultValue = "30") int days) {
        return analytics.analytics(days);
    }

    @GetMapping("/api/wanted")
    Wanted.Page wanted() {
        return wanted.page();
    }
}
