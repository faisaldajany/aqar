package sa.waslah.agent.settings;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link AgentKnowledge}. */
@RestController
class AgentKnowledgeController {

    private final AgentKnowledge agentKnowledge;

    AgentKnowledgeController(AgentKnowledge agentKnowledge) {
        this.agentKnowledge = agentKnowledge;
    }

    @GetMapping("/api/agent/facts")
    List<Map<String, Object>> facts() {
        return agentKnowledge.facts();
    }

    @PostMapping("/api/agent/facts")
    List<Map<String, Object>> addFact(@RequestBody AgentKnowledge.NewFact f) {
        return agentKnowledge.addFact(f);
    }

    @DeleteMapping("/api/agent/facts/{id}")
    List<Map<String, Object>> deleteFact(@PathVariable UUID id) {
        return agentKnowledge.deleteFact(id);
    }

    @GetMapping("/api/agent/gaps")
    List<Map<String, Object>> gaps(@RequestParam(defaultValue = "30") int days) {
        return agentKnowledge.gaps(days);
    }

    @GetMapping("/api/listings/interest")
    Map<String, Object> interest(@RequestParam(defaultValue = "30") int days) {
        return agentKnowledge.interest(days);
    }
}
