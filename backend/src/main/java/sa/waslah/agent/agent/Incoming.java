package sa.waslah.agent.agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.conversation.InboundMessageEvent;

/** The customer's message being answered, with its chat. */
final class Incoming {

    private final InboundMessageEvent event;
    final ConversationStore.ConversationRef chat;
    private final List<ChatHistory.Msg> history;

    Incoming(InboundMessageEvent event, ConversationStore.ConversationRef chat, List<ChatHistory.Msg> history) {
        this.event = event;
        this.chat = chat;
        this.history = new ArrayList<>(history);
    }

    InboundMessageEvent event() {
        return event;
    }

    UUID office() {
        return event.officeId();
    }

    UUID conversation() {
        return event.conversationId();
    }

    List<ChatHistory.Msg> history() {
        return List.copyOf(history);
    }

    /**
     * Whether this is the message to answer: the customer's last one (a newer one has its own event), with nothing said
     * after it (an event can be replayed after a restart).
     */
    boolean waiting() {
        ChatHistory.Msg last = null;
        for (ChatHistory.Msg m : history) if (m.fromCustomer()) last = m;
        return last != null && last.id().equals(event.messageId()) && history.get(history.size() - 1).fromCustomer();
    }

    ChatHistory.Msg message() {
        return history.stream().filter(m -> m.id().equals(event.messageId())).findFirst().orElseThrow();
    }

    /** « : what they wrote», or nothing for a message without words. */
    String said() {
        return message().body() == null ? "" : ": " + message().body();
    }

    /** A voice note was written out. */
    void heard(ChatHistory.Msg note, String text) {
        history.set(history.indexOf(note), new ChatHistory.Msg(note.id(), note.sender(), note.type(), text));
    }

    boolean firstReply() {
        return history.stream().noneMatch(m -> m.sender() == Sender.AGENT);
    }

    /** Ad licenses the agent already gave this customer. */
    Set<String> licensesGiven() {
        Set<String> given = new HashSet<>();
        for (ChatHistory.Msg m : history) if (m.sender() == Sender.AGENT) given.addAll(ReplyGuard.licensesIn(m.body()));
        return given;
    }
}
