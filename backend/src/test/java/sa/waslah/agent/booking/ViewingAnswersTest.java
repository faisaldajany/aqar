package sa.waslah.agent.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** The reminder's buttons, from the message that goes out to the answer the office sees. */
@TestPropertySource(properties = "waslah.agent.enabled=true")
class ViewingAnswersTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired BookingJobs jobs;
    @Autowired BookingStore bookings;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office, booking;
    String pn;

    @BeforeEach
    void setUp() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@come.sa", "password123")).officeId();
        pn = "PN-C-" + tag;
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
        send("text", "\"text\":{\"body\":\"أبي أعاين\"}");
        TenantContext.run(office, () -> jdbc.sql("insert into booking_settings (office_id) values (?)").param(office).update());
        booking = TenantContext.call(office, () -> jdbc.sql("""
                with l as (insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                           values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000001', current_date + 90) returning id)
                insert into bookings (office_id, conversation_id, listing_id, mode, starts_at, ends_at, status, customer_name)
                select ?, c.id, l.id, 'WITH_MARKETER', now() + interval '30 minutes', now() + interval '1 hour', 'CONFIRMED', 'سعد'
                from l, conversations c returning id""").params(office, office).query(UUID.class).single());
        for (int i = 0; i < 50 && sent().isEmpty(); i++) Thread.sleep(100); // the answer to that first message
        ((MockWhatsAppClient) whatsapp).reset();
    }

    void send(String type, String content) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"966550000701","id":"wamid.%s","timestamp":"%d","type":"%s",%s}]}}]}]}"""
                .formatted(pn, UUID.randomUUID(), Instant.now().getEpochSecond(), type, content).getBytes(StandardCharsets.UTF_8));
    }

    BookingStore.Booking booking() {
        return TenantContext.call(office, () -> bookings.find(booking).orElseThrow());
    }

    List<MockWhatsAppClient.Sent> sent() {
        return ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn)).toList();
    }

    @Test
    void theReminderAsksAndYesIsKept() throws Exception {
        TenantContext.run(office, () -> jobs.runFor(office, Instant.now()));
        assertThat(sent()).hasSize(1).first().satisfies(s -> {
            assertThat(s.kind()).isEqualTo("buttons");
            assertThat(s.content()).contains("[جاي, أبي وقت ثاني]");
        });
        send("interactive", "\"interactive\":{\"type\":\"button_reply\",\"button_reply\":{\"id\":\"جاي\",\"title\":\"جاي\"}}");
        assertThat(booking().comingAt()).isNotNull();
        for (int i = 0; i < 50 && sent().size() < 2; i++) Thread.sleep(100);
        assertThat(sent().get(1).content()).startsWith("تمام، ننتظرك");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select outcome from agent_runs order by created_at desc limit 1").query(String.class).single()))
                .as("no AI, and not one of the plan's conversations").isEqualTo("viewing_confirmed");
    }

    @Test
    void anotherTimeReachesTheOffice() throws Exception {
        send("button", "\"button\":{\"payload\":\"أبي وقت ثاني\",\"text\":\"أبي وقت ثاني\"}");
        assertThat(booking().changeAskedAt()).isNotNull();
        assertThat(booking().comingAt()).isNull();
        assertThat(TenantContext.call(office, () -> jdbc.sql("select message from office_alerts where kind = 'VIEWING_CHANGE'").query(String.class).single()))
                .contains("سعد").contains("فيلا");
    }

    @Test
    void onlyAPlainYesIsAYes() {
        for (String yes : List.of("جاي", "جاي ان شاء الله", "نعم جاي", "أكيد جاي!", "جايين")) assertThat(ViewingAnswers.saysComing(yes)).as(yes).isTrue();
        for (String no : List.of("جاي من جدة الأسبوع الجاي", "مو جاي", "ما أقدر", "جاي أسأل عن الشقة")) assertThat(ViewingAnswers.saysComing(no)).as(no).isFalse();
    }
}
