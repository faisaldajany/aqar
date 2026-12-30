package sa.waslah.agent.agent;

import java.util.ArrayList;
import java.util.Collections;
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

    /** Oldest first. */
    List<Msg> recent(UUID conversationId, int limit) {
        List<Msg> list = jdbc.sql("""
                        select id, sender, type, body from messages
                        where conversation_id = ? order by created_at desc limit ?""")
                .params(conversationId, limit)
                .query((rs, n) -> new Msg(rs.getObject("id", UUID.class),
                        Sender.valueOf(rs.getString("sender")), rs.getString("type"), rs.getString("body")))
                .list();
        List<Msg> asc = new ArrayList<>(list);
        Collections.reverse(asc);
        return asc;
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
