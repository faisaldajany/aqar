package sa.waslah.agent.calls;

import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link MissedCalls}. */
@RestController
class MissedCallsController {

    private final MissedCalls missedCalls;

    MissedCallsController(MissedCalls missedCalls) {
        this.missedCalls = missedCalls;
    }

    @PostMapping("/api/public/missed-call/{key}")
    Map<String, Object> report(@PathVariable String key, @RequestParam(required = false) String phone, @RequestBody(required = false) String body) {
        return missedCalls.report(key, phone, body);
    }

    @GetMapping("/api/missed-calls")
    Map<String, Object> settings() {
        return missedCalls.settings();
    }

    @PostMapping("/api/missed-calls/address")
    Map<String, Object> newAddress() {
        return missedCalls.newAddress();
    }

    @DeleteMapping("/api/missed-calls/address")
    Map<String, Object> off() {
        return missedCalls.off();
    }
}
