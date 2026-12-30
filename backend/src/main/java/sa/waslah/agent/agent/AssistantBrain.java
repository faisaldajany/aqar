package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sa.waslah.agent.llm.Llm;

/**
 * One turn of the marketer's assistant: tools until there is a reply. It knows neither the database nor WhatsApp, so the
 * eval runs exactly this.
 */
public class AssistantBrain {

    private static final Logger log = LoggerFactory.getLogger(AssistantBrain.class);
    static final int MAX_STEPS = 8;
    private static final Pattern SAYS_DONE = Pattern.compile("(?:^|[\\s،.])(?:تم|سجلت|عدلت|غيرت|أضفت|اضفت|ضفت|حدثت|أخفيت|اخفيت|نزلت|رجعت)(?:[\\s،.]|ت?ه|ت?ها|$)");

    /** @param failure null when it went well */
    public record Turn(String reply, String failure, List<AgentBrain.ToolCallLog> calls, Llm.Usage usage, long latencyMs) {
    }

    private final Llm.Client client;
    private final List<Llm.Tool> specs;

    public AssistantBrain(Llm.Client client, ObjectMapper json) {
        this.client = client;
        this.specs = AssistantTools.specs(json);
    }

    public String model() {
        return client.model();
    }

    /** @param tools runs a tool by its name; never throws */
    public Turn respond(String system, List<Llm.Turn> history, BiFunction<String, JsonNode, JsonNode> tools) {
        long start = System.nanoTime();
        List<Llm.Turn> turns = new ArrayList<>(history);
        List<AgentBrain.ToolCallLog> calls = new ArrayList<>();
        Llm.Usage usage = Llm.Usage.NONE;
        String failure = "too_many_steps";
        boolean corrected = false;
        try {
            for (int step = 0; step < MAX_STEPS; step++) {
                Llm.Response r = client.generate(new Llm.Request(system, turns, specs));
                usage = usage.plus(r.usage());
                if (r.hasToolCalls()) {
                    turns.add(new Llm.ModelRaw(r.raw()));
                    List<Llm.ToolResult> results = new ArrayList<>();
                    for (Llm.ToolCall c : r.toolCalls()) {
                        JsonNode result = tools.apply(c.name(), c.args());
                        calls.add(new AgentBrain.ToolCallLog(c.name(), c.args(), result));
                        results.add(new Llm.ToolResult(c.name(), result));
                    }
                    turns.add(new Llm.ToolResults(results));
                    continue;
                }
                boolean empty = r.text() == null || r.text().isBlank();
                if (!corrected && (empty || saysDoneWithout(r.text(), calls))) {
                    corrected = true;
                    if (!empty) turns.add(new Llm.ModelRaw(r.raw()));
                    turns.add(new Llm.UserText(empty ? AssistantPrompt.EMPTY : AssistantPrompt.NOT_DONE));
                    continue;
                }
                if (!empty) return new Turn(r.text().trim(), null, calls, usage, ms(start));
                failure = "empty";
                break;
            }
        } catch (Llm.LlmException e) {
            failure = "llm:" + e.getMessage();
            log.warn("Model call failed: {}", e.getMessage());
        }
        return new Turn(AssistantPrompt.FAILED, failure, calls, usage, ms(start));
    }

    static boolean saysDoneWithout(String reply, List<AgentBrain.ToolCallLog> calls) {
        return SAYS_DONE.matcher(reply).find()
                && calls.stream().noneMatch(c -> AssistantTools.CHANGES.contains(c.name()) && !c.result().has("error"));
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
