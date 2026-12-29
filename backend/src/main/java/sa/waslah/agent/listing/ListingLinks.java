package sa.waslah.agent.listing;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.BillingProperties;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.ClientIp;
import sa.waslah.agent.common.RateLimiter;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaAccounts;

/**
 * A public page for one listing, to share on X, Snapchat or anywhere: photos, details, the licences an ad must carry, and
 * a button that opens WhatsApp with the office. It shows only what an ad would, and only while the listing is on the
 * market with a valid ad license. Whoever it belongs to (owner, marketer, access notes) is never on it.
 */
@RestController
public class ListingLinks {

    private static final String ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz";
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int MAX_PHOTOS = 12;

    record Link(String code, UUID office, UUID listing) {
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WaAccounts accounts;
    private final BillingProperties billing;
    private final RateLimiter limits;
    private final sa.waslah.agent.billing.PlanLimits plans;

    public ListingLinks(JdbcClient jdbc, ListingStore listings, WaAccounts accounts, BillingProperties billing, RateLimiter limits,
            sa.waslah.agent.billing.PlanLimits plans) {
        this.plans = plans;
        this.jdbc = jdbc;
        this.listings = listings;
        this.accounts = accounts;
        this.billing = billing;
        this.limits = limits;
    }

    /** The listing's link, made the first time it is asked for. */
    @PostMapping("/api/listings/{id}/link")
    Map<String, Object> link(@PathVariable UUID id) {
        ListingStore.Listing l = listings.find(id).orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
        if (!open(l)) throw ApiException.conflict("not_active", "الصفحة للعقار المعروض وترخيصه ساري فقط");
        jdbc.sql("insert into listing_links (code, office_id, listing_id) values (?, ?, ?) on conflict (listing_id) do nothing")
                .params(code(), TenantContext.require(), id).update();
        return jdbc.sql("select code, views, clicks, scans from listing_links where listing_id = ? and office_id = ?")
                .params(id, TenantContext.require())
                .query((rs, n) -> Map.<String, Object>of("url", base() + "/p/" + rs.getString(1), "views", rs.getInt(2), "clicks", rs.getInt(3), "scans", rs.getInt(4)))
                .single();
    }

    @GetMapping("/api/public/p/{code}")
    Map<String, Object> page(@PathVariable String code) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = available(k);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("title", l.title());
            out.put("district", l.district());
            out.put("propertyType", l.propertyType());
            out.put("purpose", l.purpose());
            out.put("price", l.price());
            out.put("priceType", l.priceType());
            out.put("previousPrice", jdbc.sql("""
                            select previous_price from listings where id = ? and previous_price > price
                              and price_dropped_at > now() - interval '30 days'""").param(l.id())
                    .query(java.math.BigDecimal.class).optional().orElse(null));
            out.put("areaSqm", l.areaSqm());
            out.put("rooms", l.rooms());
            out.put("description", l.description());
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
            jdbc.sql("select name, fal_license from offices").query((rs, n) -> {
                out.put("office", rs.getString(1));
                out.put("falLicense", rs.getString(2));
                return null;
            }).list();
            out.put("whatsapp", number() != null);
            return out;
        });
    }

    @GetMapping("/api/public/p/{code}/photos/{photo}")
    ResponseEntity<byte[]> photo(@PathVariable String code, @PathVariable UUID photo) {
        Link k = find(code);
        ListingStore.Photo p = TenantContext.call(k.office(), () -> listings.photo(available(k).id(), photo)
                .orElseThrow(() -> ApiException.notFound("no_photo", "الصورة غير موجودة")));
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .contentType(MediaType.parseMediaType(p.contentType())).body(p.bytes());
    }

    /** The page says it was opened, once per visit. */
    @PostMapping("/api/public/p/{code}/view")
    ResponseEntity<Void> view(@PathVariable String code, @RequestParam(required = false) String from, HttpServletRequest http) {
        Link k = find(code);
        if (limits.tryAcquire("page-view:" + k.code() + ":" + ClientIp.hash(http, "page"), 3, Duration.ofHours(1))) {
            jdbc.sql("update listing_links set views = views + 1, scans = scans + ? where code = ?").params("sign".equals(from) ? 1 : 0, k.code()).update();
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * Opens WhatsApp with the office and a first message written. The ad license number in it is how the agent knows which
     * property they came for.
     */
    @GetMapping("/api/public/p/{code}/whatsapp")
    ResponseEntity<Void> whatsapp(@PathVariable String code, HttpServletRequest http) {
        Link k = find(code);
        String to = TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = available(k);
            String number = number();
            if (number == null) throw ApiException.notFound("no_whatsapp", "المكتب لم يربط واتساب بعد");
            String text = "السلام عليكم، أبي تفاصيل " + l.title() + " في " + l.district() + "، ترخيص الإعلان " + l.adLicense();
            return wa(number, text);
        });
        if (limits.tryAcquire("page-click:" + k.code() + ":" + ClientIp.hash(http, "page"), 3, Duration.ofHours(1))) {
            jdbc.sql("update listing_links set clicks = clicks + 1 where code = ?").param(k.code()).update();
        }
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(URI.create(to)).build();
    }

    /** For the page of a listing that is no longer on the market: what it was, and whether the office takes requests for another. */
    @GetMapping("/api/public/p/{code}/gone")
    Map<String, Object> goneInfo(@PathVariable String code) {
        Link k = find(code);
        return TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = waitable(k);
            return Map.of("title", l.title(), "district", l.district(), "office", jdbc.sql("select name from offices").query(String.class).single());
        });
    }

    /**
     * «بلغني إذا توفر مثله»: opens WhatsApp with the request written. The customer sends it themselves, so the agent saves
     * what they want and the office may write to them when one is added.
     */
    @GetMapping("/api/public/p/{code}/similar")
    ResponseEntity<Void> similar(@PathVariable String code) {
        Link k = find(code);
        String to = TenantContext.call(k.office(), () -> {
            ListingStore.Listing l = waitable(k);
            return wa(number(), "السلام عليكم، أبي " + l.propertyType() + ("RENT".equals(l.purpose()) ? " للإيجار" : " للشراء") + " في " + l.district()
                    + ". بلغوني إذا توفر عندكم");
        });
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(URI.create(to)).build();
    }

    private ListingStore.Listing waitable(Link k) {
        boolean suspended = jdbc.sql("select suspended_at is not null from offices").query(Boolean.class).optional().orElse(true);
        if (suspended || number() == null || !plans.has(sa.waslah.agent.billing.PlanLimits.Feature.WAITLIST)) throw gone();
        return listings.find(k.listing()).filter(l -> !open(l)).orElseThrow(ListingLinks::gone);
    }

    private static String wa(String number, String text) {
        return "https://wa.me/" + number + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private Link find(String code) {
        if (code == null || !code.matches("[a-z0-9]{6,20}")) throw gone();
        return jdbc.sql("select code, office_id, listing_id from listing_links where code = ?").param(code)
                .query((rs, n) -> new Link(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class))).optional()
                .orElseThrow(ListingLinks::gone);
    }

    /** Runs as the office. */
    private ListingStore.Listing available(Link k) {
        boolean suspended = jdbc.sql("select suspended_at is not null from offices").query(Boolean.class).optional().orElse(true);
        return listings.find(k.listing()).filter(l -> !suspended && open(l)).orElseThrow(ListingLinks::gone);
    }

    private static boolean open(ListingStore.Listing l) {
        return "ACTIVE".equals(l.status()) && l.licenseValid(LocalDate.now(ZoneId.of("Asia/Riyadh")));
    }

    private static ApiException gone() {
        return ApiException.notFound("listing_gone", "هذا العقار لم يعد معروضا");
    }

    /** The office's main number as wa.me wants it: digits only, with the country code. */
    private String number() {
        return accounts.numbers().stream().filter(WaAccounts.Number::main).map(WaAccounts.Number::displayPhone)
                .map(p -> p == null ? "" : p.replaceAll("\\D", "")).filter(p -> p.length() >= 8).findFirst().orElse(null);
    }

    private String base() {
        String b = billing.portalBaseUrl() == null ? "" : billing.portalBaseUrl().trim();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    private static String code() {
        StringBuilder b = new StringBuilder(9);
        for (int i = 0; i < 9; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return b.toString();
    }
}
