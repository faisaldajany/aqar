package sa.waslah.agent.whatsapp;

/**
 * Where a template is with Meta. Meta has more words than these and may add to them, so what it says is kept and shown
 * as it is; here are the ones that change what we do.
 */
enum TemplateStatus {
    PENDING, APPROVED,
    /** Ours, not Meta's: it could not be sent to them. Tried again by the next sync. */
    ERROR,
    /** Rejected, paused, disabled…: not usable. */
    OTHER;

    static TemplateStatus of(String word) {
        for (TemplateStatus s : values()) if (s.name().equals(word)) return s;
        return OTHER;
    }
}
