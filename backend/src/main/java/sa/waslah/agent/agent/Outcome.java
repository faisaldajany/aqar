package sa.waslah.agent.agent;

import java.util.Locale;

/** How a turn ended. Kept in agent_runs in small letters. */
public enum Outcome {
    REPLIED, FALLBACK, VOICE_NOTE, ERROR, OWNER_REPLY, RENEWAL_REPLY, RATED, VIEWING_CONFIRMED, WHY_NOT, NO_SHOW, OPEN_HOUSE, PLAN_LIMIT, CAPPED, SPAM, STAFF;

    /** Counts as one of the plan's conversations: the agent spoke to the customer. */
    boolean counts() {
        return this == REPLIED || this == FALLBACK || this == VOICE_NOTE;
    }

    /** Settled without the AI, on purpose: not a message left unanswered. */
    public boolean settledByRule() {
        return this == OWNER_REPLY || this == RENEWAL_REPLY || this == RATED || this == VIEWING_CONFIRMED || this == WHY_NOT || this == NO_SHOW || this == OPEN_HOUSE || this == PLAN_LIMIT || this == CAPPED || this == SPAM || this == STAFF;
    }

    public static Outcome of(String stored) {
        return valueOf(stored.toUpperCase(Locale.ROOT));
    }

    public String stored() {
        return name().toLowerCase(Locale.ROOT);
    }
}
