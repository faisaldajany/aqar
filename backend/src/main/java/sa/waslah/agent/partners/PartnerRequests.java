package sa.waslah.agent.partners;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import sa.waslah.agent.tenant.TenantContext;

/** Requests between two offices. The database shows a row to these two only. */
@Repository
class PartnerRequests {

    /** @param office owns the property; {@code asking} has a customer for it */
    record Request(UUID id, UUID office, UUID asking, UUID listing, String title, String district, int sharePercent, int customers, String note,
                   RequestStatus status, Instant createdAt) {
    }

    private static final String SELECT = """
            select id, office_id, asking_office_id, listing_id, title, district, share_percent, customers, note, status, created_at from partner_requests""";

    private final JdbcClient jdbc;

    PartnerRequests(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty when this office already asked for it. */
    Optional<UUID> ask(SharedListings.Shared s, int customers, String note) {
        return jdbc.sql("""
                        insert into partner_requests (office_id, asking_office_id, listing_id, title, district, share_percent, customers, note)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (asking_office_id, listing_id) where status in ('PENDING', 'ACCEPTED') do nothing returning id""")
                .params(s.officeId(), TenantContext.require(), s.listingId(), s.title(), s.district(), s.sharePercent(), customers, note)
                .query(UUID.class).optional();
    }

    int waiting() {
        return jdbc.sql("select count(*) from partner_requests where asking_office_id = ? and status = 'PENDING'").param(TenantContext.require()).query(Integer.class).single();
    }

    /** Both ways, the last three months and whatever is open. */
    List<Request> all() {
        return jdbc.sql(SELECT + " where status in ('PENDING', 'ACCEPTED') or created_at > now() - interval '90 days' order by created_at desc limit 200")
                .query((rs, n) -> map(rs)).list();
    }

    Optional<Request> find(UUID id) {
        return jdbc.sql(SELECT + " where id = ?").param(id).query((rs, n) -> map(rs)).optional();
    }

    /** Whether it was still where the caller thought. */
    boolean move(UUID id, RequestStatus from, RequestStatus to) {
        return jdbc.sql("update partner_requests set status = ?, decided_at = coalesce(decided_at, now()) where id = ? and status = ?")
                .params(to.name(), id, from.name()).update() > 0;
    }

    private static Request map(ResultSet rs) throws SQLException {
        return new Request(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                rs.getString(5), rs.getString(6), rs.getInt(7), rs.getInt(8), rs.getString(9), RequestStatus.valueOf(rs.getString(10)),
                rs.getTimestamp(11).toInstant());
    }
}
