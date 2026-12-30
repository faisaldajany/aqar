package sa.waslah.agent.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import sa.waslah.agent.common.ApiException;

/** WhatsApp Cloud API: POST https://graph.facebook.com/{version}/{phone_number_id}/messages */
public class CloudApiWhatsAppClient implements WhatsAppClient {

    private final RestClient http;

    public CloudApiWhatsAppClient(RestClient.Builder builder, String graphVersion) {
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
        } catch (RestClientResponseException ignored) {
            // A failed read receipt must never block a reply.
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
        } catch (RestClientResponseException e) {
            throw ApiException.badGateway("wa_media_failed", "رفض واتساب الصورة: " + e.getStatusCode().value());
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
        } catch (RestClientResponseException e) {
            throw ApiException.badGateway("wa_media_failed", "رفض واتساب تنزيل الملف: " + e.getStatusCode().value());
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
        try {
            JsonNode res = http.post().uri("/{id}/messages", from.phoneNumberId())
                    .headers(h -> h.setBearerAuth(from.accessToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
            if (res == null || !res.path("messages").isArray() || res.path("messages").isEmpty()) {
                throw ApiException.badGateway("wa_send_failed", "لم يؤكد واتساب إرسال الرسالة.");
            }
            return res.path("messages").get(0).path("id").asText();
        } catch (RestClientResponseException e) {
            throw ApiException.badGateway("wa_send_failed", "رفض واتساب الرسالة: " + e.getStatusCode().value());
        }
    }
}
