package sa.waslah.agent.conversation;

/** Knows which numbers are the office's own people, who write to give Hidaa work and not to buy. */
public interface Staff {

    /** Runs as the office. */
    boolean writesFrom(String waId);
}
