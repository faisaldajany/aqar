package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;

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
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.listing.ListingInput;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** A new listing told to the customers it fits, «إيقاف» respected, and check-ins with quiet serious customers. */
class OutreachTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired CustomerOutreach outreach;
    @Autowired NewListings newListings;
    @Autowired PriceDrops priceDrops;
    @Autowired CheckIns checkIns;
    @Autowired WhatsAppClient whatsapp;
    @Autowired OutreachSettings settings;
    @Autowired JdbcClient jdbc;

    UUID office;
    String pn;
    UUID villa;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@out.sa", "password123")).officeId();
        pn = "PN-O-" + tag;
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
        villa = as(() -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                values (?, 'فيلا درج داخلي', 'الملقا', 'فيلا', 'SALE', 2100000, '7100000001', current_date + 90) returning id""")
                .param(office).query(UUID.class).single());
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    void message(String waId, String text) throws Exception {
        String body = """
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "contacts":[{"profile":{"name":"عميل %s"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(pn, waId.substring(9), waId, waId, UUID.randomUUID(), Instant.now().getEpochSecond(), text);
        processor.process(body.getBytes(StandardCharsets.UTF_8));
    }

    UUID customer(String waId, String purpose, String type, String districts, Integer budget, String payment, String timeline) throws Exception {
        message(waId, "السلام عليكم");
        UUID id = as(() -> jdbc.sql("select c.id from conversations c join contacts k on k.id = c.contact_id where k.wa_id = ?")
                .param(waId).query(UUID.class).single());
        TenantContext.run(office, () -> jdbc.sql("""
                insert into leads (conversation_id, office_id, purpose, property_type, districts, budget_max, payment, timeline)
                values (?, ?, ?, ?, ?, ?, ?, ?)""").params(id, office, purpose, type, districts, budget, payment, timeline).update());
        return id;
    }

    void quietFor(UUID conversation, int days) {
        TenantContext.run(office, () -> jdbc.sql("""
                update conversations set last_inbound_at = now() - make_interval(days => ?),
                       last_message_at = now() - make_interval(days => ?) where id = ?""").params(days, days, conversation).update());
    }

    void approve(String kind) {
        TenantContext.run(office, () -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = ?").param(kind).update());
    }

    @Test
    void aNewListingFindsTheCustomersItFits() throws Exception {
        UUID within = customer("966550000101", "SALE", "فيلا", "حي الملقا، النرجس", 2_000_000, "CASH", "خلال شهر");
        UUID noBudget = customer("966550000102", "SALE", "فيلا", "ملقا", null, null, null);
        customer("966550000103", "RENT", "فيلا", "الملقا", 200_000, null, null);      // wants to rent
        customer("966550000104", "SALE", "فيلا", "العارض", 3_000_000, null, null);    // another district
        customer("966550000105", "SALE", "فيلا", "الملقا", 1_000_000, null, null);    // far over budget
        customer("966550000106", "SALE", "شقة", "الملقا", 3_000_000, null, null);     // another type

        List<ListingMatches.Match> m = as(() -> newListings.matches(villa));
        assertThat(m).extracting(ListingMatches.Match::conversationId).containsExactly(within, noBudget);
        assertThat(m.get(0).why()).anyMatch(w -> w.contains("أعلى من ميزانيته بـ5٪"));
        assertThat(m.get(1).why()).contains("لم يذكر ميزانيته");
        assertThat(m).allMatch(ListingMatches.Match::suggested);
        assertThat(as(() -> newListings.counts())).containsEntry(villa, 2);

        // «إيقاف»: never messaged again.
        message("966550000102", "إيقاف");
        assertThat(as(() -> newListings.matches(villa))).extracting(ListingMatches.Match::conversationId).containsExactly(within);
        assertThat(IncomingText.Text.asksToStop("ايقاف!")).isTrue();
        assertThat(IncomingText.Text.asksToStop("ما أبي أوقف البحث")).isFalse();
    }

    @Test
    void sendingInsideAndOutsideTheWindow() throws Exception {
        UUID recent = customer("966550000201", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", null);
        UUID older = customer("966550000202", "SALE", "فيلا", "الملقا", 2_500_000, "FINANCE", null);
        quietFor(older, 3);

        List<ListingAlerts.Result> r = as(() -> newListings.send(villa, List.of(recent, older)));
        // Wrote today: a normal message. Three days ago: needs the template, which Meta has not approved yet.
        assertThat(r.get(0).sent()).isTrue();
        assertThat(r.get(0).via()).isEqualTo("TEXT");
        assertThat(r.get(1).sent()).isFalse();
        assertThat(r.get(1).error()).contains("Meta");
        String text = as(() -> jdbc.sql("select body from messages where conversation_id = ? and direction = 'OUT' order by created_at desc limit 1")
                .param(recent).query(String.class).single());
        assertThat(text).contains("فيلا درج داخلي").contains("2,100,000 ريال");

        approve("NEW_LISTING");
        r = as(() -> newListings.send(villa, List.of(recent, older)));
        assertThat(r.get(0).sent()).isFalse();
        assertThat(r.get(0).error()).contains("من قبل");
        assertThat(r.get(1).sent()).isTrue();
        assertThat(r.get(1).via()).isEqualTo("TEMPLATE");
        assertThat(as(() -> jdbc.sql("select type from messages where conversation_id = ? and direction = 'OUT' order by created_at desc limit 1")
                .param(older).query(String.class).single())).isEqualTo("template");
        assertThat(as(() -> newListings.counts())).doesNotContainKey(villa);
        // Both were told: shown, not ticked.
        assertThat(as(() -> newListings.matches(villa))).allMatch(ListingMatches.Match::alreadySent).noneMatch(ListingMatches.Match::suggested);
    }

    @Test
    void quietSeriousCustomersGetOneCheckIn() throws Exception {
        UUID serious = customer("966550000301", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", "خلال شهر");
        UUID unknown = customer("966550000302", "SALE", "فيلا", "الملقا", null, null, null);   // not serious enough
        UUID fresh = customer("966550000303", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", "خلال شهر"); // still talking
        quietFor(serious, 4);
        quietFor(unknown, 4);
        approve("CHECKIN");

        assertThat(as(() -> checkIns.sendDue())).as("off until the office turns it on").isZero();
        Map<String, Object> s = as(() -> settings.setFollowUpDays(3));
        assertThat(s.get("days")).isEqualTo(3);
        assertThat(as(() -> checkIns.sendDue())).isEqualTo(1);
        assertThat(as(() -> jdbc.sql("select checked_in_at is not null from conversations where id = ?").param(serious)
                .query(Boolean.class).single())).isTrue();
        assertThat(as(() -> jdbc.sql("select checked_in_at is null from conversations where id = ?").param(fresh)
                .query(Boolean.class).single())).isTrue();
        // Once per quiet spell.
        assertThat(as(() -> checkIns.sendDue())).isZero();
    }

    @Test
    void oneNumberWhatsAppRefusesDoesNotHoldBackTheRest() throws Exception {
        UUID gone = customer("966550000311", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", "خلال شهر");
        UUID there = customer("966550000312", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", "خلال شهر");
        quietFor(gone, 4);
        quietFor(there, 5); // the refused one comes first
        approve("CHECKIN");
        as(() -> settings.setFollowUpDays(3));
        ((MockWhatsAppClient) whatsapp).refuse("966550000311");
        assertThat(as(() -> checkIns.sendDue())).isEqualTo(1);
        assertThat(as(() -> jdbc.sql("select count(*) from conversations where checked_in_at is not null").query(Integer.class).single()))
                .as("not tried again every hour").isEqualTo(2);
    }

    @Test
    void newListingsGoOutByThemselvesOnceTurnedOn() throws Exception {
        UUID fits = customer("966550000401", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", null);
        UUID handled = customer("966550000402", "SALE", "فيلا", "الملقا", 2_500_000, "CASH", null);
        TenantContext.run(office, () -> {
            jdbc.sql("update conversations set agent_paused_until = now() + interval '1 day' where id = ?").param(handled).update();
            jdbc.sql("update listings set created_at = now() - interval '1 hour' where id = ?").param(villa).update();
        });
        assertThat(as(() -> newListings.sendDue())).as("off").isZero();
        assertThat(as(() -> settings.setAutoListings(true)).get("autoListings")).isEqualTo(true);
        assertThat(as(() -> newListings.sendDue())).as("listings from before it was turned on stay out").isZero();

        TenantContext.run(office, () -> jdbc.sql("update offices set auto_new_listing_since = now() - interval '2 hours'").update());
        // Through the hourly path, which lists the offices itself.
        outreach.everyOffice();
        assertThat(as(() -> jdbc.sql("select conversation_id from listing_alerts where status = 'SENT'").query(UUID.class).list()))
                .as("not the one a person is handling").containsExactly(fits);
        assertThat(as(() -> jdbc.sql("select message from office_alerts where kind = 'NEW_LISTING_SENT'").query(String.class).single()))
                .contains("فيلا درج داخلي").contains("عميل واحد");
        assertThat(as(() -> newListings.sendDue())).as("once").isZero();
    }

    @Autowired ListingStore store;

    void price(int price) {
        TenantContext.run(office, () -> store.upsert(office, new ListingInput("فيلا درج داخلي", "الملقا", "فيلا", "SALE",
                new BigDecimal(price), null, null, "7100000001", LocalDate.now().plusDays(90), true, null, null, null, null, null, null, "MANUAL", null)));
    }

    @Test
    void thoseWhoSawItHearAboutALowerPrice() throws Exception {
        UUID saw = customer("966550000501", "SALE", "فيلا", "الملقا", 2_000_000, "CASH", null);
        customer("966550000502", "SALE", "فيلا", "الملقا", 2_000_000, "CASH", null); // never saw it
        TenantContext.run(office, () -> jdbc.sql("""
                insert into agent_runs (office_id, conversation_id, model, tool_calls, outcome, created_at)
                values (?, ?, 'x', ?::jsonb, 'replied', now() - interval '1 day')""")
                .params(office, saw, "[{\"name\":\"search_listings\",\"args\":{},\"result\":{\"listings\":[{\"id\":\"" + villa + "\"}]}}]").update());
        price(2_099_000);
        assertThat(as(() -> priceDrops.counts())).as("under 1% is not a drop").isEmpty();
        price(2_000_000);
        price(1_900_000);
        Map<UUID, Map<String, Object>> drops = as(() -> priceDrops.counts());
        assertThat(drops.get(villa).get("waiting")).isEqualTo(1);
        assertThat((BigDecimal) drops.get(villa).get("was")).as("from the first price, not the step between").isEqualByComparingTo("2099000");

        assertThat(as(() -> priceDrops.sendDue())).as("off").isZero();
        as(() -> settings.setAutoPriceDrops(true));
        TenantContext.run(office, () -> {
            jdbc.sql("update offices set auto_price_drop_since = now() - interval '2 hours'").update();
            jdbc.sql("update listings set price_dropped_at = now() - interval '1 hour'").update();
        });
        assertThat(as(() -> priceDrops.sendDue())).isEqualTo(1);
        assertThat(as(() -> jdbc.sql("select body from messages where conversation_id = ? and direction = 'OUT' order by created_at desc limit 1")
                .param(saw).query(String.class).single())).contains("نزل سعر").contains("2,099,000").contains("1,900,000");
        assertThat(as(() -> priceDrops.sendDue())).as("once").isZero();
        assertThat(as(() -> priceDrops.counts()).get(villa).get("waiting")).isEqualTo(0);
        price(2_200_000);
        assertThat(as(() -> priceDrops.counts())).as("back up: nothing to tell").isEmpty();
    }
}
