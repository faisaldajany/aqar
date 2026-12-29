package sa.waslah.agent.booking;

public enum BookingStatus {
    /** A visit alone, waiting for the office to agree. */
    PENDING_APPROVAL,
    CONFIRMED,
    REJECTED,
    CANCELLED,
    DONE,
    NO_SHOW
}
