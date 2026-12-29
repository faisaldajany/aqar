package sa.waslah.agent.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.conversation.HandoffRouting;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** The rating a customer sends after a viewing. */
class ViewingRatingsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired HandoffRouting routing;
    @Autowired JdbcClient jdbc;

    UUID office, marketer;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@rate.sa", "password123")).officeId();
        pn = "PN-V-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            marketer = jdbc.sql("insert into marketers (office_id, name, wa_phone) values (?, 'خالد', '966551840031') returning id").param(office).query(UUID.class).single();
        });
    }

    void message(String waId, String text) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, waId, UUID.randomUUID(), Instant.now().getEpochSecond(), text).getBytes(StandardCharsets.UTF_8));
    }

    /** A viewing that ended and was asked about. */
    void viewed(String waId, String license) throws Exception {
        message(waId, "أبي أعاين");
        TenantContext.run(office, () -> jdbc.sql("""
                with l as (insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                           values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, ?, current_date + 90) returning id)
                insert into bookings (office_id, conversation_id, listing_id, marketer_id, mode, starts_at, ends_at, status, follow_up_at)
                select ?, c.id, l.id, ?, 'WITH_MARKETER', now() - interval '3 hours', now() - interval '2 hours', 'DONE', now()
                from l, conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?""")
                .params(office, license, office, marketer, waId).update());
    }

    Integer rating(String waId) {
        return TenantContext.call(office, () -> jdbc.sql("""
                select coalesce(b.rating, 0) from bookings b join conversations c on c.id = b.conversation_id join contacts k on k.id = c.contact_id where k.wa_id = ?""")
                .param(waId).query(Integer.class).single());
    }

    @Test
    void readsTheNumberAndNotOtherNumbers() {
        assertThat(ViewingRatings.read("5")).hasValueSatisfying(r -> assertThat(r.stars()).isEqualTo(5));
        assertThat(ViewingRatings.read("٤ من ٥، البيت حلو بس الشارع زحمة")).hasValueSatisfying(r -> {
            assertThat(r.stars()).isEqualTo(4);
            assertThat(r.note()).isEqualTo("البيت حلو بس الشارع زحمة");
        });
        assertThat(ViewingRatings.read("2/5 المسوق تأخر")).hasValueSatisfying(r -> assertThat(r.note()).isEqualTo("المسوق تأخر"));
        for (String no : List.of("5 العصر", "3 غرف", "2 مليون", "5 م", "50", "7", "ممتازة", "1,900,000")) {
            assertThat(ViewingRatings.read(no)).as(no).isEmpty();
        }
    }

    @Test
    void theFirstAnswerIsKeptAndCountedForTheMarketer() throws Exception {
        viewed("966550000601", "7100000061");
        message("966550000601", "5");
        assertThat(rating("966550000601")).isEqualTo(5);

        viewed("966550000602", "7100000062");
        message("966550000602", "٢ المسوق تأخر علي");
        assertThat(rating("966550000602")).isEqualTo(2);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select message from office_alerts where kind = 'LOW_RATING'").query(String.class).single()))
                .contains("خالد").contains("المسوق تأخر علي");

        viewed("966550000603", "7100000063");
        message("966550000603", "كم آخر سعر؟");
        message("966550000603", "4"); // talking about something else by now
        assertThat(rating("966550000603")).isZero();

        Map<String, Object> khalid = TenantContext.call(office, () -> routing.performance(30)).get(0);
        assertThat(khalid.get("ratings")).isEqualTo(2);
        assertThat(khalid.get("rating")).isEqualTo(3.5);
    }
}
