package sa.waslah.agent.listing;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link MarketerLogins}. */
@RestController
class MarketerLoginsController {

    private final MarketerLogins marketerLogins;

    MarketerLoginsController(MarketerLogins marketerLogins) {
        this.marketerLogins = marketerLogins;
    }

    @GetMapping("/api/marketers/logins")
    List<Map<String, Object>> list() {
        return marketerLogins.list();
    }

    @PostMapping("/api/marketers/{id}/login")
    List<Map<String, Object>> invite(@PathVariable UUID id, @Valid @RequestBody MarketerLogins.Invite r) {
        return marketerLogins.invite(id, r);
    }

    @DeleteMapping("/api/marketers/{id}/login")
    List<Map<String, Object>> revoke(@PathVariable UUID id) {
        return marketerLogins.revoke(id);
    }
}
