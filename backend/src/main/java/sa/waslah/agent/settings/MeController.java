package sa.waslah.agent.settings;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link SignedIn}. */
@RestController
class MeController {

    private final SignedIn signedIn;

    MeController(SignedIn signedIn) {
        this.signedIn = signedIn;
    }

    @GetMapping("/api/me")
    Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        return signedIn.me(UUID.fromString(jwt.getSubject()));
    }
}
