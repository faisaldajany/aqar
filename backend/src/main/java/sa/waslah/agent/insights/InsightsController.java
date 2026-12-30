package sa.waslah.agent.insights;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Insights}. */
@RestController
class InsightsController {

    private final Insights insights;

    InsightsController(Insights insights) {
        this.insights = insights;
    }

    @GetMapping("/api/insights")
    Map<String, Object> insights(@RequestParam(defaultValue = "30") int days) {
        return insights.insights(days);
    }
}
