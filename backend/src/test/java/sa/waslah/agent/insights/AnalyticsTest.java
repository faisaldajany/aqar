package sa.waslah.agent.insights;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** The analytics page: how far customers got, by number, what was lost and why, and what they asked for in vain. */
@SuppressWarnings("unchecked")
class AnalyticsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired Analytics analytics;
    @Autowired Wanted wanted;
    @Autowired JdbcClient jdbc;

    UUID office;
    String a, b;
    int next = 0;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@ana.sa", "password123")).officeId();
        a = "PN-X-" + tag;
        b = "PN-Y-" + tag;
        TenantContext.run(office, () -> {
            jdbc.sql("update offices set plan = 'GROWTH'").update();
            signup.complete(new EmbeddedSignupService.Request(null, null, a, true));
            signup.complete(new EmbeddedSignupService.Request(null, null, b, true));
            jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 3000000, '7100000001', current_date + 90),
                           (?, 'شقة', 'النرجس', 'شقة', 'RENT', 60000, '7100000002', current_date + 90),
                           (?, 'فيلا منتهية', 'العارض', 'فيلا', 'SALE', 1000000, '7100000003', current_date - 1)""")
                    .params(office, office, office).update();
        });
    }

    void customer(String phone, String purpose, String type, String districts, Integer budget, String stage, Integer value, String reason) throws Exception {
        String wa = "96655900" + String.format("%04d", ++next);
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "contacts":[{"profile":{"name":"عميل"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"السلام عليكم"}}]}}]}]}"""
                .formatted(phone, wa, wa, UUID.randomUUID(), Instant.now().getEpochSecond()).getBytes(StandardCharsets.UTF_8));
        TenantContext.run(office, () -> jdbc.sql("""
                insert into leads (conversation_id, office_id, purpose, property_type, districts, budget_max, payment, stage, stage_at, deal_value, lost_reason)
                select c.id, c.office_id, ?, ?, ?, ?::numeric, ?::text, ?, now(), ?::numeric, ?::text from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?""")
                .params(purpose, type, districts, budget, budget == null ? null : "CASH", stage, value, reason, wa).update());
    }

    @Test
    void stepsNumbersReasonsAndGaps() throws Exception {
        customer(a, "SALE", "فيلا", "العارض", 1_500_000, "NEW", null, null);
        customer(a, "SALE", "فيلا", "حي العارض، الملقا", 1_700_000, "LOST", null, "السعر مرتفع");
        customer(a, "RENT", "شقة", "النرجس", 58_000, "WON", 57_000, null);
        customer(b, "SALE", "فيلا", "الملقا", 3_000_000, "WON", 2_900_000, null);
        customer(b, "RENT", "شقة", "النرجس", null, "LOST", null, null);

        Map<String, Object> r = TenantContext.call(office, () -> analytics.analytics(30));
        Map<String, Object> f = (Map<String, Object>) r.get("funnel");
        assertThat(f).containsEntry("customers", 5).containsEntry("serious", 4).containsEntry("viewings", 2).containsEntry("deals", 2);
        assertThat((BigDecimal) f.get("value")).isEqualByComparingTo("2957000");
        assertThat((Map<String, Object>) r.get("previous")).containsEntry("customers", 0);

        List<Map<String, Object>> numbers = (List<Map<String, Object>>) r.get("numbers");
        assertThat(numbers).extracting(x -> x.get("customers")).containsExactly(3, 2);
        assertThat(numbers).extracting(x -> x.get("deals")).containsExactly(1, 1);

        assertThat((List<Map<String, Object>>) r.get("lostReasons")).extracting(x -> x.get("reason")).containsExactly("السعر مرتفع", null);

        List<Map<String, Object>> gaps = (List<Map<String, Object>>) r.get("gaps");
        assertThat(gaps.get(0)).as("two asked for العارض, whose only ad has expired")
                .containsEntry("district", "العارض").containsEntry("customers", 2).containsEntry("cheapest", null);
        assertThat((BigDecimal) gaps.get(0).get("budget")).isEqualByComparingTo("1600000");
        assertThat(gaps.get(1)).as("the only villa there is over their budget").containsEntry("district", "الملقا").containsEntry("customers", 1);
        assertThat((BigDecimal) gaps.get(1).get("cheapest")).isEqualByComparingTo("3000000");
        assertThat(gaps).as("the flat in النرجس serves the rest").hasSize(2);

        Wanted.Page post = TenantContext.call(office, () -> wanted.page());
        assertThat(post.customers()).isEqualTo(3);
        assertThat(post.wanted().get(0)).containsEntry("district", "العارض").containsEntry("customers", 2);
        TenantContext.run(office, () -> jdbc.sql("update offices set plan = 'STARTER', subscription_status = 'ACTIVE'").update());
        assertThat(TenantContext.call(office, () -> wanted.page())).as("counted for every plan, listed from الأساسي")
                .returns(3, Wanted.Page::customers).returns(List.of(), Wanted.Page::wanted);
    }
}
