package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/**
 * Properties owners offer the office on WhatsApp. The agent writes down the details (save_property_offer), the photos they
 * send are kept with them, and the office turns the offer into a listing once it has the ad license, or dismisses it.
 */
@RestController
public class PropertyOffers {

    private static final Logger log = LoggerFactory.getLogger(PropertyOffers.class);
    static final int MAX_PHOTOS = 10;
    static final int MAX_BYTES = 5 * 1024 * 1024;

    /** What the agent learned; null means not said yet. */
    public record Details(String ownerName, String purpose, String propertyType, String district, BigDecimal price,
                          BigDecimal areaSqm, Integer rooms, String details, String priceType) {
    }

    public record Accept(UUID listingId) {
    }

    private final JdbcClient jdbc;
    private final OfficeAlerts alerts;
    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;
    private final ListingStore listings;
    private final sa.waslah.agent.billing.PlanLimits plans;

    public PropertyOffers(JdbcClient jdbc, OfficeAlerts alerts, WaAccounts accounts, WhatsAppClient whatsapp, ListingStore listings,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.alerts = alerts;
        this.accounts = accounts;
        this.whatsapp = whatsapp;
        this.listings = listings;
    }

    /**
     * Adds to the customer's open offer, or starts one. Returns what is still missing, in the order to ask for it; null
     * when the office's plan does not collect offers, so a person takes the chat.
     */
    public List<String> save(UUID office, UUID conversation, Details d) {
        if (!plans.has(sa.waslah.agent.billing.PlanLimits.Feature.OFFERS)) return null;
        String purpose = "SALE".equals(d.purpose()) || "RENT".equals(d.purpose()) ? d.purpose() : null;
        record Row(UUID id, boolean created, String purpose, String type, String district, BigDecimal price, BigDecimal area) {
        }
        Row r = jdbc.sql("""
                        insert into property_offers (office_id, conversation_id, owner_name, purpose, property_type, district, price, area_sqm, rooms, details, price_type)
                        values (:o, :c, :name, :purpose, :type, :district, :price, :area, :rooms, :details, :pricetype)
                        on conflict (conversation_id) where status = 'OPEN' do update set
                            owner_name    = coalesce(excluded.owner_name, property_offers.owner_name),
                            purpose       = coalesce(excluded.purpose, property_offers.purpose),
                            property_type = coalesce(excluded.property_type, property_offers.property_type),
                            district      = coalesce(excluded.district, property_offers.district),
                            price         = coalesce(excluded.price, property_offers.price),
                            area_sqm      = coalesce(excluded.area_sqm, property_offers.area_sqm),
                            rooms         = coalesce(excluded.rooms, property_offers.rooms),
                            details       = coalesce(excluded.details, property_offers.details),
                            price_type    = coalesce(excluded.price_type, property_offers.price_type),
                            updated_at    = now()
                        returning id, (xmax = 0), purpose, property_type, district, price, area_sqm""")
                .param("o", office).param("c", conversation).param("name", cut(d.ownerName(), 80)).param("purpose", purpose)
                .param("type", cut(d.propertyType(), 60)).param("district", cut(d.district(), 80)).param("price", d.price())
                .param("area", d.areaSqm()).param("rooms", d.rooms()).param("details", cut(d.details(), 1500))
                .param("pricetype", d.priceType() == null ? null : PriceType.of(d.priceType()).name())
                .query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7))).single();
        if (r.created()) {
            alerts.raise(office, "PROPERTY_OFFER", r.id(), "مالك يعرض عقاره على مكتبك"
                    + (r.type() == null ? "" : ": " + r.type()) + (r.district() == null ? "" : " في " + r.district()), "offer-" + r.id());
        }
        java.util.ArrayList<String> missing = new java.util.ArrayList<>();
        if (r.purpose() == null) missing.add("purpose");
        if (r.type() == null) missing.add("property_type");
        if (r.district() == null) missing.add("district");
        if (r.price() == null) missing.add("price");
        if (r.area() == null) missing.add("area_sqm");
        if (photosSent(r.id()) == 0) missing.add("photos");
        return missing;
    }

    private static final String SENT_PHOTOS = """
             from messages m join property_offers o on o.conversation_id = m.conversation_id
            where o.id = ? and m.type = 'image' and m.direction = 'IN' and m.media_id is not null
              and m.created_at > o.created_at - interval '1 day'""";

    private int photosSent(UUID offer) {
        return jdbc.sql("select count(*)" + SENT_PHOTOS).param(offer).query(Integer.class).single();
    }

    /** Every 5 minutes (Cloud Scheduler: the bookings job). */
    @Scheduled(fixedDelay = 300_000, initialDelay = 90_000)
    public void tick() {
        for (UUID office : jdbc.sql("select distinct office_id from users").query(UUID.class).list()) {
            try {
                TenantContext.run(office, () -> jdbc.sql("""
                                select id from property_offers where status = 'OPEN' and updated_at > now() - interval '7 days'""")
                        .query(UUID.class).list().forEach(this::collect));
            } catch (RuntimeException e) {
                log.warn("Offer photos not collected for office {}: {}", office, e.getMessage());
            }
        }
    }

    /** Fetches the photos not fetched yet. Runs as the office. */
    public void collect(UUID offer) {
        record Shot(UUID message, String media, UUID account) {
        }
        List<Shot> shots = jdbc.sql("""
                        select m.id, m.media_id, (select c.wa_account_id from conversations c where c.id = m.conversation_id)""" + SENT_PHOTOS + """
                          and not exists (select 1 from offer_photos p where p.message_id = m.id)
                        order by m.created_at limit ?""")
                .params(offer, MAX_PHOTOS).query((rs, n) -> new Shot(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class))).list();
        int have = jdbc.sql("select count(*) from offer_photos where offer_id = ? and bytes is not null").param(offer).query(Integer.class).single();
        for (Shot s : shots) {
            if (have >= MAX_PHOTOS) return;
            byte[] bytes = null;
            String type = null;
            try {
                WaAccounts.Account a = s.account() == null ? null : accounts.byId(s.account()).orElse(null);
                if (a == null) continue;
                WhatsAppClient.Media m = whatsapp.downloadMedia(accounts.credentials(a), s.media());
                String t = m.contentType().split(";")[0].trim();
                if (ListingController.PHOTO_TYPES.contains(t) && m.bytes().length <= MAX_BYTES) {
                    bytes = m.bytes();
                    type = t;
                    have++;
                }
            } catch (RuntimeException e) {
                log.warn("Offer photo not fetched: {}", e.getMessage());
            }
            // Kept even when it failed, so it is not asked for every five minutes.
            jdbc.sql("""
                            insert into offer_photos (office_id, offer_id, message_id, content_type, bytes) values (?, ?, ?, ?, ?)
                            on conflict (message_id) do nothing""")
                    .params(TenantContext.require(), offer, s.message(), type, bytes).update();
        }
    }

    // ---- The office's page ----

    @GetMapping("/api/offers")
    public List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select o.id, o.conversation_id, coalesce(o.owner_name, nullif(trim(k.profile_name), '')), k.wa_id, o.purpose, o.property_type,
                               o.district, o.price, o.area_sqm, o.rooms, o.details, o.status, o.listing_id, o.created_at,
                               (select string_agg(p.id::text, ',' order by p.created_at) from offer_photos p where p.offer_id = o.id and p.bytes is not null), o.price_type
                        from property_offers o join conversations c on c.id = o.conversation_id join contacts k on k.id = c.contact_id
                        where k.erased_at is null and (o.status = 'OPEN' or o.updated_at > now() - interval '30 days')
                        order by (o.status = 'OPEN') desc, o.created_at desc limit 200""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("conversationId", rs.getObject(2, UUID.class));
                    m.put("ownerName", rs.getString(3));
                    m.put("ownerPhone", rs.getString(4));
                    m.put("purpose", rs.getString(5));
                    m.put("propertyType", rs.getString(6));
                    m.put("district", rs.getString(7));
                    m.put("price", rs.getBigDecimal(8));
                    m.put("priceType", rs.getString(16));
                    m.put("areaSqm", rs.getBigDecimal(9));
                    m.put("rooms", rs.getObject(10));
                    m.put("details", rs.getString(11));
                    m.put("status", rs.getString(12));
                    m.put("listingId", rs.getObject(13, UUID.class));
                    m.put("createdAt", rs.getTimestamp(14).toInstant().toString());
                    String photos = rs.getString(15);
                    m.put("photos", photos == null ? List.of() : List.of(photos.split(",")));
                    return m;
                }).list();
    }

    @GetMapping("/api/offers/{id}/photos/{photo}")
    ResponseEntity<byte[]> photo(@PathVariable UUID id, @PathVariable UUID photo) {
        return jdbc.sql("select content_type, bytes from offer_photos where id = ? and offer_id = ? and bytes is not null").params(photo, id)
                .query((rs, n) -> ResponseEntity.ok().contentType(MediaType.parseMediaType(rs.getString(1))).body(rs.getBytes(2)))
                .optional().orElseThrow(() -> ApiException.notFound("no_photo", "الصورة غير موجودة"));
    }

    /** The office saved it as a listing: its photos and owner go with it. */
    @PostMapping("/api/offers/{id}/accept")
    public Map<String, Object> accept(@PathVariable UUID id, @RequestBody Accept a) {
        if (a == null || a.listingId() == null || listings.find(a.listingId()).isEmpty()) throw ApiException.notFound("no_listing", "العقار غير موجود");
        int done = jdbc.sql("update property_offers set status = 'ACCEPTED', listing_id = ?, updated_at = now() where id = ? and status = 'OPEN'")
                .params(a.listingId(), id).update();
        if (done == 0) throw ApiException.conflict("offer_closed", "هذا العرض انتهى من قبل");
        collect(id);
        int added = 0, room = Math.max(0, ListingController.MAX_PHOTOS - listings.photoCount(a.listingId()));
        for (ListingStore.Photo p : jdbc.sql("select id, content_type, bytes from offer_photos where offer_id = ? and bytes is not null order by created_at limit ?")
                .params(id, room).query((rs, n) -> new ListingStore.Photo(rs.getObject(1, UUID.class), rs.getString(2), rs.getBytes(3))).list()) {
            listings.addPhoto(TenantContext.require(), a.listingId(), p.contentType(), p.bytes());
            added++;
        }
        jdbc.sql("""
                        update listings l set owner_name = coalesce(l.owner_name, o.owner_name),
                               owner_phone = coalesce(l.owner_phone, case when k.wa_id ~ '^9665[0-9]{8}$' then k.wa_id end)
                        from property_offers o join conversations c on c.id = o.conversation_id join contacts k on k.id = c.contact_id
                        where l.id = ? and o.id = ?""").params(a.listingId(), id).update();
        jdbc.sql("delete from offer_photos where offer_id = ?").param(id).update(); // the listing has its own copies now
        return Map.of("photos", added);
    }

    @PostMapping("/api/offers/{id}/dismiss")
    Map<String, Object> dismiss(@PathVariable UUID id) {
        jdbc.sql("update property_offers set status = 'DISMISSED', updated_at = now() where id = ? and status = 'OPEN'").param(id).update();
        jdbc.sql("delete from offer_photos where offer_id = ? and exists (select 1 from property_offers o where o.id = ? and o.status = 'DISMISSED')")
                .params(id, id).update();
        return Map.of("status", "DISMISSED");
    }

    private static String cut(String s, int max) {
        String t = Optional.ofNullable(s).map(String::trim).orElse("");
        return t.isEmpty() ? null : t.length() > max ? t.substring(0, max) : t;
    }
}
