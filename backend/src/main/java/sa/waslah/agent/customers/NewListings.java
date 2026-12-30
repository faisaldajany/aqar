package sa.waslah.agent.customers;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;

/** A listing that fits what earlier customers asked for: the same purpose and type, one of their districts, within their budget
 * or up to 10% over. The office sees who fits and sends with one tap, or lets Hidaa do it. One message per customer per listing. */
@Service
public class NewListings {

    private static final Logger log = LoggerFactory.getLogger(CustomerOutreach.class);

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WaitingCustomers customers;
    private final ListingMatches fits;
    private final ListingAlerts told;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;

    public NewListings(JdbcClient jdbc, ListingStore listings, WaitingCustomers customers,
                       ListingMatches fits, ListingAlerts told, PlanLimits plans, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.customers = customers;
        this.fits = fits;
        this.told = told;
        this.plans = plans;
        this.alerts = alerts;
    }

    /** Customers this listing fits, best first. Runs as the office. */
    public List<ListingMatches.Match> matches(UUID listingId) {
        ListingStore.Listing l = listings.find(listingId)
                .orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود."));
        return fits.of(l, customers.all());
    }

    /** For the listings page: how many customers each active listing fits and have not been told yet. */
    public Map<UUID, Integer> counts() {
        Map<UUID, Integer> out = new LinkedHashMap<>();
        Matching.Waiting waiting = customers.all();
        if (waiting.isEmpty()) return out;
        Map<UUID, Set<UUID>> heardOf = new HashMap<>();
        jdbc.sql("select listing_id, conversation_id from listing_alerts where status = 'SENT'").query((rs, n) ->
                heardOf.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class))).list();
        for (ListingStore.Listing l : listings.all()) {
            if (!l.active()) continue;
            Set<UUID> heard = heardOf.getOrDefault(l.id(), Set.of());
            int n = 0;
            for (Matching.Candidate c : waiting.wanting(l).customers()) {
                if (Matching.affords(c, l) && !heard.contains(c.conversationId())) n++;
            }
            if (n > 0) out.put(l.id(), n);
        }
        return out;
    }

    /** Sends the listing to these customers (only ones it fits, not told yet, not opted out). */
    public List<ListingAlerts.Result> send(UUID listingId, List<UUID> conversationIds) {
        plans.require(PlanLimits.Feature.REACH_OUT);
        if (conversationIds == null || conversationIds.isEmpty()) throw ApiException.badRequest("none", "اختر العملاء أولاً.");
        if (conversationIds.size() > ListingAlerts.MAX_SEND) throw ApiException.badRequest("too_many", "حتى " + ListingAlerts.MAX_SEND + " عميل في المرة.");
        ListingStore.Listing l = listings.find(listingId)
                .orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود."));
        if (!l.active()) throw ApiException.conflict("not_active", "العقار غير معروض الآن.");
        return send(l, fits.of(l, customers.all()), conversationIds);
    }

    private List<ListingAlerts.Result> send(ListingStore.Listing l, List<ListingMatches.Match> matches, List<UUID> conversationIds) {
        Map<UUID, ListingMatches.Match> fit = new HashMap<>();
        for (ListingMatches.Match m : matches) fit.put(m.conversationId(), m);
        List<ListingAlerts.Result> out = new ArrayList<>();
        for (UUID id : conversationIds) {
            ListingMatches.Match m = fit.get(id);
            if (m == null) {
                out.add(new ListingAlerts.Result(id, false, null, "لم يعد العقار يطابق طلبه، أو طلب إيقاف الرسائل."));
                continue;
            }
            if (!m.mayWrite()) {
                out.add(new ListingAlerts.Result(id, false, null, "ما أكدت موافقته على رسائلك"));
                continue;
            }
            if (m.alreadySent()) {
                out.add(new ListingAlerts.Result(id, false, null, "أُرسل له هذا العقار من قبل."));
                continue;
            }
            out.add(told.tell(ListingAlerts.Kind.NEW, l.id(), id, OutreachMessages.newListing(l, m.name())));
        }
        return out;
    }

    /**
     * Tells customers about listings added since the office turned this on, half an hour after they were added so that
     * photos and corrections are in. A customer hears about at most one listing every 3 days, and not while a person
     * from the office is handling the chat. Runs as the office. Returns how many messages went out.
     */
    int sendDue() {
        Timestamp since = jdbc.sql("select auto_new_listing_since from offices").query(Timestamp.class).optional().orElse(null);
        if (since == null) return 0;
        List<ListingAlerts.Due> fresh = jdbc.sql("""
                        select id, title from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and auto_alerted_at is null
                          and created_at >= ? and created_at > now() - interval '3 days' and created_at < now() - interval '30 minutes'
                        order by created_at limit 20""")
                .param(since).query((rs, n) -> new ListingAlerts.Due(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (fresh.isEmpty()) return 0;
        int left = told.leftToday();
        int total = 0;
        Set<UUID> withPerson = customers.withPerson();
        Matching.Waiting waiting = customers.all();
        Set<UUID> toldNow = new HashSet<>(); // one listing a customer, also within this run
        for (ListingAlerts.Due l : fresh) {
            if (left <= 0) break;
            ListingStore.Listing full = listings.find(l.id()).orElse(null);
            if (full == null) continue;
            List<ListingMatches.Match> fit = fits.of(full, waiting);
            List<UUID> to = fit.stream().filter(ListingMatches.Match::suggested).map(ListingMatches.Match::conversationId)
                    .filter(id -> !withPerson.contains(id) && !toldNow.contains(id)).limit(Math.min(ListingAlerts.AUTO_PER_LISTING, left)).toList();
            int sent = to.isEmpty() ? 0 : ListingAlerts.delivered(send(full, fit, to), toldNow);
            if (!to.isEmpty() && sent == 0) {
                if (told.ready(ListingAlerts.Kind.NEW)) continue; // these customers could not be reached: the next listing has its own
                // Usually the template is not approved yet: the same for every listing, so try again next hour.
                log.info("New-listing messages for office {} paused", TenantContext.require());
                break;
            }
            jdbc.sql("update listings set auto_alerted_at = now() where id = ?").param(l.id()).update();
            if (sent > 0) {
                alerts.raise(TenantContext.require(), "NEW_LISTING_SENT", l.id(),
                        "أرسل حداء «" + l.title() + "» إلى " + Customers.customersAr(sent), "auto-listing-" + l.id());
            }
            total += sent;
            left -= sent;
        }
        return total;
    }
}
