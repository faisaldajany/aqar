package sa.waslah.agent.insights;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link UpgradeSignal}. */
@RestController
class UpgradeSignalController {

    private final UpgradeSignal upgradeSignal;

    UpgradeSignalController(UpgradeSignal upgradeSignal) {
        this.upgradeSignal = upgradeSignal;
    }

    @GetMapping("/api/upgrade-signal")
    Map<String, Object> signal() {
        return upgradeSignal.signal();
    }
}
