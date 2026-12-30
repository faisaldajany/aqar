package sa.waslah.agent.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** The weekly message to a property's owner. */
class OwnerReportsTest extends IntegrationTest {

    static final String OWNER = "966551112233";

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired OwnerReports reports;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@own.sa", "password123")).officeId();
        pn = "PN-W-" + tag;
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    UUID listing(String title, String license) {
        return as(() -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                values (?, ?, 'الملقا', 'فيلا', 'SALE', 1900000, ?, current_date + 90) returning id""")
                .params(office, title, license).query(UUID.class).single());
    }

    void message(String waId, String text) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, waId, UUID.randomUUID(), Instant.now().getEpochSecond(), text).getBytes(StandardCharsets.UTF_8));
    }

    void shownTo(String waId, UUID listing, boolean card) throws Exception {
        message(waId, "أبي فيلا");
        String calls = "[{\"name\":\"search_listings\",\"args\":{},\"result\":{\"listings\":[{\"id\":\"" + listing + "\"}]}}"
                + (card ? ",{\"name\":\"send_listing_card\",\"args\":{\"listing_id\":\"" + listing + "\"},\"result\":{\"sent_location\":true,\"photos_sent\":2}}" : "") + "]";
        TenantContext.run(office, () -> jdbc.sql("""
                insert into agent_runs (office_id, conversation_id, model, tool_calls, outcome)
                select ?, c.id, 'x', ?::jsonb, 'replied' from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?""")
                .params(office, calls, waId).update());
    }

    List<MockWhatsAppClient.Sent> toOwner() {
        return ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn) && s.to().equals(OWNER)).toList();
    }

    @Test
    void oneReportPerOwnerPerWeekOverAllTheirProperties() throws Exception {
        UUID villa = listing("فيلا درج داخلي", "7100000001"), flat = listing("شقة", "7100000002");
        assertThatThrownBy(() -> as(() -> reports.setOwner(villa, new OwnerReports.Owner("أبو سعد", null, true, false, false)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> as(() -> reports.setOwner(villa, new OwnerReports.Owner("أبو سعد", "12", false, false, false)))).isInstanceOf(ApiException.class);
        as(() -> reports.setOwner(villa, new OwnerReports.Owner("أبو سعد", OWNER, true, false, false)));
        as(() -> reports.setOwner(flat, new OwnerReports.Owner("أبو سعد", OWNER, true, false, false)));
        LocalDate day = LocalDate.of(2027, 1, 3);
        assertThat(as(() -> reports.weekly(day))).as("nothing happened yet").isZero();

        shownTo("966550000501", villa, true);
        shownTo("966550000502", villa, false);
        shownTo("966550000502", flat, false); // the same customer counts once
        OwnerReports.Report r = as(() -> reports.build(OWNER));
        assertThat(r.customers()).isEqualTo(2);
        assertThat(r.cards()).isEqualTo(1);
        assertThat(r.viewings()).isZero();
        assertThat(r.text()).contains("أبو سعد").contains("«فيلا درج داخلي» وعقار آخر").doesNotContain("{{");

        assertThat(as(() -> reports.weekly(day))).as("the template is not approved yet").isZero();
        assertThat(toOwner()).isEmpty();
        TenantContext.run(office, () -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'OWNER_REPORT'").update());
        assertThat(as(() -> reports.weekly(day))).isEqualTo(1);
        assertThat(as(() -> reports.weekly(day))).as("once a week").isZero();
        assertThat(toOwner()).hasSize(1);
        assertThat(as(() -> reports.weekly(day.plusDays(7)))).isEqualTo(1);
        assertThatThrownBy(() -> as(() -> reports.sendNow(villa))).isInstanceOf(ApiException.class);

        assertThat(as(() -> reports.answeredBy(OWNER))).contains("فيلا درج داخلي");
        message(OWNER, "إيقاف");
        Map<String, Object> after = as(() -> reports.owner(villa));
        assertThat(after.get("weekly")).isEqualTo(false);
        assertThat(after.get("phone")).isEqualTo(OWNER);
    }
}
