package sa.waslah.agent.whatsapp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;

/**
 * Messages Hidaa starts by itself, and WhatsApp's rule about them: within 24 hours of the customer's last message any text
 * may be sent, after that only a template Meta approved. Every reminder, alert and offer goes through here, so the rule,
 * the reasons a message did not go out and what the chat keeps of it are the same for all of them. Runs as the office.
 */
@Component
public class WhatsAppSender {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppSender.class);

    /** @param error why it did not go out, in words for the office; null when it did */
    public record Sent(String via, String error) {
        public boolean ok() {
            return error == null;
        }
    }

    /**
     * One message in its two forms.
     *
     * @param text   within the 24 hours
     * @param kind   the template after them; null when there is none for it
     * @param params what fills the template
     * @param shown  how the template reads, for the chat
     */
    public record Message(String text, WaTemplates.Kind kind, List<String> params, String shown) {
    }

    private final OutboundMessageService outbound;
    private final ConversationStore conversations;
    private final WaAccounts accounts;
    private final WaTemplates templates;
    private final MessagingWindowPolicy window;

    public WhatsAppSender(OutboundMessageService outbound, ConversationStore conversations, WaAccounts accounts, WaTemplates templates,
                          MessagingWindowPolicy window) {
        this.outbound = outbound;
        this.conversations = conversations;
        this.accounts = accounts;
        this.templates = templates;
        this.window = window;
    }

    /** Sends the text if WhatsApp still allows it, else the template. Never throws: a customer who cannot be reached is an answer. */
    public Sent toCustomer(UUID conversation, Message m) {
        ConversationStore.ConversationRef c = conversations.find(conversation).orElse(null);
        if (c == null || !window.isOpen(c.lastInboundAt(), Instant.now())) return template(conversation, m);
        try {
            outbound.sendText(conversation, m.text(), Sender.AGENT);
            return new Sent("TEXT", null);
        } catch (RuntimeException e) {
            log.warn("Text to conversation {} not sent: {}", conversation, e.getMessage());
            return new Sent("TEXT", String.valueOf(e.getMessage()));
        }
    }

    /** The approved template, whatever the hour of their last message, kept in the chat so the office and the agent see it. */
    public Sent template(UUID conversation, Message m) {
        ConversationStore.ConversationRef c = conversations.find(conversation).orElse(null);
        WaAccounts.Account a = c == null || c.waAccountId() == null ? null : accounts.forTemplates(c.waAccountId()).orElse(null);
        if (a == null) return new Sent("TEMPLATE", "لا يوجد رقم واتساب مربوط بهذه المحادثة.");
        Optional<WaTemplates.Resolved> t = m.kind() == null ? Optional.empty() : templates.resolve(a.id(), m.kind());
        if (t.isEmpty()) {
            return new Sent("TEMPLATE", "مضى أكثر من 24 ساعة على آخر رسالة منه"
                    + (m.kind() == null ? "" : "، وقالب «" + m.kind().label + "» لم تعتمده Meta بعد. تابع حالته في صفحة ربط واتساب."));
        }
        try {
            String wamid = send(a, c.waId(), t.get(), m.params());
            Instant now = Instant.now();
            conversations.insertMessage(a.officeId(), conversation, wamid, "OUT", Sender.SYSTEM, "template", m.shown(), null, "sent", now);
            conversations.touchOutbound(conversation, now);
            return new Sent("TEMPLATE", null);
        } catch (RuntimeException e) {
            log.warn("{} template to conversation {} not sent: {}", m.kind(), conversation, e.getMessage());
            return new Sent("TEMPLATE", "رفض واتساب الإرسال: " + e.getMessage());
        }
    }

    /** Tells a marketer on their own WhatsApp that a customer is theirs. Best effort: the customer is on the portal either way. */
    public void toMarketer(UUID waAccount, String phone, String customer, String summary) {
        if (waAccount == null) return;
        try {
            WaAccounts.Account a = accounts.forTemplates(waAccount).orElse(null);
            if (a == null) return;
            Optional<WaTemplates.Resolved> t = templates.resolve(a.id(), WaTemplates.Kind.HANDOFF);
            if (t.isPresent()) send(a, phone, t.get(), List.of(customer, summary));
        } catch (RuntimeException e) {
            log.warn("Could not alert a marketer: {}", e.getMessage());
        }
    }

    /** Meta refuses a parameter with a line break or a run of spaces. */
    private String send(WaAccounts.Account from, String to, WaTemplates.Resolved t, List<String> params) {
        List<String> clean = params.stream().map(p -> p == null ? "" : p.replaceAll("\\s+", " ").trim()).toList();
        return outbound.client().sendTemplate(accounts.credentials(from), to, t.name(), t.language(), clean);
    }
}
