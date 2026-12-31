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
import sa.waslah.agent.listing.WhyNotCounts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** «ليش ما أخذه؟»: who is asked, once, and what is kept. */
class WhyNotTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhyNot whyNot;
    @Autowired WhyNotCounts counts;
    @Autowired JdbcClient jdbc;

    UUID office, villa;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@why.sa", "password123")).officeId();
        pn = "PN-Y-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'WHY_NOT'").update();
            villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000088', current_date + 90) returning id""").param(office).query(UUID.class).single();
        });
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    void message(String waId, String text) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, waId, UUID.randomUUID(), Instant.now().getEpochSecond(), text).getBytes(StandardCharsets.UTF_8));
    }

    /** Someone who saw the villa four days ago and has not written since. */
    void viewed(String waId) throws Exception {
        message(waId, "أبي أعاين");
        TenantContext.run(office, () -> {
            UUID chat = jdbc.sql("select c.id from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?").param(waId).query(UUID.class).single();
            jdbc.sql("""
                    insert into bookings (office_id, conversation_id, listing_id, mode, starts_at, ends_at, status)
                    values (?, ?, ?, 'WITH_MARKETER', now() - interval '4 days', now() - interval '4 days' + interval '1 hour', 'DONE')""").params(office, chat, villa).update();
            jdbc.sql("update conversations set last_inbound_at = now() - interval '4 days', agent_paused_until = null where id = ?").param(chat).update();
            jdbc.sql("update messages set created_at = now() - interval '4 days' where conversation_id = ?").param(chat).update();
        });
    }

    @Test
    void readsAReasonAndNotAQuestion() {
        assertThat(WhyNot.read("السعر")).contains(new WhyNot.Told(WhyNot.Reason.PRICE, true));
        assertThat(WhyNot.read("الموقع بعيد عن دوامي مرة")).contains(new WhyNot.Told(WhyNot.Reason.PLACE, false));
        assertThat(WhyNot.read("العقار نفسه")).contains(new WhyNot.Told(WhyNot.Reason.HOME, true));
        for (String no : List.of("كم السعر", "أبي شقة 3 غرف", "ممتاز", "هل نزل السعر؟")) assertThat(WhyNot.read(no)).as(no).isEmpty();
    }

    @Test
    void askedOnceAndThreeWhoSayThePriceTellTheOffice() throws Exception {
        List<String> three = List.of("966551880001", "966551880002", "966551880003");
        for (String who : three) viewed(who);
        viewed("966551880004");
        assertThat(as(() -> whyNot.askNow())).isEqualTo(4);
        assertThat(as(() -> whyNot.askNow())).as("once").isZero();

        message("966551880004", "كم آخر سعر؟");
        message("966551880004", "السعر"); // talking about something else by now
        assertThat(as(() -> counts.of(villa)).answers()).isZero();
        for (String who : three) message(who, "السعر");
        assertThat(as(() -> counts.of(villa))).isEqualTo(new WhyNotCounts.Counts(3, 3, 0, 0));
        assertThat(as(() -> jdbc.sql("select message from office_alerts where kind = 'PRICE_HIGH'").query(String.class).single())).contains("3 من 3");
    }

    @Test
    void whoeverIsStillTalkingIsNotAsked() throws Exception {
        viewed("966551880011");
        message("966551880011", "متى أقدر أوقع؟");
        assertThat(as(() -> whyNot.askNow())).isZero();
    }
}
