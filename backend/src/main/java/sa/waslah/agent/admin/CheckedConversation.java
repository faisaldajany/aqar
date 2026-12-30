package sa.waslah.agent.admin;

import java.util.List;

/** A conversation with its rule flags and latest AI review (null if never reviewed). */
record CheckedConversation(ConversationArchive.Conv conv, List<AgentReviewService.Flag> flags, AgentReviewService.Review review) {

    boolean stale() {
        return review != null && review.messages() < conv.messages().size();
    }

    /** Sort key: AI-found issues first, then rule flags, then reviewed, then the rest. */
    int rank() {
        if (review != null && review.verdict() == AgentReviewService.Verdict.ISSUE) return 0;
        if (!flags.isEmpty()) return 1;
        return review != null ? 2 : 3;
    }
}
