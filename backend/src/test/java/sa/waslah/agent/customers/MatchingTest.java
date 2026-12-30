package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import sa.waslah.agent.common.Median;
import sa.waslah.agent.customers.Matching.Candidate;
import sa.waslah.agent.listing.ListingStatus;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.Purpose;

/** Looking customers up by what they asked for finds exactly those that checking every one of them does. */
class MatchingTest {

    static final String[] TYPES = {"فيلا", "شقة", "شقه", "أرض", "ارض سكنية", "دور", "فيلا دوبلكس", ""};
    static final String[] PLACES = {"الملقا", "حي الملقا", "ملقا", "النرجس", "النسيم الشرقي", "النسيم", "العارض", "الياسمين", " "};

    static ListingStore.Listing listing(String purpose, String type, String district, long price, String priceType) {
        return new ListingStore.Listing(UUID.randomUUID(), "عقار", district, type, Purpose.valueOf(purpose), BigDecimal.valueOf(price), null, null, "7", LocalDate.now(), true,
                ListingStatus.ACTIVE, null, null, null, null, List.of(), 0, null, "MANUAL", null, List.of(), null, null, null, priceType, null);
    }

    static Candidate customer(String purpose, String type, String districts, BigDecimal min, BigDecimal max) {
        return new Candidate(UUID.randomUUID(), null, "966500000000", Purpose.valueOf(purpose), type, districts, min, max, null, null, null, null, null, true);
    }

    /** The plain way: one customer against one listing. */
    static boolean wants(Candidate c, ListingStore.Listing l) {
        String want = Matching.key(c.type()), have = Matching.key(l.propertyType()), place = Matching.key(l.district());
        if (!l.purpose().equals(c.purpose()) || want.isEmpty() || have.isEmpty() || place.isEmpty() || !(want.contains(have) || have.contains(want))) return false;
        for (String d : c.districts().split("[،,;/]")) {
            String k = Matching.key(d);
            if (!k.isEmpty() && (k.contains(place) || place.contains(k))) return true;
        }
        return false;
    }

    @Test
    void theIndexAgreesWithCheckingEveryCustomer() {
        Random r = new Random(7);
        List<Candidate> all = new ArrayList<>();
        for (int i = 0; i < 1500; i++) {
            String places = PLACES[r.nextInt(PLACES.length)] + (r.nextBoolean() ? "، " + PLACES[r.nextInt(PLACES.length)] : "");
            all.add(customer(r.nextBoolean() ? "SALE" : "RENT", TYPES[r.nextInt(TYPES.length)], places, null,
                    r.nextInt(4) == 0 ? null : BigDecimal.valueOf(500_000 + r.nextInt(2_000_000))));
        }
        Matching.Waiting waiting = new Matching.Waiting(all);
        for (int i = 0; i < 200; i++) {
            ListingStore.Listing l = listing(r.nextBoolean() ? "SALE" : "RENT", TYPES[r.nextInt(TYPES.length)], PLACES[r.nextInt(PLACES.length)],
                    500_000 + r.nextInt(2_000_000), "FIXED");
            List<Candidate> plain = all.stream().filter(c -> wants(c, l)).toList();
            Set<UUID> found = waiting.wanting(l).customers().stream().map(Candidate::conversationId).collect(Collectors.toSet());
            assertThat(found).isEqualTo(plain.stream().map(Candidate::conversationId).collect(Collectors.toSet()));
            List<BigDecimal> budgets = plain.stream().map(Candidate::budgetMax).filter(b -> b != null).sorted().toList();
            Matching.Advice a = Matching.advice(l, waiting);
            assertThat(a.asked()).isEqualTo(plain.size());
            assertThat(a.withBudget()).isEqualTo(budgets.size());
            assertThat(a.below()).isEqualTo((int) budgets.stream().filter(b -> b.compareTo(l.price()) < 0).count());
            assertThat(a.median()).isEqualTo(budgets.isEmpty() ? null : budgets.get(budgets.size() / 2));
        }
    }

    @Test
    void whatPeopleCallAPropertyFindsIt() {
        Matching.Waiting waiting = new Matching.Waiting(List.of(customer("SALE", "فلة", "العارض", null, null), customer("SALE", "بيت", "العارض", null, null),
                customer("SALE", "أراضي", "العارض", null, null)));
        assertThat(waiting.wanting(listing("SALE", "فيلا", "العارض", 1_000_000, "FIXED")).customers()).extracting(Candidate::type).containsExactlyInAnyOrder("فلة", "بيت");
        assertThat(waiting.wanting(listing("SALE", "دور", "العارض", 1_000_000, "FIXED")).customers()).extracting(Candidate::type).containsExactly("بيت");
        assertThat(waiting.wanting(listing("SALE", "أرض", "العارض", 1_000_000, "FIXED")).customers()).extracting(Candidate::type).containsExactly("أراضي");
    }

    @Test
    void aLowBidRulesNobodyOut() {
        Candidate c = customer("SALE", "أرض", "العارض", BigDecimal.valueOf(2_000_000), BigDecimal.valueOf(2_500_000));
        assertThat(Matching.affords(c, listing("SALE", "أرض", "العارض", 1_000_000, "FIXED"))).isFalse();
        assertThat(Matching.affords(c, listing("SALE", "أرض", "العارض", 1_000_000, "BID"))).isTrue();
        assertThat(Matching.affords(c, listing("SALE", "أرض", "العارض", 2_800_000, "BID"))).isFalse();
    }

    @Test
    void theMiddleOfAnyListIsTheSortedMiddle() {
        Random r = new Random(3);
        for (int n = 1; n < 60; n++) {
            List<BigDecimal> v = r.ints(n, 0, 20).mapToObj(BigDecimal::valueOf).toList();
            List<BigDecimal> s = v.stream().sorted().toList();
            BigDecimal want = n % 2 == 1 ? s.get(n / 2) : s.get(n / 2 - 1).add(s.get(n / 2)).divide(BigDecimal.valueOf(2));
            assertThat(Median.of(v)).as("%s", v).isEqualByComparingTo(want);
        }
    }
}
