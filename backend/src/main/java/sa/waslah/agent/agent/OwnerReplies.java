package sa.waslah.agent.agent;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.listing.OwnerBids;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.report.Mediation;
import sa.waslah.agent.report.OwnerReports;

/** A property owner answering a bid or their weekly report is not a customer: the bid is settled, and the rest goes to the office. */
@Component
@Order(2)
class OwnerReplies implements BeforeTheAgent {

    private final OwnerReports ownerReports;
    private final OwnerBids bids;
    private final Mediation mediation;
    private final Handoffs handoffs;
    private final OfficeAlerts alerts;
    private final AgentVoice voice;
    private final AgentRuns runs;

    OwnerReplies(OwnerReports ownerReports, OwnerBids bids, Mediation mediation, Handoffs handoffs, OfficeAlerts alerts, AgentVoice voice, AgentRuns runs) {
        this.ownerReports = ownerReports;
        this.bids = bids;
        this.mediation = mediation;
        this.handoffs = handoffs;
        this.alerts = alerts;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        if (!IncomingText.Text.asksToStop(in.message().body()) && (aboutABid(in) || aboutTheContract(in))) return true;
        Optional<String> property = ownerReports.answeredBy(in.chat.waId());
        if (property.isEmpty()) return false;
        if (IncomingText.Text.asksToStop(in.message().body())) {
            voice.say(in.conversation(), "أبشر، أوقفنا التقرير الأسبوعي");
        } else {
            handoffs.toOffice(in, "مالك العقار «" + property.get() + "» رد على التقرير الأسبوعي"
                    + in.said());
            alerts.raise(in.office(), "OWNER_REPLY", in.conversation(), "مالك العقار «" + property.get()
                    + "» رد على التقرير الأسبوعي. رد عليه من المحادثات", "owner-reply-" + in.event().messageId());
        }
        runs.record(in, Outcome.OWNER_REPLY);
        return true;
    }

    private boolean aboutABid(Incoming in) {
        OwnerBids.Settled s = bids.settle(in.chat.waId(), in.message().body()).orElse(null);
        if (s == null) return false;
        voice.say(in.conversation(), s.reply());
        if (s.toOffice() != null) handoffs.toOffice(in, s.toOffice() + in.said());
        runs.record(in, Outcome.OWNER_REPLY);
        return true;
    }

    private boolean aboutTheContract(Incoming in) {
        Mediation.Settled s = mediation.settle(in.chat.waId(), in.message().body()).orElse(null);
        if (s == null) return false;
        voice.say(in.conversation(), s.reply());
        handoffs.toOffice(in, s.toOffice());
        runs.record(in, Outcome.OWNER_REPLY);
        return true;
    }
}
