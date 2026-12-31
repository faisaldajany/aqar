package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.InboundMessageEvent;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.rental.Maintenance;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Answers new customer messages. Runs off the webhook thread, under the message's office.
 * Waits briefly so a burst of messages gets one reply, and stays silent when a human has taken over.
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    private final WaslahProperties props;
    private final ChatTurns turns;
    private final ConversationStore conversations;
    private final Subscription subscription;
    private final ChatHistory history;
    private final List<BeforeTheAgent> before;
    private final VoiceNotes voiceNotes;
    private final SharedAds sharedAds;
    private final Maintenance maintenance;
    private final AgentBriefing briefing;
    private final AgentBrain brain;
    private final AgentToolbox toolbox;
    private final AgentVoice voice;
    private final AgentRuns runs;
    private final ReplyLimits limits;
    private final OfficeAlerts alerts;

    public AgentService(WaslahProperties props, ChatTurns turns, ConversationStore conversations,
                        Subscription subscription, ChatHistory history, List<BeforeTheAgent> before,
                        VoiceNotes voiceNotes, SharedAds sharedAds, Maintenance maintenance, AgentBriefing briefing, AgentBrain brain, AgentToolbox toolbox,
                        AgentVoice voice, AgentRuns runs, ReplyLimits limits, OfficeAlerts alerts) {
        this.props = props;
        this.turns = turns;
        this.conversations = conversations;
        this.subscription = subscription;
        this.history = history;
        this.before = before;
        this.voiceNotes = voiceNotes;
        this.sharedAds = sharedAds;
        this.maintenance = maintenance;
        this.briefing = briefing;
        this.brain = brain;
        this.toolbox = toolbox;
        this.voice = voice;
        this.runs = runs;
        this.limits = limits;
        this.alerts = alerts;
    }

    @Async("agentExecutor")
    @EventListener
    public void onInbound(InboundMessageEvent e) {
        if (!props.agent().enabled()) return;
        try {
            if (props.agent().debounceMs() > 0) Thread.sleep(props.agent().debounceMs());
            turns.take(e.conversationId(), () -> TenantContext.run(e.officeId(), () -> handle(e)));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.error("Agent failed for conversation {}", e.conversationId(), ex);
            try {
                TenantContext.run(e.officeId(), () -> {
                    runs.failed(e, ex);
                    voice.notSent(e.conversationId());
                });
            } catch (RuntimeException ignored) {
                // nothing more to do
            }
        }
    }

    void handle(InboundMessageEvent e) {
        ConversationStore.ConversationRef chat = conversations.find(e.conversationId()).orElse(null);
        if (chat == null || !chat.agentActive(Instant.now()) || !serving(e.officeId())) return;
        Incoming in = new Incoming(e, chat, history.recent(e.conversationId(), props.agent().historyLimit()));
        if (!in.waiting()) return;
        for (BeforeTheAgent b : before) if (b.settles(in)) return;
        Llm.Usage heard = voiceNotes.writeOut(in);
        if (in.message().unheard()) askToRepeat(in, heard);
        else reply(in, heard.plus(sharedAds.writeOut(in)));
    }

    /** Trial over, subscription lapsed or office suspended: the customer's message stays in the inbox. */
    private boolean serving(UUID office) {
        Subscription.State state = subscription.state();
        if (state.serving(Instant.now())) return true;
        alerts.raise(office, "AGENT_STOPPED", null, state.suspendedAt() != null
                        ? "الوكيل متوقف لأن حساب المكتب موقوف من فريق حداء، ورسائل العملاء تنتظر ردكم في واتساب المكتب. تواصل مع الدعم: support@hidaaco.com"
                        : "الوكيل متوقف لأن الاشتراك غير فعّال، ورسائل العملاء تنتظر ردكم في المحادثات. فعّل الاشتراك من صفحة الاشتراك.",
                "stopped-" + Riyadh.today());
        return false;
    }

    private void askToRepeat(Incoming in, Llm.Usage heard) {
        voice.say(in.conversation(), AgentPrompt.VOICE_NOTE_REPLY);
        alerts.raise(in.office(), "VOICE_NOTE", in.conversation(),
                "عميل أرسل رسالة صوتية لم يفهمها حداء، وطلب منه يعيدها أو يكتب طلبه. تقدر تسمعها وترد من واتساب المكتب",
                "voice-" + in.conversation() + "-" + Riyadh.today());
        runs.record(in.event(), "none", heard, 0, JsonNodeFactory.instance.arrayNode(), Outcome.VOICE_NOTE, null);
    }

    private void reply(Incoming in, Llm.Usage heard) {
        AgentBriefing.Office office = briefing.office();
        AgentToolbox.Tools tools = toolbox.open(in);
        AgentBrain.Outcome out = brain.respond(office.system() + AgentPrompt.tenant(maintenance.homes(in.chat.waId())), ChatHistory.toTurns(in.history()), tools, in.licensesGiven());
        boolean sent = voice.say(in.conversation(), office.introduced(out.reply(), in.firstReply()));

        ArrayNode calls = JsonNodeFactory.instance.arrayNode();
        for (AgentBrain.ToolCallLog c : out.toolCalls()) {
            ObjectNode o = calls.addObject();
            o.put("name", c.name());
            o.set("args", c.args());
            o.set("result", c.result());
        }
        String error = out.failure();
        if (!tools.errors().isEmpty()) {
            error = (error == null ? "" : error + " | ") + "tool errors: " + String.join("; ", tools.errors());
        }
        runs.record(in.event(), brain.model(), out.usage().plus(heard), out.latencyMs(), calls,
                !sent ? Outcome.ERROR : out.fallback() ? Outcome.FALLBACK : Outcome.REPLIED, sent ? error : "not sent" + (error == null ? "" : " | " + error)); // not one of the plan's conversations when nothing arrived
        limits.warnIfNearlyUsed(in.office());
    }
}
