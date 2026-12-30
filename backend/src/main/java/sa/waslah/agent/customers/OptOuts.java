package sa.waslah.agent.customers;

import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.IncomingText;

/** «إيقاف» from a customer: no more messages the office starts. */
@Component
class OptOuts implements IncomingText {

    private final ConversationStore conversations;

    OptOuts(ConversationStore conversations) {
        this.conversations = conversations;
    }

    @Override
    public void received(Text t) {
        if (t.asksToStop()) conversations.optOut(t.contact());
    }
}
