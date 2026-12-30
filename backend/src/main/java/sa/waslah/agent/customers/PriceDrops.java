package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;

/** A listing customers saw is cheaper now: those it still fits are told, by the office with one tap or by Hidaa. */
@Service
public class PriceDrops {

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WaitingCustomers customers;
    private final ListingMatches fits;
    private final ListingAlerts told;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;

    public PriceDrops(JdbcClient jdbc, ListingStore listings, WaitingCustomers customers,
                      ListingMatches fits, ListingAlerts told, PlanLimits plans, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.customers = customers;
        this.fits = fits;
        this.told = told;
        this.plans = plans;
        this.alerts = alerts;
    }

    record Drop(UUID id, BigDecimal was) {
    }

    /**
     * Customers to tell that a listing is cheaper: they saw it (the agent showed it or it was sent to them) before the
     * price dropped and have not been told since, and no one from the office is handling their chat. By listing.
     */
    private Map<UUID, Set<UUID>> sawOldPrice(Collection<UUID> dropped) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        if (dropped.isEmpty()) return out;
        jdbc.sql("""
                        with d as (select id, price_dropped_at as at from listings where id = any(:ids::uuid[]) and price_dropped_at is not null),
                        saw as (
                            select d.id, d.at, v.conversation_id from d join listing_views v on v.listing_id = d.id
                            where v.first_shown_at < d.at and v.last_shown_at > d.at - interval '180 days'
                            union
                            select d.id, d.at, a.conversation_id from d join listing_alerts a on a.listing_id = d.id
                            where a.status = 'SENT' and a.created_at < d.at)
                        select s.id, s.conversation_id from saw s join conversations c on c.id = s.conversation_id
                        where (c.agent_paused_until is null or c.agent_paused_until <= now())
                          and not exists (select 1 from listing_alerts a where a.listing_id = s.id and a.conversation_id = s.conversation_id
                                          and a.kind = 'PRICE' and a.status = 'SENT' and a.created_at >= s.at)""")
                .param("ids", "{" + String.join(",", dropped.stream().map(UUID::toString).toList()) + "}")
                .query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class))).list();
        return out;
    }

    /** Of those who saw the old price, the ones it still fits, best first. */
    private List<ListingMatches.Match> waitingForPrice(ListingStore.Listing l, Set<UUID> saw, Matching.Waiting waiting) {
        return saw == null ? List.of() : fits.of(l, waiting).stream().filter(m -> saw.contains(m.conversationId())).toList();
    }

    /** For the listings page: listing id → its old price and how many customers who saw it do not know yet. */
    public Map<UUID, Map<String, Object>> counts() {
        Map<UUID, Map<String, Object>> out = new LinkedHashMap<>();
        List<Drop> drops = jdbc.sql("""
                        select id, previous_price from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and previous_price is not null
                          and price_dropped_at > now() - interval '30 days'""")
                .query((rs, n) -> new Drop(rs.getObject(1, UUID.class), rs.getBigDecimal(2))).list();
        if (drops.isEmpty()) return out;
        Map<UUID, Set<UUID>> saw = sawOldPrice(drops.stream().map(Drop::id).toList());
        Matching.Waiting waiting = saw.isEmpty() ? null : customers.all();
        Map<UUID, ListingStore.Listing> byId = new HashMap<>();
        if (waiting != null) for (ListingStore.Listing l : listings.all()) byId.put(l.id(), l);
        for (Drop d : drops) {
            Set<UUID> who = saw.getOrDefault(d.id(), Set.of());
            ListingStore.Listing l = byId.get(d.id());
            long n = who.isEmpty() || l == null ? 0
                    : waiting.wanting(l).customers().stream().filter(c -> who.contains(c.conversationId()) && Matching.affords(c, l)).count();
            out.put(d.id(), Map.of("was", d.was(), "waiting", (int) n));
        }
        return out;
    }

    /** Tells the customers who saw it. Returns how many messages went out, and why the others did not. */
    public Map<String, Object> send(UUID listing) {
        plans.require(PlanLimits.Feature.REACH_OUT);
        ListingStore.Listing l = listings.find(listing).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
        List<ListingAlerts.Result> results = send(l, waitingForPrice(l, sawOldPrice(List.of(listing)).get(listing), customers.all())
                .stream().limit(ListingAlerts.MAX_SEND).toList());
        Map<String, Object> out = new LinkedHashMap<>();
        long sent = results.stream().filter(ListingAlerts.Result::sent).count();
        out.put("sent", sent);
        out.put("failed", results.size() - sent);
        out.put("error", results.stream().map(ListingAlerts.Result::error).filter(e -> e != null).findFirst().orElse(null));
        return out;
    }

    private List<ListingAlerts.Result> send(ListingStore.Listing l, List<ListingMatches.Match> to) {
        UUID listing = l.id();
        BigDecimal was = jdbc.sql("select previous_price from listings where id = ? and previous_price is not null").param(listing)
                .query(BigDecimal.class).optional().orElseThrow(() -> ApiException.conflict("no_drop", "سعر العقار ما نزل"));
        List<ListingAlerts.Result> out = new ArrayList<>();
        for (ListingMatches.Match m : to) {
            out.add(told.tell(ListingAlerts.Kind.PRICE, listing, m.conversationId(), OutreachMessages.priceDrop(l, was, m.name())));
        }
        return out;
    }

    /** The hourly run, for listings whose price dropped since the office turned this on. Returns how many messages went out. */
    int sendDue() {
        Timestamp since = jdbc.sql("select auto_price_drop_since from offices").query(Timestamp.class).optional().orElse(null);
        if (since == null) return 0;
        // Half an hour, so a price typed wrong and corrected is not announced.
        List<ListingAlerts.Due> dropped = jdbc.sql("""
                        select id, title from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and previous_price is not null and price_alerted_at is null
                          and price_dropped_at >= ? and price_dropped_at > now() - interval '3 days' and price_dropped_at < now() - interval '30 minutes'
                        order by price_dropped_at limit 20""")
                .param(since).query((rs, n) -> new ListingAlerts.Due(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (dropped.isEmpty()) return 0;
        int total = 0, left = told.leftToday();
        Instant recent = Instant.now().minus(ListingMatches.RECENT_ALERT);
        Map<UUID, Set<UUID>> saw = sawOldPrice(dropped.stream().map(ListingAlerts.Due::id).toList());
        Matching.Waiting waiting = customers.all();
        Set<UUID> toldNow = new HashSet<>(); // one message a customer, also within this run
        for (ListingAlerts.Due l : dropped) {
            if (left <= 0) break;
            ListingStore.Listing full = listings.find(l.id()).orElse(null);
            if (full == null) continue;
            List<ListingMatches.Match> to = waitingForPrice(full, saw.get(l.id()), waiting).stream()
                    .filter(m -> !toldNow.contains(m.conversationId()) && (m.lastAlertAt() == null || m.lastAlertAt().isBefore(recent)))
                    .limit(Math.min(ListingAlerts.AUTO_PER_LISTING, left)).toList();
            int sent = to.isEmpty() ? 0 : ListingAlerts.delivered(send(full, to), toldNow);
            if (!to.isEmpty() && sent == 0) {
                if (told.ready(ListingAlerts.Kind.PRICE)) continue; // these customers could not be reached: the next listing has its own
                break; // the template is not approved yet: try again next hour
            }
            jdbc.sql("update listings set price_alerted_at = now() where id = ?").param(l.id()).update();
            if (sent > 0) {
                alerts.raise(TenantContext.require(), "PRICE_DROP_SENT", l.id(), "بلغ حداء " + Customers.customersAr(sent)
                        + " بنزول سعر «" + l.title() + "»", "price-drop-" + l.id() + "-" + Instant.now().getEpochSecond());
            }
            total += sent;
            left -= sent;
        }
        return total;
    }
}
