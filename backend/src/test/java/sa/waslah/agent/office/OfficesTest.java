package sa.waslah.agent.office;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.ListingStatus;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.tenant.TenantContext;

class OfficesTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired Offices offices;

    UUID office() {
        return auth.signup(new AuthService.Signup("مكتب", "12345678", "مالك", UUID.randomUUID() + "@all.sa", "password123")).officeId();
    }

    @Test
    void oneOfficeFailingDoesNotStopTheOthersAndEachRunsAsItself() {
        UUID a = office(), b = office();
        for (UUID bad : List.of(a, b)) {
            List<UUID> done = new ArrayList<>();
            offices.each("Test", id -> {
                assertThat(TenantContext.require()).isEqualTo(id);
                if (id.equals(bad)) throw new IllegalStateException("broken");
                done.add(id);
            });
            assertThat(done).doesNotContain(bad).contains(bad.equals(a) ? b : a);
        }
        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void aListingIsShownUntilTheEndOfItsLastDayInRiyadh() {
        assertThat(listing("ACTIVE", Riyadh.today()).available()).isTrue();
        assertThat(listing("ACTIVE", Riyadh.today().minusDays(1)).available()).isFalse();
        assertThat(listing("HIDDEN", Riyadh.today().plusDays(30)).available()).isFalse();
    }

    @Test
    void amounts() {
        assertThat(Money.riyals(new BigDecimal("1950000.4"))).isEqualTo("1,950,000 ريال");
        assertThat(Money.riyals(null)).isEmpty();
    }

    static ListingStore.Listing listing(String status, LocalDate expiry) {
        return new ListingStore.Listing(UUID.randomUUID(), "عقار", "الملقا", "فيلا", Purpose.SALE, BigDecimal.TEN, null, null, "7", expiry, true, ListingStatus.valueOf(status), null,
                null, null, null, List.of(), 0, null, "MANUAL", null, List.of(), null, null, null, "FIXED", null);
    }
}
