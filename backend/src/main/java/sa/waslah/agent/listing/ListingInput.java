package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Everything needed to create or update one listing, from any source (form, file, Aqar link). */
public record ListingInput(
        String title,
        String district,
        String propertyType,
        String purpose,
        BigDecimal price,
        BigDecimal areaSqm,
        Integer rooms,
        String adLicense,
        LocalDate licenseExpiry,
        Boolean vacant,
        UUID marketerId,
        Double latitude,
        Double longitude,
        String videoUrl,
        List<String> photoUrls,
        String description,
        String source,
        String sourceUrl,
        /* Null: not said by this source; an update keeps what the listing has. */
        String priceType,
        BigDecimal limitPrice) {

    /** Most photos a listing keeps, sent by hand or imported. */
    public static final int MAX_PHOTOS = 20;

    /** Without a price type. */
    public ListingInput(String title, String district, String propertyType, String purpose, BigDecimal price, BigDecimal areaSqm, Integer rooms,
            String adLicense, LocalDate licenseExpiry, Boolean vacant, UUID marketerId, Double latitude, Double longitude, String videoUrl,
            List<String> photoUrls, String description, String source, String sourceUrl) {
        this(title, district, propertyType, purpose, price, areaSqm, rooms, adLicense, licenseExpiry, vacant, marketerId, latitude, longitude,
                videoUrl, photoUrls, description, source, sourceUrl, null, null);
    }

    /** The same listing at another price. */
    static ListingInput repriced(ListingStore.Listing l, BigDecimal price) {
        return new ListingInput(l.title(), l.district(), l.propertyType(), l.purpose().name(), price, l.areaSqm(), l.rooms(), l.adLicense(),
                l.licenseExpiry(), l.vacant(), l.marketerId(), l.latitude(), l.longitude(), l.videoUrl(), l.photoUrls(), l.description(),
                l.source(), l.sourceUrl(), l.priceType(), l.limitPrice());
    }

    public ListingInput {
        photoUrls = photoUrls == null ? List.of() : List.copyOf(photoUrls);
        if (source == null) source = ListingSource.MANUAL.name();
        // Rents are not bid on.
        if (PriceType.BID.name().equals(priceType) && !Purpose.SALE.name().equals(purpose)) priceType = PriceType.FIXED.name();
        if (!PriceType.BID.name().equals(priceType)) limitPrice = null;
    }
}
