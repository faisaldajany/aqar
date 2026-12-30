package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import sa.waslah.agent.listing.MarketerStore;

/** One thing a marketer can have Hidaa do from WhatsApp. A component of this type is found by its name; its description for the model is in {@link AssistantTools}. */
interface AssistantTool {

    /** Whose chat it is. While a tool runs the database shows only this marketer's viewings and customers. */
    record Staff(UUID conversation, MarketerStore.Marketer marketer) {
    }

    String name();

    /**
     * Needs the photos sent in this chat. The chat is not one of the marketer's customers, so the database hides it while
     * it shows only theirs: a tool that says yes reads no customer.
     */
    default boolean readsThisChat() {
        return false;
    }

    JsonNode run(ToolArgs args, Staff staff);
}
