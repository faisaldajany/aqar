package sa.waslah.agent.insights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** An ad's link, from the click to the closed deal. */
class AdSourcesTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired AdSources sources;
    @Autowired JdbcClient jdbc;

    UUID office;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@ads.sa", "password123")).officeId();
        pn = "PN-A-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_accounts set display_phone = '+966 55 000 0900'").update();
        });
    }

    AdSources.Source add(String name, AdSources.Opens opens) {
        return TenantContext.call(office, () -> sources.add(new AdSources.Edit(name, opens, new BigDecimal("500")))).get(0);
    }

    AdSources.Source now(AdSources.Source s) {
        return TenantContext.call(office, () -> sources.list()).stream().filter(x -> x.id().equals(s.id())).findFirst().orElseThrow();
    }

    String click(AdSources.Source s) {
        return URLDecoder.decode(sources.open(s.url().substring(s.url().length() - 6), "visitor").toString(), StandardCharsets.UTF_8);
    }

    void write(String wa, String text) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, wa, UUID.randomUUID(), Instant.now().getEpochSecond(), text).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aCustomerIsCreditedToTheAdThatBroughtThem() throws Exception {
        AdSources.Source snap = add("سناب", AdSources.Opens.WHATSAPP), x = add("إعلان إكس", AdSources.Opens.PAGE);
        String chat = click(snap);
        assertThat(chat).startsWith("https://wa.me/966550000900");
        assertThat(click(x)).contains("/m/").contains("?s=");
        click(snap); // the same visitor again

        write("966550000901", chat.substring(chat.indexOf("?text=") + 6));
        write("966550000901", "شفت بعد (إعلان " + x.url().substring(x.url().length() - 6) + ")");
        write("966550000902", "السلام عليكم");
        TenantContext.run(office, () -> jdbc.sql("""
                insert into leads (conversation_id, office_id, stage, stage_at, deal_value)
                select c.id, c.office_id, 'WON', now(), 1500000 from conversations c join contacts k on k.id = c.contact_id where k.wa_id = '966550000901'""").update());

        assertThat(now(snap).clicks()).isEqualTo(1);
        assertThat(now(snap).funnel()).containsEntry("customers", 1).containsEntry("deals", 1);
        assertThat((BigDecimal) now(snap).funnel().get("value")).isEqualByComparingTo("1500000");
        assertThat(now(x).funnel()).as("the first ad keeps the customer").containsEntry("customers", 0);
    }

    @Test
    void itsLinkOutlivesTheListAndThePlan() {
        AdSources.Source s = add("قديم", AdSources.Opens.WHATSAPP);
        assertThat(TenantContext.call(office, () -> sources.archive(s.id()))).isEmpty();
        TenantContext.run(office, () -> jdbc.sql("update offices set plan = 'BASIC', subscription_status = 'ACTIVE'").update());
        assertThat(click(s)).startsWith("https://wa.me/");
        assertThatThrownBy(() -> add("جديد", AdSources.Opens.PAGE)).isInstanceOf(ApiException.class).hasMessageContaining("النمو");
        assertThatThrownBy(() -> sources.open("nosuch", "v")).isInstanceOf(ApiException.class);
    }
}
