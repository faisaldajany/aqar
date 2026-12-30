package sa.waslah.agent.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.ListingStore;

/** The chat the tools work in, and what they did in this turn. */
final class ToolRun {

    final UUID office;
    final UUID conversation;
    final ConversationStore.ConversationRef chat;
    /** Their name and number, for whoever takes over. */
    final String customer;
    private final List<String> licenses = new ArrayList<>();
    /** Tools that have no place in this chat. */
    final Set<String> off;
    private boolean handedOff;

    ToolRun(Incoming in, String customer, Set<String> off) {
        this.off = Set.copyOf(off);
        this.office = in.office();
        this.conversation = in.conversation();
        this.chat = in.chat;
        this.customer = customer;
    }

    /** The agent saw this listing, so it may give its license number. */
    void saw(ListingStore.Listing l) {
        licenses.add(l.adLicense());
    }

    void handOff() {
        handedOff = true;
    }

    List<String> licenses() {
        return List.copyOf(licenses);
    }

    boolean handedOff() {
        return handedOff;
    }
}
