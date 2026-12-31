package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;

/**
 * عمارة بوحداتها: one ad with many homes. A customer's budget, rooms and area are held against the free units, not the building
 * ({@link ListingStore#search}). The listing carries its cheapest free unit's price, and leaves the market when none is left.
 */
@Service
public class ListingUnits {

    static final int MOST = 300;
    /** Goes to the model beside the units. */
    public static final String FOR_AGENT = "عمارة فيها وحدات. اذكر رقم كل وحدة تعرضها (unit) مع غرفها وسعرها، وكم وحدة متاحة";

    enum Status { FREE, HELD, TAKEN }

    public record Unit(UUID id, String name, Integer rooms, BigDecimal areaSqm, BigDecimal price, String status) {
    }

    record Change(Status status) {
    }

    private final JdbcClient jdbc;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;
    private final TransactionTemplate tx;

    ListingUnits(JdbcClient jdbc, PlanLimits plans, OfficeAlerts alerts, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.alerts = alerts;
        this.tx = tx;
    }

    List<Unit> of(UUID listing) {
        return jdbc.sql("select id, name, rooms, area_sqm, price, status from listing_units where listing_id = ? order by position, name").param(listing).query(ListingUnits::row).list();
    }

    /** The free ones, cheapest first. */
    public List<Unit> free(UUID listing) {
        return jdbc.sql("select id, name, rooms, area_sqm, price, status from listing_units where listing_id = ? and status = 'FREE' order by price, position, name").param(listing)
                .query(ListingUnits::row).list();
    }

    private static Unit row(ResultSet rs, int n) throws SQLException {
        int rooms = rs.getInt(3);
        return new Unit(rs.getObject(1, UUID.class), rs.getString(2), rs.wasNull() ? null : rooms, rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6));
    }

    /** Adds units, or changes the ones with the same name; what became of each stays. */
    List<Unit> add(UUID listing, List<Unit> units) {
        plans.require(PlanLimits.Feature.UNITS);
        if (units == null || units.isEmpty()) throw ApiException.badRequest("none", "أضف وحدة على الأقل");
        Set<String> names = new HashSet<>();
        for (Unit u : units) {
            String name = Words.orNull(u.name());
            if (name == null || name.length() > 40 || !names.add(name)) throw ApiException.badRequest("bad_unit", "لكل وحدة رقم مختلف، حتى 40 حرفا");
            if (u.price() == null || u.price().signum() <= 0 || u.price().compareTo(BigDecimal.TEN.pow(10)) > 0) throw ApiException.badRequest("bad_price", "اكتب سعر الوحدة " + name);
            if (u.rooms() != null && (u.rooms() < 0 || u.rooms() > 50) || u.areaSqm() != null && (u.areaSqm().signum() <= 0 || u.areaSqm().compareTo(BigDecimal.TEN.pow(6)) > 0)) {
                throw ApiException.badRequest("bad_unit", "راجع غرف ومساحة الوحدة " + name);
            }
        }
        return tx.execute(s -> {
            lock(listing);
            int at = 0;
            for (Unit u : units) {
                jdbc.sql("""
                                insert into listing_units (office_id, listing_id, name, rooms, area_sqm, price, position)
                                values (?, ?, ?, ?::int, ?::numeric, ?, (select coalesce(max(position), 0) from listing_units where listing_id = ?) + ?)
                                on conflict (listing_id, name) do update set rooms = excluded.rooms, area_sqm = excluded.area_sqm, price = excluded.price""")
                        .params(TenantContext.require(), listing, u.name().trim(), u.rooms(), u.areaSqm(), u.price(), listing, ++at).update();
            }
            if (jdbc.sql("select count(*) from listing_units where listing_id = ?").param(listing).query(Integer.class).single() > MOST) {
                throw ApiException.badRequest("too_many", "حتى " + MOST + " وحدة في العقار");
            }
            return settle(listing);
        });
    }

    List<Unit> change(UUID listing, UUID unit, Status status) {
        plans.require(PlanLimits.Feature.UNITS);
        if (status == null) throw ApiException.badRequest("bad_status", "حدد حالة الوحدة");
        return tx.execute(s -> {
            lock(listing);
            if (jdbc.sql("update listing_units set status = ? where id = ? and listing_id = ?").params(status.name(), unit, listing).update() == 0) throw none();
            return settle(listing);
        });
    }

    List<Unit> remove(UUID listing, UUID unit) {
        return tx.execute(s -> {
            lock(listing);
            if (jdbc.sql("delete from listing_units where id = ? and listing_id = ?").params(unit, listing).update() == 0) throw none();
            return settle(listing);
        });
    }

    /** After the ad itself was edited: a building's price is still its units'. */
    void follow(UUID listing) {
        tx.executeWithoutResult(s -> {
            lock(listing);
            settle(listing);
        });
    }

    private void lock(UUID listing) {
        jdbc.sql("select id from listings where id = ? for update").param(listing).query(UUID.class).optional().orElseThrow(() -> ApiException.notFound("no_listing", "العقار غير موجود"));
    }

    /** The listing follows its units: the price, and whether there is anything to offer. */
    private List<Unit> settle(UUID listing) {
        List<Unit> all = of(listing);
        BigDecimal lowest = all.stream().filter(u -> Status.valueOf(u.status()) == Status.FREE).map(Unit::price).min(BigDecimal::compareTo).orElse(null);
        if (lowest != null) {
            jdbc.sql("update listings set price = ?, price_type = 'FIXED', status = case when units_hid and status = 'HIDDEN' then 'ACTIVE' else status end, units_hid = false, updated_at = now() where id = ?")
                    .params(lowest, listing).update();
        } else if (!all.isEmpty()) {
            int hid = jdbc.sql("update listings set status = 'HIDDEN', units_hid = true, updated_at = now() where id = ? and status = 'ACTIVE'").param(listing).update();
            if (hid > 0) {
                String title = jdbc.sql("select title from listings where id = ?").param(listing).query(String.class).single();
                alerts.raise(TenantContext.require(), "UNITS_GONE", listing, "ما بقى وحدات متاحة في «" + title + "»، ووقفنا عرضه", "units-gone-" + listing + "-" + System.currentTimeMillis());
            }
        }
        return all;
    }

    private static ApiException none() {
        return ApiException.notFound("no_unit", "الوحدة غير موجودة");
    }
}
