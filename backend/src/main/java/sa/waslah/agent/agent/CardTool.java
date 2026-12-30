package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.ListingStore;

/** Sends the customer a listing's location and photos. */
@Component
class CardTool implements AgentTool {

    private final ListingStore listings;
    private final ListingCards cards;

    CardTool(ListingStore listings, ListingCards cards) {
        this.listings = listings;
        this.cards = cards;
    }

    @Override
    public String name() {
        return AgentTools.SEND_CARD;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("listing_id");
        if (id == null) return AgentTool.error(ToolArgs.NOT_A_LISTING);
        Optional<ListingStore.Listing> l = listings.find(id);
        if (l.isEmpty() || !l.get().available()) {
            return AgentTool.error("listing not available");
        }
        run.saw(l.get());
        return cards.send(run.conversation, l.get());
    }
}
