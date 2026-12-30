package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.PropertyTypes;
import sa.waslah.agent.listing.Purpose;

/** Which customers a listing suits: what they asked for, where, and what they can pay. Only rules: it reads and sends nothing. */
final class Matching {

    /** A little over a budget is still worth showing. */
    static final BigDecimal OVER_BUDGET = new BigDecimal("1.10");

    private Matching() {
    }

    record Candidate(UUID conversationId, String name, String waId, Purpose purpose, String type, String districts,
                     BigDecimal budgetMin, BigDecimal budgetMax, Payment payment, String timeline, Instant lastInboundAt,
                     UUID waAccountId, Instant lastAlertAt, boolean mayWrite) {
    }

    /**
     * The listing's price against what customers wanting one like it said they can pay (the last 180 days of chats): how
     * many asked, how many gave a budget, how many of those are under the price, and the middle budget.
     */
    public record Advice(int asked, int withBudget, int below, BigDecimal median) {
    }

    static Advice advice(ListingStore.Listing l, Waiting waiting) {
        // The same customers as for matching, whatever their budget.
        Waiting.Group g = waiting.wanting(l);
        BigDecimal[] budgets = g.budgets();
        int lo = 0, hi = budgets.length; // how many are under the price
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (budgets[mid].compareTo(l.price()) < 0) lo = mid + 1;
            else hi = mid;
        }
        return new Advice(g.customers().size(), budgets.length, lo, budgets.length == 0 ? null : budgets[budgets.length / 2]);
    }

    /**
     * Customers by what they asked for. A listing is held against the few different (purpose, type, district) asked for,
     * not against every customer, and listings of the same kind in the same district share the answer.
     */
    static final class Waiting {

        /** @param budgets the budgets they gave, smallest first; worked out once, when first needed */
        static final class Group {
            private final List<Candidate> customers;
            private BigDecimal[] budgets;

            Group(List<Candidate> customers) {
                this.customers = customers;
            }

            List<Candidate> customers() {
                return customers;
            }

            BigDecimal[] budgets() {
                if (budgets == null) {
                    budgets = customers.stream().map(Candidate::budgetMax).filter(b -> b != null && b.signum() > 0).sorted().toArray(BigDecimal[]::new);
                }
                return budgets;
            }
        }

        record Kind(Purpose purpose, String type, String district) {
        }

        /** purpose → type → district → customers, in the words' {@link #key} form. */
        private final Map<Purpose, Map<String, Map<String, List<Candidate>>>> asked = new EnumMap<>(Purpose.class);
        private final Map<Kind, Group> found = new HashMap<>();

        Waiting(List<Candidate> all) {
            for (Candidate c : all) {
                for (String type : PropertyTypes.suiting(c.type())) add(key(type), c);
            }
        }

        private void add(String type, Candidate c) {
            if (type.isEmpty()) return;
            Map<String, List<Candidate>> places = asked.computeIfAbsent(c.purpose(), k -> new HashMap<>()).computeIfAbsent(type, k -> new HashMap<>());
            for (String d : PLACES.split(c.districts())) {
                String place = key(d);
                if (!place.isEmpty()) places.computeIfAbsent(place, k -> new ArrayList<>()).add(c);
            }
        }

        boolean isEmpty() {
            return asked.isEmpty();
        }

        /** Customers who want a property of this purpose and type in this district, whatever their budget. */
        Group wanting(ListingStore.Listing l) {
            return wanting(l.purpose(), l.propertyType(), l.district());
        }

        Group wanting(Purpose purpose, String propertyType, String district) {
            if (purpose == null) return new Group(List.of());
            return found.computeIfAbsent(new Kind(purpose, key(propertyType), key(district)), k -> {
                if (k.type().isEmpty() || k.district().isEmpty()) return new Group(List.of());
                Map<UUID, Candidate> in = new LinkedHashMap<>(); // someone who named two places near it counts once
                asked.getOrDefault(k.purpose(), Map.of()).forEach((type, places) -> {
                    if (!same(type, k.type())) return;
                    places.forEach((place, customers) -> {
                        if (same(place, k.district())) for (Candidate c : customers) in.put(c.conversationId(), c);
                    });
                });
                return new Group(List.copyOf(in.values()));
            });
        }

        private static boolean same(String a, String b) {
            return a.contains(b) || b.contains(a);
        }
    }

    private static final Pattern PLACES = Pattern.compile("[،,;/]");
    private static final BigDecimal UNDER_BUDGET = new BigDecimal("0.7");

    /** Within the customer's budget or a little over, and not far under what they are after. */
    static boolean affords(Candidate c, ListingStore.Listing l) {
        return affords(c, l.price(), l.pricing());
    }

    static boolean affords(Candidate c, BigDecimal price, PriceType pricing) {
        if (price == null) return true;
        if (c.budgetMax() != null && c.budgetMax().signum() > 0 && price.compareTo(c.budgetMax().multiply(OVER_BUDGET)) > 0) return false;
        // A bid still goes up, so a low one rules nobody out.
        return c.budgetMin() == null || pricing == PriceType.BID || price.compareTo(c.budgetMin().multiply(UNDER_BUDGET)) >= 0;
    }

    /** Why the listing fits a customer who wants one like it, or null if their budget rules it out. */
    static List<String> why(Candidate c, ListingStore.Listing l) {
        if (!affords(c, l)) return null;
        List<String> why = new ArrayList<>(2);
        why.add("يريد " + c.type() + " " + c.purpose().looking + " في " + l.district());
        BigDecimal price = l.price();
        if (price == null || c.budgetMax() == null || c.budgetMax().signum() <= 0) why.add("لم يذكر ميزانيته");
        else if (price.compareTo(c.budgetMax()) <= 0) why.add("ضمن ميزانيته (" + Money.riyals(c.budgetMax()) + ")");
        else why.add("أعلى من ميزانيته بـ" + price.subtract(c.budgetMax()).multiply(BigDecimal.valueOf(100))
                    .divide(c.budgetMax(), 0, RoundingMode.CEILING) + "٪");
        return why;
    }

    private static final Pattern AL = Pattern.compile("^ال"), SPACE_AL = Pattern.compile("\\s+ال");

    /** For comparing places and types: spelling variants, «حي», and a leading «ال» do not matter. */
    static String key(String s) {
        return SPACE_AL.matcher(AL.matcher(Customers.norm(s)).replaceFirst("")).replaceAll(" ").trim();
    }
}
