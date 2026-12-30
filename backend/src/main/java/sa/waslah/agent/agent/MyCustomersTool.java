package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.springframework.stereotype.Component;
import sa.waslah.agent.customers.Workspace;

/** Who is waiting for them. */
@Component
class MyCustomersTool implements AssistantTool {

    private final Workspace workspace;

    MyCustomersTool(Workspace workspace) {
        this.workspace = workspace;
    }

    @Override
    public String name() {
        return AssistantTools.CUSTOMERS;
    }

    @Override
    public JsonNode run(ToolArgs a, Staff staff) {
        ObjectNode out = AgentTool.result();
        ArrayNode list = out.putArray("customers");
        for (Map<String, Object> h : workspace.waiting()) {
            list.addObject().put("name", (String) h.get("customer")).put("phone", (String) h.get("phone")).put("need", (String) h.get("summary"))
                    .put("since", (String) h.get("createdAt"));
        }
        return out.put("count", list.size());
    }
}
