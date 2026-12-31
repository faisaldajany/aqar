package sa.waslah.agent.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.config.WaslahProperties;

/**
 * Graph API calls used during Embedded Signup. Endpoints are listed in docs/meta-integration.md
 * with the items that must be checked against Meta's current documentation before going live.
 */
public class MetaGraphClient {

    public record PhoneInfo(String displayPhone, String verifiedName) {
    }

    /** A message template on a WhatsApp Business account, as Meta reports it. */
    public record TemplateState(String id, String name, String status, String rejectedReason) {
    }

    private static final Logger log = LoggerFactory.getLogger(MetaGraphClient.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient http;
    private final WaslahProperties.WhatsApp cfg;

    public MetaGraphClient(RestClient.Builder builder, WaslahProperties.WhatsApp cfg) {
        this.cfg = cfg;
        this.http = GraphHttp.client(builder, cfg.graphVersion());
    }

    /** Exchanges the code returned by FB.login for a business integration system user token. */
    public String exchangeCode(String code) {
        JsonNode res = call(() -> http.get()
                .uri(b -> b.path("/oauth/access_token")
                        .queryParam("client_id", cfg.appId())
                        .queryParam("client_secret", cfg.appSecret())
                        .queryParam("code", code)
                        .build())
                .retrieve().body(JsonNode.class));
        String token = res == null ? "" : res.path("access_token").asText("");
        if (token.isBlank()) {
            throw ApiException.badGateway("meta_token_failed", "تعذّر إكمال الربط مع Meta. حاول مرة أخرى.");
        }
        return token;
    }

    /** Subscribes our app to the office's WABA so its webhooks reach us. */
    public void subscribeApp(String wabaId, String token) {
        call(() -> http.post().uri("/{waba}/subscribed_apps", wabaId)
                .headers(h -> h.setBearerAuth(token))
                .retrieve().body(JsonNode.class));
    }

    /** Stops this account's webhooks reaching us. */
    public void unsubscribeApp(String wabaId, String token) {
        call(() -> http.delete().uri("/{waba}/subscribed_apps", wabaId)
                .headers(h -> h.setBearerAuth(token))
                .retrieve().body(JsonNode.class));
    }

    public PhoneInfo phoneInfo(String phoneNumberId, String token) {
        JsonNode res = call(() -> http.get()
                .uri(b -> b.path("/{id}").queryParam("fields", "display_phone_number,verified_name").build(phoneNumberId))
                .headers(h -> h.setBearerAuth(token))
                .retrieve().body(JsonNode.class));
        return new PhoneInfo(
                res == null ? null : res.path("display_phone_number").asText(null),
                res == null ? null : res.path("verified_name").asText(null));
    }

    /**
     * Coexistence (number stays on the WhatsApp Business app): asks Meta for the app's contacts and its recent chats. Meta
     * gives each once per onboarding, so a number that was connected before is refused (#135000), and the number works
     * without them. So a refusal is logged and never thrown. Returns what Meta agreed to send.
     */
    public List<String> startCoexistenceSync(String phoneNumberId, String token) {
        List<String> agreed = new ArrayList<>();
        for (String syncType : List.of("smb_app_state_sync", "history")) {
            try {
                call(() -> http.post().uri("/{id}/smb_app_data", phoneNumberId)
                        .headers(h -> h.setBearerAuth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("messaging_product", "whatsapp", "sync_type", syncType))
                        .retrieve().body(JsonNode.class));
                agreed.add(syncType);
            } catch (ApiException e) {
                log.warn("{} not synced for number {}: {}", syncType, phoneNumberId, e.getMessage());
            }
        }
        return agreed;
    }

    /** Only for numbers moved fully to the Cloud API (not coexistence). */
    public void register(String phoneNumberId, String token, String pin) {
        call(() -> http.post().uri("/{id}/register", phoneNumberId)
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("messaging_product", "whatsapp", "pin", pin))
                .retrieve().body(JsonNode.class));
    }

    /**
     * Creates a Utility template with one body component on the office's account. Meta reviews it (usually minutes)
     * and answers PENDING, APPROVED or REJECTED. If a template with this name and language already exists there, the
     * existing one is returned instead.
     */
    public TemplateState createTemplate(String wabaId, String token, String name, String language, String body,
                                        List<String> example) {
        return createTemplate(wabaId, token, name, language, body, example, "UTILITY", List.of());
    }

    /** @param category UTILITY or MARKETING */
    public TemplateState createTemplate(String wabaId, String token, String name, String language, String body,
                                        List<String> example, String category, List<String> buttons) {
        List<Map<String, Object>> components = new ArrayList<>();
        components.add(Map.of("type", "BODY", "text", body, "example", Map.of("body_text", List.of(example))));
        if (!buttons.isEmpty()) {
            components.add(Map.of("type", "BUTTONS", "buttons", buttons.stream().map(b -> Map.of("type", "QUICK_REPLY", "text", b)).toList()));
        }
        try {
            JsonNode res = http.post().uri("/{waba}/message_templates", wabaId)
                    .headers(h -> h.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("name", name, "language", language, "category", category, "components", components))
                    .retrieve().body(JsonNode.class);
            return new TemplateState(res == null ? null : res.path("id").asText(null), name,
                    res == null ? "PENDING" : res.path("status").asText("PENDING"), null);
        } catch (RestClientResponseException e) {
            String err = e.getResponseBodyAsString();
            if (err != null && (err.contains("already exists") || err.contains("2388024"))) {
                return findTemplate(wabaId, token, name, language)
                        .orElseThrow(() -> ApiException.badGateway("meta_error", "رفضت Meta إنشاء القالب " + name + "."));
            }
            throw refused(e);
        }
    }

    public Optional<TemplateState> findTemplate(String wabaId, String token, String name, String language) {
        JsonNode res = call(() -> http.get()
                .uri(b -> b.path("/{waba}/message_templates")
                        .queryParam("name", name)
                        .queryParam("fields", "id,name,status,language,rejected_reason")
                        .build(wabaId))
                .headers(h -> h.setBearerAuth(token))
                .retrieve().body(JsonNode.class));
        if (res == null) return Optional.empty();
        for (JsonNode t : res.path("data")) {
            if (name.equals(t.path("name").asText()) && language.equals(t.path("language").asText(language))) {
                String reason = t.path("rejected_reason").asText(null);
                return Optional.of(new TemplateState(t.path("id").asText(null), name, t.path("status").asText("PENDING"),
                        reason == null || "NONE".equals(reason) ? null : reason));
            }
        }
        return Optional.empty();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    /**
     * Runs one Graph call. A refusal carries Meta's own reason (e.g. "(#200) Permissions error"), so whoever sees it
     * knows what to fix; a call that never got an answer (network, unreadable reply) says so instead of a bare 500.
     */
    private JsonNode call(Supplier<JsonNode> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw refused(e);
        } catch (RestClientException e) {
            throw ApiException.badGateway("meta_unreachable", "لم يصل رد مفهوم من Meta: " + truncate(e.getMessage(), 200));
        }
    }

    /** The code of a refusal because the number's key is wrong, expired or taken back: nothing works until it is connected again. */
    static final String LINK_LOST = "meta_link_lost";

    private static ApiException refused(RestClientResponseException e) {
        String body = e.getResponseBodyAsString();
        if (tokenRefused(body)) return ApiException.badGateway(LINK_LOST, "انقطع ربط الرقم مع Meta. افصله واربطه من جديد");
        String reason = metaReason(body);
        return ApiException.badGateway("meta_error", "رفضت Meta الطلب (" + e.getStatusCode().value() + ")"
                + (reason.isEmpty() ? "." : ": \u2068" + reason + "\u2069")); // isolate Meta's English inside Arabic
    }

    /** Meta's error 190. */
    static boolean tokenRefused(String body) {
        if (body == null || body.isBlank()) return false;
        try {
            return JSON.readTree(body).path("error").path("code").asInt() == 190;
        } catch (Exception e) {
            return false;
        }
    }

    /** Meta's error message from a Graph error body ({"error":{"message":…}}), or "" when there is none. */
    static String metaReason(String body) {
        if (body == null || body.isBlank()) return "";
        try {
            JsonNode err = JSON.readTree(body).path("error");
            String msg = err.path("error_user_msg").asText(err.path("message").asText(""));
            return truncate(msg, 300);
        } catch (Exception e) {
            return "";
        }
    }
}
