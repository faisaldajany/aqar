package sa.waslah.agent.agent;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.customers.OpenHouses;

/** «بحضر» or «ما أقدر» to an open house. Anything else about it goes to the agent. */
@Component
@Order(8)
class OpenHouseReplies implements BeforeTheAgent {

    private final OpenHouses houses;
    private final AgentVoice voice;
    private final AgentRuns runs;

    OpenHouseReplies(OpenHouses houses, AgentVoice voice, AgentRuns runs) {
        this.houses = houses;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        OpenHouses.Answer a = houses.answered(in.event().messageId()).orElse(null);
        if (a == null) return false;
        voice.say(in.conversation(), a.coming() ? "حياك الله، ننتظرك " + a.when() + (a.map() == null ? "" : "\nالموقع: " + a.map())
                : "ولا يهمك. تبي أحجز لك معاينة بوقت ثاني يناسبك؟");
        runs.record(in, Outcome.OPEN_HOUSE);
        return true;
    }
}
