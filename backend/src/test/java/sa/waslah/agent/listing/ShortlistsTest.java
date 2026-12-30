package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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

/** قائمة العائلة: what is on it, who may say what, and what stays private. */
class ShortlistsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired Shortlists lists;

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

    @Test
    void theFamilySaysWhatItLikesAndNeverSeesTheCustomer() throws Exception {
        says("966551220001", "السلام عليكم");
        UUID c = chat("966551220001");
        String url = as(() -> lists.share(c, List.of(villa, UUID.randomUUID()))).orElseThrow(), code = url.substring(url.lastIndexOf('/') + 1);
        assertThat(as(() -> lists.share(c, List.of(villa)))).as("one list a customer").contains(url);
        Map<String, Object> page = lists.page(code);
        assertThat(page.toString()).contains("فيلا").contains("7100000199").doesNotContain("966551220001");

        lists.vote(code, new Shortlists.Vote(villa, "voter-0001", "أم سعد", true), "v1");
        lists.vote(code, new Shortlists.Vote(villa, "voter-0001", "أم سعد", false), "v1");
        lists.vote(code, new Shortlists.Vote(villa, "voter-0002", "سعد", true), "v2");
        assertThat(as(() -> lists.of(c)).get("items").toString()).contains("liked=سعد").contains("disliked=أم سعد");
        assertThat(alerts("FAMILY_VOTE")).isEqualTo(2);
        assertThatThrownBy(() -> lists.vote(code, new Shortlists.Vote(UUID.randomUUID(), "voter-0002", "سعد", true), "v2")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> lists.vote(code, new Shortlists.Vote(villa, "voter-0003", " ", true), "v2")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> lists.page("abcdefghjkmn")).isInstanceOf(ApiException.class);
    }
}
