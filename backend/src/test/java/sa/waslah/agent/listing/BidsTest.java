package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.Bids.Outcome;
import sa.waslah.agent.tenant.TenantContext;

/** السوم والحد: what a price is, who may bid, and that only the office moves the bid reached. */
class BidsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired ListingStore listings;
    @Autowired Bids bids;
    @Autowired JdbcClient jdbc;

    UUID office, land, first, second;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب السوم", "12345678", "مالك", tag + "@bid.sa", "password123")).officeId();
        land = save("BID", 1_800_000, 2_000_000L, "SALE");
        first = customer("966551110001", "سعد");
        second = customer("966551110002", "نورة");
    }

    UUID save(String type, long price, Long limit, String purpose) {
        return TenantContext.call(office, () -> {
            listings.upsert(office, new ListingInput("أرض زاوية", "العارض", "أرض", purpose, BigDecimal.valueOf(price), null, null, "7100000009",
                    LocalDate.now().plusDays(90), true, null, null, null, null, null, null, "MANUAL", null, type, limit == null ? null : BigDecimal.valueOf(limit)));
            return listings.byLicense("7100000009").orElseThrow().id();
        });
    }

    UUID customer(String wa, String name) {
        return TenantContext.call(office, () -> {
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id, profile_name) values (?, ?, ?) returning id").params(office, wa, name).query(UUID.class).single();
            return jdbc.sql("insert into conversations (id, office_id, contact_id) values (gen_random_uuid(), ?, ?) returning id").params(office, k).query(UUID.class).single();
        });
    }

    Bids.Placed place(UUID who, long amount) {
        return TenantContext.call(office, () -> bids.place(office, who, land, BigDecimal.valueOf(amount), "عميل"));
    }

    ListingStore.Listing listing() {
        return TenantContext.call(office, () -> listings.find(land).orElseThrow());
    }

    List<Map<String, Object>> pending() {
        return TenantContext.call(office, () -> bids.pending());
    }

    @Test
    void aBidWaitsForTheOfficeAndThenBecomesThePrice() {
        assertThat(place(first, 1_850_000).outcome()).isEqualTo(Outcome.PLACED);
        assertThat(listing().price()).as("not before the office accepts").isEqualByComparingTo("1800000");
        assertThat(place(first, 1_900_000).outcome()).isEqualTo(Outcome.PLACED);
        assertThat(place(second, 1_870_000).outcome()).isEqualTo(Outcome.PLACED);
        assertThat(pending()).as("one a customer, highest first").extracting(m -> ((BigDecimal) m.get("amount")).longValue()).containsExactly(1_900_000L, 1_870_000L);
        assertThat(pending().get(0)).containsEntry("customer", "سعد").containsEntry("reachesLimit", false);

        UUID top = (UUID) pending().get(0).get("id");
        TenantContext.run(office, () -> bids.accept(top));
        assertThat(listing().price()).isEqualByComparingTo("1900000");
        assertThat(pending()).as("the lower one is beaten").isEmpty();
        assertThatThrownBy(() -> TenantContext.run(office, () -> bids.accept(top))).isInstanceOf(ApiException.class);
        assertThat(place(second, 1_900_000).outcome()).as("the same is not a higher bid").isEqualTo(Outcome.TOO_LOW);
        // It went up, not down: nobody is told the price dropped.
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from listings where previous_price is not null").query(Integer.class).single())).isZero();
    }

    @Test
    void theOwnersLimitReachesTheOfficeAndNeverTheCustomer() {
        Bids.Placed p = place(first, 2_050_000);
        assertThat(pending().get(0)).containsEntry("reachesLimit", true);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select message from office_alerts where kind = 'BID'").query(String.class).single()))
                .contains("2,050,000").contains("ووصلت الحد");
        assertThat(Bids.forAgent(new ObjectMapper(), p).toString()).doesNotContain("2000000").doesNotContain("الحد");
    }

    @Test
    void whatIsNotABid() {
        assertThat(place(first, 1_700_000).outcome()).isEqualTo(Outcome.TOO_LOW);
        assertThat(place(first, 19_000_000).outcome()).as("a zero too many").isEqualTo(Outcome.TOO_FAR);
        save("FINAL", 2_000_000, null, "SALE");
        assertThat(place(first, 2_100_000)).isEqualTo(new Bids.Placed(Outcome.NOT_FOR_BIDS, PriceType.FINAL, listing().price()));
        TenantContext.run(office, () -> jdbc.sql("update listings set status = 'SOLD'").update());
        assertThat(place(first, 2_100_000).outcome()).isEqualTo(Outcome.NOT_AVAILABLE);
        assertThat(pending()).isEmpty();
    }

    @Test
    void theOfficeRaisesItAndOnlyUp() {
        place(first, 1_850_000);
        TenantContext.run(office, () -> bids.update(land, new Bids.Amount(BigDecimal.valueOf(1_880_000))));
        assertThat(listing().price()).isEqualByComparingTo("1880000");
        assertThat(pending()).isEmpty();
        assertThatThrownBy(() -> TenantContext.run(office, () -> bids.update(land, new Bids.Amount(BigDecimal.valueOf(1_860_000))))).isInstanceOf(ApiException.class);
    }

    @Test
    void anotherOfficeSeesNoneOfIt() {
        place(first, 1_850_000);
        UUID id = (UUID) pending().get(0).get("id");
        UUID other = auth.signup(new AuthService.Signup("آخر", "12345679", "مالك", UUID.randomUUID() + "@bid.sa", "password123")).officeId();
        assertThat(TenantContext.call(other, () -> bids.pending())).isEmpty();
        assertThatThrownBy(() -> TenantContext.run(other, () -> bids.accept(id))).isInstanceOf(ApiException.class);
    }

    @Test
    void aSourceThatDoesNotSayKeepsTheTypeAndRentsAreNotBidOn() {
        save(null, 1_800_000, null, "SALE");
        assertThat(listing().priceType()).isEqualTo("BID");
        assertThat(listing().limitPrice()).isEqualByComparingTo("2000000");
        save(null, 90_000, null, "RENT");
        assertThat(listing().priceType()).isEqualTo("FIXED");
        save("BID", 90_000, 95_000L, "RENT");
        assertThat(listing().priceType()).isEqualTo("FIXED");
        assertThat(listing().limitPrice()).isNull();
    }

    @Test
    void readFromAnAd() {
        assertThat(PriceType.read("على السوم 1.8 مليون")).isEqualTo(PriceType.BID);
        assertThat(PriceType.read("سوم")).isEqualTo(PriceType.BID);
        assertThat(PriceType.read("الحد 2,000,000")).isEqualTo(PriceType.FINAL);
        assertThat(PriceType.read("1,900,000 ريال")).isNull();
        assertThat(PriceType.read("الحديقة")).isNull();
        assertThat(PriceType.read("رسوم")).isNull();
        assertThat(PriceType.read(null)).isNull();
    }
}
