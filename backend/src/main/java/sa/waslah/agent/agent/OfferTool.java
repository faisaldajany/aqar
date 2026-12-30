package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.PropertyOffers;

/** An owner offers a property to the office. */
@Component
class OfferTool implements AgentTool {

    private final PropertyOffers offers;

    OfferTool(PropertyOffers offers) {
        this.offers = offers;
    }

    @Override
    public String name() {
        return AgentTools.OFFER;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        List<String> missing = offers.save(run.office, run.conversation, new PropertyOffers.Details(a.text("owner_name"),
                a.text("purpose"), a.text("property_type"), a.text("district"), a.positive("price", 10), a.positive("area_sqm", 7),
                a.json().path("rooms").asInt(0) > 0 ? a.json().path("rooms").asInt() : null, a.text("details"), a.text("price_type")));
        if (missing == null) {
            return AgentTool.result().put("saved", false).put("note", "لا تجمع التفاصيل. استدع handoff_to_marketer الآن واكتب في الملخص ما قاله عن عقاره، وأخبره أن المكتب يتواصل معه.");
        }
        ObjectNode out = AgentTool.result().put("saved", true);
        ArrayNode left = out.putArray("still_missing");
        missing.forEach(left::add);
        out.put("note", missing.isEmpty() ? "اكتملت البيانات. أخبره أن المكتب يراجعها ويتواصل معه."
                : "اسأله عن أول ناقص فقط، وإذا قال لا يعرف فتجاوزه.");
        return out;
    }
}
