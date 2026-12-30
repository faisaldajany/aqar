package sa.waslah.agent.conversation;

/** Customers' messages that were stored but got no reply. The agent answers them; the jobs only say when to look. */
public interface Unanswered {

    void tick();
}
