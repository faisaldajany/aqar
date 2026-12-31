package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.Shortlists;

/** The customer's few properties in one link, and what their family said about them. */
@Component
class ShortlistTool implements AgentTool {

    private final Shortlists lists;
    private final ObjectMapper json;

    ShortlistTool(Shortlists lists, ObjectMapper json) {
        this.lists = lists;
        this.json = json;
    }

    @Override
    public String name() {
        return AgentTools.SHORTLIST;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        List<UUID> ids = new ArrayList<>();
        for (JsonNode n : a.json().path("listing_ids")) {
            try {
                ids.add(UUID.fromString(n.asText()));
            } catch (IllegalArgumentException e) {
                return AgentTool.error(ToolArgs.NOT_A_LISTING);
            }
        }
        if (ids.isEmpty()) return json.valueToTree(lists.of(run.conversation));
        return lists.share(run.conversation, ids).<JsonNode>map(url -> AgentTool.result().put("url", url)
                .put("note", "أرسل له الرابط كما هو في سطر لوحده، وقل إن أهله يفتحونه ويختارون اللي يعجبهم.")).orElse(AgentTool.error("هذه العقارات لم تعد معروضة. ابحث من جديد"));
    }
}
