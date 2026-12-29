package sa.waslah.agent.auth;

import static org.assertj.core.api.Assertions.assertThat;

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

/** A marketer signs in and sees their own customers only, and nothing of the office's own pages. */
class MarketerLoginTest extends IntegrationTest {

    @Autowired TestRestTemplate http;
    @Autowired PasswordResetService resets;
    @Autowired JdbcClient jdbc;

    String tag, owner;
    UUID office, khalid, sara, mine, hers, listing;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<Map> res = http.postForEntity("/api/auth/signup", Map.of("officeName", "مكتب", "falLicense", "12345678",
                "fullName", "مالك", "email", tag + "@office.sa", "password", "password123"), Map.class);
        owner = cookie(res);
        office = UUID.fromString((String) res.getBody().get("officeId"));
        TenantContext.run(office, () -> {
            khalid = marketer("خالد", "966551840011");
            sara = marketer("سارة", "966551840012");
            mine = conversation("966500000011", khalid);
            hers = conversation("966500000012", sara);
            listing = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000001', current_date + 90) returning id""")
                    .param(office).query(UUID.class).single();
        });
    }

    UUID marketer(String name, String phone) {
        return jdbc.sql("insert into marketers (office_id, name, wa_phone) values (?, ?, ?) returning id").params(office, name, phone)
                .query(UUID.class).single();
    }

    UUID conversation(String waId, UUID marketer) {
        UUID contact = jdbc.sql("insert into contacts (office_id, wa_id) values (?, ?) returning id").params(office, waId).query(UUID.class).single();
        UUID c = jdbc.sql("""
                insert into conversations (id, office_id, contact_id, assigned_marketer_id, last_message_at)
                values (gen_random_uuid(), ?, ?, ?, now()) returning id""").params(office, contact, marketer).query(UUID.class).single();
        jdbc.sql("insert into messages (office_id, conversation_id, direction, sender, type, body) values (?, ?, 'IN', 'CUSTOMER', 'text', 'هلا')")
                .params(office, c).update();
        return c;
    }

    static String cookie(ResponseEntity<?> r) {
        return r.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0];
    }

    <T> ResponseEntity<T> call(String who, HttpMethod method, String path, Object body, Class<T> type) {
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, who);
        return http.exchange(path, method, new HttpEntity<>(body, h), type);
    }

    int status(String who, HttpMethod method, String path, Object body) {
        return call(who, method, path, body, String.class).getStatusCode().value();
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMarketerSeesOnlyTheirOwnCustomers() {
        String email = "Khalid" + tag + "@mail.sa";
        assertThat(status(owner, HttpMethod.POST, "/api/marketers/" + khalid + "/login", Map.of("email", tag + "@office.sa"))).as("taken").isEqualTo(409);
        ResponseEntity<List> invited = call(owner, HttpMethod.POST, "/api/marketers/" + khalid + "/login", Map.of("email", email), List.class);
        assertThat(invited.getStatusCode().value()).isEqualTo(200);
        assertThat((Map<String, Object>) invited.getBody().get(0)).containsEntry("active", false).containsEntry("email", email.toLowerCase());

        // The invitation goes by email; the test makes a link of its own for the same account.
        UUID user = jdbc.sql("select id from users where marketer_id = ?").param(khalid).query(UUID.class).single();
        String url = resets.create(user, true).url();
        assertThat(http.postForEntity("/api/auth/reset", Map.of("token", url.substring(url.indexOf("token=") + 6), "password", "marketer-pass-1"),
                String.class).getStatusCode().value()).isEqualTo(200);
        String k = cookie(http.postForEntity("/api/auth/login", Map.of("email", email, "password", "marketer-pass-1"), Map.class));

        assertThat(((Map<?, ?>) call(k, HttpMethod.GET, "/api/me", null, Map.class).getBody().get("user")).get("role")).isEqualTo("MARKETER");
        List<Map<String, Object>> chats = call(k, HttpMethod.GET, "/api/conversations", null, List.class).getBody();
        assertThat(chats).extracting(c -> c.get("id")).containsExactly(mine.toString());
        assertThat((List<?>) call(k, HttpMethod.GET, "/api/customers", null, Map.class).getBody().get("customers")).hasSize(1);
        assertThat(status(k, HttpMethod.GET, "/api/conversations/" + mine + "/messages", null)).isEqualTo(200);
        assertThat(status(k, HttpMethod.POST, "/api/conversations/" + mine + "/takeover", null)).isEqualTo(200);
        assertThat(status(k, HttpMethod.POST, "/api/customers/" + mine + "/stage", Map.of("stage", "VIEWING"))).isEqualTo(200);
        assertThat(status(k, HttpMethod.GET, "/api/listings", null)).isEqualTo(200);

        // Another marketer's customer does not exist for them.
        assertThat(status(k, HttpMethod.GET, "/api/conversations/" + hers + "/messages", null)).isEqualTo(404);
        assertThat(status(k, HttpMethod.GET, "/api/conversations/" + hers + "/details", null)).isEqualTo(404);
        assertThat(status(k, HttpMethod.POST, "/api/conversations/" + hers + "/takeover", null)).isEqualTo(404);
        assertThat(status(k, HttpMethod.POST, "/api/customers/" + hers + "/stage", Map.of("stage", "WON"))).isEqualTo(404);

        // The office's own pages.
        for (String path : List.of("/api/billing", "/api/office", "/api/stats", "/api/analytics", "/api/marketers", "/api/marketers/logins",
                "/api/customers/export", "/api/whatsapp/numbers", "/api/alerts", "/api/listings/" + listing + "/owner")) {
            assertThat(status(k, HttpMethod.GET, path, null)).as(path).isEqualTo(403);
        }
        assertThat(status(k, HttpMethod.DELETE, "/api/conversations/" + mine + "/personal-data", null)).isEqualTo(403);
        assertThat(status(k, HttpMethod.POST, "/api/conversations/" + mine + "/assign", Map.of("marketerId", sara))).isEqualTo(403);
        assertThat(status(k, HttpMethod.POST, "/api/listings/" + listing + "/status", Map.of("status", "SOLD"))).isEqualTo(403);

        // The office still sees everyone, on the same connection pool.
        assertThat(call(owner, HttpMethod.GET, "/api/conversations", null, List.class).getBody()).hasSize(2);

        // Moved to someone else: gone from their list at once.
        assertThat(status(owner, HttpMethod.POST, "/api/conversations/" + mine + "/assign", Map.of("marketerId", sara))).isEqualTo(200);
        assertThat(call(k, HttpMethod.GET, "/api/conversations", null, List.class).getBody()).isEmpty();

        // Ending the login ends the open session.
        assertThat(status(owner, HttpMethod.DELETE, "/api/marketers/" + khalid + "/login", null)).isEqualTo(200);
        assertThat(status(k, HttpMethod.GET, "/api/conversations", null)).isEqualTo(401);
    }
}
