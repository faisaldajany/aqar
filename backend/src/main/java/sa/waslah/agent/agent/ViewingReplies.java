package sa.waslah.agent.agent;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.ViewingAnswers;

/** «جاي» to a viewing's reminder needs a word back, not the AI. Wanting another time does: the agent offers one. */
@Component
@Order(5)
class ViewingReplies implements BeforeTheAgent {

    private final ViewingAnswers answers;
    private final AgentVoice voice;
    private final AgentRuns runs;

    ViewingReplies(ViewingAnswers answers, AgentVoice voice, AgentRuns runs) {
        this.answers = answers;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        Optional<ViewingAnswers.Yes> yes = answers.yes(in.event().messageId());
        if (yes.isEmpty()) return false;
        voice.say(in.conversation(), "تمام، ننتظرك " + yes.get().day());
        runs.record(in, Outcome.VIEWING_CONFIRMED);
        return true;
    }
}
