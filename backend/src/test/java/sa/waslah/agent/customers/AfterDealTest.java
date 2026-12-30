package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** One message after a deal, with a Google link only. */
class AfterDealTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired AfterDeal afterDeal;

    UUID office, villa;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@t9.sa", "password123")).officeId();
        pn = "PN-9-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_templates set status = 'APPROVED'").update();
            villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, latitude, longitude)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000199', current_date + 90, 24.8, 46.6) returning id""").param(office).query(UUID.class).single();
        });
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    void says(String from, String text) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, from, UUID.randomUUID(), Instant.now().getEpochSecond(), text).getBytes(StandardCharsets.UTF_8));
    }

    UUID chat(String from) {
        return as(() -> jdbc.sql("select c.id from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?").param(from).query(UUID.class).single());
    }

    UUID lastMessage(String from) {
        return as(() -> jdbc.sql("select id from messages where conversation_id = ? and direction = 'IN' order by created_at desc, id desc limit 1").param(chat(from)).query(UUID.class).single());
    }

    List<String> sentTo(String phone) {
        return ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn) && s.to().equals(phone)).map(MockWhatsAppClient.Sent::content).toList();
    }

    int alerts(String kind) {
        return as(() -> jdbc.sql("select count(*) from office_alerts where kind = ?").param(kind).query(Integer.class).single());
    }

    void won(String from, int daysAgo) throws Exception {
        says(from, "تم");
        UUID c = chat(from);
        TenantContext.run(office, () -> jdbc.sql("insert into leads (conversation_id, office_id, stage, stage_at, customer_name) values (?, ?, 'WON', now() - make_interval(days => ?), 'سعد')").params(c, office, daysAgo).update());
    }

    @Test
    void dealsFromNowOnAndOnce() throws Exception {
        for (String bad : List.of("", "https://example.com/review", "http://g.page/r/x/review", "javascript:alert(1)")) {
            assertThatThrownBy(() -> as(() -> afterDeal.set(bad))).as(bad).isInstanceOf(ApiException.class);
        }
        as(() -> afterDeal.set("https://g.page/r/abc123/review"));
        won("966551230001", 5);
        won("966551230002", 1);
        assertThat(as(() -> afterDeal.sendDue())).as("closed before the office turned it on").isZero();
        TenantContext.run(office, () -> jdbc.sql("update offices set after_deal_since = now() - interval '30 days'").update());
        assertThat(as(() -> afterDeal.sendDue())).isEqualTo(1);
        assertThat(as(() -> afterDeal.sendDue())).isZero();
        assertThat(sentTo("966551230001")).anyMatch(s -> s.contains("https://g.page/r/abc123/review"));
        assertThat(sentTo("966551230002")).noneMatch(s -> s.contains("g.page"));
    }
}
