package sa.waslah.agent.agent;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.rental.Rentals;

/** A tenant or owner answering the rent reminder: renewing is between them and the office. */
@Component
@Order(3)
class RenewalReplies implements BeforeTheAgent {

    private final Rentals rentals;
    private final Handoffs handoffs;
    private final OfficeAlerts alerts;
    private final AgentVoice voice;
    private final AgentRuns runs;

    RenewalReplies(Rentals rentals, Handoffs handoffs, OfficeAlerts alerts, AgentVoice voice, AgentRuns runs) {
        this.rentals = rentals;
        this.handoffs = handoffs;
        this.alerts = alerts;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        Optional<String> who = rentals.answeredBy(in.chat.waId());
        if (who.isEmpty()) return false;
        String said = who.get() + in.said();
        voice.say(in.conversation(), "وصلنا ردك، والمكتب يتواصل معك بخصوص العقد");
        handoffs.toOffice(in, said);
        alerts.raise(in.office(), "RENEWAL_REPLY", in.conversation(), said, "renewal-reply-" + in.event().messageId());
        runs.record(in, Outcome.RENEWAL_REPLY);
        return true;
    }
}
