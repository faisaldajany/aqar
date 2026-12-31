package sa.waslah.agent.rental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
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
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** Reminding the tenant and the owner before a rent contract ends. */
class RentalsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired Rentals rentals;
    @Autowired TenantAnswers tenants;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@rent.sa", "password123")).officeId();
        pn = "PN-E-" + tag;
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    static Rentals.Input input(LocalDate ends, String tenant) {
        return new Rentals.Input("شقة 12 في الياسمين", "سعد", tenant, "أبو فهد", "966550000702", ends, new BigDecimal("60000"), null);
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> only() {
        return ((List<Map<String, Object>>) as(() -> rentals.list()).get("rentals")).get(0);
    }

    @Test
    void remindsBothOnceAndAgainAfterRenewal() {
        LocalDate today = LocalDate.of(2027, 1, 10);
        assertThatThrownBy(() -> as(() -> rentals.add(input(today.plusDays(61), "055")))).isInstanceOf(ApiException.class);
        as(() -> rentals.add(input(today.plusDays(61), "966550000701")));
        TenantContext.run(office, () -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'RENEWAL'").update());
        assertThat(as(() -> rentals.remind(today))).as("61 days left").isZero();
        assertThat(as(() -> rentals.remind(today.plusDays(1)))).isEqualTo(2);
        assertThat(as(() -> rentals.remind(today.plusDays(1)))).as("once").isZero();
        assertThat(((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn)).map(MockWhatsAppClient.Sent::content))
                .hasSize(2).allMatch(c -> c.contains("شقة 12 في الياسمين") && c.contains("2027"));
        assertThat(as(() -> rentals.answeredBy("966550000701"))).hasValueSatisfying(s -> assertThat(s).contains("المستأجر سعد"));
        assertThat(as(() -> rentals.answeredBy("966550000702"))).hasValueSatisfying(s -> assertThat(s).contains("المالك أبو فهد"));
        assertThat(as(() -> rentals.answeredBy("966550000799"))).isEmpty();

        UUID id = (UUID) only().get("id");
        assertThatThrownBy(() -> as(() -> rentals.renew(id, new Rentals.Renew(today)))).isInstanceOf(ApiException.class);
        as(() -> rentals.renew(id, null));
        assertThat(only().get("endsOn")).isEqualTo(today.plusDays(61).plusYears(1).toString());
        assertThat(only().get("tenantRemindedAt")).isNull();
        as(() -> rentals.end(id));
        assertThat(only().get("ended")).isEqualTo(true);
        assertThat(as(() -> rentals.remind(today.plusDays(400)))).isZero();
    }

    @Test
    void aTenantWhoIsLeavingIsAHomeToLetAgain() {
        for (String leaves : List.of("ما أبي أجدد", "بنطلع نهاية الشهر", "لن نجدد العقد")) assertThat(TenantAnswers.read(leaves)).as(leaves).contains(TenantAnswers.Answer.LEAVE);
        for (String stays : List.of("أبي أجدد", "نعم", "أجدد إن شاء الله")) assertThat(TenantAnswers.read(stays)).as(stays).contains(TenantAnswers.Answer.RENEW);
        for (String neither : List.of("ما أجدد إلا إذا نزل الإيجار", "كم الإيجار الجديد؟", "كلمني")) assertThat(TenantAnswers.read(neither)).as(neither).isEmpty();

        LocalDate today = LocalDate.of(2027, 1, 10);
        as(() -> rentals.add(input(today.plusDays(40), "966550000711")));
        TenantContext.run(office, () -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'RENEWAL'").update());
        as(() -> rentals.remind(today));
        UUID id = (UUID) only().get("id");
        TenantContext.run(office, () -> tenants.received(new IncomingText.Text(office, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "966550000702", "ما أبي أجدد", null)));
        assertThat(only().get("tenantAnswer")).as("the owner is not the tenant").isNull();
        TenantContext.run(office, () -> tenants.received(new IncomingText.Text(office, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "966550000711", "ما أبي أجدد", null)));
        assertThat(only().get("tenantAnswer")).isEqualTo("LEAVE");
        assertThat(as(() -> tenants.leaving())).singleElement().satisfies(l -> assertThat(l.rental()).isEqualTo(id));
        assertThat(as(() -> jdbc.sql("select count(*) from office_alerts where kind = 'TENANT_LEAVING'").query(Integer.class).single())).isEqualTo(1);

        UUID ad = as(() -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                values (?, 'شقة', 'الياسمين', 'شقة', 'RENT', 60000, '7100000099', current_date + 90) returning id""").param(office).query(UUID.class).single());
        TenantContext.run(office, () -> tenants.advertised(id, ad));
        assertThat(as(() -> tenants.leaving())).isEmpty();
        assertThat(only().get("advertised")).isEqualTo(true);
        as(() -> rentals.renew(id, null));
        assertThat(only().get("tenantAnswer")).as("a new year, a new question").isNull();
    }
}
