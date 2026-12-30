package sa.waslah.agent.listing;

import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;

/**
 * Feature 9 (حارس ترخيص الإعلان): search already hides listings whose ad license has expired.
 * Every morning this job alerts each office about licenses expiring within 7 days, and once
 * about each license that has just expired, so the office renews before customers lose the listing.
 */
@Component
public class LicenseGuardJob {

    private static final Logger log = LoggerFactory.getLogger(LicenseGuardJob.class);
    static final int WARN_DAYS = 7;

    private final Offices offices;
    private final JdbcClient jdbc;
    private final OfficeAlerts alerts;

    public LicenseGuardJob(Offices offices, JdbcClient jdbc, OfficeAlerts alerts) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.alerts = alerts;
    }

    @Scheduled(cron = "0 0 6 * * *", zone = Riyadh.ID)
    public void daily() {
        LocalDate today = Riyadh.today();
        AtomicInteger raised = new AtomicInteger();
        int checked = offices.each("License check", office -> raised.addAndGet(runFor(office, today)));
        log.info("License guard: {} offices checked, {} alerts raised", checked, raised);
    }

    /** Must run under the office's tenant. Returns the number of new alerts. */
    public int runFor(UUID office, LocalDate today) {
        record Row(UUID id, String title, String district, String license, LocalDate expiry) {
        }
        List<Row> rows = jdbc.sql("""
                select id, title, district, ad_license, license_expiry from listings
                where status = 'ACTIVE' and license_expiry <= ?""")
                .param(Date.valueOf(today.plusDays(WARN_DAYS)))
                .query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getDate(5).toLocalDate()))
                .list();
        int raised = 0;
        for (Row r : rows) {
            String name = r.title() + " في " + r.district() + " (ترخيص " + r.license() + ")";
            boolean isNew;
            if (r.expiry().isBefore(today)) {
                isNew = alerts.raise(office, "LICENSE_EXPIRED", r.id(),
                        "انتهى ترخيص إعلان " + name + " في " + r.expiry() + ". الوكيل لا يعرضه حتى تجدّد الترخيص وتحدّث التاريخ.",
                        "lic-expired-" + r.id() + "-" + r.expiry());
            } else {
                long days = ChronoUnit.DAYS.between(today, r.expiry());
                isNew = alerts.raise(office, "LICENSE_EXPIRING", r.id(),
                        "ترخيص إعلان " + name + " ينتهي " + (days == 0 ? "اليوم" : "خلال " + days + " يوم") + " (" + r.expiry() + ").",
                        "lic-expiring-" + r.id() + "-" + r.expiry());
            }
            if (isNew) raised++;
        }
        return raised;
    }
}
