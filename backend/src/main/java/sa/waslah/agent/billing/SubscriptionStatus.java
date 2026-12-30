package sa.waslah.agent.billing;

/** Where an office is with its subscription. */
public enum SubscriptionStatus {
    TRIAL,
    ACTIVE,
    /** The paid period ended and the days of grace are running; the daily job moves it to EXPIRED. */
    PAST_DUE,
    EXPIRED,
    CANCELLED;

    /** Subscribed, even if a payment is late. */
    public boolean subscribed() {
        return this == ACTIVE || this == PAST_DUE;
    }

    /** Never subscribed: free days may be added. */
    public boolean canExtendTrial() {
        return this == TRIAL || this == EXPIRED;
    }
}
