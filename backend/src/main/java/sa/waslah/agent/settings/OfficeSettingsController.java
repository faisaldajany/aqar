package sa.waslah.agent.settings;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link OfficeSettings}. */
@RestController
class OfficeSettingsController {

    private final OfficeSettings officeSettings;

    OfficeSettingsController(OfficeSettings officeSettings) {
        this.officeSettings = officeSettings;
    }

    @GetMapping("/api/office")
    OfficeSettings.Settings get() {
        return officeSettings.get();
    }

    @PutMapping("/api/office")
    OfficeSettings.Settings put(@RequestBody OfficeSettings.Settings s) {
        return officeSettings.put(s);
    }

    @GetMapping("/api/onboarding")
    Map<String, Object> onboarding() {
        return officeSettings.onboarding();
    }

    @GetMapping("/api/reports")
    List<Map<String, Object>> reports() {
        return officeSettings.reports();
    }

    @GetMapping("/api/reports/today")
    Map<String, Object> today() {
        return officeSettings.today();
    }

    @PostMapping("/api/reports/send-now")
    Map<String, Object> sendNow() {
        return officeSettings.sendNow();
    }
}
