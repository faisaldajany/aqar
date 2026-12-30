package sa.waslah.agent.privacy;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link PrivacyService}. */
@RestController
class PrivacyController {

    private final PrivacyService privacyService;

    PrivacyController(PrivacyService privacyService) {
        this.privacyService = privacyService;
    }

    @DeleteMapping("/api/conversations/{id}/personal-data")
    Map<String, Object> erase(@PathVariable UUID id) {
        return privacyService.erase(id);
    }
}
