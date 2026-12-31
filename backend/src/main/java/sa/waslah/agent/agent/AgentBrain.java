package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sa.waslah.agent.llm.Llm;

/**
 * One agent turn: let the model call tools until it writes a reply, then check the reply.
 * Has no database or WhatsApp dependencies, so the eval harness runs exactly this code.
 * Any failure (model error, rule-breaking reply, too many steps) ends in a handoff to a human.
 */
public class AgentBrain {

    private static final Logger log = LoggerFactory.getLogger(AgentBrain.class);
    static final int MAX_STEPS = 8;
    static final int MAX_REPAIRS = 2;

    public record ToolCallLog(String name, JsonNode args, JsonNode result) {
    }

    public record Outcome(String reply, boolean fallback, String failure, Llm.Usage usage,
                          List<ToolCallLog> toolCalls, long latencyMs) {
    }

    private final Llm.Client client;
    private final ObjectMapper json;
    private final List<Llm.Tool> specs;

    public AgentBrain(Llm.Client client, ObjectMapper json) {
        this.client = client;
        this.json = json;
        this.specs = AgentTools.specs(json);
    }

    public Llm.Transcript transcribe(byte[] audio, String mimeType) {
        return client.transcribe(audio, mimeType);
    }

    /** What a photo shows, as these fields; see {@link SharedAds}. */
    public Llm.Seen look(byte[] image, String mimeType, String instruction, ObjectNode schema) {
        return client.look(image, mimeType, instruction, schema);
    }

    public String model() {
        return client.model();
    }

    public Outcome respond(String system, List<Llm.Turn> history, AgentTools tools, Collection<String> priorLicenses) {
        long start = System.nanoTime();
        List<Llm.Turn> turns = new ArrayList<>(history);
        List<ToolCallLog> calls = new ArrayList<>();
        Llm.Usage usage = Llm.Usage.NONE;
        String failure;
        int repairs = 0;
        boolean nudged = false;
        String asked = !history.isEmpty() && history.get(history.size() - 1) instanceof Llm.UserText t ? t.text() : "";

        List<Llm.Tool> offered = specs.stream().filter(t -> !tools.off().contains(t.name())).toList();
        try {
            for (int step = 0; step < MAX_STEPS; step++) {
                Llm.Response r = client.generate(new Llm.Request(system, turns, offered));
                usage = usage.plus(r.usage());
                if (r.hasToolCalls()) {
                    turns.add(new Llm.ModelRaw(r.raw()));
                    List<Llm.ToolResult> results = new ArrayList<>();
                    for (Llm.ToolCall c : r.toolCalls()) {
                        String needless = needless(c.name(), asked, calls);
                        JsonNode result = needless != null ? AgentTool.error(needless) : tools.call(c.name(), c.args());
                        calls.add(new ToolCallLog(c.name(), c.args(), result));
                        results.add(new Llm.ToolResult(c.name(), result));
                    }
                    turns.add(new Llm.ToolResults(results));
                    continue;
                }
                // An empty answer after tool results: ask once more for the customer-facing text.
                if ((r.text() == null || r.text().isBlank()) && repairs < MAX_REPAIRS) {
                    repairs++;
                    turns.add(new Llm.UserText(ReplyGuard.EMPTY_REPLY));
                    continue;
                }
                // Correct the model, unseen by the customer, when its reply depends on a tool it did not call.
                String correction = ReplyGuard.correction(r.text(), calledNames(calls), tools.handedOff());
                if (correction == null && !tools.handedOff()) correction = ReplyGuard.haggling(asked, r.text());
                if (correction == null && !tools.handedOff()) correction = ReplyGuard.offering(asked, calledNames(calls));
                if (correction == null) correction = ReplyGuard.instalment(r.text(), calledNames(calls), !tools.off().contains(AgentTools.INSTALLMENT));
                // Asked once: the model may have a reason, such as an answer the office wrote.
                if (correction == null && !nudged && !tools.handedOff()) {
                    correction = ReplyGuard.nudge(asked, calledNames(calls), !tools.off().contains(AgentTools.MAINTENANCE), oneFound(calls), priorLicenses.isEmpty());
                    nudged = correction != null;
                }
                Set<String> allowed = new HashSet<>(priorLicenses);
                allowed.addAll(tools.licensesSeen());
                ReplyGuard.Verdict v = ReplyGuard.check(r.text(), allowed);
                if (correction == null) correction = v.correction();
                if (correction != null && repairs < MAX_REPAIRS) {
                    repairs++;
                    turns.add(new Llm.ModelRaw(r.raw()));
                    turns.add(new Llm.UserText(correction));
                    continue;
                }
                if (v.ok() && correction == null) {
                    return new Outcome(withNotice(r.text(), calls), false, null, usage, calls, ms(start));
                }
                if (v.ok()) {
                    v = new ReplyGuard.Verdict(false, "uncorrected");
                }
                failure = "guard:" + v.reason();
                log.warn("Agent reply blocked ({}): {}", v.reason(), r.text());
                return fallback(tools, calls, usage, start, failure);
            }
            failure = "too_many_steps";
        } catch (Llm.LlmException e) {
            failure = "llm:" + e.getMessage();
            log.warn("Model call failed: {}", e.getMessage());
        }
        return fallback(tools, calls, usage, start, failure);
    }

    /** An estimate never goes out without the words that say what it is, whatever the model wrote. */
    private static String withNotice(String reply, List<ToolCallLog> calls) {
        JsonNode estimate = calls.stream().filter(c -> AgentTools.INSTALLMENT.equals(c.name()) && c.result().hasNonNull("notice")).map(ToolCallLog::result).findFirst().orElse(null);
        if (estimate == null) return reply;
        boolean arabic = reply.chars().anyMatch(c -> c >= 0x0600 && c <= 0x06FF);
        return reply.strip() + "\n" + estimate.path(arabic ? "notice" : "notice_en").asText();
    }

    /** Why a handover is refused: what the customer asked is already known, and they would wait for a person to say it. Null when it is not. */
    private static String needless(String tool, String asked, List<ToolCallLog> calls) {
        if (!AgentTools.HANDOFF.equals(tool)) return null;
        if (ReplyGuard.asksLimitOnly(asked)) return ReplyGuard.SAY_LIMIT;
        boolean worked = calls.stream().anyMatch(c -> AgentTools.INSTALLMENT.equals(c.name()) && c.result().hasNonNull("monthly_sar"));
        return worked && ReplyGuard.asksInstalmentOnly(asked) ? ReplyGuard.SAY_ESTIMATE : null;
    }

    /** The last search left no doubt about which property it is. */
    private static boolean oneFound(List<ToolCallLog> calls) {
        return calls.stream().filter(c -> AgentTools.SEARCH.equals(c.name())).reduce((a, b) -> b).map(c -> c.result().path("count").asInt(0) == 1).orElse(false);
    }

    private static Set<String> calledNames(List<ToolCallLog> calls) {
        Set<String> s = new HashSet<>();
        calls.forEach(c -> s.add(c.name()));
        return s;
    }

    private Outcome fallback(AgentTools tools, List<ToolCallLog> calls, Llm.Usage usage, long start, String failure) {
        if (!tools.handedOff()) {
            ObjectNode args = json.createObjectNode()
                    .put("reason", "OTHER")
                    .put("summary", "تحويل تلقائي: لم يتمكن المساعد من إكمال الرد (" + failure + "). راجع المحادثة.");
            calls.add(new ToolCallLog(AgentTools.HANDOFF, args, tools.call(AgentTools.HANDOFF, args)));
        }
        return new Outcome(AgentPrompt.FALLBACK_REPLY, true, failure, usage, calls, ms(start));
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
