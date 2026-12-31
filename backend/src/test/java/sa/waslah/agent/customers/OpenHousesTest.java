package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalTime;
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
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** يوم مفتوح: who is invited, what they answer, and calling it off. */
class OpenHousesTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired OpenHouses houses;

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

    void waiting(String from, String district) throws Exception {
        says(from, "أبي فيلا");
        UUID c = chat(from);
        TenantContext.run(office, () -> jdbc.sql("insert into leads (conversation_id, office_id, purpose, property_type, districts, budget_max) values (?, ?, 'SALE', 'فيلا', ?, 2000000)").params(c, office, district).update());
    }

    OpenHouses.Plan tomorrow(int from, int to) {
        return new OpenHouses.Plan(Riyadh.today().plusDays(1), LocalTime.of(from, 0), LocalTime.of(to, 0));
    }

    @Test
    void invitesThoseWaitingAndRemindsThoseComing() throws Exception {
        assertThatThrownBy(() -> as(() -> houses.open(villa, tomorrow(16, 18)))).as("nobody to invite").isInstanceOf(ApiException.class);
        waiting("966551240001", "الملقا");
        waiting("966551240002", "الملقا");
        waiting("966551240003", "النسيم");
        assertThatThrownBy(() -> as(() -> houses.open(villa, tomorrow(18, 16)))).isInstanceOf(ApiException.class);
        assertThat(as(() -> houses.open(villa, tomorrow(16, 18))).get("guests").toString()).contains("INVITED").doesNotContain("FAILED");
        assertThat(sentTo("966551240001")).anyMatch(s -> s.contains("يوم مفتوح لـفيلا في الملقا"));
        assertThat(sentTo("966551240003")).noneMatch(s -> s.contains("يوم مفتوح"));
        assertThatThrownBy(() -> as(() -> houses.open(villa, tomorrow(19, 20)))).as("one at a time").isInstanceOf(ApiException.class);

        says("966551240001", "بحضر");
        says("966551240002", "ما أقدر");
        assertThat(as(() -> houses.answered(lastMessage("966551240001")))).hasValueSatisfying(a -> {
            assertThat(a.coming()).isTrue();
            assertThat(a.map()).contains("24.8");
        });
        assertThat(as(() -> houses.answered(lastMessage("966551240002")))).hasValueSatisfying(a -> assertThat(a.coming()).isFalse());
        Instant hourBefore = Riyadh.today().plusDays(1).atTime(15, 0).atZone(Riyadh.ZONE).toInstant();
        assertThat(as(() -> houses.remindDue(hourBefore))).as("only who is coming").isEqualTo(1);
        assertThat(as(() -> houses.remindDue(hourBefore))).isZero();
        assertThat(as(() -> houses.cancel(villa))).as("everyone coming was told").isZero();
        assertThat(sentTo("966551240001")).anyMatch(s -> s.contains("انلغى اليوم المفتوح"));
        assertThat(as(() -> houses.of(villa)).get("when")).isNull();
    }
}
