package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import org.springframework.stereotype.Component;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/** Gives the customer to a marketer: the one whose number they wrote to, or the one for their district. */
@Component
class HandoffTool implements AgentTool {

    private final Leads leads;
    private final MarketerStore marketers;
    private final Handoffs handoffs;
    private final WhatsAppSender sender;
    private final WaslahProperties props;

    HandoffTool(Leads leads, MarketerStore marketers, Handoffs handoffs, WhatsAppSender sender, WaslahProperties props) {
        this.leads = leads;
        this.marketers = marketers;
        this.handoffs = handoffs;
        this.sender = sender;
        this.props = props;
    }

    @Override
    public String name() {
        return AgentTools.HANDOFF;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        Leads.Lead lead = leads.of(run.conversation);
        Optional<MarketerStore.Marketer> m = marketers.ofNumber(run.conversation).or(() -> marketers.forDistrict(lead.firstDistrict()));
        String summary = a.json().path("summary").asText("");
        String full = (summary.isBlank() ? "" : summary + "\n") + lead.line();
        handoffs.open(run.office, run.conversation, a.json().path("reason").asText("OTHER"), full,
                m.map(MarketerStore.Marketer::id).orElse(null), null, props.agent().humanPauseHours());
        run.handOff();
        m.ifPresent(x -> tell(x, run, full));
        return AgentTool.result().put("handed_off", true)
                .put("marketer_first_name", m.map(x -> x.name().split("\\s+")[0]).orElse(""));
    }

    /** Not from the trial chat in the portal, which has no real customer behind it. */
    private void tell(MarketerStore.Marketer m, ToolRun run, String summary) {
        if (run.chat.waAccountId() == null || ConversationStore.SANDBOX.equals(run.chat.waId())) return;
        sender.toMarketer(run.chat.waAccountId(), m.waPhone(), run.customer, summary);
    }
}
