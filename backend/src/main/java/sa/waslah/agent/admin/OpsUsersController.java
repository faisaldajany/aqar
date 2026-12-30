package sa.waslah.agent.admin;

import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link UserAdmin}. */
@RestController
class OpsUsersController {

    private final UserAdmin userAdmin;

    OpsUsersController(UserAdmin userAdmin) {
        this.userAdmin = userAdmin;
    }

    @PostMapping("/api/ops/users/{id}/disable")
    Map<String, Object> disableUser(@PathVariable UUID id) {
        return userAdmin.disableUser(id);
    }

    @PostMapping("/api/ops/users/{id}/enable")
    Map<String, Object> enableUser(@PathVariable UUID id) {
        return userAdmin.enableUser(id);
    }

    @PostMapping("/api/ops/users/{id}/reset-link")
    Map<String, Object> resetLink(@PathVariable UUID id, @RequestBody(required = false) UserAdmin.ResetLink r) {
        return userAdmin.resetLink(id, r);
    }
}
