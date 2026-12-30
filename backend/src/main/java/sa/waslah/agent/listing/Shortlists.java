package sa.waslah.agent.listing;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.RateLimiter;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;

/**
 * قائمة العائلة: the few properties a customer is choosing between, on one page they send to whoever decides with them. Each
 * person says what they like, and the customer and the office see it. The page never says who the customer is.
 */
@Service
public class Shortlists {

    static final int MOST = 5, VOTERS = 12;
    private static final int CODE = 12;

    /** @param voterId made by the visitor's browser: one person, one word on each */
    record Vote(UUID listingId, String voterId, String name, boolean liked) {
    }

    private record Shortlist(String code, UUID office, UUID conversation) {
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final ListingLinks links;
    private final PublicPages pages;
    private final RateLimiter limits;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;

    Shortlists(JdbcClient jdbc, ListingStore listings, ListingLinks links, PublicPages pages, RateLimiter limits, PlanLimits plans, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.links = links;
        this.pages = pages;
        this.limits = limits;
        this.plans = plans;
        this.alerts = alerts;
    }

    public boolean used() {
        return plans.has(PlanLimits.Feature.SHORTLISTS);
    }

    /** Adds these to the customer's list, made the first time. Empty when none of them is on the market. Runs as the office. */
    public Optional<String> share(UUID conversation, List<UUID> ids) {
        List<UUID> shown = ids.stream().distinct().filter(id -> listings.find(id).filter(ListingStore.Listing::available).isPresent()).limit(MOST).toList();
        if (shown.isEmpty()) return Optional.empty();
        UUID office = TenantContext.require();
        String code = current(conversation).orElseGet(() -> {
            String made = PublicPages.code(CODE);
            jdbc.sql("insert into shortlists (code, office_id, conversation_id) values (?, ?, ?)").params(made, office, conversation).update();
            return made;
        });
        for (UUID id : shown) {
            jdbc.sql("insert into shortlist_items (code, office_id, listing_id) values (?, ?, ?) on conflict do nothing").params(code, office, id).update();
        }
        // The newest stay: a list of ten decides nothing.
        jdbc.sql("""
                        delete from shortlist_items where code = ? and listing_id not in (
                            select listing_id from shortlist_items where code = ? order by added_at desc, listing_id limit ?)""").params(code, code, MOST).update();
        return Optional.of(pages.address("/l/" + code));
    }

    private Optional<String> current(UUID conversation) {
        return jdbc.sql("select code from shortlists where conversation_id = ? and office_id = ? and created_at > now() - interval '30 days' order by created_at desc limit 1")
                .params(conversation, TenantContext.require()).query(String.class).optional();
    }

    /** What the family said so far, for the office and for the agent. Runs as the office. */
    public Map<String, Object> of(UUID conversation) {
        Map<String, Object> out = new LinkedHashMap<>();
        String code = current(conversation).orElse(null);
        out.put("url", code == null ? null : pages.address("/l/" + code));
        out.put("items", code == null ? List.of() : votes(code));
        return out;
    }

    private List<Map<String, Object>> votes(String code) {
        return jdbc.sql("""
                        select i.listing_id, l.title || ' في ' || l.district,
                               coalesce(string_agg(v.voter, '، ' order by v.created_at) filter (where v.liked), ''),
                               coalesce(string_agg(v.voter, '، ' order by v.created_at) filter (where not v.liked), '')
                        from shortlist_items i join listings l on l.id = i.listing_id
                        left join shortlist_votes v on v.code = i.code and v.listing_id = i.listing_id
                        where i.code = ? group by i.listing_id, l.title, l.district, i.added_at
                        order by count(*) filter (where v.liked) desc, i.added_at""").param(code)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("listingId", rs.getObject(1, UUID.class));
                    m.put("listing", rs.getString(2));
                    m.put("liked", rs.getString(3));
                    m.put("disliked", rs.getString(4));
                    return m;
                }).list();
    }

    // ---- The page ----

    Map<String, Object> page(String code) {
        Shortlist k = find(code);
        return TenantContext.call(k.office(), () -> {
            PublicPages.Office office = pages.office();
            if (!office.open()) throw gone();
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map<String, Object> v : votes(k.code())) {
                links.card((UUID) v.get("listingId")).ifPresent(card -> {
                    card.put("liked", v.get("liked"));
                    card.put("disliked", v.get("disliked"));
                    items.add(card);
                });
            }
            if (items.isEmpty()) throw gone();
            return Map.of("office", office.name(), "falLicense", office.falLicense(), "items", items);
        });
    }

    Map<String, Object> vote(String code, Vote v, String visitor) {
        Shortlist k = find(code);
        if (v.listingId() == null || v.voterId() == null || !v.voterId().matches("[A-Za-z0-9-]{8,40}")) throw ApiException.badRequest("bad_vote", "ما وصل رأيك، حدث الصفحة وجرب");
        String name = Words.orNull(v.name() == null ? null : Words.oneLine(v.name()));
        if (name == null || name.length() > 30) throw ApiException.badRequest("bad_name", "اكتب اسمك، حتى 30 حرفا");
        if (!limits.tryAcquire("shortlist:" + k.code() + ":" + visitor, 60, Duration.ofHours(1))) throw ApiException.badRequest("too_many", "كثرت المحاولات، جرب بعد شوي");
        TenantContext.run(k.office(), () -> {
            boolean known = jdbc.sql("select exists(select 1 from shortlist_votes where code = ? and voter_id = ?)").params(k.code(), v.voterId()).query(Boolean.class).single();
            int voters = jdbc.sql("select count(distinct voter_id) from shortlist_votes where code = ?").param(k.code()).query(Integer.class).single();
            if (!known && voters >= VOTERS) throw ApiException.conflict("full", "وصل عدد المشاركين حده");
            int done = jdbc.sql("""
                            insert into shortlist_votes (code, office_id, listing_id, voter_id, voter, liked)
                            select code, office_id, listing_id, ?, ?, ? from shortlist_items where code = ? and listing_id = ?
                            on conflict (code, listing_id, voter_id) do update set liked = excluded.liked, voter = excluded.voter""")
                    .params(v.voterId(), name, v.liked(), k.code(), v.listingId()).update();
            if (done == 0) throw gone();
            if (!known) alerts.raise(k.office(), "FAMILY_VOTE", k.conversation(), name + " فتح قائمة عميلك وقال رأيه", "family-" + k.code() + "-" + v.voterId());
        });
        return page(code);
    }

    private Shortlist find(String code) {
        if (code == null || !code.matches("[a-z0-9]{" + CODE + "}")) throw gone();
        return jdbc.sql("select code, office_id, conversation_id from shortlists where code = ?").param(code)
                .query((rs, n) -> new Shortlist(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class))).optional().orElseThrow(Shortlists::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("list_gone", "هذه القائمة لم تعد متاحة");
    }
}
