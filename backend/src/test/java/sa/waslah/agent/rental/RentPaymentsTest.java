package sa.waslah.agent.rental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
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
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** Each payment reminded once, claimed by the tenant and confirmed by the office. */
class RentPaymentsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired RentPayments payments;
    @Autowired Rentals rentals;
    @Autowired Maintenance maintenance;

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

    static final String TENANT = "966551260001", OWNER = "966551260002";

    UUID rental(LocalDate ends) {
        as(() -> rentals.add(new Rentals.Input("شقة 12", "ماجد", TENANT, "أبو فهد", OWNER, ends, new BigDecimal("50000"), null)));
        return as(() -> jdbc.sql("select id from rentals").query(UUID.class).single());
    }

    @Test
    void theScheduleAddsUpToTheRent() {
        assertThat(RentPayments.days(LocalDate.of(2027, 12, 31), 4)).containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 1), LocalDate.of(2027, 7, 1), LocalDate.of(2027, 10, 1));
        LocalDate today = Riyadh.today();
        UUID id = rental(today.plusYears(1).minusDays(1)); // begins today
        assertThat(as(() -> payments.plan(id, 12, today))).hasSize(12);
        assertThat(as(() -> jdbc.sql("select sum(amount) from rent_payments").query(BigDecimal.class).single())).isEqualByComparingTo("50000");
        assertThat(as(() -> payments.plan(id, 2, today))).as("made again").hasSize(2);
        as(() -> rentals.renew(id, null));
        assertThat(as(() -> payments.list())).as("the next year's are added").hasSize(4);
        assertThatThrownBy(() -> as(() -> payments.plan(id, 3, today))).isInstanceOf(ApiException.class);
        assertThat(as(() -> payments.plan(id, null, today))).isEmpty();
    }

    @Test
    void remindedClaimedConfirmed() throws Exception {
        LocalDate today = Riyadh.today();
        UUID id = rental(today.plusYears(1).plusDays(2)); // the first is in three days
        as(() -> payments.plan(id, 4, today));
        assertThat(as(() -> payments.remind(today))).isEqualTo(1);
        assertThat(as(() -> payments.remind(today))).isZero();
        assertThat(sentTo(TENANT)).singleElement().satisfies(s -> assertThat(s).contains("12,500"));
        says(TENANT, "تم التحويل");
        assertThat(as(() -> payments.claimed(lastMessage(TENANT)))).isTrue();
        assertThat(alerts("RENT_CLAIMED")).isEqualTo(1);
        assertThat(sentTo(OWNER)).as("a claim is not money").isEmpty();
        UUID first = (UUID) as(() -> payments.list()).get(0).get("id");
        assertThat(as(() -> payments.paid(first))).isTrue();
        assertThat(sentTo(OWNER)).hasSize(1);
        assertThatThrownBy(() -> as(() -> payments.paid(first))).isInstanceOf(ApiException.class);
        assertThat(as(() -> payments.remind(today.plusMonths(3).plusDays(8)))).isZero();
        assertThat(alerts("RENT_LATE")).as("the second is late").isEqualTo(1);
    }

    @Test
    void whatIsBrokenReachesTheOfficeAndTheTenantHears() throws Exception {
        assertThat(as(() -> maintenance.homes(TENANT))).isEmpty();
        rental(Riyadh.today().plusDays(200));
        assertThat(as(() -> maintenance.homes(TENANT))).containsExactly("شقة 12");
        says(TENANT, "المكيف خربان");
        UUID c = chat(TENANT);
        TenantContext.run(office, () -> {
            maintenance.report(TENANT, c, "المكيف ما يبرد", false, null);
            maintenance.report(TENANT, c, "وفيه تسريب", true, null);
        });
        Map<String, Object> r = as(() -> maintenance.list()).get(0);
        assertThat(as(() -> maintenance.list())).as("the same report").hasSize(1);
        assertThat(r.get("details").toString()).contains("ما يبرد").contains("تسريب");
        assertThat(r.get("urgent")).isEqualTo(true);
        UUID id = (UUID) r.get("id");
        assertThat(as(() -> maintenance.move(id, Maintenance.Status.WORKING))).isTrue();
        assertThat(sentTo(TENANT)).anyMatch(s -> s.contains("بدأنا فيه"));
        TenantContext.run(office, () -> maintenance.tellOwner(id));
        assertThat(sentTo(OWNER)).anyMatch(s -> s.contains("ما يبرد"));
        assertThatThrownBy(() -> TenantContext.run(office, () -> maintenance.tellOwner(id))).as("once").isInstanceOf(ApiException.class);
    }
}
