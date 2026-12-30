package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.InboundMessageEvent;
import sa.waslah.agent.llm.Llm;

/** The record of every turn: what it cost, what it did, how it ended. */
@Component
class AgentRuns {

    private final JdbcClient jdbc;
    private final PlanLimits plans;

    AgentRuns(JdbcClient jdbc, PlanLimits plans) {
        this.jdbc = jdbc;
        this.plans = plans;
    }

    /** A turn the AI took no part in. */
    void record(Incoming in, Outcome outcome) {
        record(in.event(), "none", Llm.Usage.NONE, 0, JsonNodeFactory.instance.arrayNode(), outcome, null);
    }

    void record(InboundMessageEvent e, String model, Llm.Usage usage, long latencyMs, ArrayNode calls, Outcome outcome, String error) {
        jdbc.sql("""
                insert into agent_runs (office_id, conversation_id, trigger_message, model, input_tokens, output_tokens,
                                        latency_ms, tool_calls, outcome, error)
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)""")
                .params(e.officeId(), e.conversationId(), e.messageId(), model, usage.inputTokens(), usage.outputTokens(),
                        (int) latencyMs, calls.toString(), outcome.stored(), error)
                .update();
        if (outcome.counts()) plans.countConversation(e.officeId(), e.conversationId());
    }

    /** Turns that ended this way in a chat since midnight. */
    int today(UUID conversation, Outcome outcome) {
        return jdbc.sql("select count(*) from agent_runs where conversation_id = ? and outcome = ? and created_at >= ?")
                .params(conversation, outcome.stored(), Timestamp.from(Riyadh.today().atStartOfDay(Riyadh.ZONE).toInstant())).query(Integer.class).single();
    }

    void failed(InboundMessageEvent e, Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) root = root.getCause();
        String msg = root.getClass().getSimpleName() + ": " + root.getMessage();
        record(e, "none", Llm.Usage.NONE, 0, JsonNodeFactory.instance.arrayNode(), Outcome.ERROR, msg.length() > 500 ? msg.substring(0, 500) : msg);
    }
}
