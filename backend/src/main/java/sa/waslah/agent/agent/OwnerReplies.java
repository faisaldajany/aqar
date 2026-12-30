package sa.waslah.agent.agent;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.report.OwnerReports;

/** A property owner answering their weekly report is not a customer: the office gets the chat. */
@Component
@Order(2)
class OwnerReplies implements BeforeTheAgent {

    private final OwnerReports ownerReports;
    private final Handoffs handoffs;
    private final OfficeAlerts alerts;
    private final AgentVoice voice;
    private final AgentRuns runs;

    OwnerReplies(OwnerReports ownerReports, Handoffs handoffs, OfficeAlerts alerts, AgentVoice voice, AgentRuns runs) {
        this.ownerReports = ownerReports;
        this.handoffs = handoffs;
        this.alerts = alerts;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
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
}
