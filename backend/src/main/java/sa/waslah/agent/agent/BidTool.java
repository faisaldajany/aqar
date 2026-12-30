package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.Bids;

/** The customer's bid (سومة) on a listing. */
@Component
class BidTool implements AgentTool {

    private final Bids bids;
    private final ObjectMapper json;

    BidTool(Bids bids, ObjectMapper json) {
        this.bids = bids;
        this.json = json;
    }

    @Override
    public String name() {
        return AgentTools.BID;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        UUID id = a.id("listing_id");
        if (id == null) return AgentTool.error(ToolArgs.NOT_A_LISTING);
        BigDecimal amount = a.positive("amount", 12);
        if (amount == null) return AgentTool.error("amount must be the bid in SAR as a full number");
        return Bids.forAgent(json, bids.place(run.office, run.conversation, id, amount, run.customer));
    }
}
