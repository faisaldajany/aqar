package sa.waslah.agent.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore.Sender;

/** Conversations as a file: CSV (one row per message, opens in Excel) or JSON Lines (one conversation per line). */
@Component
public class ConversationExport {

    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static final List<String> CSV_COLUMNS = List.of("office", "conversation", "customer", "n", "time_riyadh", "from", "type", "text",
            "agent_outcome", "agent_latency_ms", "agent_tools", "agent_error", "conversation_flags", "review_score", "review_verdict",
            "review_summary");

    private final ObjectMapper json;

    public ConversationExport(ObjectMapper json) {
        this.json = json;
    }

    byte[] csv(List<CheckedConversation> all) {
        StringBuilder b = new StringBuilder("﻿");
        b.append(String.join(",", CSV_COLUMNS)).append("\r\n");
        for (CheckedConversation c : all) {
            ConversationArchive.Conv v = c.conv();
            boolean first = true;
            for (ConversationArchive.Msg m : v.messages()) {
                ConversationArchive.Run r = m.run();
                List<String> tools = new ArrayList<>();
                if (r != null && r.tools() != null) for (JsonNode t : r.tools()) tools.add(t.path("name").asText());
                List<String> cells = List.of(v.office(), v.id().toString().substring(0, 8), v.customer(), String.valueOf(m.n()),
                        TIME.format(m.at().atZone(Riyadh.ZONE)), from(m.sender()), m.type(), m.text() == null ? "" : m.text(),
                        r == null ? "" : r.outcome().stored(), r == null ? "" : String.valueOf(r.latencyMs()), String.join("; ", tools),
                        r == null || r.error() == null ? "" : r.error(),
                        first ? String.join(" ", c.flags().stream().map(AgentReviewService.Flag::code).distinct().toList()) : "",
                        first && c.review() != null ? String.valueOf(c.review().score()) : "",
                        first && c.review() != null ? c.review().verdict().name() : "",
                        first && c.review() != null && c.review().summary() != null ? c.review().summary() : "");
                b.append(String.join(",", cells.stream().map(ConversationExport::cell).toList())).append("\r\n");
                first = false;
            }
        }
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    byte[] jsonl(List<CheckedConversation> all) {
        StringBuilder b = new StringBuilder();
        for (CheckedConversation c : all) {
            ConversationArchive.Conv v = c.conv();
            ObjectNode o = json.createObjectNode();
            o.put("office", v.office());
            o.put("conversation", v.id().toString());
            o.put("customer", v.customer());
            o.put("createdAt", v.createdAt().toString());
            o.put("lastMessageAt", v.lastMessageAt() == null ? null : v.lastMessageAt().toString());
            o.put("handedToMarketer", v.withMarketer());
            o.set("lead", json.valueToTree(v.lead()));
            o.set("handoffs", json.valueToTree(v.handoffs().stream().map(h -> Map.of("at", h.at().toString(), "reason", h.reason(),
                    "summary", h.summary() == null ? "" : h.summary())).toList()));
            o.put("bookings", v.bookings());
            o.set("flags", json.valueToTree(c.flags()));
            o.set("review", c.review() == null ? null : json.<JsonNode>valueToTree(ConversationViews.review(c.review(), c.stale())));
            ArrayNode msgs = o.putArray("messages");
            for (ConversationArchive.Msg m : v.messages()) {
                ObjectNode x = msgs.addObject();
                x.put("n", m.n());
                x.put("at", m.at().toString());
                x.put("from", from(m.sender()));
                x.put("type", m.type());
                x.put("text", m.text());
                if (m.run() != null) x.set("agent", json.valueToTree(ConversationViews.run(m.run())));
            }
            b.append(o).append('\n');
        }
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String from(Sender sender) {
        return switch (sender) {
            case CUSTOMER -> "customer";
            case AGENT -> "agent";
            case HUMAN -> "office_staff";
            case SYSTEM -> "system";
        };
    }

    /** A CSV cell: quoted when needed, and never read as a formula by Excel. */
    static String cell(String s) {
        String v = s == null ? "" : s;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) v = "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }
}
