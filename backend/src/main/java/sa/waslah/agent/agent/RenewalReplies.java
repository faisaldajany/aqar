package sa.waslah.agent.agent;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.rental.RentPayments;
import sa.waslah.agent.rental.Rentals;

/** A tenant or owner answering a reminder: renewing, and whether the rent arrived, are between them and the office. */
@Component
@Order(3)
class RenewalReplies implements BeforeTheAgent {

    private final Rentals rentals;
    private final RentPayments payments;
    private final Handoffs handoffs;
    private final OfficeAlerts alerts;
    private final AgentVoice voice;
    private final AgentRuns runs;

    RenewalReplies(Rentals rentals, RentPayments payments, Handoffs handoffs, OfficeAlerts alerts, AgentVoice voice, AgentRuns runs) {
        this.rentals = rentals;
        this.payments = payments;
        this.handoffs = handoffs;
        this.alerts = alerts;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        if (payments.claimed(in.event().messageId())) {
            voice.say(in.conversation(), "وصلنا، والمكتب يتأكد من الدفعة ويسجلها");
            runs.record(in, Outcome.RENEWAL_REPLY);
            return true;
        }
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
