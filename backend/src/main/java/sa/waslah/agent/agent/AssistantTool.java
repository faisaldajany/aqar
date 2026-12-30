package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import sa.waslah.agent.listing.MarketerStore;

/** One thing a marketer can have Hidaa do from WhatsApp. A component of this type is found by its name; its description for the model is in {@link AssistantTools}. */
interface AssistantTool {

    /** Whose chat it is. The database shows a tool only this marketer's viewings and customers. */
    record Staff(UUID conversation, MarketerStore.Marketer marketer) {
    }

    String name();

    JsonNode run(ToolArgs args, Staff staff);
}
