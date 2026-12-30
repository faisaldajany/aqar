package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/**
 * What a marketer may do to listings from their WhatsApp: add one, sell it, change its price. Only their own and those
 * nobody holds. The office hears of every change. Runs as the office.
 */
@Service
public class MarketerListings {

    private static final int SHOWN = 8;
    private static final BigDecimal FAR_BELOW = new BigDecimal("0.5"), FAR_ABOVE = new BigDecimal("2"), THOUSAND = new BigDecimal(1000);
    /** The code of a refusal that the marketer can answer with yes. */
    public static final String UNLIKELY = "unlikely_price";

    /** What the marketer said of a new property. */
    public record Draft(String propertyType, String district, Purpose purpose, BigDecimal price, PriceType priceType, BigDecimal areaSqm, Integer rooms,
                        String adLicense, LocalDate licenseExpiry, String details) {
    }

    /** @param url its public page */
    public record Added(UUID id, String title, int photos, String url) {
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final ListingLinks links;
    private final ChatPhotos chatPhotos;
    private final OfficeAlerts alerts;

    MarketerListings(JdbcClient jdbc, ListingStore listings, ListingLinks links, ChatPhotos chatPhotos, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.links = links;
        this.chatPhotos = chatPhotos;
        this.alerts = alerts;
    }

    /** Theirs that have every one of these words in the title, type, district or license; the newest first. */
    public List<ListingStore.Listing> find(MarketerStore.Marketer m, String words) {
        List<String> wanted = words == null ? List.of() : Arrays.stream(words.trim().split("\\s+")).map(RiyadhAreas::normalize).filter(w -> !w.isEmpty()).toList();
        return listings.all().stream().filter(l -> holds(m, l)).filter(l -> {
            String in = " " + String.join(" ", Arrays.stream((l.title() + " " + l.propertyType() + " " + l.district() + " " + l.adLicense())
                    .split("\\s+")).map(RiyadhAreas::normalize).toList());
            return wanted.stream().allMatch(in::contains);
        }).limit(SHOWN).toList();
    }

    /** The one a short id from {@link #shortId} means, when it is theirs. */
    public Optional<UUID> named(MarketerStore.Marketer m, String shortId) {
        return shortId == null ? Optional.empty() : listings.all().stream().filter(l -> holds(m, l) && shortId(l.id()).equals(shortId.trim())).map(ListingStore.Listing::id).findFirst();
    }

    /** Models miscopy a whole id now and then; eight letters they do not, and a wrong one finds nothing. */
    public static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    public ListingStore.Listing setStatus(MarketerStore.Marketer m, UUID id, ListingStatus status) {
        ListingStore.Listing l = require(m, id);
        listings.setStatus(id, status);
        tell(m, l, switch (status) {
            case ACTIVE -> "رجع عرض";
            case HIDDEN -> "أخفى";
            case SOLD -> "أغلق كمباع أو مؤجر";
        });
        return listings.find(id).orElseThrow();
    }

    /** @param sure the marketer confirmed a price that looks like a slip */
    public ListingStore.Listing setPrice(MarketerStore.Marketer m, UUID id, BigDecimal price, boolean sure) {
        ListingStore.Listing l = require(m, id);
        if (l.pricing() == PriceType.BID) throw ApiException.conflict("on_bid", "العقار على السوم، والسومات يعتمدها المكتب من البوابة");
        if (price == null || price.signum() <= 0) throw ApiException.badRequest("price", "السعر غير صحيح");
        if (!sure && unlikely(l, price)) {
            throw ApiException.conflict(UNLIKELY, "السعر الجديد " + Money.riyals(price) + " غريب، والحالي " + Money.riyals(l.price()) + ". اسأله: متأكد من هذا السعر؟");
        }
        listings.upsert(TenantContext.require(), ListingInput.repriced(l, price));
        if (!l.active()) listings.setStatus(id, l.status()); // saving puts a hidden one back on the market
        tell(m, l, "غير السعر من " + Money.riyals(l.price()) + " إلى " + Money.riyals(price) + " على");
        return listings.find(id).orElseThrow();
    }

    /** A property in the marketer's name with the photos they sent in this chat. Without a valid ad license there is no ad. */
    public Added add(MarketerStore.Marketer m, Draft d, UUID conversation) {
        if (d.adLicense() == null || !d.adLicense().matches("7\\d{9}")) throw ApiException.badRequest("license", "رقم ترخيص الإعلان 10 أرقام يبدأ بـ7");
        if (d.licenseExpiry() == null || d.licenseExpiry().isBefore(Riyadh.today())) throw ApiException.badRequest("expiry", "تاريخ انتهاء الترخيص ناقص أو فات");
        if (d.propertyType() == null || d.district() == null || d.purpose() == null || d.price() == null) {
            throw ApiException.badRequest("missing", "لازم نوع العقار والحي وبيع أو إيجار والسعر");
        }
        if (listings.all().stream().anyMatch(l -> l.adLicense().equals(d.adLicense()))) {
            throw ApiException.conflict("exists", "العقار بهذا الترخيص موجود من قبل عند المكتب");
        }
        String title = d.propertyType() + " في " + RiyadhAreas.correct(d.district());
        UUID id = listings.upsert(TenantContext.require(), new ListingInput(title, RiyadhAreas.correct(d.district()), d.propertyType(), d.purpose().name(),
                d.price(), d.areaSqm(), d.rooms(), d.adLicense(), d.licenseExpiry(), null, m.id(), null, null, null, null, d.details(),
                ListingSource.MANUAL.name(), null, d.priceType() == null ? null : d.priceType().name(), null)).id();
        int photos = addPhotos(m, id, conversation);
        tell(m, listings.find(id).orElseThrow(), "أضاف");
        return new Added(id, title, photos, (String) links.link(id).get("url"));
    }

    /** Puts the photos sent in this chat in the last day, and not used yet, on the listing. How many went in. */
    public int addPhotos(MarketerStore.Marketer m, UUID id, UUID conversation) {
        require(m, id);
        int room = ListingInput.MAX_PHOTOS - listings.photoCount(id), added = 0;
        if (room <= 0) throw ApiException.conflict("photo_limit", "وصل العقار حده من الصور: " + ListingInput.MAX_PHOTOS);
        for (ChatPhotos.Shot s : jdbc.sql("""
                        select m.id, m.media_id, c.wa_account_id from messages m join conversations c on c.id = m.conversation_id
                        where m.conversation_id = ? and m.type = 'image' and m.direction = 'IN' and m.media_id is not null
                          and m.created_at > now() - interval '1 day'
                          and not exists (select 1 from listing_photos p where p.message_id = m.id)
                        order by m.created_at limit ?""")
                .params(conversation, room).query((rs, n) -> new ChatPhotos.Shot(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class))).list()) {
            WhatsAppClient.Media got = chatPhotos.reachable(s) ? chatPhotos.fetch(s).orElse(null) : null;
            if (got == null) continue;
            listings.addPhoto(TenantContext.require(), id, got.contentType(), got.bytes(), s.message());
            added++;
        }
        return added;
    }

    /** Far from the price before, or not a round thousand: «مليون وثمانمية وخمسين» heard as 1,800,050. */
    private static boolean unlikely(ListingStore.Listing l, BigDecimal price) {
        return price.compareTo(l.price().multiply(FAR_BELOW)) < 0 || price.compareTo(l.price().multiply(FAR_ABOVE)) > 0
                || (l.purpose() == Purpose.SALE && price.remainder(THOUSAND).signum() != 0);
    }

    private static boolean holds(MarketerStore.Marketer m, ListingStore.Listing l) {
        return l.marketerId() == null || l.marketerId().equals(m.id());
    }

    private ListingStore.Listing require(MarketerStore.Marketer m, UUID id) {
        return listings.find(id).filter(l -> holds(m, l)).orElseThrow(() -> ApiException.notFound("no_listing", "ما لقيت هذا العقار ضمن عقاراتك"));
    }

    private void tell(MarketerStore.Marketer m, ListingStore.Listing l, String did) {
        alerts.raise(TenantContext.require(), "MARKETER_CHANGE", l.id(), m.name() + " " + did + " «" + l.title() + "» من واتساب", "marketer-" + UUID.randomUUID());
    }
}
