package sa.waslah.agent.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.ConnectException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.outside.Outside;

/** WhatsApp Cloud API: POST https://graph.facebook.com/{version}/{phone_number_id}/messages */
public class CloudApiWhatsAppClient implements WhatsAppClient {

    private final RestClient http;

    private static final Logger log = LoggerFactory.getLogger(CloudApiWhatsAppClient.class);
    private final MetaTrouble.Listener trouble;

    public CloudApiWhatsAppClient(RestClient.Builder builder, String graphVersion) {
        this(builder, graphVersion, MetaTrouble.Listener.NONE);
    }

    CloudApiWhatsAppClient(RestClient.Builder builder, String graphVersion, MetaTrouble.Listener trouble) {
        this.trouble = trouble;
        this.http = GraphHttp.client(builder, graphVersion);
    }

    @Override
    public String sendText(Credentials from, String toWaId, String body) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("messaging_product", "whatsapp");
        payload.put("recipient_type", "individual");
        payload.put("to", toWaId);
        payload.put("type", "text");
        payload.put("text", Map.of("preview_url", false, "body", body));
        return post(from, payload);
    }

    @Override
    public String sendTemplate(Credentials from, String toWaId, String templateName, String languageCode, List<String> bodyParams) {
        List<Map<String, Object>> params = new ArrayList<>();
        for (String p : bodyParams) {
            params.add(Map.of("type", "text", "text", p));
        }
        Map<String, Object> template = new LinkedHashMap<>();
        template.put("name", templateName);
        template.put("language", Map.of("code", languageCode));
        if (!params.isEmpty()) {
            template.put("components", List.of(Map.of("type", "body", "parameters", params)));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("messaging_product", "whatsapp");
        payload.put("to", toWaId);
        payload.put("type", "template");
        payload.put("template", template);
        return post(from, payload);
    }

    @Override
    public String sendButtons(Credentials from, String toWaId, String body, List<String> buttons) {
        List<Map<String, Object>> replies = buttons.stream()
                .map(b -> Map.<String, Object>of("type", "reply", "reply", Map.of("id", b, "title", b))).toList();
        return post(from, Map.of("messaging_product", "whatsapp", "recipient_type", "individual", "to", toWaId, "type", "interactive",
                "interactive", Map.of("type", "button", "body", Map.of("text", body), "action", Map.of("buttons", replies))));
    }

    @Override
    public void markRead(Credentials from, String waMessageId) {
        try {
            http.post().uri("/{id}/messages", from.phoneNumberId())
                    .headers(h -> h.setBearerAuth(from.accessToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("messaging_product", "whatsapp", "status", "read", "message_id", waMessageId))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException ignored) {
            // A failed read receipt must never block a reply, whether Meta refused it or never answered.
        }
    }

    @Override
    public String sendLocation(Credentials from, String toWaId, double latitude, double longitude, String name, String address) {
        Map<String, Object> loc = new LinkedHashMap<>();
        loc.put("latitude", latitude);
        loc.put("longitude", longitude);
        if (name != null) loc.put("name", name);
        if (address != null) loc.put("address", address);
        return post(from, Map.of("messaging_product", "whatsapp", "to", toWaId, "type", "location", "location", loc));
    }

    @Override
    public String sendImageLink(Credentials from, String toWaId, String url, String caption) {
        Map<String, Object> img = new LinkedHashMap<>();
        img.put("link", url);
        if (caption != null) img.put("caption", caption);
        return post(from, Map.of("messaging_product", "whatsapp", "to", toWaId, "type", "image", "image", img));
    }

    @Override
    public String uploadMedia(Credentials from, byte[] bytes, String contentType) {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("messaging_product", "whatsapp");
        form.add("type", contentType);
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.parseMediaType(contentType));
        form.add("file", new HttpEntity<>(new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "photo." + (contentType.endsWith("png") ? "png" : contentType.endsWith("webp") ? "webp" : "jpg");
            }
        }, partHeaders));
        try {
            JsonNode res = http.post().uri("/{id}/media", from.phoneNumberId())
                    .headers(h -> h.setBearerAuth(from.accessToken()))
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve().body(JsonNode.class);
            String id = res == null ? "" : res.path("id").asText("");
            if (id.isBlank()) throw ApiException.badGateway("wa_media_failed", "تعذّر رفع الصورة إلى واتساب.");
            return id;
        } catch (RestClientException e) {
            throw failed("wa_media_failed", e);
        }
    }

    /** Far above any normal voice note (about 1 MB for 5 minutes). */
    static final int MAX_MEDIA_BYTES = 8 * 1024 * 1024;

    @Override
    public Media downloadMedia(Credentials from, String mediaId) {
        try {
            JsonNode info = http.get().uri("/{id}?phone_number_id={pn}", mediaId, from.phoneNumberId())
                    .headers(h -> h.setBearerAuth(from.accessToken()))
                    .retrieve().body(JsonNode.class);
            String url = info == null ? "" : info.path("url").asText("");
            if (!metaHost(url)) throw ApiException.badGateway("wa_media_failed", "تعذر تنزيل الملف من واتساب");
            if (info.path("file_size").asLong(0) > MAX_MEDIA_BYTES) throw ApiException.badGateway("wa_media_large", "الملف كبير");
            byte[] bytes = http.get().uri(URI.create(url))
                    .headers(h -> {
                        h.setBearerAuth(from.accessToken());
                        h.set("User-Agent", "Hidaa/1.0");
                        h.setAccept(List.of(MediaType.ALL));
                    })
                    .retrieve().body(byte[].class);
            if (bytes == null || bytes.length == 0) throw ApiException.badGateway("wa_media_failed", "تعذر تنزيل الملف من واتساب");
            return new Media(bytes, info.path("mime_type").asText("audio/ogg"));
        } catch (RestClientException e) {
            throw failed("wa_media_failed", e);
        }
    }

    /** The download carries the office's token, so it only ever goes to Meta. */
    static boolean metaHost(String url) {
        try {
            URI u = URI.create(url);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(u.getScheme()) && List.of("fbsbx.com", "facebook.com", "fbcdn.net", "whatsapp.net").stream()
                    .anyMatch(d -> host.equals(d) || host.endsWith("." + d));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public String sendImageId(Credentials from, String toWaId, String mediaId, String caption) {
        Map<String, Object> img = new LinkedHashMap<>();
        img.put("id", mediaId);
        if (caption != null) img.put("caption", caption);
        return post(from, Map.of("messaging_product", "whatsapp", "to", toWaId, "type", "image", "image", img));
    }

    private String post(Credentials from, Map<String, Object> payload) {
        JsonNode res;
        try {
            res = send(from, payload);
        } catch (RestClientException first) {
            if (!again(first)) throw failed(SEND_FAILED, first);
            try {
                Thread.sleep(PAUSE_MS);
                res = send(from, payload);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw failed(SEND_FAILED, first);
            } catch (RestClientException second) {
                throw failed(SEND_FAILED, second);
            }
        }
        if (res == null || !res.path("messages").isArray() || res.path("messages").isEmpty()) {
            throw ApiException.badGateway(SEND_FAILED, "لم يؤكد واتساب إرسال الرسالة.");
        }
        return res.path("messages").get(0).path("id").asText();
    }

    static final String SEND_FAILED = "wa_send_failed";
    private static final long PAUSE_MS = 1_000;

    private JsonNode send(Credentials from, Map<String, Object> payload) {
        return http.post().uri("/{id}/messages", from.phoneNumberId())
                .headers(h -> h.setBearerAuth(from.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);
    }

    /** Once more only when the first surely did not go out, so a customer never gets a message twice: too many at once, or never connected. */
    private static boolean again(RestClientException e) {
        if (e instanceof RestClientResponseException r) return MetaError.of(r).cause() == Outside.Cause.LIMIT;
        return e.getMostSpecificCause() instanceof ConnectException;
    }

    /** What the caller gets, in the office's words, after whoever can fix it is told. */
    private ApiException failed(String code, RestClientException e) {
        MetaError m = e instanceof RestClientResponseException r ? MetaError.of(r) : MetaError.of(503, 0, "no answer");
        log.warn("WhatsApp call failed ({} {}): {}", m.status(), m.code(), m.said());
        trouble.refused(m);
        return ApiException.badGateway(code, m.words());
    }
}
