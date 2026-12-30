package sa.waslah.agent.billing;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;

/** Daily: trial reminders and expiry, renewals, grace period, and on the 1st the previous month's overage invoice. */
@Component
public class BillingJobs {

    private static final Logger log = LoggerFactory.getLogger(BillingJobs.class);

    /** The month before is billed on the 1st; the days after catch up when that run did not happen. It is billed once. */
    static final int OVERAGE_DAYS = 5;

    private final Offices offices;
    private final JdbcClient jdbc;
    private final Subscription subscription;
    private final BillingService billing;
    private final OfficeAlerts alerts;
    private final BillingProperties props;
    private final BillingMail mail;

    public BillingJobs(Offices offices, JdbcClient jdbc, Subscription subscription, BillingService billing, OfficeAlerts alerts,
                       BillingProperties props, BillingMail mail) {
        this.offices = offices;
        this.mail = mail;
        this.jdbc = jdbc;
        this.subscription = subscription;
        this.billing = billing;
        this.alerts = alerts;
        this.props = props;
    }

    @Scheduled(cron = "0 0 7 * * *", zone = Riyadh.ID)
    public void daily() {
        Instant now = Instant.now();
        offices.each("Billing job", office -> runFor(office, now));
    }

    /** Must run under the office's tenant. */
    public void runFor(UUID office, Instant now) {
        billing.confirmUnheard();
        Subscription.State s = subscription.state();
        switch (s.status()) {
            case TRIAL -> {
                if (!s.trialEndsAt().isAfter(now)) {
                    subscription.setStatus(SubscriptionStatus.EXPIRED);
                    alerts.raise(office, "TRIAL_ENDED", null,
                            "انتهت التجربة المجانية وتوقف الوكيل عن الرد. اشترك من صفحة الاشتراك ليعود فوراً.", "trial-ended");
                } else if (Duration.between(now, s.trialEndsAt()).toDays() < 3) {
                    alerts.raise(office, "TRIAL_ENDING", null,
                            "تنتهي التجربة المجانية خلال " + s.trialDaysLeft(now) + " أيام. اشترك الآن ليستمر الوكيل دون توقف.",
                            "trial-ending");
                }
            }
            case ACTIVE -> {
                if (s.paidUntil() != null && !s.paidUntil().isAfter(now)) {
                    Invoice renewal = renewal(office, s);
                    // A 100% promo period renews by itself: nothing to pay, nothing overdue.
                    if (renewal == null || !renewal.paid()) {
                        subscription.setStatus(SubscriptionStatus.PAST_DUE);
                        alerts.raise(office, "RENEWAL_DUE", null,
                                "حان تجديد الاشتراك. لديكم " + props.graceDays() + " أيام قبل توقف الوكيل."
                                        + (renewal == null ? "" : " ادفع من صفحة الاشتراك."),
                                "renewal-" + s.paidUntil());
                    }
                } else if (s.paidUntil() != null && Duration.between(now, s.paidUntil()).toDays() < 3) {
                    Invoice renewal = renewal(office, s);
                    if (renewal == null || !renewal.paid()) {
                        alerts.raise(office, "RENEWAL_SOON", null, "يتجدد الاشتراك خلال أيام. فاتورة التجديد في صفحة الاشتراك.",
                                "renewal-soon-" + s.paidUntil());
                    }
                }
            }
            case PAST_DUE -> {
                if (s.paidUntil() == null || s.paidUntil().plus(Duration.ofDays(props.graceDays())).isBefore(now)) {
                    subscription.setStatus(SubscriptionStatus.EXPIRED);
                    alerts.raise(office, "SUBSCRIPTION_EXPIRED", null,
                            "توقف الوكيل لعدم تجديد الاشتراك. ادفع فاتورة التجديد ليعود فوراً.", "expired-" + s.paidUntil());
                }
            }
            case EXPIRED, CANCELLED -> {
            }
        }
        LocalDate today = LocalDate.ofInstant(now, Riyadh.ZONE);
        if (today.getDayOfMonth() <= OVERAGE_DAYS && s.status() != SubscriptionStatus.TRIAL) {
            billing.overage(office, today.minusMonths(1));
        }
    }

    /** The renewal invoice (reused while unpaid), emailed to the owners once. */
    private Invoice renewal(UUID office, Subscription.State s) {
        try {
            Invoice inv = billing.checkout(office, s.plan(), s.cycle());
            mail.due(inv);
            return inv;
        } catch (RuntimeException e) {
            log.warn("Renewal invoice for office {} not created: {}", office, e.getMessage());
            return null;
        }
    }
}
