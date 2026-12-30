package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.MarketerAssistants;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.listing.PublicPages;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.tenant.TenantContext;

/**
 * A message from one of the office's marketers is work, not a customer: the assistant answers it. Before everything else,
 * so it takes none of the plan's conversations.
 */
@Component
@Order(0)
class MarketerAssistant implements BeforeTheAgent {

    private static final Logger log = LoggerFactory.getLogger(MarketerAssistant.class);
    /** Far more than a day's work; it only stops a loop between two machines. */
    static final int A_DAY = 150;

    private final MarketerAssistants assistants;
    private final PublicPages pages;
    private final VoiceNotes voiceNotes;
    private final AssistantBrain brain;
    private final Map<String, AssistantTool> tools;
    private final AgentVoice voice;
    private final AgentRuns runs;

    MarketerAssistant(MarketerAssistants assistants, PublicPages pages, VoiceNotes voiceNotes, AssistantBrain brain, List<AssistantTool> tools,
                      AgentVoice voice, AgentRuns runs) {
        this.assistants = assistants;
        this.pages = pages;
        this.voiceNotes = voiceNotes;
        this.brain = brain;
        this.tools = tools.stream().collect(Collectors.toMap(AssistantTool::name, Function.identity()));
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        MarketerStore.Marketer me = assistants.of(in.chat.waId()).orElse(null);
        if (me == null) return false;
        int today = runs.today(in.conversation(), Outcome.STAFF);
        if (today >= A_DAY) {
            if (today == A_DAY) voice.say(in.conversation(), AssistantPrompt.ENOUGH_TODAY);
            runs.record(in, Outcome.STAFF);
            return true;
        }
        Llm.Usage heard = voiceNotes.writeOut(in);
        if (in.message().unheard()) {
            voice.say(in.conversation(), AssistantPrompt.UNHEARD);
            runs.record(in.event(), "none", heard, 0, JsonNodeFactory.instance.arrayNode(), Outcome.STAFF, null);
            return true;
        }
        AssistantTool.Staff staff = new AssistantTool.Staff(in.conversation(), me);
        AssistantBrain.Turn t = brain.respond(AssistantPrompt.system(pages.office().name(), me.name(), Riyadh.today()),
                ChatHistory.toTurns(in.history()), (name, args) -> call(name, args, staff));
        voice.say(in.conversation(), t.reply());
        ArrayNode calls = JsonNodeFactory.instance.arrayNode();
        for (AgentBrain.ToolCallLog c : t.calls()) {
            ObjectNode o = calls.addObject().put("name", c.name());
            o.set("args", c.args());
            o.set("result", c.result());
        }
        runs.record(in.event(), brain.model(), t.usage().plus(heard), t.latencyMs(), calls, Outcome.STAFF, t.failure());
        return true;
    }

    private JsonNode call(String name, JsonNode args, AssistantTool.Staff staff) {
        AssistantTool tool = tools.get(name);
        if (tool == null) return AgentTool.error("unknown tool " + name);
        // From here the database shows this marketer's viewings and customers only.
        if (!tool.readsThisChat()) TenantContext.limitTo(staff.marketer().id());
        try {
            return tool.run(new ToolArgs(args), staff);
        } catch (ApiException e) {
            return AgentTool.error(e.getMessage());
        } catch (RuntimeException e) {
            log.warn("Assistant tool {} failed", name, e);
            return AgentTool.error("tool failed");
        } finally {
            TenantContext.limitTo(null);
        }
    }
}
