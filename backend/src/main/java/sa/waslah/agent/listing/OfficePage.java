package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.RateLimiter;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.tenant.TenantContext;

/**
 * One public page with every property the office has on the market, for its Snapchat, X and Google Maps profiles. Each
 * property opens its own page ({@link ListingLinks}), so what a visitor may see of one is decided there and here alike:
 * only what an ad shows, and only while its ad license is valid.
 */
@Service
public class OfficePage {

    private static final int CODE = 9;
    /** Newest first; nobody scrolls further, and the search box covers these. */
    static final int MAX_LISTINGS = 200;

    /** @param photo null when it has none */
    record Item(String code, String title, String district, String propertyType, Purpose purpose, BigDecimal price, String priceType,
                BigDecimal areaSqm, Integer rooms, String adLicense, String photo) {
    }

    record Page(String office, String falLicense, boolean whatsapp, List<Item> listings) {
    }

    record Mine(String slug, String url, int views, int clicks, int listings) {
    }

    private final JdbcClient jdbc;
    private final PublicPages pages;
    private final RateLimiter limits;

    OfficePage(JdbcClient jdbc, PublicPages pages, RateLimiter limits) {
        this.jdbc = jdbc;
        this.pages = pages;
        this.limits = limits;
    }

    /** The office's own page, made the first time it is asked for. */
    Mine mine() {
        UUID office = TenantContext.require();
        jdbc.sql("insert into office_pages (slug, office_id) values (?, ?) on conflict (office_id) do nothing").params(PublicPages.code(CODE), office).update();
        int listed = jdbc.sql("select count(*) from listings where status = 'ACTIVE' and license_expiry >= current_date").query(Integer.class).single();
        return jdbc.sql("select slug, views, clicks from office_pages where office_id = ?").param(office)
                .query((rs, n) -> new Mine(rs.getString(1), pages.address("/m/" + rs.getString(1)), rs.getInt(2), rs.getInt(3), listed)).single();
    }

    /** The end of the address, as the office wants it read: «ofoq». The address before it stops working. */
    Mine rename(String wanted) {
        String slug = wanted == null ? "" : wanted.trim().toLowerCase(Locale.ROOT);
        if (!slug.matches("[a-z0-9][a-z0-9-]{2,29}") || "demo".equals(slug)) {
            throw ApiException.badRequest("bad_slug", "من 3 إلى 30 حرف إنجليزي أو رقم، بدون مسافات");
        }
        mine();
        try {
            jdbc.sql("update office_pages set slug = ? where office_id = ?").params(slug, TenantContext.require()).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("slug_taken", "هذا الاسم مأخوذ، جرب غيره");
        }
        return mine();
    }

    Page page(String slug) {
        return TenantContext.call(find(slug), () -> {
            PublicPages.Office office = open();
            giveEachAPage();
            return new Page(office.name(), office.falLicense(), pages.whatsappNumber().isPresent(), listings());
        });
    }

    /** @param visitor the same for one visitor, and nothing about who it is */
    void view(String slug, String visitor) {
        UUID office = find(slug);
        if (limits.tryAcquire("office-view:" + office + ":" + visitor, 3, Duration.ofHours(1))) {
            jdbc.sql("update office_pages set views = views + 1 where office_id = ?").param(office).update();
        }
    }

    /** @param ad the code of the ad that led to the page, if one did */
    URI whatsapp(String slug, String ad, String visitor) {
        UUID office = find(slug);
        URI to = TenantContext.call(office, () -> {
            open();
            return chat(ad);
        });
        if (limits.tryAcquire("office-click:" + office + ":" + visitor, 3, Duration.ofHours(1))) {
            jdbc.sql("update office_pages set clicks = clicks + 1 where office_id = ?").param(office).update();
        }
        return to;
    }

    /** Opens the office's WhatsApp with a first message. Runs as the office. */
    public URI chat(String ad) {
        String number = pages.whatsappNumber().orElseThrow(() -> ApiException.notFound("no_whatsapp", "المكتب لم يربط واتساب بعد"));
        return PublicPages.whatsapp(number, AdTag.on("السلام عليكم، أبي أعرف وش عندكم من عقارات", ad));
    }

    /** Runs as the office. */
    public String address() {
        return mine().url();
    }

    private PublicPages.Office open() {
        PublicPages.Office office = pages.office();
        if (!office.open()) throw gone();
        return office;
    }

    private void giveEachAPage() {
        jdbc.sql("""
                        select l.id from listings l where l.status = 'ACTIVE' and l.license_expiry >= current_date
                          and not exists (select 1 from listing_links k where k.listing_id = l.id)
                        order by l.created_at desc limit ?""").param(MAX_LISTINGS).query(UUID.class).list()
                .forEach(id -> jdbc.sql("insert into listing_links (code, office_id, listing_id) values (?, ?, ?) on conflict (listing_id) do nothing")
                        .params(PublicPages.code(CODE), TenantContext.require(), id).update());
    }

    private List<Item> listings() {
        return jdbc.sql("""
                        select k.code, l.title, l.district, l.property_type, l.purpose, l.price, l.price_type, l.area_sqm, l.rooms, l.ad_license,
                               (select p.id from listing_photos p where p.listing_id = l.id order by p.position, p.id limit 1), l.photo_urls
                        from listings l join listing_links k on k.listing_id = l.id
                        where l.status = 'ACTIVE' and l.license_expiry >= current_date
                        order by l.created_at desc limit ?""").param(MAX_LISTINGS)
                .query((rs, n) -> {
                    UUID own = rs.getObject(11, UUID.class);
                    String photo = own != null ? "/api/public/p/" + rs.getString(1) + "/photos/" + own
                            : rs.getArray(12) == null ? null : Arrays.stream((String[]) rs.getArray(12).getArray()).filter(u -> u.startsWith("https://")).findFirst().orElse(null);
                    return new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), Stored.as(Purpose.class, rs.getString(5)),
                            rs.getBigDecimal(6), rs.getString(7), rs.getBigDecimal(8), rs.getObject(9, Integer.class), rs.getString(10), photo);
                }).list();
    }

    private UUID find(String slug) {
        if (slug == null || slug.length() > 30) throw gone();
        return jdbc.sql("select office_id from office_pages where slug = ?").param(slug.toLowerCase(Locale.ROOT)).query(UUID.class).optional()
                .orElseThrow(OfficePage::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("page_gone", "الصفحة غير موجودة");
    }
}
