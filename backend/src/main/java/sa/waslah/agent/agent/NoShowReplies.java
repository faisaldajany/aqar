package sa.waslah.agent.agent;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.NoShows;
import sa.waslah.agent.whatsapp.WaTemplates;

/** After a missed viewing: «نرتب وقت ثاني» goes to the agent with the property it is about, «ما عاد أبيه» needs only a word. */
@Component
@Order(7)
class NoShowReplies implements BeforeTheAgent {

    private final NoShows noShows;
    private final AgentVoice voice;
    private final AgentRuns runs;

    NoShowReplies(NoShows noShows, AgentVoice voice, AgentRuns runs) {
        this.noShows = noShows;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        String said = in.message().body() == null ? "" : in.message().body().trim();
        boolean again = WaTemplates.RESCHEDULE.equals(said);
        if (!again && !WaTemplates.NOT_ANYMORE.equals(said)) return false;
        NoShows.Missed m = noShows.answered(in.conversation()).orElse(null);
        if (m == null) return false;
        if (again) {
            in.heard(in.message(), "أبي أعاين مع المسوق " + m.property() + "، ترخيص " + m.license() + ". وش الأوقات المتاحة؟");
            return false;
        }
        voice.say(in.conversation(), "أبشر، ما عليك. تبي أدور لك شي ثاني؟");
        runs.record(in, Outcome.NO_SHOW);
        return true;
    }
}
