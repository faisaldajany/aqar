package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.net.URI;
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
import sa.waslah.agent.tenant.TenantContext;

/**
 * A public page for one listing, to share on X, Snapchat or anywhere: photos, details, the licences an ad must carry, and
 * a button that opens WhatsApp with the office. It shows only what an ad would, and only while the listing is on the
 * market with a valid ad license. Whoever it belongs to (owner, marketer, access notes) is never on it.
 */
@Service
public class ListingLinks {

    private static final int CODE = 9;
    static final int MAX_PHOTOS = 12;

    record Link(String code, UUID office, UUID listing) {
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final PublicPages pages;
    private final RateLimiter limits;
    private final PlanLimits plans;
    private final ListingUnits units;
    private final Names names;

    public ListingLinks(JdbcClient jdbc, ListingStore listings, PublicPages pages, RateLimiter limits, PlanLimits plans, ListingUnits units, Names names) {
        this.names = names;
        this.units = units;
        this.plans = plans;
        this.jdbc = jdbc;
        this.listings = listings;
        this.pages = pages;
        this.limits = limits;
    }

    /** The listing's link, made the first time it is asked for. */
    Map<String, Object> link(UUID id) {
        ListingStore.Listing l = listings.find(id).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
        if (!l.available()) throw ApiException.conflict("not_active", "الصفحة للعقار المعروض وترخيصه ساري فقط");
        jdbc.sql("insert into listing_links (code, office_id, listing_id) values (?, ?, ?) on conflict (listing_id) do nothing")
                .params(PublicPages.code(CODE), TenantContext.require(), id).update();
        return jdbc.sql("select code, views, clicks, scans from listing_links where listing_id = ? and office_id = ?")
                .params(id, TenantContext.require())
                .query((rs, n) -> Map.<String, Object>of("url", pages.address("/p/" + rs.getString(1)), "views", rs.getInt(2), "clicks", rs.getInt(3), "scans", rs.getInt(4)))
                .single();
    }

    /** Where its page is; empty when it is off the market. Runs as the office. */
    public Optional<String> address(UUID id) {
        return listings.find(id).filter(ListingStore.Listing::available).map(l -> (String) link(id).get("url"));
    }

    /** The listing on a list of several: its first photo, what it is, and its own page. Empty when it is off the market. Runs as the office. */
    Optional<Map<String, Object>> card(UUID id) {
        return listings.find(id).filter(ListingStore.Listing::available).map(l -> {
            String url = (String) link(id).get("url"), code = url.substring(url.lastIndexOf('/') + 1);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", l.id());
            out.put("title", l.title());
            out.put("district", l.district());
            out.put("purpose", l.purpose());
            out.put("price", l.price());
            out.put("priceType", l.priceType());
            out.put("areaSqm", l.areaSqm());
            out.put("rooms", l.rooms());
            out.put("adLicense", l.adLicense());
            out.put("path", "/p/" + code);
            out.put("photo", listings.photoIds(id, 1).stream().findFirst().map(p -> "/api/public/p/" + code + "/photos/" + p)
                    .orElse(l.photoUrls().stream().filter(u -> u.startsWith("https://")).findFirst().orElse(null)));
            return out;
        });
    }

    /** @param lang the language to show it in, where the office has it; null for Arabic */
    Map<String, Object> page(String code, String lang) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = available(k);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("title", names.in(lang, l.title()));
            out.put("district", names.in(lang, l.district()));
            out.put("propertyType", l.propertyType());
            out.put("purpose", l.purpose());
            out.put("price", l.price());
            out.put("priceType", l.priceType());
            out.put("previousPrice", jdbc.sql("""
                            select previous_price from listings where id = ? and previous_price > price
                              and price_dropped_at > now() - interval '30 days'""").param(l.id())
                    .query(BigDecimal.class).optional().orElse(null));
            out.put("areaSqm", l.areaSqm());
            out.put("rooms", l.rooms());
            out.put("description", names.in(lang, l.description()));
            out.put("videoUrl", l.videoUrl());
            out.put("latitude", l.latitude());
            out.put("longitude", l.longitude());
            out.put("adLicense", l.adLicense());
            out.put("licenseExpiry", l.licenseExpiry());
            List<String> photos = new ArrayList<>();
            jdbc.sql("select id from listing_photos where listing_id = ? order by position, id limit ?").params(l.id(), MAX_PHOTOS)
                    .query(UUID.class).list().forEach(p -> photos.add("/api/public/p/" + k.code() + "/photos/" + p));
            l.photoUrls().stream().filter(u -> u.startsWith("https://")).limit(Math.max(0, MAX_PHOTOS - photos.size())).forEach(photos::add);
            out.put("photos", photos);
            out.put("units", units.free(l.id()));
            PublicPages.Office office = pages.office();
            out.put("office", names.in(lang, office.name()));
            out.put("falLicense", office.falLicense());
            out.put("whatsapp", pages.whatsappNumber().isPresent());
            out.put("languages", names.languages(l.title()));
            return out;
        });
    }

    ListingStore.Photo photo(String code, UUID photo) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> listings.photo(available(k).id(), photo)
                .orElseThrow(() -> ApiException.notFound("no_photo", "الصورة غير موجودة")));
    }

    /** The page says it was opened, once per visit. @param visitor the same for one visitor, and nothing about who it is */
    void view(String code, String from, String visitor) {
        Link k = find(code);
        if (limits.tryAcquire("page-view:" + k.code() + ":" + visitor, 3, Duration.ofHours(1))) {
            jdbc.sql("update listing_links set views = views + 1, scans = scans + ? where code = ?").params("sign".equals(from) ? 1 : 0, k.code()).update();
        }
    }

    /**
     * Opens WhatsApp with the office and a first message written. The ad license number in it is how the agent knows which
     * property they came for.
     *
     * @param ad the code of the ad that led to the page, if one did
     * @param lang the language the page was read in, null for Arabic
     */
    URI whatsapp(String code, String ad, String visitor, String lang) {
        Link k = find(code);
        URI to = TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = available(k);
            String number = pages.whatsappNumber().orElseThrow(() -> ApiException.notFound("no_whatsapp", "المكتب لم يربط واتساب بعد"));
            // In English from a page in any other language, so the agent answers in English too.
            String text = lang == null || !Names.supported(lang) ? "السلام عليكم، أبي تفاصيل " + l.title() + " في " + l.district() + "، ترخيص الإعلان " + l.adLicense()
                    : "Hello, I would like the details of " + names.in(lang, l.title()) + " in " + names.in(lang, l.district()) + ", ad licence " + l.adLicense();
            return PublicPages.whatsapp(number, AdTag.on(text, ad));
        });
        if (limits.tryAcquire("page-click:" + k.code() + ":" + visitor, 3, Duration.ofHours(1))) {
            jdbc.sql("update listing_links set clicks = clicks + 1 where code = ?").param(k.code()).update();
        }
        return to;
    }

    /** For the page of a listing that is no longer on the market: what it was, and whether the office takes requests for another. */
    Map<String, Object> goneInfo(String code) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = waitable(k);
            return Map.of("title", l.title(), "district", l.district(), "office", pages.office().name());
        });
    }

    /**
     * «بلغني إذا توفر مثله»: opens WhatsApp with the request written. The customer sends it themselves, so the agent saves
     * what they want and the office may write to them when one is added.
     */
    URI similar(String code) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = waitable(k);
            return PublicPages.whatsapp(pages.whatsappNumber().orElseThrow(ListingLinks::gone), "السلام عليكم، أبي " + l.propertyType() + " " + l.purpose().looking + " في " + l.district()
                    + ". بلغوني إذا توفر عندكم");
        });
    }

    private ListingStore.Listing waitable(Link k) {
        if (!pages.office().open() || pages.whatsappNumber().isEmpty() || !plans.has(PlanLimits.Feature.WAITLIST)) throw gone();
        return listings.find(k.listing()).filter(l -> !l.available()).orElseThrow(ListingLinks::gone);
    }

    private Link find(String code) {
        if (code == null || !code.matches("[a-z0-9]{6,20}")) throw gone();
        return jdbc.sql("select code, office_id, listing_id from listing_links where code = ?").param(code)
                .query((rs, n) -> new Link(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class))).optional()
                .orElseThrow(ListingLinks::gone);
    }

    /** Runs as the office. */
    private ListingStore.Listing available(Link k) {
        boolean open = pages.office().open();
        return listings.find(k.listing()).filter(l -> open && l.available()).orElseThrow(ListingLinks::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("listing_gone", "هذا العقار لم يعد معروضا");
    }
}
