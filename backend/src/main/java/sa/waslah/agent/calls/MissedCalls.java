package sa.waslah.agent.calls;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.BillingProperties;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Digits;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.MessagingWindowPolicy;
import sa.waslah.agent.whatsapp.OutboundMessageService;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WaTemplates;

/**
 * Someone called the office and nobody answered: they get a WhatsApp message, and the agent takes it from there.
 * WhatsApp does not tell us about calls on a number that is also in the WhatsApp Business app, as our offices' are, so the
 * office's own phone (an automation app on Android) or phone system reports the call to a private address. Whoever has the
 * address can make the office message a number, so it can be replaced, only Saudi mobiles are messaged, each at most once a
 * day, and at most 50 a day in all.
 */
@RestController
public class MissedCalls {

    private static final Logger log = LoggerFactory.getLogger(MissedCalls.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int PER_DAY = 50;
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+|00)?(?:966|0)?\\s?5(?:[\\s-]?\\d){8}(?!\\d)");

    private final JdbcClient jdbc;
    private final ConversationStore conversations;
    private final WaAccounts accounts;
    private final WaTemplates templates;
    private final OutboundMessageService outbound;
    private final MessagingWindowPolicy window;
    private final Subscription subscription;
    private final BillingProperties billing;
    private final sa.waslah.agent.billing.PlanLimits plans;

    public MissedCalls(JdbcClient jdbc, ConversationStore conversations, WaAccounts accounts, WaTemplates templates,
                       OutboundMessageService outbound, MessagingWindowPolicy window, Subscription subscription, BillingProperties billing,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.conversations = conversations;
        this.accounts = accounts;
        this.templates = templates;
        this.outbound = outbound;
        this.window = window;
        this.subscription = subscription;
        this.billing = billing;
    }

    /** From the phone: the caller's number as a "phone" field, or anywhere in the body. */
    @PostMapping("/api/public/missed-call/{key}")
    Map<String, Object> report(@PathVariable String key, @RequestParam(required = false) String phone, @RequestBody(required = false) String body) {
        UUID office = office(key);
        return TenantContext.call(office, () -> {
            String secret = jdbc.sql("select missed_call_secret from offices where missed_call_secret is not null").query(String.class).optional().orElse("");
            if (secret.isEmpty() || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), key.substring(32).getBytes(StandardCharsets.UTF_8))) {
                throw ApiException.notFound("not_found", "Not found");
            }
            String to = mobile(phone).or(() -> mobile(body)).orElse(null);
            if (to == null) return Map.of("sent", false, "reason", "not_a_saudi_mobile");
            String reason = answer(office, to);
            return reason == null ? Map.of("sent", true) : Map.of("sent", false, "reason", reason);
        });
    }

    private static UUID office(String key) {
        try {
            if (key.length() < 48) throw new IllegalArgumentException();
            byte[] b = HexFormat.of().parseHex(key.substring(0, 32));
            java.nio.ByteBuffer n = java.nio.ByteBuffer.wrap(b);
            return new UUID(n.getLong(), n.getLong());
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("not_found", "Not found");
        }
    }

    static Optional<String> mobile(String s) {
        if (s == null || s.isBlank()) return Optional.empty();
        Matcher m = PHONE.matcher(Digits.latin(s.length() > 2000 ? s.substring(0, 2000) : s).replace("%2B", "+"));
        if (!m.find()) return Optional.empty();
        String d = m.group().replaceAll("\\D", "");
        return Optional.of("966" + d.substring(d.length() - 9));
    }

    /** Runs as the office. Returns why nothing was sent, or null. */
    String answer(UUID office, String phone) {
        if (!subscription.state().serving(Instant.now())) return "not_serving";
        if (!plans.has(sa.waslah.agent.billing.PlanLimits.Feature.MISSED_CALLS)) return "not_in_plan";
        // Our own people calling the office are not customers.
        if (jdbc.sql("select exists(select 1 from marketers where wa_phone = :p) or exists(select 1 from offices where owner_phone = :p)")
                .param("p", phone).query(Boolean.class).single()) return "own_team";
        if (jdbc.sql("select count(*) from missed_calls where sent and created_at > now() - interval '1 day'").query(Integer.class).single() >= PER_DAY) return "daily_limit";
        WaAccounts.Account a = accounts.main().orElse(null);
        if (a == null) return "no_whatsapp";
        WaTemplates.Resolved t = templates.resolve(a.id(), WaTemplates.Kind.MISSED_CALL).orElse(null);
        record Known(UUID id, boolean optedOut, boolean busy, boolean today, Instant lastInbound) {
        }
        Known k = jdbc.sql("""
                        select c.id, k.marketing_opt_out_at is not null, coalesce(c.agent_paused_until > now(), false) or coalesce(c.last_inbound_at > now() - interval '1 hour', false),
                               exists(select 1 from missed_calls x where x.conversation_id = c.id and x.sent and x.created_at > now() - interval '1 day'), c.last_inbound_at
                        from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?""")
                .param(phone).query((rs, n) -> new Known(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getBoolean(3), rs.getBoolean(4),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant())).optional().orElse(null);
        if (k != null && k.optedOut()) return "opted_out";
        if (k != null && k.busy()) return "already_talking";
        if (k != null && k.today()) return "already_sent_today";
        boolean open = k != null && window.isOpen(k.lastInbound(), Instant.now());
        if (!open && t == null) {
            note(office, k == null ? null : k.id(), "قالب «مكالمة لم يرد عليها» لم تعتمده Meta بعد");
            return "template_not_approved";
        }
        String name = jdbc.sql("select name from offices").query(String.class).single().replaceAll("\\s+", " ").trim();
        String text = WaTemplates.Kind.MISSED_CALL.body.replace("{{1}}", name);
        UUID conversation = k == null ? null : k.id();
        try {
            if (open) {
                outbound.sendText(conversation, text, Sender.AGENT);
            } else {
                String wamid = outbound.client().sendTemplate(accounts.credentials(a), phone, t.name(), t.language(), List.of(name));
                Instant now = Instant.now();
                // The chat starts here, so the office sees who called even if they never answer.
                if (conversation == null) {
                    conversation = conversations.upsertConversation(office, conversations.upsertContact(office, phone, null), a.id(), now, false).id();
                }
                conversations.insertMessage(office, conversation, wamid, "OUT", Sender.SYSTEM, "template", text, null, "sent", now);
                conversations.touchOutbound(conversation, now);
            }
            jdbc.sql("insert into missed_calls (office_id, conversation_id, sent) values (?, ?, true)").params(office, conversation).update();
            return null;
        } catch (RuntimeException e) {
            log.warn("Missed call message not sent for office {}: {}", office, e.getMessage());
            note(office, conversation, "رفض واتساب الإرسال");
            return "whatsapp_refused";
        }
    }

    private void note(UUID office, UUID conversation, String error) {
        jdbc.sql("insert into missed_calls (office_id, conversation_id, sent, error) values (?, ?::uuid, false, ?)").params(office, conversation, error).update();
    }

    // ---- The office's settings ----

    @GetMapping("/api/missed-calls")
    Map<String, Object> settings() {
        Map<String, Object> out = new LinkedHashMap<>();
        String secret = jdbc.sql("select missed_call_secret from offices where missed_call_secret is not null").query(String.class).optional().orElse(null);
        String base = billing.portalBaseUrl() == null ? "" : billing.portalBaseUrl().trim().replaceAll("/$", "");
        out.put("url", secret == null ? null : base + "/api/public/missed-call/" + TenantContext.require().toString().replace("-", "") + secret);
        out.put("sentLast30Days", jdbc.sql("select count(*) from missed_calls where sent and created_at > now() - interval '30 days'").query(Integer.class).single());
        out.put("last", jdbc.sql("select sent, error, created_at from missed_calls order by created_at desc limit 1").query((rs, n) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sent", rs.getBoolean(1));
            m.put("error", rs.getString(2));
            m.put("at", rs.getTimestamp(3).toInstant().toString());
            return m;
        }).optional().orElse(null));
        out.put("templateStatus", templates.statuses().stream().filter(r -> "MISSED_CALL".equals(r.get("kind"))).map(r -> r.get("status")).findFirst().orElse(null));
        return out;
    }

    /** Turns it on, or makes a new address (the old one stops working). */
    @PostMapping("/api/missed-calls/address")
    public Map<String, Object> newAddress() {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.MISSED_CALLS);
        byte[] b = new byte[18];
        RANDOM.nextBytes(b);
        jdbc.sql("update offices set missed_call_secret = ?").param(Base64.getUrlEncoder().withoutPadding().encodeToString(b)).update();
        return settings();
    }

    @DeleteMapping("/api/missed-calls/address")
    Map<String, Object> off() {
        jdbc.sql("update offices set missed_call_secret = null").update();
        return settings();
    }
}
