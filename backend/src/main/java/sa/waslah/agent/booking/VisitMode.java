package sa.waslah.agent.booking;

/** Who shows the property: a marketer, or nobody (the customer lets themselves in). */
public enum VisitMode {
    WITH_MARKETER, SELF_VISIT;

    /** From the model: alone only when it says so. */
    public static VisitMode of(String s) {
        return SELF_VISIT.name().equals(s) ? SELF_VISIT : WITH_MARKETER;
    }

    boolean self() {
        return this == SELF_VISIT;
    }
}
