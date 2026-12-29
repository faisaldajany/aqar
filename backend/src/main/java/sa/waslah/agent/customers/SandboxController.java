package sa.waslah.agent.customers;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Sandbox}. */
@RestController
class SandboxController {

    private final Sandbox sandbox;

    SandboxController(Sandbox sandbox) {
        this.sandbox = sandbox;
    }

    @GetMapping("/api/sandbox")
    Map<String, Object> get() {
        return sandbox.get();
    }

    @PostMapping("/api/sandbox/messages")
    Map<String, Object> send(@RequestBody Sandbox.Send s) {
        return sandbox.send(s);
    }

    @PostMapping("/api/sandbox/reset")
    Map<String, Object> reset() {
        return sandbox.reset();
    }
}
