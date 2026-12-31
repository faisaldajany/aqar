package sa.waslah.agent.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.outside.Outside;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** What fails outside Hidaa is kept, and whoever can fix it is told. */
@SuppressWarnings("rawtypes")
class OutsideWatchTest extends IntegrationTest {

    @Autowired OutsideWatch watch;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired TestRestTemplate http;
    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired OfficeAlerts alerts;

    @BeforeEach
    void clean() {
        jdbc.sql("delete from outside_errors").update();
    }

    boolean told(String cause) {
        return jdbc.sql("select told_at is not null from outside_errors where cause = ?").param(cause).query(Boolean.class).single();
    }

    @Test
    void aRefusedKeyIsToldAtOnceAndAServiceThatIsDownAfterAFew() {
        Outside.failed(Outside.Service.GEMINI, Outside.Cause.LIMIT, "429: spending cap");
        assertThat(told("LIMIT")).isTrue();
        for (int i = 1; i < OutsideWatch.DOWN_ENOUGH; i++) Outside.failed(Outside.Service.META, Outside.Cause.DOWN, "no answer");
        assertThat(told("DOWN")).isFalse();
        Outside.failed(Outside.Service.META, Outside.Cause.DOWN, "no answer");
        assertThat(told("DOWN")).isTrue();
        assertThat(watch.recent()).extracting(OutsideWatch.Trouble::times).containsExactly(OutsideWatch.DOWN_ENOUGH, 1);
    }

    @Test
    void itIsKeptWhenTheWorkIsRolledBack() {
        tx.executeWithoutResult(s -> {
            Outside.failed(Outside.Service.MOYASAR, Outside.Cause.KEY, "401");
            s.setRollbackOnly();
        });
        assertThat(watch.recent()).hasSize(1);
    }

    @Test
    void onlyTheTeamSeesThem() {
        assertThat(http.getForEntity("/api/ops/outside", String.class).getStatusCode().value()).isEqualTo(404);
        HttpHeaders h = new HttpHeaders();
        h.add("X-Admin-Token", "test-admin-token-0123456789");
        assertThat(http.exchange("/api/ops/outside", HttpMethod.GET, new HttpEntity<>(h), List.class).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void aMessageMetaCouldNotDeliverTellsTheOfficeWhatToFix() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8), pn = "PN-41-" + tag;
        UUID office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@t41.sa", "password123")).officeId();
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "statuses":[{"id":"wamid.x","status":"failed","errors":[{"code":131042,"title":"Business eligibility payment issue"}]}]}}]}]}""".formatted(pn).getBytes(StandardCharsets.UTF_8));
        List<OfficeAlerts.Alert> raised = TenantContext.call(office, () -> alerts.recent(true, 10));
        assertThat(raised).anySatisfy(a -> {
            assertThat(a.kind()).isEqualTo("WHATSAPP_PROBLEM");
            assertThat(a.message()).contains("طريقة الدفع");
        });
    }

    @Test
    void aBrokenRequestIsAnsweredInWords() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> r = http.exchange("/api/auth/login", HttpMethod.POST, new HttpEntity<>("{not json", h), Map.class);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat((String) r.getBody().get("message")).contains("حدث الصفحة");
    }
}
