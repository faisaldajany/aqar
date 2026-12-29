package sa.waslah.agent.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.tenant.TenantContext;

/** Which plan has what, the trial that has everything, and the features that came with the split. */
class PlansTest extends IntegrationTest {

    @Autowired TestRestTemplate http;
    @Autowired PlanLimits plans;
    @Autowired Subscription subscription;
    @Autowired JdbcClient jdbc;

    String owner;
    UUID office, villa, khalid;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<Map> res = http.postForEntity("/api/auth/signup", Map.of("officeName", "مكتب الأفق", "falLicense", "12345678",
                "fullName", "مالك", "email", tag + "@plans.sa", "password", "password123"), Map.class);
        owner = res.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0];
        office = UUID.fromString((String) res.getBody().get("officeId"));
        TenantContext.run(office, () -> {
            khalid = jdbc.sql("insert into marketers (office_id, name, wa_phone) values (?, 'خالد', '966551840041') returning id").param(office)
                    .query(UUID.class).single();
            villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, owner_phone)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 2000000, '7100000001', current_date + 90, '966551112244') returning id""")
                    .param(office).query(UUID.class).single();
        });
    }

    void plan(String p) {
        TenantContext.run(office, () -> jdbc.sql("update offices set plan = ?, subscription_status = 'ACTIVE'").param(p).update());
    }

    UUID customer(int n, String purpose, Integer budget) {
        return TenantContext.call(office, () -> {
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id, profile_name) values (?, ?, ?) returning id")
                    .params(office, "9665500007" + (10 + n), "عميل " + n).query(UUID.class).single();
            UUID c = jdbc.sql("""
                    insert into conversations (id, office_id, contact_id, last_message_at, last_inbound_at)
                    values (gen_random_uuid(), ?, ?, now(), now() - interval '2 days') returning id""").params(office, k).query(UUID.class).single();
            jdbc.sql("insert into leads (conversation_id, office_id, purpose, property_type, districts, budget_max) values (?, ?, ?, 'فيلا', 'الملقا', ?)")
                    .params(c, office, purpose, budget).update();
            return c;
        });
    }

    ResponseEntity<Map> call(HttpMethod m, String path, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, owner);
        return http.exchange(path, m, new HttpEntity<>(body, h), Map.class);
    }

    String refused(HttpMethod m, String path, Object body) {
        ResponseEntity<Map> r = call(m, path, body);
        return r.getStatusCode().value() == 403 ? (String) r.getBody().get("error") + ": " + r.getBody().get("message") : "allowed " + r.getStatusCode().value();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theTrialHasEverythingAndEachPlanItsShare() {
        Map<String, Object> plan = (Map<String, Object>) call(HttpMethod.GET, "/api/me", null).getBody().get("plan");
        assertThat(plan).containsEntry("id", "GROWTH").containsEntry("trial", true);
        assertThat((List<String>) plan.get("features")).hasSize(PlanLimits.Feature.values().length);

        plan("STARTER");
        assertThat(refused(HttpMethod.PUT, "/api/customers/auto-listings", Map.of("on", true))).isEqualTo("plan_required: الرسائل للعملاء السابقين في باقة الأساسي");
        assertThat(refused(HttpMethod.POST, "/api/missed-calls/address", null)).startsWith("plan_required");
        // Turning something off, and reading what is there, always work.
        assertThat(refused(HttpMethod.PUT, "/api/customers/auto-listings", Map.of("on", false))).isEqualTo("allowed 200");
        assertThat(refused(HttpMethod.GET, "/api/rentals", null)).isEqualTo("allowed 200");

        plan("BASIC");
        assertThat(refused(HttpMethod.PUT, "/api/customers/auto-listings", Map.of("on", true))).isEqualTo("allowed 200");
        assertThat(refused(HttpMethod.POST, "/api/marketers/" + khalid + "/login", Map.of("email", "k@x.sa"))).contains("النمو");
        assertThat(refused(HttpMethod.PUT, "/api/marketers/routing", Map.of("timeoutMinutes", 15))).contains("النمو");
        assertThat(refused(HttpMethod.POST, "/api/listings/" + villa + "/owner/link", null)).contains("النمو");
        assertThat(call(HttpMethod.GET, "/api/analytics", null).getBody()).containsEntry("full", false).doesNotContainKey("gaps").containsKey("funnel");

        TenantContext.run(office, () -> jdbc.sql("update offices set full_features = true").update());
        assertThat(refused(HttpMethod.PUT, "/api/marketers/routing", Map.of("timeoutMinutes", 15))).as("paid before the split").isEqualTo("allowed 200");
    }

    @Test
    void trialConversationsNeverCountAgainstThePaidMonth() {
        UUID c = customer(1, "SALE", 1);
        TenantContext.run(office, () -> {
            jdbc.sql("insert into agent_sessions (office_id, conversation_id, started_at) select ?, ?, now() - interval '1 minute' from generate_series(1, 700)")
                    .params(office, c).update();
            // In the same month even when this runs just after midnight on the 1st.
            assertThat(plans.usageSince(LocalDate.now(PlanLimits.RIYADH).minusDays(1)).conversations()).isEqualTo(700);
            subscription.activate(PlanLimits.Plan.BASIC, "MONTHLY", Instant.now());
            PlanLimits.Usage u = plans.usageSince(LocalDate.now(PlanLimits.RIYADH).minusDays(1));
            assertThat(u.conversations()).isZero();
            assertThat(u.overageSar()).isEqualByComparingTo("0");
        });
    }

    @Test
    void theSignalIsARealNumberOrNothing() {
        assertThat(call(HttpMethod.GET, "/api/upgrade-signal", null).getBody().get("kind")).as("trial").isNull();
        plan("STARTER");
        assertThat(call(HttpMethod.GET, "/api/upgrade-signal", null).getBody().get("kind")).as("nobody waiting").isNull();
        customer(2, "SALE", 2_100_000);
        assertThat(call(HttpMethod.GET, "/api/upgrade-signal", null).getBody()).containsEntry("kind", "LISTINGS_WAITING").containsEntry("count", 1)
                .containsEntry("planName", "الأساسي");
        plan("BASIC");
        assertThat(call(HttpMethod.GET, "/api/upgrade-signal", null).getBody().get("kind")).isNull();
        UUID c = customer(3, "SALE", 1);
        TenantContext.run(office, () -> jdbc.sql("""
                insert into handoffs (office_id, conversation_id, reason, summary, created_at) values (?, ?, 'OTHER', 'x', now() - interval '3 hours')""")
                .params(office, c).update());
        assertThat(call(HttpMethod.GET, "/api/upgrade-signal", null).getBody()).containsEntry("kind", "SLOW_REPLIES").containsEntry("count", 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void priceAdviceComparesWithWhatCustomersSaid() {
        int[] budgets = {1_500_000, 1_600_000, 1_800_000, 1_900_000};
        for (int i = 0; i < budgets.length; i++) customer(10 + i, "SALE", budgets[i]);
        customer(20, "SALE", null);
        customer(21, "RENT", 90_000);
        assertThat(call(HttpMethod.GET, "/api/listings/price-advice", null).getBody()).as("four budgets say little").isEmpty();
        customer(22, "SALE", 2_500_000);
        Map<String, Object> a = (Map<String, Object>) call(HttpMethod.GET, "/api/listings/price-advice", null).getBody().get(villa.toString());
        assertThat(a).containsEntry("asked", 6).containsEntry("withBudget", 5).containsEntry("below", 4);
        assertThat(new BigDecimal(a.get("median").toString())).isEqualByComparingTo("1800000");
        plan("BASIC");
        a = (Map<String, Object>) call(HttpMethod.GET, "/api/listings/price-advice", null).getBody().get(villa.toString());
        assertThat(a).containsEntry("asked", 6);
        assertThat(a.get("median")).isNull();
        assertThat(a.get("below")).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theOwnersPageCountsWithoutNamingAnyone() {
        UUID c = customer(30, "SALE", 1_000_000);
        TenantContext.run(office, () -> {
            jdbc.sql("insert into agent_runs (office_id, conversation_id, model, tool_calls, outcome) values (?, ?, 'x', ?::jsonb, 'replied')")
                    .params(office, c, "[{\"name\":\"search_listings\",\"args\":{},\"result\":{\"listings\":[{\"id\":\"" + villa + "\"}]}}]").update();
            jdbc.sql("""
                    insert into bookings (office_id, conversation_id, listing_id, mode, starts_at, ends_at, status, customer_name)
                    values (?, ?, ?, 'WITH_MARKETER', now() + interval '1 day', now() + interval '25 hours', 'CONFIRMED', 'أبو فهد')""")
                    .params(office, c, villa).update();
        });
        String url = (String) call(HttpMethod.POST, "/api/listings/" + villa + "/owner/link", null).getBody().get("url");
        String api = "/api/public" + url.substring(url.indexOf("/o/"));
        ResponseEntity<Map> page = http.getForEntity(api, Map.class);
        assertThat(page.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> p = ((List<Map<String, Object>>) page.getBody().get("properties")).get(0);
        assertThat((Map<String, Object>) p.get("week")).containsEntry("customers", 1).containsEntry("viewings", 1);
        assertThat((List<?>) p.get("viewings")).hasSize(1);
        assertThat(page.getBody().toString()).doesNotContain("أبو فهد").doesNotContain("عميل 30").doesNotContain("96655");

        call(HttpMethod.POST, "/api/listings/" + villa + "/owner/link?renew=true", null);
        assertThat(http.getForEntity(api, String.class).getStatusCode().value()).as("replaced").isEqualTo(404);
    }

    @Test
    @SuppressWarnings("unchecked")
    void commissionsFollowThePercentsUntilWritten() {
        UUID c = customer(40, "SALE", 2_000_000);
        TenantContext.run(office, () -> {
            jdbc.sql("update leads set stage = 'WON', stage_at = now(), deal_value = 2000000 where conversation_id = ?").param(c).update();
            jdbc.sql("update conversations set assigned_marketer_id = ? where id = ?").params(khalid, c).update();
        });
        Map<String, Object> body = call(HttpMethod.PUT, "/api/commissions/rates", Map.of("office", 2.5, "marketers", Map.of(khalid.toString(), 40))).getBody();
        Map<String, Object> d = ((List<Map<String, Object>>) body.get("deals")).get(0);
        assertThat(((Number) d.get("commission")).doubleValue()).isEqualTo(50_000);
        assertThat(((Number) d.get("share")).doubleValue()).isEqualTo(20_000);

        assertThat(call(HttpMethod.PUT, "/api/commissions/" + c, Map.of("commission", 100, "share", 200, "paid", false)).getStatusCode().value()).isEqualTo(400);
        call(HttpMethod.PUT, "/api/commissions/" + c, Map.of("marketerId", khalid, "commission", 45_000, "share", 15_000, "paid", true));
        body = call(HttpMethod.PUT, "/api/commissions/rates", Map.of("office", 1, "marketers", Map.of())).getBody();
        d = ((List<Map<String, Object>>) body.get("deals")).get(0);
        assertThat(((Number) d.get("commission")).doubleValue()).as("written amounts stay").isEqualTo(45_000);
        assertThat(d).containsEntry("paid", true);
        plan("BASIC");
        assertThat(refused(HttpMethod.PUT, "/api/commissions/rates", Map.of("office", 1))).contains("النمو");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theRecapCountsWhatHappened() {
        UUID c = customer(50, "SALE", 2_000_000);
        TenantContext.run(office, () -> jdbc.sql("""
                insert into messages (office_id, conversation_id, direction, sender, type, body, created_at) values
                (?, ?, 'IN', 'CUSTOMER', 'text', 'هلا', now() - interval '2 minutes'), (?, ?, 'OUT', 'AGENT', 'text', 'هلا بك', now() - interval '1 minute')""")
                .params(office, c, office, c).update());
        Map<String, Object> r = (Map<String, Object>) call(HttpMethod.GET, "/api/recap", null).getBody().get("recap");
        assertThat(r).containsEntry("answered", 1).containsEntry("viewings", 0).containsEntry("reachedOut", 0);
        assertThat(call(HttpMethod.PUT, "/api/recap", Map.of("enabled", false)).getBody()).containsEntry("enabled", false);
    }

    @Test
    void aSoldPageOffersToTellThem() {
        TenantContext.run(office, () -> jdbc.sql("""
                insert into wa_accounts (office_id, waba_id, phone_number_id, access_token_enc, display_phone, is_main)
                values (?, 'W', ?, 'x', '+966 55 000 0801', true)""").params(office, "PN-" + office).update());
        String url = (String) call(HttpMethod.POST, "/api/listings/" + villa + "/link", null).getBody().get("url");
        String api = "/api/public" + url.substring(url.indexOf("/p/"));
        assertThat(http.getForEntity(api + "/gone", Map.class).getStatusCode().value()).as("still for sale").isEqualTo(404);
        TenantContext.run(office, () -> jdbc.sql("update listings set status = 'SOLD'").update());
        assertThat(http.getForEntity(api + "/gone", Map.class).getBody()).containsEntry("office", "مكتب الأفق").containsEntry("district", "الملقا");
        plan("STARTER");
        assertThat(http.getForEntity(api + "/gone", Map.class).getStatusCode().value()).isEqualTo(404);
    }
}
