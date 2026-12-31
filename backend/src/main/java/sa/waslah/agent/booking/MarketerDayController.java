package sa.waslah.agent.booking;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link MarketerDay}. */
@RestController
class MarketerDayController {

    record Switch(boolean on) {
    }

    private final MarketerDay day;

    MarketerDayController(MarketerDay day) {
        this.day = day;
    }

    @GetMapping("/api/marketers/day")
    Map<String, Boolean> get() {
        return Map.of("on", day.on());
    }

    @PutMapping("/api/marketers/day")
    Map<String, Boolean> set(@RequestBody Switch s) {
        day.turn(s.on());
        return get();
    }
}
