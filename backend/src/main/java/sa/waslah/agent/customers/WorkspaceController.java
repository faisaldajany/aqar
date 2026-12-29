package sa.waslah.agent.customers;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Workspace}. */
@RestController
class WorkspaceController {

    private final Workspace workspace;

    WorkspaceController(Workspace workspace) {
        this.workspace = workspace;
    }

    @GetMapping("/api/conversations/{id}/details")
    Map<String, Object> details(@PathVariable UUID id) {
        return workspace.details(id);
    }

    @PostMapping("/api/conversations/{id}/assign")
    Map<String, Object> assign(@PathVariable UUID id, @RequestBody Workspace.Assign a) {
        return workspace.assign(id, a);
    }

    @GetMapping("/api/handoffs")
    List<Map<String, Object>> handoffList(@RequestParam(defaultValue = "OPEN") String status) {
        return workspace.handoffList(status);
    }

    @PostMapping("/api/handoffs/{id}/{action}")
    Map<String, Object> handoffAction(@PathVariable UUID id, @PathVariable String action) {
        return workspace.handoffAction(id, action);
    }

    @GetMapping("/api/stats")
    Map<String, Object> stats() {
        return workspace.stats();
    }
}
