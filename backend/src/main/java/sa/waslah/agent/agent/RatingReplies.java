package sa.waslah.agent.agent;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.booking.ViewingRatings;
import sa.waslah.agent.booking.WhyNot;

/** Thanks the customer for rating a viewing. A bad one goes to the office; a good one with something to answer goes on to the agent. */
@Component
@Order(4)
class RatingReplies implements BeforeTheAgent {

    private final ViewingRatings ratings;
    private final WhyNot whyNot;
    private final Handoffs handoffs;
    private final AgentVoice voice;
    private final AgentRuns runs;

    RatingReplies(ViewingRatings ratings, WhyNot whyNot, Handoffs handoffs, AgentVoice voice, AgentRuns runs) {
        this.ratings = ratings;
        this.whyNot = whyNot;
        this.handoffs = handoffs;
        this.voice = voice;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        ViewingRatings.Rating r = ratings.of(in.event().messageId()).orElse(null);
        if (r == null || (r.stars() > 2 && r.note() != null)) return false;
        if (r.stars() <= 2) {
            voice.say(in.conversation(), "نعتذر أن الزيارة ما كانت على قد توقعك، وشكراً على صراحتك. وصلت ملاحظتك للمكتب ويتواصل معك");
            handoffs.toOffice(in, "قيّم معاينة «" + r.listing() + "» بـ" + r.stars() + " من 5" + (r.note() == null ? "" : ": " + r.note()));
        } else if (r.stars() > 3 || !whyNot.askAfterRating(in.event().messageId())) {
            voice.say(in.conversation(), "شكراً على تقييمك. تبي نكمل معك على هذا العقار، أو أدور لك عقارات ثانية قريبة منه؟");
        }
        runs.record(in, Outcome.RATED);
        return true;
    }
}
