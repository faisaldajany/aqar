package sa.waslah.agent.whatsapp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.text.Words;

/**
 * Messages Hidaa starts by itself, and WhatsApp's rule about them: within 24 hours of the customer's last message any text
 * may be sent, after that only a template Meta approved. Every reminder, alert and offer goes through here, so the rule,
 * the reasons a message did not go out and what the chat keeps of it are the same for all of them. Runs as the office.
 */
@Component
public class WhatsAppSender {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppSender.class);

    public enum Problem { NO_NUMBER, NO_TEMPLATE, REFUSED }

    /** @param error why it did not go out, in words for the office; null when it did */
    public record Sent(String via, Problem problem, String error) {

        static Sent out(String via) {
            return new Sent(via, null, null);
        }

        public boolean ok() {
            return problem == null;
        }
    }

    /**
     * One message in its two forms.
     *
     * @param text   within the 24 hours
     * @param kind   the template after them; null when there is none for it
     * @param params what fills the template
     * @param shown  how the template reads, for the chat
     * @param buttons under the text; a template has its own ({@link WaTemplates.Kind#buttons})
     */
    public record Message(String text, WaTemplates.Kind kind, List<String> params, String shown, List<String> buttons) {

        public Message(String text, WaTemplates.Kind kind, List<String> params, String shown) {
            this(text, kind, params, shown, List.of());
        }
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
            if (m.buttons().isEmpty()) outbound.sendText(conversation, m.text(), Sender.AGENT);
            else outbound.sendMedia(conversation, "text", m.text(), (from, to) -> outbound.client().sendButtons(from, to, m.text(), m.buttons()));
            return Sent.out("TEXT");
        } catch (RuntimeException e) {
            log.warn("Text to conversation {} not sent: {}", conversation, e.getMessage());
            return new Sent("TEXT", Problem.REFUSED, String.valueOf(e.getMessage()));
        }
    }

    /** The approved template, whatever the hour of their last message, kept in the chat so the office and the agent see it. */
    public Sent template(UUID conversation, Message m) {
        ConversationStore.ConversationRef c = conversations.find(conversation).orElse(null);
        WaAccounts.Account a = c == null ? null : (c.waAccountId() == null ? accounts.main() : accounts.forTemplates(c.waAccountId())).orElse(null);
        if (a == null) return new Sent("TEMPLATE", Problem.NO_NUMBER, "لا يوجد رقم واتساب مربوط بهذه المحادثة.");
        Optional<WaTemplates.Resolved> t = m.kind() == null ? Optional.empty() : templates.resolve(a.id(), m.kind());
        if (t.isEmpty()) {
            return new Sent("TEMPLATE", Problem.NO_TEMPLATE, "مضى أكثر من 24 ساعة على آخر رسالة منه"
                    + (m.kind() == null ? "" : "، وقالب «" + m.kind().label + "» لم تعتمده Meta بعد. تابع حالته في صفحة ربط واتساب."));
        }
        try {
            String wamid = send(a, c.waId(), t.get(), m.params());
            keep(a.officeId(), conversation, wamid, m.shown(), Instant.now());
            return Sent.out("TEMPLATE");
        } catch (RuntimeException e) {
            log.warn("{} template to conversation {} not sent: {}", m.kind(), conversation, e.getMessage());
            return new Sent("TEMPLATE", Problem.REFUSED, "رفض واتساب الإرسال: " + e.getMessage());
        }
    }

    /** Whether {@link #toPhone} has a number and an approved template to send this with. */
    public boolean ready(WaTemplates.Kind kind) {
        return accounts.main().flatMap(a -> templates.resolve(a.id(), kind)).isPresent();
    }

    /** The template from the office's main number to someone who is not a customer in a chat: an owner, a tenant, the manager. */
    public Sent toPhone(String phone, WaTemplates.Kind kind, List<String> params) {
        return toPhone(phone, kind, params, wamid -> { });
    }

    /** @param sentAs gets WhatsApp's id of the message, by which an answer to it is known */
    public Sent toPhone(String phone, WaTemplates.Kind kind, List<String> params, Consumer<String> sentAs) {
        return fromMain(phone, kind, params, (from, wamid) -> sentAs.accept(wamid));
    }

    /** The template to someone who never wrote to the office. The chat starts with it, so the office sees them even if they never answer. */
    public Sent toStranger(String phone, WaTemplates.Kind kind, List<String> params) {
        return fromMain(phone, kind, params, (from, wamid) -> {
            Instant now = Instant.now();
            UUID chat = conversations.upsertConversation(from.officeId(), conversations.upsertContact(from.officeId(), phone, null), from.id(), now, false).id();
            keep(from.officeId(), chat, wamid, kind.fill(params), now);
        });
    }

    private Sent fromMain(String phone, WaTemplates.Kind kind, List<String> params, BiConsumer<WaAccounts.Account, String> then) {
        WaAccounts.Account a = accounts.main().orElse(null);
        if (a == null) return new Sent("TEMPLATE", Problem.NO_NUMBER, "اربط رقم واتساب أولا");
        WaTemplates.Resolved t = templates.resolve(a.id(), kind).orElse(null);
        if (t == null) return new Sent("TEMPLATE", Problem.NO_TEMPLATE, "قالب «" + kind.label + "» لم تعتمده Meta بعد");
        try {
            then.accept(a, send(a, phone, t, params));
            return Sent.out("TEMPLATE");
        } catch (RuntimeException e) {
            log.warn("{} template not sent for office {}: {}", kind, a.officeId(), e.getMessage());
            return new Sent("TEMPLATE", Problem.REFUSED, "رفض واتساب الإرسال");
        }
    }

    private void keep(UUID office, UUID conversation, String wamid, String shown, Instant now) {
        conversations.insertMessage(office, conversation, wamid, Sender.SYSTEM, "template", shown, null, "sent", now);
        conversations.touchOutbound(conversation, now);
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
        List<String> clean = params.stream().map(Words::oneLine).toList();
        return outbound.client().sendTemplate(accounts.credentials(from), to, t.name(), t.language(), clean);
    }
}
