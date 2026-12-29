package sa.waslah.agent.conversation;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.MessagingWindowPolicy;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * Messages to past customers, never to anyone who answered «إيقاف»:
 * <ul>
 *   <li>A new listing that fits what a customer asked for (same purpose and type, one of their districts, within
 *       their budget or up to 10% over). The office sees who fits and sends with one tap; one message per customer
 *       per listing. Inside WhatsApp's 24-hour window it is a normal message, outside it the approved template.</li>
 *   <li>When the office turns it on: one check-in with a serious customer who stopped replying for N days (approved
 *       template, between 10:00 and 20:00 Riyadh), once per quiet spell, not while a person handles the chat or a
 *       viewing is coming.</li>
 * </ul>
 */
@Service
public class CustomerOutreach {

    private static final Logger log = LoggerFactory.getLogger(CustomerOutreach.class);
    /** A customer who got a listing message less than this ago is not ticked by default. */
    static final Duration RECENT_ALERT = Duration.ofDays(3);
    static final int MAX_SEND = 100;
    static final int CHECKINS_PER_RUN = 30;

    /** «إيقاف» and the usual ways of saying stop. The whole message, so "ما أبي أوقف البحث" does not count. */
    private static final Pattern STOP = Pattern.compile(
            "^(ايقاف|إيقاف|وقف|اوقف|أوقف|توقف|الغاء|إلغاء|الغاء الاشتراك|إلغاء الاشتراك|لا ترسل|لا ترسلوا|stop|unsubscribe)[.!\\s]*$",
            Pattern.CASE_INSENSITIVE);

    public record Match(UUID conversationId, String name, String phone, String need, BigDecimal budgetMax,
                        String temperature, List<String> why, boolean alreadySent, Instant lastAlertAt,
                        boolean windowOpen, boolean suggested) {
    }

    public record Result(UUID conversationId, boolean sent, String via, String error) {
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WhatsAppSender sender;
    private final WaTemplates templates;
    private final MessagingWindowPolicy window;
    private final sa.waslah.agent.billing.PlanLimits plans;
    private final sa.waslah.agent.billing.Subscription subscription;
    private final sa.waslah.agent.office.OfficeAlerts alerts;

    public CustomerOutreach(Offices offices, JdbcClient jdbc, ListingStore listings, WhatsAppSender sender, WaTemplates templates,
                            MessagingWindowPolicy window,
                            sa.waslah.agent.billing.Subscription subscription, sa.waslah.agent.office.OfficeAlerts alerts,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.offices = offices;
        this.plans = plans;
        this.subscription = subscription;
        this.alerts = alerts;
        this.jdbc = jdbc;
        this.listings = listings;
        this.sender = sender;
        this.templates = templates;
        this.window = window;
    }

    public static boolean isStop(String text) {
        return text != null && STOP.matcher(text.trim()).matches();
    }

    // ---- New listing → customers waiting for one ----

    /** Customers this listing fits, best first. Runs as the office. */
    public List<Match> matches(UUID listingId) {
        ListingStore.Listing l = listings.find(listingId)
                .orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود."));
        return matches(l, new Matching.Waiting(candidates()));
    }

    private List<Match> matches(ListingStore.Listing l, Matching.Waiting waiting) {
        List<Matching.Candidate> asked = waiting.wanting(l).customers();
        if (asked.isEmpty()) return List.of();
        Set<UUID> sent = Set.copyOf(jdbc.sql("select conversation_id from listing_alerts where listing_id = ? and status = 'SENT'")
                .param(l.id()).query(UUID.class).list());
        Instant now = Instant.now();
        // Only a dozen ranks exist, so putting each customer with their rank takes the place of a sort.
        Map<Integer, List<Match>> byRank = new TreeMap<>();
        for (Matching.Candidate c : asked) {
            List<String> why = Matching.why(c, l);
            if (why == null) continue;
            boolean already = sent.contains(c.conversationId());
            boolean recent = c.lastAlertAt() != null && c.lastAlertAt().isAfter(now.minus(RECENT_ALERT));
            Match m = new Match(c.conversationId(), c.name(), CustomersController.phone(c.waId()), need(c), c.budgetMax(),
                    WorkspaceController.temperature(c.purpose(), c.budgetMax(), c.payment(), c.timeline()), why, already,
                    c.lastAlertAt(), window.isOpen(c.lastInboundAt(), now), !already && !recent);
            byRank.computeIfAbsent(rank(m), k -> new ArrayList<>()).add(m);
        }
        return byRank.values().stream().flatMap(List::stream).toList();
    }

    private static int rank(Match m) {
        return (m.alreadySent() ? 100 : 0) + (m.suggested() ? 0 : 10) + switch (m.temperature()) {
            case "HOT" -> 0; case "WARM" -> 1; default -> 2;
        };
    }

    /** For the listings page: how many customers each active listing fits and have not been told yet. */
    public Map<UUID, Integer> counts() {
        Map<UUID, Integer> out = new LinkedHashMap<>();
        List<Matching.Candidate> all = candidates();
        if (all.isEmpty()) return out;
        Matching.Waiting waiting = new Matching.Waiting(all);
        Map<UUID, Set<UUID>> told = new HashMap<>();
        jdbc.sql("select listing_id, conversation_id from listing_alerts where status = 'SENT'").query((rs, n) ->
                told.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class))).list();
        for (ListingStore.Listing l : listings.all()) {
            if (!l.active()) continue;
            Set<UUID> heard = told.getOrDefault(l.id(), Set.of());
            int n = 0;
            for (Matching.Candidate c : waiting.wanting(l).customers()) {
                if (Matching.affords(c, l) && !heard.contains(c.conversationId())) n++;
            }
            if (n > 0) out.put(l.id(), n);
        }
        return out;
    }

    /** Sends the listing to these customers (only ones it fits, not told yet, not opted out). */
    public List<Result> send(UUID listingId, List<UUID> conversationIds) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT);
        if (conversationIds == null || conversationIds.isEmpty()) throw ApiException.badRequest("none", "اختر العملاء أولاً.");
        if (conversationIds.size() > MAX_SEND) throw ApiException.badRequest("too_many", "حتى " + MAX_SEND + " عميل في المرة.");
        ListingStore.Listing l = listings.find(listingId)
                .orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود."));
        if (!l.active()) throw ApiException.conflict("not_active", "العقار غير معروض الآن.");
        return send(l, matches(l, new Matching.Waiting(candidates())), conversationIds);
    }

    private List<Result> send(ListingStore.Listing l, List<Match> matches, List<UUID> conversationIds) {
        Map<UUID, Match> fit = new HashMap<>();
        for (Match m : matches) fit.put(m.conversationId(), m);
        List<Result> out = new ArrayList<>();
        for (UUID id : conversationIds) {
            Match m = fit.get(id);
            if (m == null) {
                out.add(new Result(id, false, null, "لم يعد العقار يطابق طلبه، أو طلب إيقاف الرسائل."));
                continue;
            }
            if (m.alreadySent()) {
                out.add(new Result(id, false, null, "أُرسل له هذا العقار من قبل."));
                continue;
            }
            Result r = result(id, sender.toCustomer(id, newListing(l, firstName(m.name()))));
            jdbc.sql("""
                            insert into listing_alerts (office_id, listing_id, conversation_id, status, via, error)
                            values (?, ?, ?, ?, ?, ?)
                            on conflict (listing_id, conversation_id, kind) do update set status = excluded.status, via = excluded.via,
                                error = excluded.error, created_at = now()""")
                    .params(TenantContext.require(), l.id(), id, r.sent() ? "SENT" : "FAILED", r.via(), r.error()).update();
            out.add(r);
        }
        return out;
    }

    private static WhatsAppSender.Message newListing(ListingStore.Listing l, String name) {
        PriceType type = l.pricing();
        String money = Money.riyals(l.price()), what = "، وصلنا عقار قد يناسب طلبك: " + l.title() + " في " + l.district();
        StringBuilder text = new StringBuilder("أهلاً").append(name == null ? "" : " " + name).append(what).append(" ").append(type.phrase(money));
        if (l.areaSqm() != null) text.append("، المساحة ").append(l.areaSqm().stripTrailingZeros().toPlainString()).append(" م²");
        if (l.rooms() != null) text.append("، ").append(l.rooms()).append(" غرف");
        text.append(". تحب أرسل لك الصور والموقع، أو أحجز لك موعد معاينة؟");
        String price = type.amount(money), to = orDear(name); // the template Meta approved says «بسعر» itself
        return new WhatsAppSender.Message(text.toString(), WaTemplates.Kind.NEW_LISTING, List.of(to, l.title(), l.district(), price),
                "أهلاً " + to + what + " بسعر " + price + ".");
    }

    private static WhatsAppSender.Message priceDrop(ListingStore.Listing l, BigDecimal was, String name) {
        String to = orDear(name), before = Money.riyals(was), now = Money.riyals(l.price());
        String text = "أهلاً " + to + "، نزل سعر " + l.title() + " في " + l.district() + " من " + before + " إلى " + now;
        return new WhatsAppSender.Message(text + ". تحب أحجز لك معاينة؟", WaTemplates.Kind.PRICE_DROP, List.of(to, l.title(), l.district(), before, now), text);
    }

    private static WhatsAppSender.Message checkIn(String need, String name) {
        String to = orDear(name);
        return new WhatsAppSender.Message(null, WaTemplates.Kind.CHECKIN, List.of(to, need), "أهلاً " + to + "، ما زلت تبحث عن " + need + "؟ (متابعة تلقائية)");
    }

    private static String firstName(String name) {
        return name == null ? null : name.split("\\s+")[0];
    }

    private static String orDear(String firstName) {
        return firstName == null ? "عميلنا العزيز" : firstName;
    }

    private static Result result(UUID conversation, WhatsAppSender.Sent s) {
        return new Result(conversation, s.ok(), s.via(), s.error());
    }

    // ---- Quiet customers ----

    public Map<String, Object> followUpSettings() {
        Integer days = jdbc.sql("select quiet_followup_days from offices").query(Integer.class).optional().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("sentLast30Days", jdbc.sql("""
                        select count(*) from conversations where checked_in_at > now() - interval '30 days'""")
                .query(Integer.class).single());
        out.put("templateStatus", templateStatus(WaTemplates.Kind.CHECKIN));
        out.put("autoListings", jdbc.sql("select auto_new_listing_since is not null from offices").query(Boolean.class).single());
        out.put("listingsSentLast30Days", jdbc.sql("""
                        select count(*) from listing_alerts where status = 'SENT' and created_at > now() - interval '30 days'""")
                .query(Integer.class).single());
        out.put("listingTemplateStatus", templateStatus(WaTemplates.Kind.NEW_LISTING));
        out.put("autoPriceDrops", jdbc.sql("select auto_price_drop_since is not null from offices").query(Boolean.class).single());
        out.put("priceTemplateStatus", templateStatus(WaTemplates.Kind.PRICE_DROP));
        return out;
    }

    public Map<String, Object> setFollowUpDays(Integer days) {
        if (days != null) plans.require(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT);
        if (days != null && (days < 2 || days > 30)) throw ApiException.badRequest("bad_days", "من 2 إلى 30 يوماً.");
        jdbc.sql("update offices set quiet_followup_days = ?").param(days).update();
        return followUpSettings();
    }

    private String templateStatus(WaTemplates.Kind kind) {
        return templates.statuses().stream().filter(r -> kind.name().equals(r.get("kind")))
                .map(r -> (String) r.get("status")).findFirst().orElse(null);
    }

    /** Hourly (Cloud Scheduler: the daily-report job). Check-ins only in the daytime, Riyadh. */
    @Scheduled(cron = "0 10 * * * *", zone = Riyadh.ID)
    public void hourly() {
        int hour = Riyadh.now().getHour();
        if (hour < 10 || hour >= 20) return;
        everyOffice();
    }

    void everyOffice() {
        offices.each("Customer messages", office -> {
            if (!subscription.state().serving(Instant.now()) || !plans.has(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT)) return;
            newListings();
            priceDrops();
            checkIns();
        });
    }

    // ---- Price drops ----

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
    private List<Match> waitingForPrice(ListingStore.Listing l, Set<UUID> saw, Matching.Waiting waiting) {
        return saw == null ? List.of() : matches(l, waiting).stream().filter(m -> saw.contains(m.conversationId())).toList();
    }

    private Set<UUID> withPerson() {
        return Set.copyOf(jdbc.sql("select id from conversations where agent_paused_until > now()").query(UUID.class).list());
    }

    /** For the listings page: listing id → its old price and how many customers who saw it do not know yet. */
    public Map<UUID, Map<String, Object>> priceDropCounts() {
        Map<UUID, Map<String, Object>> out = new LinkedHashMap<>();
        List<Drop> drops = jdbc.sql("""
                        select id, previous_price from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and previous_price is not null
                          and price_dropped_at > now() - interval '30 days'""")
                .query((rs, n) -> new Drop(rs.getObject(1, UUID.class), rs.getBigDecimal(2))).list();
        if (drops.isEmpty()) return out;
        Map<UUID, Set<UUID>> saw = sawOldPrice(drops.stream().map(Drop::id).toList());
        Matching.Waiting waiting = saw.isEmpty() ? null : new Matching.Waiting(candidates());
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
    public Map<String, Object> sendPriceDrop(UUID listing) {
        plans.require(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT);
        ListingStore.Listing l = listings.find(listing).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
        List<Result> results = sendPriceDrop(l, waitingForPrice(l, sawOldPrice(List.of(listing)).get(listing), new Matching.Waiting(candidates()))
                .stream().limit(MAX_SEND).toList());
        Map<String, Object> out = new LinkedHashMap<>();
        long sent = results.stream().filter(Result::sent).count();
        out.put("sent", sent);
        out.put("failed", results.size() - sent);
        out.put("error", results.stream().map(Result::error).filter(e -> e != null).findFirst().orElse(null));
        return out;
    }

    private List<Result> sendPriceDrop(ListingStore.Listing l, List<Match> to) {
        UUID listing = l.id();
        BigDecimal was = jdbc.sql("select previous_price from listings where id = ? and previous_price is not null").param(listing)
                .query(BigDecimal.class).optional().orElseThrow(() -> ApiException.conflict("no_drop", "سعر العقار ما نزل"));
        List<Result> out = new ArrayList<>();
        for (Match m : to) {
            Result r = result(m.conversationId(), sender.toCustomer(m.conversationId(), priceDrop(l, was, firstName(m.name()))));
            jdbc.sql("""
                            insert into listing_alerts (office_id, listing_id, conversation_id, kind, status, via, error)
                            values (?, ?, ?, 'PRICE', ?, ?, ?)
                            on conflict (listing_id, conversation_id, kind) do update set status = excluded.status, via = excluded.via,
                                error = excluded.error, created_at = now()""")
                    .params(TenantContext.require(), listing, m.conversationId(), r.sent() ? "SENT" : "FAILED", r.via(), r.error()).update();
            out.add(r);
        }
        return out;
    }

    /** The hourly run, for listings whose price dropped since the office turned this on. Returns how many messages went out. */
    int priceDrops() {
        Timestamp since = jdbc.sql("select auto_price_drop_since from offices").query(Timestamp.class).optional().orElse(null);
        if (since == null) return 0;
        // Half an hour, so a price typed wrong and corrected is not announced.
        List<Fresh> dropped = jdbc.sql("""
                        select id, title from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and previous_price is not null and price_alerted_at is null
                          and price_dropped_at >= ? and price_dropped_at > now() - interval '3 days' and price_dropped_at < now() - interval '30 minutes'
                        order by price_dropped_at limit 20""")
                .param(since).query((rs, n) -> new Fresh(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (dropped.isEmpty()) return 0;
        int total = 0, left = leftToday();
        Instant recent = Instant.now().minus(RECENT_ALERT);
        Map<UUID, Set<UUID>> saw = sawOldPrice(dropped.stream().map(Fresh::id).toList());
        Matching.Waiting waiting = new Matching.Waiting(candidates());
        Set<UUID> toldNow = new HashSet<>(); // one message a customer, also within this run
        for (Fresh l : dropped) {
            if (left <= 0) break;
            ListingStore.Listing full = listings.find(l.id()).orElse(null);
            if (full == null) continue;
            List<Match> to = waitingForPrice(full, saw.get(l.id()), waiting).stream()
                    .filter(m -> !toldNow.contains(m.conversationId()) && (m.lastAlertAt() == null || m.lastAlertAt().isBefore(recent)))
                    .limit(Math.min(AUTO_PER_LISTING, left)).toList();
            int sent = to.isEmpty() ? 0 : delivered(sendPriceDrop(full, to), toldNow);
            if (!to.isEmpty() && sent == 0) break; // usually the template is not approved yet: try again next hour
            jdbc.sql("update listings set price_alerted_at = now() where id = ?").param(l.id()).update();
            if (sent > 0) {
                alerts.raise(TenantContext.require(), "PRICE_DROP_SENT", l.id(), "بلغ حداء " + CustomersController.customersAr(sent)
                        + " بنزول سعر «" + l.title() + "»", "price-drop-" + l.id() + "-" + Instant.now().getEpochSecond());
            }
            total += sent;
            left -= sent;
        }
        return total;
    }

    public Map<String, Object> setAutoPriceDrops(boolean on) {
        if (on) plans.require(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT);
        jdbc.sql("update offices set auto_price_drop_since = case when ? then coalesce(auto_price_drop_since, now()) end").param(on).update();
        return followUpSettings();
    }

    private static int delivered(List<Result> results, Set<UUID> told) {
        int n = 0;
        for (Result x : results) {
            if (!x.sent()) continue;
            told.add(x.conversationId());
            n++;
        }
        return n;
    }

    private int leftToday() {
        return AUTO_PER_DAY - jdbc.sql("select count(*) from listing_alerts where status = 'SENT' and created_at > now() - interval '1 day'")
                .query(Integer.class).single();
    }

    // ---- New listings, by themselves ----

    static final int AUTO_PER_LISTING = 30, AUTO_PER_DAY = 100;

    record Fresh(UUID id, String title) {
    }

    /**
     * Tells customers about listings added since the office turned this on, half an hour after they were added so that
     * photos and corrections are in. A customer hears about at most one listing every 3 days, and not while a person
     * from the office is handling the chat. Runs as the office. Returns how many messages went out.
     */
    int newListings() {
        Timestamp since = jdbc.sql("select auto_new_listing_since from offices").query(Timestamp.class).optional().orElse(null);
        if (since == null) return 0;
        List<Fresh> fresh = jdbc.sql("""
                        select id, title from listings
                        where status = 'ACTIVE' and license_expiry >= current_date and auto_alerted_at is null
                          and created_at >= ? and created_at > now() - interval '3 days' and created_at < now() - interval '30 minutes'
                        order by created_at limit 20""")
                .param(since).query((rs, n) -> new Fresh(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (fresh.isEmpty()) return 0;
        int left = leftToday();
        int total = 0;
        Set<UUID> withPerson = withPerson();
        Matching.Waiting waiting = new Matching.Waiting(candidates());
        Set<UUID> toldNow = new HashSet<>(); // one listing a customer, also within this run
        for (Fresh l : fresh) {
            if (left <= 0) break;
            ListingStore.Listing full = listings.find(l.id()).orElse(null);
            if (full == null) continue;
            List<Match> fit = matches(full, waiting);
            List<UUID> to = fit.stream().filter(Match::suggested).map(Match::conversationId)
                    .filter(id -> !withPerson.contains(id) && !toldNow.contains(id)).limit(Math.min(AUTO_PER_LISTING, left)).toList();
            int sent = to.isEmpty() ? 0 : delivered(send(full, fit, to), toldNow);
            if (!to.isEmpty() && sent == 0) {
                // Usually the template is not approved yet: the same for every listing, so try again next hour.
                log.info("New-listing messages for office {} paused", TenantContext.require());
                break;
            }
            jdbc.sql("update listings set auto_alerted_at = now() where id = ?").param(l.id()).update();
            if (sent > 0) {
                alerts.raise(TenantContext.require(), "NEW_LISTING_SENT", l.id(),
                        "أرسل حداء «" + l.title() + "» إلى " + CustomersController.customersAr(sent), "auto-listing-" + l.id());
            }
            total += sent;
            left -= sent;
        }
        return total;
    }

    /** Turning it on covers listings added from now, not the ones already there. */
    public Map<String, Object> setAutoListings(boolean on) {
        if (on) plans.require(sa.waslah.agent.billing.PlanLimits.Feature.REACH_OUT);
        jdbc.sql("update offices set auto_new_listing_since = case when ? then coalesce(auto_new_listing_since, now()) end").param(on).update();
        return followUpSettings();
    }

    /** Runs as the office. Returns how many were sent. */
    int checkIns() {
        Integer days = jdbc.sql("select quiet_followup_days from offices").query(Integer.class).optional().orElse(null);
        if (days == null) return 0;
        List<Matching.Candidate> quiet = jdbc.sql(CANDIDATES + """
                          and l.stage in ('NEW', 'CONTACTED', 'VIEWING')
                          and c.last_inbound_at < now() - make_interval(days => :d)
                          and c.last_inbound_at > now() - make_interval(days => :d + 14)
                          and (c.checked_in_at is null or c.checked_in_at < c.last_inbound_at)
                          and (c.agent_paused_until is null or c.agent_paused_until < now())
                          and not exists (select 1 from bookings b where b.conversation_id = c.id
                                          and b.status in ('PENDING_APPROVAL', 'CONFIRMED') and b.starts_at > now())
                        order by c.last_inbound_at desc limit :max""")
                .param("sandbox", ConversationStore.SANDBOX).param("d", days).param("max", CHECKINS_PER_RUN * 3)
                .query(CustomerOutreach::candidate).list();
        int sent = 0;
        for (Matching.Candidate c : quiet) {
            if (sent >= CHECKINS_PER_RUN) break;
            String t = WorkspaceController.temperature(c.purpose(), c.budgetMax(), c.payment(), c.timeline());
            if ("COLD".equals(t)) continue;
            WhatsAppSender.Sent r = sender.template(c.conversationId(), checkIn(need(c), firstName(c.name())));
            if (!r.ok()) {
                // Usually the template is not approved yet: the same for everyone, so stop until the next run.
                log.info("Check-ins for office {} paused: {}", TenantContext.require(), r.error());
                break;
            }
            jdbc.sql("update conversations set checked_in_at = now() where id = ?").param(c.conversationId()).update();
            sent++;
        }
        return sent;
    }

    // ---- Matching ----

    private static final String CANDIDATES = """
            select c.id, coalesce(nullif(trim(l.customer_name), ''), nullif(trim(k.profile_name), '')), k.wa_id,
                   l.purpose, l.property_type, l.districts, l.budget_min, l.budget_max, l.payment, l.timeline,
                   c.last_inbound_at, c.wa_account_id,
                   (select max(a.created_at) from listing_alerts a where a.conversation_id = c.id and a.status = 'SENT')
            from leads l
            join conversations c on c.id = l.conversation_id
            join contacts k on k.id = c.contact_id
            where k.wa_id <> :sandbox and k.erased_at is null and k.marketing_opt_out_at is null
              and l.purpose is not null and l.property_type is not null and l.districts is not null
            """;

    private List<Matching.Candidate> candidates() {
        return jdbc.sql(CANDIDATES + """
                          and l.stage not in ('WON', 'LOST')
                          and coalesce(c.last_message_at, c.created_at) > now() - interval '180 days'
                        limit 5000""")
                .param("sandbox", ConversationStore.SANDBOX).query(CustomerOutreach::candidate).list();
    }

    private static Matching.Candidate candidate(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp in = rs.getTimestamp(11), alert = rs.getTimestamp(13);
        return new Matching.Candidate(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9), rs.getString(10),
                in == null ? null : in.toInstant(), rs.getObject(12, UUID.class), alert == null ? null : alert.toInstant());
    }

    /** Fewer budgets than this say nothing about a price. */
    static final int ENOUGH = 5;

    /** For every active listing at least {@link #ENOUGH} customers gave a budget for. Without the plan, only how many asked. */
    public Map<UUID, Map<String, Object>> priceAdvice() {
        boolean full = plans.has(sa.waslah.agent.billing.PlanLimits.Feature.PRICE_ADVICE);
        Matching.Waiting waiting = new Matching.Waiting(candidates());
        Map<UUID, Map<String, Object>> out = new LinkedHashMap<>();
        for (ListingStore.Listing l : listings.all()) {
            // A bid (سوم) is not what the owner asks, so budgets say nothing about it.
            if (!l.active() || l.price() == null || l.pricing() == PriceType.BID) continue;
            Matching.Advice a = Matching.advice(l, waiting);
            if (a.withBudget() < ENOUGH) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("asked", a.asked());
            m.put("withBudget", full ? a.withBudget() : null);
            m.put("below", full ? a.below() : null);
            m.put("median", full ? a.median() : null);
            out.put(l.id(), m);
        }
        return out;
    }

    private static String need(Matching.Candidate c) {
        String first = c.districts() == null ? "" : c.districts().split("[،,;/]")[0].trim();
        return c.type() + ("SALE".equals(c.purpose()) ? " للشراء" : " للإيجار") + (first.isEmpty() ? "" : " في " + first);
    }
}
