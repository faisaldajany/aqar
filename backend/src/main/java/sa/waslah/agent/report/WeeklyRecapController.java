package sa.waslah.agent.report;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link WeeklyRecap}. */
@RestController
class WeeklyRecapController {

    private final WeeklyRecap weeklyRecap;

    WeeklyRecapController(WeeklyRecap weeklyRecap) {
        this.weeklyRecap = weeklyRecap;
    }

    @GetMapping("/api/recap")
    Map<String, Object> recap(@RequestParam(defaultValue = "7") int days) {
        return weeklyRecap.recap(days);
    }

    @PutMapping("/api/recap")
    Map<String, Object> set(@RequestBody WeeklyRecap.Switch s) {
        return weeklyRecap.set(s);
    }
}
