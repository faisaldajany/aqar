package sa.waslah.agent.agent;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.OutboundMessageService;

/** What the agent says in a chat. When WhatsApp refuses a message the turn goes on, and the office is told to answer the customer. */
@Component
class AgentVoice {

    private static final Logger log = LoggerFactory.getLogger(AgentVoice.class);

    private final OutboundMessageService outbound;
    private final OfficeAlerts alerts;

    AgentVoice(OutboundMessageService outbound, OfficeAlerts alerts) {
        this.outbound = outbound;
        this.alerts = alerts;
    }

    /** Whether it went out. */
    boolean say(UUID conversationId, String text) {
        try {
            outbound.sendText(conversationId, text, Sender.AGENT);
            return true;
        } catch (ApiException ex) {
            log.warn("Agent reply not sent ({}): {}", ex.code(), ex.getMessage());
            notSent(conversationId);
            return false;
        } catch (RuntimeException ex) {
            log.error("Agent reply not sent", ex); // ours, not WhatsApp's
            notSent(conversationId);
            return false;
        }
    }

    /** Once a day for each chat: a number that lost its connection fails for everyone who writes. */
    void notSent(UUID conversationId) {
        alerts.raise(TenantContext.require(), "REPLY_FAILED", conversationId, "عميل كتب لكم وما وصله رد حداء بسبب خلل في الإرسال. افتح المحادثة ورد عليه، وإذا تكرر أعد ربط الرقم",
                "reply-failed-" + conversationId + "-" + Riyadh.today());
    }
}
