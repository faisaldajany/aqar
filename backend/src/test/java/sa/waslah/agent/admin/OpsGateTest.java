package sa.waslah.agent.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import sa.waslah.agent.IntegrationTest;

/** Every operator address there is, asked for without signing in: a new one is in this test the day it is written. */
class OpsGateTest extends IntegrationTest {

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping addresses;
    @Autowired TestRestTemplate http;

    @Test
    void nothingAnswersAStranger() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        int[] asked = {0};
        addresses.getHandlerMethods().forEach((info, method) -> {
            for (String path : info.getPatternValues()) {
                if (!path.startsWith("/api/ops/") && !path.startsWith("/admin/") || List.of(OpsGate.OPEN).contains(path)) continue;
                for (RequestMethod m : info.getMethodsCondition().getMethods()) {
                    String url = path.replaceAll("\\{[^}]+}", "00000000-0000-0000-0000-000000000000");
                    boolean body = m != RequestMethod.GET;
                    var r = http.exchange(url, HttpMethod.valueOf(m.name()), new HttpEntity<>(body ? "{}" : null, h), String.class);
                    assertThat(r.getStatusCode().value()).as("%s %s", m, path).isEqualTo(404);
                    assertThat(r.getBody()).as("%s %s", m, path).contains("\"error\":\"not_found\"");
                    asked[0]++;
                }
            }
        });
        assertThat(asked[0]).isGreaterThan(25);
    }
}
