package sa.waslah.agent.admin;

import java.util.LinkedHashMap;
import java.util.Map;

/** Conversations as the console and the export show them. */
final class ConversationViews {

    private ConversationViews() {
    }

    static Map<String, Object> row(CheckedConversation c) {
        ConversationArchive.Conv v = c.conv();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("officeId", v.officeId());
        m.put("office", v.office());
        m.put("conversationId", v.id());
        m.put("customer", v.customer());
        m.put("createdAt", v.createdAt().toString());
        m.put("lastMessageAt", v.lastMessageAt() == null ? null : v.lastMessageAt().toString());
        m.put("messages", v.messages().size());
        m.put("agentReplies", v.agentReplies());
        m.put("handedOver", !v.handoffs().isEmpty() || v.withMarketer());
        m.put("flags", c.flags().stream().map(AgentReviewService.Flag::code).distinct().toList());
        m.put("review", c.review() == null ? null : review(c.review(), c.stale()));
        return m;
    }

    static Map<String, Object> review(AgentReviewService.Review r, boolean stale) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("score", r.score());
        m.put("verdict", r.verdict());
        m.put("summary", r.summary());
        m.put("issues", r.issues());
        m.put("model", r.model());
        m.put("createdAt", r.createdAt().toString());
        m.put("stale", stale);
        return m;
    }

    static Map<String, Object> message(ConversationArchive.Msg x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("n", x.n());
        m.put("at", x.at().toString());
        m.put("sender", x.sender());
        m.put("direction", x.sender().direction());
        m.put("type", x.type());
        m.put("text", x.text());
        m.put("run", x.run() == null ? null : run(x.run()));
        return m;
    }

    static Map<String, Object> run(ConversationArchive.Run r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outcome", r.outcome().stored());
        m.put("latencyMs", r.latencyMs());
        m.put("model", r.model());
        m.put("inputTokens", r.inputTokens());
        m.put("outputTokens", r.outputTokens());
        m.put("error", r.error());
        m.put("tools", r.tools());
        return m;
    }
}
