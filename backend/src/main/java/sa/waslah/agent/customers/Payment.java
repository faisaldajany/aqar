package sa.waslah.agent.customers;

/** How a customer will pay. */
public enum Payment {
    CASH("كاش"), FINANCE("تمويل"), INSTALLMENTS("أقساط");

    public final String arabic;

    Payment(String arabic) {
        this.arabic = arabic;
    }

    /** Null when they have not said, however that was written down. */
    public static Payment of(String s) {
        for (Payment p : values()) if (p.name().equals(s)) return p;
        return null;
    }
}
