package sa.waslah.agent.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.llm.Llm;

/** The last messages of a chat, as the agent sees them. */
@Component
class ChatHistory {

    record Msg(UUID id, Sender sender, String type, String body) {
        boolean fromCustomer() {
            return sender == Sender.CUSTOMER;
        }

        /** A voice note nobody has written out yet. */
        boolean unheard() {
            return "audio".equals(type) && body == null;
        }
    }

    private final JdbcClient jdbc;

    ChatHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Dated(Msg msg, Instant at) {
    }

    /** The agent's latest turn in a chat: the message it answered, and when it was done. */
    record Turn(UUID answered, Instant done) {
    }

    /** Oldest first. */
    List<Msg> recent(UUID conversationId, int limit) {
        List<Dated> list = new ArrayList<>(jdbc.sql("""
                        select id, sender, type, body, created_at from messages
                        where conversation_id = ? order by created_at desc, id desc limit ?""")
                .params(conversationId, limit)
                .query((rs, n) -> new Dated(new Msg(rs.getObject("id", UUID.class),
                        Sender.valueOf(rs.getString("sender")), rs.getString("type"), rs.getString("body")), rs.getTimestamp("created_at").toInstant()))
                .list());
        Collections.reverse(list);
        Turn latest = jdbc.sql("""
                        select trigger_message, created_at from agent_runs
                        where conversation_id = ? and trigger_message is not null order by created_at desc limit 1""")
                .param(conversationId)
                .query((rs, n) -> new Turn(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant())).optional().orElse(null);
        return asAnswered(list, latest);
    }

    /**
     * What a customer writes while the agent is writing its reply is dated before that reply, though the reply never saw it.
     * Those messages go after it, where they are still waiting for an answer.
     */
    static List<Msg> asAnswered(List<Dated> history, Turn latest) {
        List<Dated> out = new ArrayList<>(history);
        int answered = -1;
        for (int i = 0; latest != null && i < history.size(); i++) if (history.get(i).msg().id().equals(latest.answered())) answered = i;
        if (answered >= 0) {
            for (int i = answered + 1; i < out.size(); i++) {
                Dated d = out.get(i);
                if (d.msg().fromCustomer() && d.at().isBefore(latest.done())) out.set(i, new Dated(d.msg(), latest.done()));
            }
            out.sort(Comparator.comparing(Dated::at)); // keeps the order of what has the same time
        }
        return out.stream().map(Dated::msg).toList();
    }

    /** Customer messages become user turns; agent and marketer messages become model turns. Same-role runs are merged. */
    static List<Llm.Turn> toTurns(List<Msg> history) {
        List<Llm.Turn> turns = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        Boolean user = null;
        for (Msg m : history) {
            if (m.sender() == Sender.SYSTEM) continue;
            boolean isUser = m.fromCustomer();
            String text = switch (m.type() == null ? "" : m.type()) {
                case "audio" -> "[رسالة صوتية]" + (m.body() == null ? "" : " " + m.body());
                case "image", "video", "document", "sticker" -> "[" + m.type() + "]" + (m.body() == null ? "" : " " + m.body());
                default -> m.body() == null ? "" : m.body();
            };
            if (m.sender() == Sender.HUMAN) text = "[رد من المسوّق] " + text;
            if (user != null && user != isUser) {
                turns.add(user ? new Llm.UserText(buf.toString()) : new Llm.ModelText(buf.toString()));
                buf.setLength(0);
            }
            if (!buf.isEmpty()) buf.append('\n');
            buf.append(text);
            user = isUser;
        }
        if (user != null && !buf.isEmpty()) {
            turns.add(user ? new Llm.UserText(buf.toString()) : new Llm.ModelText(buf.toString()));
        }
        while (!turns.isEmpty() && !(turns.get(0) instanceof Llm.UserText)) {
            turns.remove(0);
        }
        return turns;
    }
}
