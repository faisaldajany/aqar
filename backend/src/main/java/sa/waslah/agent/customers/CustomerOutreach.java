package sa.waslah.agent.customers;

import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.billing.Subscription;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.Offices;

/**
 * The messages Hidaa starts by itself to earlier customers, every hour of the day (never at night): {@link NewListings},
 * {@link PriceDrops} and {@link CheckIns}, for each office that turned them on.
 */
@Service
public class CustomerOutreach {

    private final Offices offices;
    private final Subscription subscription;
    private final PlanLimits plans;
    private final NewListings newListings;
    private final PriceDrops priceDrops;
    private final CheckIns checkIns;
    private final AfterDeal afterDeal;
    private final OpenHouses openHouses;

    public CustomerOutreach(Offices offices, Subscription subscription, PlanLimits plans,
                            NewListings newListings, PriceDrops priceDrops, CheckIns checkIns, AfterDeal afterDeal, OpenHouses openHouses) {
        this.afterDeal = afterDeal;
        this.openHouses = openHouses;
        this.offices = offices;
        this.subscription = subscription;
        this.plans = plans;
        this.newListings = newListings;
        this.priceDrops = priceDrops;
        this.checkIns = checkIns;
    }

    /** Hourly (Cloud Scheduler: the daily-report job). Check-ins only in the daytime, Riyadh. */
    @Scheduled(cron = "0 10 * * * *", zone = Riyadh.ID)
    public void hourly() {
        int hour = Riyadh.now().getHour();
        if (hour < 10 || hour >= 20) return;
        everyOffice();
    }

    void everyOffice() {
        offices.each("Customer messages", office -> {
            if (!subscription.state().serving(Instant.now())) return;
            afterDeal.sendDue();
            openHouses.remindDue(Instant.now());
            if (!plans.has(PlanLimits.Feature.REACH_OUT)) return;
            newListings.sendDue();
            priceDrops.sendDue();
            checkIns.sendDue();
        });
    }
}
