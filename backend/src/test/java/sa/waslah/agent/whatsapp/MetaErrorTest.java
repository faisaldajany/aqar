package sa.waslah.agent.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.outside.Outside.Cause;

/** Meta's refusals in the office's words, who is told, and when a message is tried again. */
class MetaErrorTest {

    static final WhatsAppClient.Credentials FROM = new WhatsAppClient.Credentials("PN1", "tok");
    static final String URL = "https://graph.facebook.com/v23.0/PN1/messages", SENT = "{\"messages\":[{\"id\":\"wamid.1\"}]}";

    final List<MetaError> told = new ArrayList<>();
    MockRestServiceServer server;
    CloudApiWhatsAppClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CloudApiWhatsAppClient(builder, "v23.0", told::add);
    }

    static String body(int code, String said) {
        return "{\"error\":{\"message\":\"" + said + "\",\"code\":" + code + "}}";
    }

    void answers(HttpStatus status, String body) {
        server.expect(requestTo(URL)).andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
    }

    @Test
    void knownCodesHaveWords() {
        MetaError lost = MetaError.of(401, body(190, "Invalid OAuth access token"));
        assertThat(lost.linkLost()).isTrue();
        assertThat(lost.office()).isTrue();
        assertThat(lost.words()).contains("انقطع ربط الرقم").doesNotContain("OAuth");
        assertThat(MetaError.of(400, body(131042, "Business eligibility payment issue")).words()).contains("طريقة الدفع");
    }

    @Test
    void othersKeepMetasReason() {
        assertThat(MetaError.of(400, body(100, "(#100) Invalid parameter")).words()).contains("(100)").contains("Invalid parameter");
        assertThat(MetaError.of(400, "{\"error\":{\"message\":\"Invalid parameter\",\"error_user_msg\":\"The phone number is not on this account.\"}}").words())
                .contains("The phone number is not on this account.");
        assertThat(MetaError.of(502, "<html>502</html>").cause()).isEqualTo(Cause.DOWN);
        assertThat(MetaError.of(400, null).words()).contains("(400)");
    }

    @Test
    void ourOwnSecretIsForTheTeam() {
        MetaError ours = MetaError.of(400, body(1, "Error validating client secret."));
        assertThat(ours.cause()).isEqualTo(Cause.KEY);
        assertThat(ours.office()).isFalse();
    }

    @Test
    void tooManyAtOnceIsTriedOnceMore() {
        answers(HttpStatus.TOO_MANY_REQUESTS, body(130429, "Rate limit hit"));
        server.expect(requestTo(URL)).andRespond(withSuccess(SENT, MediaType.APPLICATION_JSON));
        assertThat(client.sendText(FROM, "966500000000", "مرحبا")).isEqualTo("wamid.1");
        assertThat(told).isEmpty();
        server.verify();
    }

    @Test
    void neverConnectedIsTriedOnceMore() {
        server.expect(requestTo(URL)).andRespond(withException(new ConnectException("refused")));
        server.expect(requestTo(URL)).andRespond(withSuccess(SENT, MediaType.APPLICATION_JSON));
        assertThat(client.sendText(FROM, "966500000000", "مرحبا")).isEqualTo("wamid.1");
        server.verify();
    }

    @Test
    void whatMayHaveGoneOutIsNotSentTwice() {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("no answer")));
        assertThatThrownBy(() -> client.sendText(FROM, "966500000000", "مرحبا")).isInstanceOf(ApiException.class).hasMessageContaining("خلل مؤقت");
        assertThat(told).extracting(MetaError::cause).containsExactly(Cause.DOWN);
        server.verify();
    }

    @Test
    void aReadReceiptNeverStopsAReply() {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("no answer")));
        client.markRead(FROM, "wamid.0");
    }
}
