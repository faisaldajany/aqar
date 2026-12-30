package sa.waslah.agent.partners;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.customers.WaitingFor;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.tenant.TenantContext;

/** The properties offices share with each other. The table holds only what an ad shows, so nothing else can leave an office. */
@Component
class SharedListings {

    private static final int LOOKED_AT = 300, SHOWN = 60;
    private static final String SELECT = """
            select listing_id, office_id, share_percent, title, district, property_type, purpose, price, price_type, area_sqm, rooms, on_market
            from shared_listings""";

    /** @param sharePercent of the commission, to the office that brings the customer */
    record Shared(UUID listingId, UUID officeId, int sharePercent, String title, String district, String propertyType, Purpose purpose, BigDecimal price,
                  String priceType, BigDecimal areaSqm, Integer rooms, boolean onMarket) {
    }

    /** @param customers how many of the reader's own customers it suits */
    record Offered(Shared listing, String office, int customers) {
    }

    private final JdbcClient jdbc;
    private final PartnerOffices offices;
    private final WaitingFor waiting;

    SharedListings(JdbcClient jdbc, PartnerOffices offices, WaitingFor waiting) {
        this.jdbc = jdbc;
        this.offices = offices;
        this.waiting = waiting;
    }

    /** Copies what an ad shows of the listing; the database keeps the copy true from then on. */
    void share(UUID listing, int percent) {
        jdbc.sql("""
                        insert into shared_listings (listing_id, office_id, share_percent, title, district, property_type, purpose, price, price_type, area_sqm, rooms, license_expiry, on_market)
                        select id, office_id, ?, title, district, property_type, purpose, price, price_type, area_sqm, rooms, license_expiry, status = 'ACTIVE' from listings where id = ?
                        on conflict (listing_id) do update set share_percent = excluded.share_percent""").params(percent, listing).update();
    }

    void unshare(UUID listing) {
        jdbc.sql("delete from shared_listings where listing_id = ? and office_id = ?").params(listing, TenantContext.require()).update();
    }

    List<Shared> mine() {
        return jdbc.sql(SELECT + " where office_id = ? order by shared_at desc").param(TenantContext.require()).query((rs, n) -> map(rs)).list();
    }

    /** Another office's, when it is still offered. */
    Optional<Shared> offered(UUID listing) {
        return jdbc.sql(SELECT + " where listing_id = ? and on_market and license_expiry >= current_date").param(listing).query((rs, n) -> map(rs)).optional()
                .filter(s -> !s.officeId().equals(TenantContext.require()) && offices.of(s.officeId()).takesPart());
    }

    int suits(Shared s) {
        return suits(s, waiting.count());
    }

    /** What other offices offer, those the reader has customers for first. */
    List<Offered> offered() {
        List<Shared> all = jdbc.sql(SELECT + " where on_market and license_expiry >= current_date and office_id <> ? order by shared_at desc limit ?")
                .params(TenantContext.require(), LOOKED_AT).query((rs, n) -> map(rs)).list();
        WaitingFor.Count count = waiting.count();
        Map<UUID, PartnerOffices.Office> seen = new HashMap<>();
        List<Offered> out = new ArrayList<>();
        for (Shared s : all) {
            PartnerOffices.Office o = seen.computeIfAbsent(s.officeId(), offices::of);
            if (o.takesPart()) out.add(new Offered(s, o.name(), suits(s, count)));
        }
        out.sort(Comparator.comparingInt(Offered::customers).reversed()); // stable: the newest first among equals
        return out.size() > SHOWN ? out.subList(0, SHOWN) : out;
    }

    private static int suits(Shared s, WaitingFor.Count count) {
        return count.of(s.purpose(), s.propertyType(), s.district(), s.price(), PriceType.of(s.priceType()));
    }

    private static Shared map(ResultSet rs) throws SQLException {
        return new Shared(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6),
                Purpose.valueOf(rs.getString(7)), rs.getBigDecimal(8), rs.getString(9), rs.getBigDecimal(10), rs.getObject(11, Integer.class), rs.getBoolean(12));
    }
}
