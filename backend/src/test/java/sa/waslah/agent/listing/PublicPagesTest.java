package sa.waslah.agent.listing;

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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.calls.MissedCalls;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** What anyone can reach without signing in: a listing's page, and the address that reports missed calls. */
class PublicPagesTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired ListingLinks links;
    @Autowired OfficePage page;
    @Autowired ListingStore listings;
    @Autowired MissedCalls calls;
    @Autowired TestRestTemplate http;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office, villa;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب الأفق", "12345678", "مالك", tag + "@pub.sa", "password123")).officeId();
        pn = "PN-P-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_accounts set display_phone = '+966 55 000 0800'").update();
            villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, owner_name, owner_phone, access_lock_note)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000001', current_date + 90, 'أبو سعد', '966551112233', 'الرمز تحت السجادة') returning id""")
                    .param(office).query(UUID.class).single();
            listings.addPhoto(office, villa, "image/jpeg", new byte[] {1, 2, 3});
        });
    }

    String path(String url) {
        return url.substring(url.indexOf("/p/"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aListingPageShowsTheAdAndNothingElse() {
        String url = (String) TenantContext.call(office, () -> links.link(villa)).get("url");
        assertThat(TenantContext.call(office, () -> links.link(villa)).get("url")).as("the same link every time").isEqualTo(url);
        String api = "/api/public" + path(url);
        ResponseEntity<Map> page = http.getForEntity(api, Map.class);
        assertThat(page.getStatusCode().value()).isEqualTo(200);
        assertThat(page.getBody()).containsEntry("adLicense", "7100000001").containsEntry("falLicense", "12345678").containsEntry("whatsapp", true);
        assertThat(page.getBody().toString()).doesNotContain("أبو سعد").doesNotContain("966551112233").doesNotContain("السجادة");
        String photo = ((List<String>) page.getBody().get("photos")).get(0);
        assertThat(http.getForEntity(photo, byte[].class).getBody()).containsExactly(1, 2, 3);

        http.postForEntity(api + "/view", null, Void.class);
        assertThat(TenantContext.call(office, () -> links.link(villa)).get("views")).isEqualTo(1);
        String to = links.whatsapp(path(url).substring(3), null, "visitor", null).toString();
        assertThat(to).startsWith("https://wa.me/966550000800?text=").contains("7100000001");

        // Sold, or its license over: the page and its photos are gone.
        TenantContext.run(office, () -> jdbc.sql("update listings set status = 'SOLD'").update());
        assertThat(http.getForEntity(api, String.class).getStatusCode().value()).isEqualTo(404);
        assertThat(http.getForEntity(photo, String.class).getStatusCode().value()).isEqualTo(404);
        assertThat(http.getForEntity("/api/public/p/nosuchcode", String.class).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theOfficePageShowsWhatIsOnTheMarket() {
        OfficePage.Mine mine = TenantContext.call(office, () -> page.mine());
        String slug = "ofoq-" + UUID.randomUUID().toString().substring(0, 6);
        assertThat(TenantContext.call(office, () -> page.rename(slug)).url()).endsWith("/m/" + slug);
        assertThat(http.getForEntity("/api/public/m/" + mine.slug(), String.class).getStatusCode().value()).as("the old address").isEqualTo(404);

        TenantContext.run(office, () -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, status) values
                (?, 'شقة', 'العليا', 'شقة', 'RENT', 60000, '7100000002', current_date - 1, 'ACTIVE'),
                (?, 'دور', 'حطين', 'دور', 'SALE', 900000, '7100000003', current_date + 9, 'SOLD')""").params(office, office).update());
        Map<String, Object> body = http.getForEntity("/api/public/m/" + slug, Map.class).getBody();
        List<Map<String, Object>> shown = (List<Map<String, Object>>) body.get("listings");
        assertThat(shown).as("not the one whose license is over, nor the sold one").hasSize(1);
        assertThat(shown.get(0)).containsEntry("adLicense", "7100000001");
        assertThat(body.toString()).doesNotContain("أبو سعد").doesNotContain("966551112233").doesNotContain("السجادة");
        assertThat(http.getForEntity((String) shown.get(0).get("photo"), byte[].class).getBody()).containsExactly(1, 2, 3);
        assertThat(http.getForEntity("/api/public/p/" + shown.get(0).get("code"), Map.class).getStatusCode().value()).isEqualTo(200);

        http.postForEntity("/api/public/m/" + slug + "/view", null, Void.class);
        assertThat(TenantContext.call(office, () -> page.mine())).returns(1, OfficePage.Mine::views).returns(1, OfficePage.Mine::listings);
        String to = java.net.URLDecoder.decode(page.whatsapp(slug, "k7p2qx", "v").toString(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(to).startsWith("https://wa.me/966550000800").endsWith("(إعلان k7p2qx)");

        TenantContext.run(office, () -> jdbc.sql("update offices set suspended_at = now()").update());
        assertThat(http.getForEntity("/api/public/m/" + slug, String.class).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void anAdCodeIsReadBackFromTheMessage() {
        assertThat(AdTag.in(AdTag.on("السلام عليكم", "k7p2qx"))).contains("k7p2qx");
        assertThat(AdTag.on("السلام عليكم", "<script>")).isEqualTo("السلام عليكم");
        assertThat(AdTag.in("شفت إعلانكم في سناب")).isEmpty();
    }

    String report(String url, String body, MediaType type) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(type);
        ResponseEntity<String> r = http.postForEntity(url.substring(url.indexOf("/api/")), new HttpEntity<>(body, h), String.class);
        return r.getStatusCode().value() + " " + r.getBody();
    }

    @Test
    void aMissedCallGetsOneMessage() {
        String url = (String) TenantContext.call(office, () -> calls.newAddress()).get("url");
        assertThat(report(url, "{\"phone\":\"0550000901\"}", MediaType.APPLICATION_JSON)).contains("template_not_approved");
        TenantContext.run(office, () -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'MISSED_CALL'").update());

        assertThat(report(url, "{\"phone\":\"0550000901\"}", MediaType.APPLICATION_JSON)).startsWith("200").contains("true");
        assertThat(report(url, "phone=%2B966550000901", MediaType.APPLICATION_FORM_URLENCODED)).contains("already_sent_today");
        assertThat(report(url, "missed call from +966 55 000 0902", MediaType.TEXT_PLAIN)).contains("true");
        assertThat(report(url, "+1 202 555 0100", MediaType.TEXT_PLAIN)).contains("not_a_saudi_mobile");
        List<MockWhatsAppClient.Sent> sent = ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn)).toList();
        assertThat(sent).extracting(MockWhatsAppClient.Sent::to).containsExactly("966550000901", "966550000902");
        assertThat(sent.get(0).content()).contains("مكتب الأفق");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from conversations").query(Integer.class).single())).isEqualTo(2);

        // Our own marketer, and an old address.
        TenantContext.run(office, () -> jdbc.sql("insert into marketers (office_id, name, wa_phone) values (?, 'خالد', '966550000903')").param(office).update());
        assertThat(report(url, "0550000903", MediaType.TEXT_PLAIN)).contains("own_team");
        TenantContext.run(office, () -> calls.newAddress());
        assertThat(report(url, "0550000904", MediaType.TEXT_PLAIN)).startsWith("404");
    }
}
