package sa.waslah.agent.agent;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.WhyNot;

/** «السعر» to «وش ما ناسبك؟» gets thanks and the next step. A longer answer goes to the agent, which can do something about it. */
@Component
@Order(6)
class WhyNotReplies implements BeforeTheAgent {

    private final WhyNot whyNot;
    private final AgentVoice voice;
    private final AgentRuns runs;

    WhyNotReplies(WhyNot whyNot, AgentVoice voice, AgentRuns runs) {
        this.whyNot = whyNot;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        WhyNot.Told told = whyNot.of(in.event().messageId()).orElse(null);
        if (told == null || !told.only()) return false;
        voice.say(in.conversation(), "شكرا على صراحتك. تبي أدور لك شي قريب منه " + switch (told.reason()) {
            case PRICE -> "بسعر أقل؟";
            case PLACE -> "في حي ثاني؟";
            case HOME -> "بمواصفات ثانية؟";
        });
        runs.record(in, Outcome.WHY_NOT);
        return true;
    }
}
