package sa.waslah.agent.listing;

/** Whether a property is sold or rented out, in the words each side of it uses. */
public enum Purpose {
    SALE("شراء", "للشراء"), RENT("إيجار", "للإيجار");

    /** What the customer does. */
    public final String wants;
    /** After the kind of property: «فيلا للشراء». */
    public final String looking;

    Purpose(String wants, String looking) {
        this.wants = wants;
        this.looking = looking;
    }

    /** From a person or the model; null when it is neither. */
    public static Purpose of(String s) {
        return SALE.name().equals(s) ? SALE : RENT.name().equals(s) ? RENT : null;
    }
}
