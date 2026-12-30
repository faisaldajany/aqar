package sa.waslah.agent.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WhatsAppClient;

class MarketerDayTest extends IntegrationTest {

    static final String KHALID = "966551660001", SARA = "966551660002";

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired MarketerDay day;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    @Test
    void onceADayAndOnlyToWhoHasViewings() {
        String tag = UUID.randomUUID().toString().substring(0, 8), pn = "PN-D-" + tag;
        UUID office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@day.sa", "password123")).officeId();
        LocalDate tomorrow = Riyadh.today().plusDays(1);
        ZonedDateTime five = tomorrow.atTime(17, 0).atZone(Riyadh.ZONE);
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'MARKETER_DAY'").update();
            UUID khalid = jdbc.sql("insert into marketers (office_id, name, wa_phone, assistant) values (?, 'خالد', ?, true) returning id").params(office, KHALID).query(UUID.class).single();
            jdbc.sql("insert into marketers (office_id, name, wa_phone, assistant) values (?, 'سارة', ?, true)").params(office, SARA).update();
            UUID villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 2000000, '7100000122', current_date + 90) returning id""").param(office).query(UUID.class).single();
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id, profile_name) values (?, '966551990002', 'نورة') returning id").param(office).query(UUID.class).single();
            UUID chat = jdbc.sql("insert into conversations (id, office_id, contact_id) values (gen_random_uuid(), ?, ?) returning id").params(office, k).query(UUID.class).single();
            jdbc.sql("""
                    insert into bookings (office_id, conversation_id, listing_id, marketer_id, mode, starts_at, ends_at, status, customer_name, coming_at)
                    values (?, ?, ?, ?, 'WITH_MARKETER', ?, ?, 'CONFIRMED', 'نورة', now())""")
                    .params(office, chat, villa, khalid, java.sql.Timestamp.from(five.toInstant()), java.sql.Timestamp.from(five.plusMinutes(45).toInstant())).update();
        });
        Supplier<Integer> send = () -> TenantContext.call(office, () -> day.send(tomorrow));
        assertThat(send.get()).as("off until the office turns it on").isZero();
        TenantContext.run(office, () -> day.turn(true));
        assertThat(send.get()).isEqualTo(1);
        assertThat(send.get()).isZero();
        List<MockWhatsAppClient.Sent> sent = ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn)).toList();
        assertThat(sent).singleElement().satisfies(s -> {
            assertThat(s.to()).isEqualTo(KHALID);
            assertThat(s.content()).contains("معاينة وحدة").contains("فيلا في الملقا مع نورة (أكد)");
        });
        assertThat(Instant.now()).isBefore(five.toInstant());
    }
}
