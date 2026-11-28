package sa.waslah.agent.listing.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import sa.waslah.agent.common.ApiException;

/** A page that can't be read says why: Aqar refusing automated reads points the office to pasting the ad's text. */
class PageFetcherTest {

    static HttpClientErrorException status(HttpStatus s) {
        return HttpClientErrorException.create(s, s.getReasonPhrase(), new HttpHeaders(), new byte[0], StandardCharsets.UTF_8);
    }

    @Test
    void aRefusalPointsToPastingTheText() {
        for (HttpStatus s : new HttpStatus[] {HttpStatus.FORBIDDEN, HttpStatus.TOO_MANY_REQUESTS, HttpStatus.UNAUTHORIZED}) {
            ApiException e = PageFetcher.failure(status(s));
            assertThat(e.code()).isEqualTo("page_blocked");
            assertThat(e.getMessage()).contains("الصق نص الإعلان");
        }
    }

    @Test
    void aMissingAdSaysSo() {
        assertThat(PageFetcher.failure(status(HttpStatus.NOT_FOUND)).code()).isEqualTo("page_not_found");
    }

    @Test
    void anythingElseIsUnreachable() {
        assertThat(PageFetcher.failure(new ResourceAccessException("timed out")).code()).isEqualTo("page_unreachable");
    }
}
