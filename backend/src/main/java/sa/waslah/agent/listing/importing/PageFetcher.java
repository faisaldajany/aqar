package sa.waslah.agent.listing.importing;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import sa.waslah.agent.common.ApiException;

/** Fetches a public web page. Kept behind an interface so tests never touch the network. */
public interface PageFetcher {

    String fetch(URI uri);

    @Component
    class Http implements PageFetcher {
        private static final int MAX_BYTES = 2 * 1024 * 1024;
        private final RestClient http;

        public Http(RestClient.Builder builder) {
            SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
            rf.setConnectTimeout((int) Duration.ofSeconds(5).toMillis());
            rf.setReadTimeout((int) Duration.ofSeconds(10).toMillis());
            this.http = builder.requestFactory(rf).build();
        }

        @Override
        public String fetch(URI uri) {
            try {
                byte[] body = http.get().uri(uri)
                        .header("User-Agent", "Mozilla/5.0 (compatible; HidaaListingImport/1.0; +https://hidaaco.com)")
                        .header("Accept-Language", "ar,en;q=0.8")
                        .retrieve().body(byte[].class);
                if (body == null || body.length == 0) {
                    throw ApiException.badGateway("page_empty", "صفحة الإعلان فارغة.");
                }
                int n = Math.min(body.length, MAX_BYTES);
                return new String(body, 0, n, StandardCharsets.UTF_8);
            } catch (RestClientException e) {
                LoggerFactory.getLogger(PageFetcher.class).warn("Listing page {} not read: {}", uri.getHost(), e.getMessage());
                throw failure(e);
            }
        }
    }

    /**
     * Why the page could not be read, in words the office can act on. Aqar answers 403 to automated requests, so
     * a refusal points to pasting the ad's text instead.
     */
    static ApiException failure(RestClientException e) {
        if (e instanceof RestClientResponseException r) {
            int status = r.getStatusCode().value();
            if (status == 401 || status == 403 || status == 429 || status == 503) {
                return ApiException.badGateway("page_blocked",
                        "موقع عقار لا يسمح بقراءة إعلاناته آلياً. انسخ نص الإعلان من صفحته والصقه في «الصق نص الإعلان».");
            }
            if (status == 404 || status == 410) {
                return ApiException.badRequest("page_not_found", "الإعلان غير موجود على عقار، ربما حُذف أو انتهى. تأكد من الرابط.");
            }
        }
        return ApiException.badGateway("page_unreachable", "تعذّر فتح صفحة الإعلان. تأكد من الرابط وحاول مرة أخرى، أو الصق نص الإعلان.");
    }
}
