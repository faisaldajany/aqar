package sa.waslah.agent.booking;

import static org.assertj.core.api.Assertions.assertThat;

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
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** Whoever missed a viewing is offered another time, once. */
class NoShowsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired NoShows noShows;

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

    UUID missed(String from, String hoursAgo) throws Exception {
        says(from, "أبي أعاين");
        return as(() -> jdbc.sql("""
                insert into bookings (office_id, conversation_id, listing_id, mode, starts_at, ends_at, status)
                values (?, ?, ?, 'WITH_MARKETER', now() - ?::interval, now() - ?::interval + interval '45 minutes', 'NO_SHOW') returning id""")
                .params(office, chat(from), villa, hoursAgo, hoursAgo).query(UUID.class).single());
    }

    @Test
    void askedOnceAndTheAnswerNamesTheProperty() throws Exception {
        missed("966551210001", "2 hours");
        missed("966551210002", "20 minutes"); // may still be put right
        missed("966551210003", "3 days");
        assertThat(as(() -> noShows.askNow())).isEqualTo(1);
        assertThat(as(() -> noShows.askNow())).isZero();
        assertThat(sentTo("966551210001")).anyMatch(s -> s.contains("ما التقينا اليوم في معاينة فيلا في الملقا"));
        assertThat(as(() -> noShows.answered(chat("966551210001")))).hasValueSatisfying(m -> assertThat(m.license()).isEqualTo("7100000199"));
        assertThat(as(() -> noShows.answered(chat("966551210001")))).as("answered already").isEmpty();
    }

    @Test
    void whoeverKeepsMissingIsLeft() throws Exception {
        for (String h : List.of("2 hours", "30 hours", "60 hours")) missed("966551210004", h);
        assertThat(as(() -> noShows.askNow())).isZero();
    }
}
