package sa.waslah.agent.agent;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.whatsapp.OutboundMessageService;

/** What the agent says in a chat. A message WhatsApp refuses is logged; the turn goes on. */
@Component
class AgentVoice {

    private static final Logger log = LoggerFactory.getLogger(AgentVoice.class);

    private final OutboundMessageService outbound;

    AgentVoice(OutboundMessageService outbound) {
        this.outbound = outbound;
    }

    void say(UUID conversationId, String text) {
        try {
            outbound.sendText(conversationId, text, Sender.AGENT);
        } catch (ApiException ex) {
            log.warn("Agent reply not sent ({}): {}", ex.code(), ex.getMessage());
        }
    }
}
