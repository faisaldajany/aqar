package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import sa.waslah.agent.agent.llm.Llm;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.conversation.InboundMessageEvent;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.OutboundMessageService;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/**
 * Answers new customer messages. Runs off the webhook thread, under the message's office.
 * Waits briefly so a burst of messages gets one reply, and stays silent when a human has taken over.
 */
@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);
    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");

    private final WaslahProperties props;
    private final AgentBrain brain;
    private final ConversationStore conversations;
    private final ListingStore listings;
    private final MarketerStore marketers;
    private final OutboundMessageService outbound;
    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    /** One reply at a time per conversation. A lock is dropped when nobody holds or waits for it, so the map stays small. */
    private final ConcurrentHashMap<UUID, Turn> locks = new ConcurrentHashMap<>();

    private static final class Turn {
        final ReentrantLock lock = new ReentrantLock();
        int users;
    }
    private final sa.waslah.agent.billing.PlanLimits plans;
    private final sa.waslah.agent.booking.BookingService bookingService;
    private final sa.waslah.agent.booking.BookingStore bookingStore;
    private final sa.waslah.agent.office.OfficeAlerts alerts;
    private final sa.waslah.agent.billing.Subscription subscription;
    private final WaTemplates templates;
    private final sa.waslah.agent.report.OwnerReports ownerReports;
    private final sa.waslah.agent.rental.Rentals rentals;
    private final sa.waslah.agent.booking.ViewingRatings ratings;
    private final sa.waslah.agent.listing.PropertyOffers offers;
    private final sa.waslah.agent.listing.Bids bids;

    public AgentService(WaslahProperties props, AgentBrain brain, ConversationStore conversations, ListingStore listings,
                        MarketerStore marketers, OutboundMessageService outbound, WaAccounts accounts,
                        WhatsAppClient whatsapp, JdbcClient jdbc, ObjectMapper json,
                        sa.waslah.agent.billing.PlanLimits plans, sa.waslah.agent.office.OfficeAlerts alerts,
                        sa.waslah.agent.booking.BookingService bookingService, sa.waslah.agent.booking.BookingStore bookingStore,
                        sa.waslah.agent.billing.Subscription subscription, WaTemplates templates,
                        sa.waslah.agent.report.OwnerReports ownerReports, sa.waslah.agent.rental.Rentals rentals,
                        sa.waslah.agent.booking.ViewingRatings ratings, sa.waslah.agent.listing.PropertyOffers offers, sa.waslah.agent.listing.Bids bids) {
        this.rentals = rentals;
        this.ratings = ratings;
        this.offers = offers;
        this.bids = bids;
        this.ownerReports = ownerReports;
        this.templates = templates;
        this.subscription = subscription;
        this.bookingService = bookingService;
        this.bookingStore = bookingStore;
        this.plans = plans;
        this.alerts = alerts;
        this.props = props;
        this.brain = brain;
        this.conversations = conversations;
        this.listings = listings;
        this.marketers = marketers;
        this.outbound = outbound;
        this.accounts = accounts;
        this.whatsapp = whatsapp;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Async("agentExecutor")
    @EventListener
    public void onInbound(InboundMessageEvent e) {
        if (!props.agent().enabled()) {
            return;
        }
        try {
            if (props.agent().debounceMs() > 0) {
                Thread.sleep(props.agent().debounceMs());
            }
            Turn turn = locks.compute(e.conversationId(), (k, t) -> {
                Turn x = t == null ? new Turn() : t;
                x.users++;
                return x;
            });
            turn.lock.lock();
            try {
                TenantContext.run(e.officeId(), () -> handle(e));
            } finally {
                turn.lock.unlock();
                locks.computeIfPresent(e.conversationId(), (k, t) -> --t.users == 0 ? null : t);
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.error("Agent failed for conversation {}", e.conversationId(), ex);
            try {
                Throwable root = ex;
                while (root.getCause() != null) root = root.getCause();
                String msg = root.getClass().getSimpleName() + ": " + root.getMessage();
                TenantContext.run(e.officeId(), () -> recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(),
                        "error", msg.length() > 500 ? msg.substring(0, 500) : msg));
            } catch (RuntimeException ignored) {
                // nothing more to do
            }
        }
    }

    record Msg(UUID id, String direction, String sender, String type, String body) {
    }

    void handle(InboundMessageEvent e) {
        Optional<ConversationStore.ConversationRef> conv = conversations.find(e.conversationId());
        if (conv.isEmpty() || !conv.get().agentActive(Instant.now())) {
            return;
        }
        sa.waslah.agent.billing.Subscription.State state = subscription.state();
        if (!state.serving(Instant.now())) {
            // Trial over, subscription lapsed or office suspended: the customer's message stays in the inbox.
            alerts.raise(e.officeId(), "AGENT_STOPPED", null, state.suspendedAt() != null
                            ? "الوكيل متوقف لأن حساب المكتب موقوف من فريق حداء، ورسائل العملاء تنتظر ردكم في واتساب المكتب. تواصل مع الدعم: support@hidaaco.com"
                            : "الوكيل متوقف لأن الاشتراك غير فعّال، ورسائل العملاء تنتظر ردكم في المحادثات. فعّل الاشتراك من صفحة الاشتراك.",
                    "stopped-" + LocalDate.now(RIYADH));
            return;
        }
        List<Msg> history = recent(e.conversationId(), props.agent().historyLimit());
        Msg latestInbound = null;
        for (Msg m : history) {
            if ("IN".equals(m.direction())) latestInbound = m;
        }
        // A newer customer message has its own event; let that one answer.
        if (latestInbound == null || !latestInbound.id().equals(e.messageId())) {
            return;
        }
        // Already answered (e.g. an event replayed after a restart).
        if (!"IN".equals(history.get(history.size() - 1).direction())) {
            return;
        }

        if (limited(e, history)) {
            return;
        }

        if (ownerReplied(e, conv.get(), latestInbound) || renewalReplied(e, conv.get(), latestInbound) || rated(e)) {
            return;
        }

        Llm.Usage heard = hear(e, conv.get(), history);
        latestInbound = history.stream().filter(m -> m.id().equals(e.messageId())).findFirst().orElse(latestInbound);
        if ("audio".equals(latestInbound.type()) && latestInbound.body() == null) {
            send(e.conversationId(), AgentPrompt.VOICE_NOTE_REPLY);
            alerts.raise(e.officeId(), "VOICE_NOTE", e.conversationId(),
                    "عميل أرسل رسالة صوتية لم يفهمها حداء، وطلب منه يعيدها أو يكتب طلبه. تقدر تسمعها وترد من واتساب المكتب",
                    "voice-" + e.conversationId() + "-" + LocalDate.now(RIYADH));
            recordRun(e, "none", heard, 0, json.createArrayNode(), "voice_note", null);
            return;
        }

        List<Llm.Turn> turns = toTurns(history);
        Set<String> prior = new HashSet<>();
        for (Msg m : history) {
            if ("AGENT".equals(m.sender())) prior.addAll(ReplyGuard.licensesIn(m.body()));
        }
        record Office(String name, String fal) {
        }
        Office office = jdbc.sql("select name, fal_license from offices").query((rs, n) -> new Office(rs.getString(1), rs.getString(2)))
                .optional().orElse(new Office("المكتب", null));
        String officeName = office.name(), fal = office.fal();
        String customer = jdbc.sql("""
                        select coalesce(k.profile_name, '') || ' (' || k.wa_id || ')'
                        from conversations c join contacts k on k.id = c.contact_id where c.id = ?""")
                .param(e.conversationId()).query(String.class).single();

        DbAgentTools tools = new DbAgentTools(e.officeId(), e.conversationId(), customer, json, jdbc, listings,
                marketers, conversations, (m, label, summary) -> alertMarketer(conv.get(), m, label, summary),
                props.agent().humanPauseHours(), listing -> sendCard(e.conversationId(), listing), bookingService, bookingStore, offers, bids);

        List<AgentPrompt.Fact> facts = jdbc.sql("select question, answer from agent_facts order by created_at limit 40")
                .query((rs, n) -> new AgentPrompt.Fact(rs.getString(1), rs.getString(2))).list();
        AgentBrain.Outcome out = brain.respond(AgentPrompt.system(officeName, fal, LocalDate.now(RIYADH), facts), turns, tools, prior);
        boolean firstReply = history.stream().noneMatch(m -> "AGENT".equals(m.sender()));
        send(e.conversationId(), AgentPrompt.withIntro(out.reply(), firstReply, officeName, fal));

        ArrayNode calls = json.createArrayNode();
        for (AgentBrain.ToolCallLog c : out.toolCalls()) {
            com.fasterxml.jackson.databind.node.ObjectNode o = calls.addObject();
            o.put("name", c.name());
            o.set("args", c.args());
            o.set("result", c.result());
        }
        String error = out.failure();
        if (!tools.errors().isEmpty()) {
            error = (error == null ? "" : error + " | ") + "tool errors: " + String.join("; ", tools.errors());
        }
        recordRun(e, brain.model(), out.usage().plus(heard), out.latencyMs(), calls, out.fallback() ? "fallback" : "replied", error);
        usageAlerts(e.officeId());
    }

    /** At most this many voice notes are written out for one reply (a customer often sends several in a row). */
    static final int MAX_VOICE_NOTES = 5;

    /**
     * Writes out the voice notes this reply answers: the ones since the office's last message. The text is kept as the
     * message's body, so the inbox shows it and later turns read it. One that cannot be fetched or understood stays without.
     */
    private Llm.Usage hear(InboundMessageEvent e, ConversationStore.ConversationRef conv, List<Msg> history) {
        Llm.Usage usage = Llm.Usage.NONE;
        int done = 0;
        for (int i = history.size() - 1; i >= 0 && done < MAX_VOICE_NOTES && "IN".equals(history.get(i).direction()); i--) {
            Msg m = history.get(i);
            if (!"audio".equals(m.type()) || m.body() != null) continue;
            done++;
            try {
                String media = jdbc.sql("select media_id from messages where id = ? and media_id is not null").param(m.id())
                        .query(String.class).optional().orElse(null);
                WaAccounts.Account account = conv.waAccountId() == null ? null : accounts.byId(conv.waAccountId()).orElse(null);
                if (media == null || account == null) continue;
                WhatsAppClient.Media audio = whatsapp.downloadMedia(accounts.credentials(account), media);
                Llm.Transcript t = brain.transcribe(audio.bytes(), audio.contentType());
                usage = usage.plus(t.usage());
                if (t.text().isBlank()) continue;
                String text = t.text().length() > 4000 ? t.text().substring(0, 4000) : t.text();
                jdbc.sql("update messages set body = ? where id = ?").params(text, m.id()).update();
                history.set(i, new Msg(m.id(), m.direction(), m.sender(), m.type(), text));
            } catch (RuntimeException ex) {
                log.warn("Voice note in conversation {} not written out: {}", e.conversationId(), ex.getMessage());
            }
        }
        return usage;
    }

    /** A tenant or owner answering the rent reminder: renewing is between them and the office. */
    private boolean renewalReplied(InboundMessageEvent e, ConversationStore.ConversationRef conv, Msg latest) {
        Optional<String> who = rentals.answeredBy(conv.waId());
        if (who.isEmpty()) return false;
        String said = who.get() + (latest.body() == null ? "" : ": " + latest.body());
        send(e.conversationId(), "وصلنا ردك، والمكتب يتواصل معك بخصوص العقد");
        handoffQuietly(e, said);
        alerts.raise(e.officeId(), "RENEWAL_REPLY", e.conversationId(), said, "renewal-reply-" + e.messageId());
        recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "renewal_reply", null);
        return true;
    }

    /** Thanks the customer for rating a viewing. A bad one goes to the office; a good one with something to answer goes on to the agent. */
    private boolean rated(InboundMessageEvent e) {
        sa.waslah.agent.booking.ViewingRatings.Rating r = ratings.of(e.messageId()).orElse(null);
        if (r == null || (r.stars() > 2 && r.note() != null)) return false;
        if (r.stars() <= 2) {
            send(e.conversationId(), "نعتذر أن الزيارة ما كانت على قد توقعك، وشكراً على صراحتك. وصلت ملاحظتك للمكتب ويتواصل معك");
            handoffQuietly(e, "قيّم معاينة «" + r.listing() + "» بـ" + r.stars() + " من 5" + (r.note() == null ? "" : ": " + r.note()));
        } else {
            send(e.conversationId(), "شكراً على تقييمك. تبي نكمل معك على هذا العقار، أو أدور لك عقارات ثانية قريبة منه؟");
        }
        recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "rated", null);
        return true;
    }

    /** A property owner answering their weekly report is not a customer: the office gets the chat. */
    private boolean ownerReplied(InboundMessageEvent e, ConversationStore.ConversationRef conv, Msg latest) {
        Optional<String> property = ownerReports.answeredBy(conv.waId());
        if (property.isEmpty()) return false;
        if (sa.waslah.agent.conversation.CustomerOutreach.isStop(latest.body())) {
            send(e.conversationId(), "أبشر، أوقفنا التقرير الأسبوعي");
        } else {
            handoffQuietly(e, "مالك العقار «" + property.get() + "» رد على التقرير الأسبوعي"
                    + (latest.body() == null ? "" : ": " + latest.body()));
            alerts.raise(e.officeId(), "OWNER_REPLY", e.conversationId(), "مالك العقار «" + property.get()
                    + "» رد على التقرير الأسبوعي. رد عليه من المحادثات", "owner-reply-" + e.messageId());
        }
        recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "owner_reply", null);
        return true;
    }

    /**
     * Abuse protection: at most N agent replies per customer per day, and silence for a customer
     * repeating the same message. The first time a limit is hit, the office gets the chat.
     */
    private boolean limited(InboundMessageEvent e, List<Msg> history) {
        if (plans.mustHandOver(e.conversationId())) {
            String month = LocalDate.now(RIYADH).toString().substring(0, 7);
            alerts.raise(e.officeId(), "PLAN_LIMIT", null,
                    "وصلت حد محادثات باقة البداية هذا الشهر، فصار حداء يحوّل لك المحادثات الجديدة. رقِّ الباقة ليكمل الرد عنك.",
                    "plan-limit-" + month);
            handoffQuietly(e, "تجاوز المكتب حد محادثات الباقة هذا الشهر، فتحولت المحادثة للمكتب.");
            recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "plan_limit", null);
            return true;
        }
        int cap = props.agent().dailyReplyCap();
        if (cap > 0 && plans.repliesTodayInConversation(e.conversationId()) >= cap) {
            String key = "cap-" + e.conversationId() + "-" + LocalDate.now(RIYADH);
            if (alerts.raise(e.officeId(), "REPLY_CAP", e.conversationId(),
                    "عميل تجاوز " + cap + " رداً آلياً اليوم؛ توقف الوكيل في محادثته حتى الغد.", key)) {
                handoffQuietly(e, "تجاوز العميل الحد اليومي للردود الآلية (" + cap + "). راجع المحادثة.");
                recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "capped", null);
            }
            return true;
        }
        List<String> lastInbound = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && lastInbound.size() < 5; i--) {
            Msg m = history.get(i);
            // Voice notes not written out yet all look the same (no text), so they are told apart by their id.
            if ("IN".equals(m.direction())) lastInbound.add(m.body() == null ? String.valueOf(m.id()) : m.body().trim());
        }
        if (lastInbound.size() == 5 && lastInbound.stream().distinct().count() == 1) {
            recordRun(e, "none", Llm.Usage.NONE, 0, json.createArrayNode(), "spam", null);
            return true;
        }
        return false;
    }

    private void handoffQuietly(InboundMessageEvent e, String summary) {
        jdbc.sql("insert into handoffs (office_id, conversation_id, reason, summary) values (?, ?, 'OTHER', ?)")
                .params(e.officeId(), e.conversationId(), summary).update();
        conversations.pauseAgent(e.conversationId(), ConversationStore.humanPauseUntil(Instant.now(), 24));
    }

    private void usageAlerts(UUID officeId) {
        try {
            sa.waslah.agent.billing.PlanLimits.Usage u = plans.usageThisMonth();
            String month = u.periodStart().toString().substring(0, 7);
            if (u.percent() >= 100) {
                String tail = u.plan().handsOverAtLimit()
                        ? "المحادثات الجديدة تتحول لك مباشرة حتى بداية الشهر، أو رقِّ الباقة ليكمل حداء الرد."
                        : "المحادثة الإضافية تُحتسب بـ" + u.plan().overagePerConversationSar.stripTrailingZeros().toPlainString() + " ريال.";
                alerts.raise(officeId, "USAGE", null, "وصلت حد المحادثات في باقتك هذا الشهر (" + u.included() + "). " + tail,
                        "usage-100-" + month);
            } else if (u.percent() >= 80) {
                alerts.raise(officeId, "USAGE", null, "استهلكت 80% من محادثات باقتك هذا الشهر.", "usage-80-" + month);
            }
        } catch (RuntimeException ex) {
            log.warn("Usage alert failed: {}", ex.getMessage());
        }
    }

    /** Sends a listing's map pin and up to 3 photos; returns what was sent for the model. */
    private com.fasterxml.jackson.databind.JsonNode sendCard(UUID conversationId, ListingStore.Listing l) {
        com.fasterxml.jackson.databind.node.ObjectNode out = json.createObjectNode();
        try {
            boolean pin = false;
            if (l.hasLocation()) {
                outbound.sendMedia(conversationId, "location", "موقع " + l.title() + "، حي " + l.district(),
                        "geo:" + l.latitude() + "," + l.longitude(), (cred, to) -> outbound.client().sendLocation(cred, to, l.latitude(), l.longitude(), l.title(), "حي " + l.district()));
                pin = true;
            }
            int photos = 0;
            for (ListingStore.Photo p : listings.photos(l.id(), 3)) {
                outbound.sendMedia(conversationId, "image", l.title(), "/api/listings/" + l.id() + "/photos/" + p.id(), (cred, to) ->
                        outbound.client().sendImageId(cred, to, outbound.client().uploadMedia(cred, p.bytes(), p.contentType()), null));
                photos++;
            }
            for (String url : l.photoUrls()) {
                if (photos >= 3) break;
                outbound.sendMedia(conversationId, "image", l.title(), url, (cred, to) -> outbound.client().sendImageLink(cred, to, url, null));
                photos++;
            }
            out.put("sent_location", pin);
            out.put("photos_sent", photos);
            if (l.videoUrl() != null) out.put("video_url", l.videoUrl());
            if (!pin && photos == 0 && l.videoUrl() == null) {
                out.put("note", "لا توجد صور أو موقع لهذا العقار بعد؛ اعرض على العميل أن يرسلها المسوّق.");
            } else if (!pin) {
                out.put("note", "لم يُرسل موقع: لا يوجد موقع مسجّل لهذا العقار. لا تقل للعميل إن الموقع وصله؛ اعرض أن يرسله المسوّق.");
            } else if (photos == 0) {
                out.put("note", "لم تُرسل صور: لا توجد صور لهذا العقار. لا تقل للعميل إن الصور وصلته.");
            }
        } catch (ApiException ex) {
            out.put("error", "تعذّر إرسال تفاصيل العقار");
        }
        return out;
    }

    private List<Msg> recent(UUID conversationId, int limit) {
        List<Msg> list = jdbc.sql("""
                        select id, direction, sender, type, body from messages
                        where conversation_id = ? order by created_at desc limit ?""")
                .params(conversationId, limit)
                .query((rs, n) -> new Msg(rs.getObject("id", UUID.class), rs.getString("direction"),
                        rs.getString("sender"), rs.getString("type"), rs.getString("body")))
                .list();
        List<Msg> asc = new ArrayList<>(list);
        java.util.Collections.reverse(asc);
        return asc;
    }

    /** Customer messages become user turns; agent and marketer messages become model turns. Same-role runs are merged. */
    static List<Llm.Turn> toTurns(List<Msg> history) {
        List<Llm.Turn> turns = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        Boolean user = null;
        for (Msg m : history) {
            if ("SYSTEM".equals(m.sender())) continue;
            boolean isUser = "CUSTOMER".equals(m.sender());
            String text = switch (m.type() == null ? "" : m.type()) {
                case "audio" -> "[رسالة صوتية]" + (m.body() == null ? "" : " " + m.body());
                case "image", "video", "document", "sticker" -> "[" + m.type() + "]" + (m.body() == null ? "" : " " + m.body());
                default -> m.body() == null ? "" : m.body();
            };
            if ("HUMAN".equals(m.sender())) text = "[رد من المسوّق] " + text;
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

    private void send(UUID conversationId, String text) {
        try {
            outbound.sendText(conversationId, text, Sender.AGENT);
        } catch (ApiException ex) {
            log.warn("Agent reply not sent ({}): {}", ex.code(), ex.getMessage());
        }
    }

    private void alertMarketer(ConversationStore.ConversationRef conv, MarketerStore.Marketer m, String customer, String summary) {
        if (conv.waAccountId() == null || ConversationStore.SANDBOX.equals(conv.waId())) {
            return;
        }
        try {
            WaAccounts.Account acct = accounts.forTemplates(conv.waAccountId()).orElse(null);
            if (acct == null) return;
            Optional<WaTemplates.Resolved> template = templates.resolve(acct.id(), WaTemplates.Kind.HANDOFF);
            if (template.isEmpty()) return;
            // Template parameters cannot contain line breaks or runs of spaces.
            whatsapp.sendTemplate(accounts.credentials(acct), m.waPhone(), template.get().name(), template.get().language(),
                    List.of(customer, summary.replaceAll("\\s+", " ").trim()));
        } catch (RuntimeException ex) {
            log.warn("Could not alert marketer {}: {}", m.id(), ex.getMessage());
        }
    }

    private void recordRun(InboundMessageEvent e, String model, Llm.Usage usage, long latencyMs, ArrayNode calls,
                           String outcome, String error) {
        jdbc.sql("""
                insert into agent_runs (office_id, conversation_id, trigger_message, model, input_tokens, output_tokens,
                                        latency_ms, tool_calls, outcome, error)
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)""")
                .params(e.officeId(), e.conversationId(), e.messageId(), model, usage.inputTokens(), usage.outputTokens(),
                        (int) latencyMs, calls.toString(), outcome, error)
                .update();
        if (List.of("replied", "fallback", "voice_note").contains(outcome)) {
            plans.countConversation(e.officeId(), e.conversationId());
        }
    }
}
