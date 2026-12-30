package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** One thing the agent can do. A component of this type is found by its name; its description for the model is in {@link AgentTools}. */
interface AgentTool {

    String name();

    JsonNode run(ToolArgs args, ToolRun run);

    static ObjectNode result() {
        return JsonNodeFactory.instance.objectNode();
    }

    /** Told to the model, which then tries again or tells the customer. */
    static ObjectNode error(String message) {
        return result().put("error", message);
    }
}
