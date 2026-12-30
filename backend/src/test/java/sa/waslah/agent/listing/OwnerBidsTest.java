package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

/** السومة للمالك: who is asked, and what each answer does. */
class OwnerBidsTest extends IntegrationTest {

    static final String OWNER = "966551770001", BUYER = "966551770002", OTHER = "966551770003";

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired Bids bids;
    @Autowired OwnerBids owners;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office, land;
    String pn;

    @BeforeEach
    void setUp() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@ob.sa", "password123")).officeId();
        pn = "PN-OB-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'OWNER_BID'").update();
            land = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, price_type, ad_license, license_expiry, owner_name, owner_phone, owner_bids)
                    values (?, 'أرض زاوية', 'العارض', 'أرض', 'SALE', 1800000, 'BID', '7100000077', current_date + 90, 'أبو فهد', ?, true) returning id""")
                    .params(office, OWNER).query(UUID.class).single();
        });
        says(BUYER, "السلام عليكم", null);
        says(OTHER, "السلام عليكم", null);
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    void says(String from, String text, String answerTo) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}%s}]}}]}]}"""
                .formatted(pn, from, UUID.randomUUID(), Instant.now().getEpochSecond(), text, answerTo == null ? "" : ",\"context\":{\"id\":\"" + answerTo + "\"}")
                .getBytes(StandardCharsets.UTF_8));
    }

    void bid(String who, long amount) {
        as(() -> bids.place(office, jdbc.sql("select c.id from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?").param(who).query(UUID.class).single(),
                land, BigDecimal.valueOf(amount), "سعد"));
    }

    List<MockWhatsAppClient.Sent> to(String phone, String containing) {
        return ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn) && s.to().equals(phone) && s.content().contains(containing)).toList();
    }

    Optional<OwnerBids.Settled> answer(String text, String answerTo) throws Exception {
        says(OWNER, text, answerTo);
        return as(() -> owners.settle(OWNER, text));
    }

    /** What the owner's bid came to; the agent may have settled the answer before the test did. */
    String status() {
        return as(() -> jdbc.sql("select status from listing_bids order by created_at limit 1").query(String.class).single());
    }

    long price() {
        return as(() -> jdbc.sql("select price from listings where id = ?").param(land).query(Long.class).single());
    }

    @Test
    void yesMakesItThePriceAndTheOwnerNeverHearsWhoItIs() throws Exception {
        bid(BUYER, 1_900_000);
        List<MockWhatsAppClient.Sent> asked = to(OWNER, "hidaa_owner_bid_v1");
        assertThat(asked).hasSize(1);
        assertThat(asked.get(0).content()).contains("1,900,000").contains("1,800,000").doesNotContain("سعد").doesNotContain(BUYER);
        assertThatThrownBy(() -> TenantContext.run(office, () -> owners.ask(as(() -> jdbc.sql("select id from listing_bids").query(UUID.class).single()))))
                .as("not twice").isInstanceOf(ApiException.class);

        answer("موافق", asked.get(0).wamid());
        assertThat(status()).isEqualTo("ACCEPTED");
        assertThat(price()).isEqualTo(1_900_000);
        assertThat(as(() -> owners.settle(OWNER, "شكرا"))).as("nothing is waiting any more").isEmpty();
    }

    @Test
    void noAndAnotherPriceReachTheCustomer() throws Exception {
        bid(BUYER, 1_900_000);
        answer("يناسبني سعر ثاني", to(OWNER, "hidaa_owner_bid_v1").get(0).wamid());
        answer("مليونين", null);
        assertThat(status()).isEqualTo("PENDING");
        assertThat(price()).as("a price from the owner is not the bid reached").isEqualTo(1_800_000);
        assertThat(to(BUYER, "يناسبه 2,000,000")).hasSize(1);
        assertThat(as(() -> jdbc.sql("select message from office_alerts where kind = 'OWNER_BID'").query(String.class).single())).contains("2,000,000");

        bid(BUYER, 1_950_000); // asked again, about the new amount
        assertThat(to(OWNER, "1,950,000")).hasSize(1);
        answer("مو موافق", to(OWNER, "1,950,000").get(0).wamid());
        assertThat(status()).isEqualTo("REJECTED");
        assertThat(to(BUYER, "ما وافق المالك")).hasSize(1);
    }

    @Test
    void anAnswerIsNeverGivenToAnotherBid() throws Exception {
        bid(BUYER, 1_900_000);
        bid(OTHER, 1_950_000);
        answer("موافق", null);
        assertThat(price()).as("which one?").isEqualTo(1_800_000);
        assertThat(as(() -> owners.settle(OWNER, "موافق"))).hasValueSatisfying(s -> assertThat(s.reply()).contains("أكثر من سومة"));
        answer("موافق", to(OWNER, "1,950,000").get(0).wamid());
        assertThat(price()).isEqualTo(1_950_000);
    }

    @Test
    void yesToAnAmountThatChangedIsAskedAgain() throws Exception {
        bid(BUYER, 1_900_000);
        String first = to(OWNER, "hidaa_owner_bid_v1").get(0).wamid();
        bid(BUYER, 1_850_000);
        assertThat(to(OWNER, "hidaa_owner_bid_v1")).as("one message an hour while the owner thinks").hasSize(1);
        answer("موافق", first);
        assertThat(price()).isEqualTo(1_800_000);
        assertThat(to(OWNER, "1,850,000")).isNotEmpty();
    }

    @Test
    void onlyOwnersWhoAgreedAreAskedByItselfAndStopStopsIt() throws Exception {
        says(OWNER, "إيقاف", null);
        bid(BUYER, 1_900_000);
        assertThat(to(OWNER, "hidaa_owner_bid_v1")).isEmpty();
        TenantContext.run(office, () -> owners.ask(as(() -> jdbc.sql("select id from listing_bids").query(UUID.class).single())));
        assertThat(to(OWNER, "hidaa_owner_bid_v1")).as("the office may still send it").hasSize(1);
    }
}
