package sa.waslah.agent.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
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

/** عقد الوساطة: the office is told once, and the owner asked once. */
class MediationTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired Mediation mediation;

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

    static final String OWNER = "966551250001";

    @Test
    void warnedAskedAndAnswered() throws Exception {
        LocalDate today = Riyadh.today();
        as(() -> mediation.set(villa, today.plusDays(20)));
        assertThat(as(() -> mediation.warn(today))).as("not near yet").isZero();
        assertThat(as(() -> mediation.warn(today.plusDays(6)))).isEqualTo(1);
        assertThat(as(() -> mediation.warn(today.plusDays(7)))).isZero();
        assertThatThrownBy(() -> as(() -> mediation.ask(villa))).as("no owner's phone").isInstanceOf(ApiException.class);
        TenantContext.run(office, () -> jdbc.sql("update listings set owner_phone = ?, owner_name = 'أبو فهد'").param(OWNER).update());
        assertThat(as(() -> mediation.settle(OWNER, "نجدد العقد"))).as("not asked").isEmpty();
        as(() -> mediation.ask(villa));
        assertThatThrownBy(() -> as(() -> mediation.ask(villa))).isInstanceOf(ApiException.class);
        assertThat(sentTo(OWNER)).singleElement().satisfies(s -> assertThat(s).contains("سوقنا عقارك").doesNotContain("0 عميل"));
        assertThat(as(() -> mediation.settle(OWNER, "نجدد العقد"))).isPresent();
        assertThat(as(() -> mediation.of(villa)).get("answer")).isEqualTo("RENEW");
        as(() -> mediation.set(villa, today.plusYears(1)));
        assertThat(as(() -> mediation.of(villa)).get("answer")).as("a new contract, a new question").isNull();
        assertThat(Mediation.did(new OwnerReports.Counts(41, 0, 8))).isEqualTo("عرضناه على 41 عميل، المعاينات 8");
    }
}
