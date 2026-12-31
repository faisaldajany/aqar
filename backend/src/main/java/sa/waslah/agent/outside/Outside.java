package sa.waslah.agent.outside;

/**
 * Where a failure of someone else's service is reported, from the client that saw it: Meta, Gemini, Moyasar, email. The
 * clients are plain classes made in configuration, so this is static; whoever keeps the record (ops.OutsideWatch) listens.
 * Reporting never throws and never replaces the client's own answer to its caller.
 */
public final class Outside {

    public enum Service {
        META, GEMINI, MOYASAR, EMAIL
    }

    /** What to do about it, which is all the team needs to know first. */
    public enum Cause {
        /** Our key or password is refused: nothing works until it is changed. */
        KEY,
        /** A limit or the spending cap: nothing works until it is raised or passes. */
        LIMIT,
        /** No answer, or an error on their side. It may pass by itself. */
        DOWN,
        /** One request they would not take. */
        REFUSED;

        /** For services without codes of their own. */
        public static Cause of(int httpStatus) {
            return switch (httpStatus) {
                case 401, 403 -> KEY;
                case 402, 429 -> LIMIT;
                default -> httpStatus >= 500 || httpStatus == 408 ? DOWN : REFUSED;
            };
        }
    }

    public interface Listener {
        void failed(Service service, Cause cause, String detail);
    }

    private static volatile Listener listener;

    private Outside() {
    }

    public static void listen(Listener l) {
        listener = l;
    }

    /** @param detail what they said. Never a key, a phone number or a customer's words */
    public static void failed(Service service, Cause cause, String detail) {
        Listener l = listener;
        if (l == null) return;
        try {
            l.failed(service, cause, detail == null ? "" : detail);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(Outside.class).warn("Failure of {} not kept: {}", service, e.getMessage());
        }
    }
}
