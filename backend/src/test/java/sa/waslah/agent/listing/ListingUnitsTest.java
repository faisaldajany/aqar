package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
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
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** A building found by what one of its free units is, not by a mix of them. */
class ListingUnitsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired ListingUnits units;
    @Autowired ListingStore listings;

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

    static ListingUnits.Unit unit(String name, int rooms, long price) {
        return new ListingUnits.Unit(null, name, rooms, BigDecimal.valueOf(150), BigDecimal.valueOf(price), null);
    }

    int found(Integer rooms, Long max) {
        return as(() -> listings.search(new ListingStore.Query(null, null, List.of("الملقا"), List.of(), max == null ? null : BigDecimal.valueOf(max), null, rooms, null, 10))).size();
    }

    @Test
    void oneUnitMustBeAllOfIt() {
        assertThat(found(null, 2_000_000L)).as("a listing without units is found as before").isEqualTo(1);
        List<ListingUnits.Unit> all = as(() -> units.add(villa, List.of(unit("101", 2, 700_000), unit("102", 4, 1_200_000))));
        assertThat(found(4, 1_200_000L)).isEqualTo(1);
        assertThat(found(4, 800_000L)).as("four rooms cost more, and the cheap one has two").isZero();
        assertThat(as(() -> listings.find(villa).orElseThrow()).price()).isEqualByComparingTo("700000");

        as(() -> units.change(villa, all.get(0).id(), ListingUnits.Status.TAKEN));
        assertThat(as(() -> listings.find(villa).orElseThrow()).price()).isEqualByComparingTo("1200000");
        as(() -> units.change(villa, all.get(1).id(), ListingUnits.Status.HELD));
        assertThat(as(() -> listings.find(villa).orElseThrow()).active()).as("nothing left to offer").isFalse();
        assertThat(alerts("UNITS_GONE")).isEqualTo(1);
        as(() -> units.change(villa, all.get(1).id(), ListingUnits.Status.FREE));
        assertThat(as(() -> listings.find(villa).orElseThrow()).active()).isTrue();

        as(() -> units.add(villa, List.of(unit("101", 2, 650_000))));
        assertThat(as(() -> units.of(villa))).as("the same name is the same unit, still taken").hasSize(2).filteredOn(u -> u.name().equals("101")).singleElement()
                .satisfies(u -> assertThat(u.status()).isEqualTo("TAKEN"));
        assertThatThrownBy(() -> as(() -> units.add(villa, List.of(unit("9", 1, 5), unit("9", 1, 5))))).isInstanceOf(ApiException.class);
    }
}
