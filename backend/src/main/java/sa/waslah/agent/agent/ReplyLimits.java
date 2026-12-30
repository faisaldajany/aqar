package sa.waslah.agent.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.office.OfficeAlerts;

/** What keeps one customer, or one month, from costing too much: the plan's conversations, so many replies a customer a day, and
 * silence for someone sending the same message again and again. The first time a limit is hit, the office gets the chat. */
@Component
@Order(1)
class ReplyLimits implements BeforeTheAgent {

    private static final Logger log = LoggerFactory.getLogger(ReplyLimits.class);

    private final PlanLimits plans;
    private final WaslahProperties props;
    private final OfficeAlerts alerts;
    private final Handoffs handoffs;
    private final AgentRuns runs;

    ReplyLimits(PlanLimits plans, WaslahProperties props, OfficeAlerts alerts, Handoffs handoffs, AgentRuns runs) {
        this.plans = plans;
        this.props = props;
        this.alerts = alerts;
        this.handoffs = handoffs;
        this.runs = runs;
    }

    @Override
    public boolean settles(Incoming in) {
        if (plans.mustHandOver(in.conversation())) {
            String month = Riyadh.today().toString().substring(0, 7);
            alerts.raise(in.office(), "PLAN_LIMIT", null,
                    "وصلت حد محادثات باقة البداية هذا الشهر، فصار حداء يحوّل لك المحادثات الجديدة. رقِّ الباقة ليكمل الرد عنك.",
                    "plan-limit-" + month);
            handoffs.toOffice(in, "تجاوز المكتب حد محادثات الباقة هذا الشهر، فتحولت المحادثة للمكتب.");
            runs.record(in, Outcome.PLAN_LIMIT);
            return true;
        }
        int cap = props.agent().dailyReplyCap();
        if (cap > 0 && plans.repliesTodayInConversation(in.conversation()) >= cap) {
            String key = "cap-" + in.conversation() + "-" + Riyadh.today();
            if (alerts.raise(in.office(), "REPLY_CAP", in.conversation(),
                    "عميل تجاوز " + cap + " رداً آلياً اليوم؛ توقف الوكيل في محادثته حتى الغد.", key)) {
                handoffs.toOffice(in, "تجاوز العميل الحد اليومي للردود الآلية (" + cap + "). راجع المحادثة.");
                runs.record(in, Outcome.CAPPED);
            }
            return true;
        }
        List<ChatHistory.Msg> history = in.history();
        List<String> lastInbound = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && lastInbound.size() < 5; i--) {
            ChatHistory.Msg m = history.get(i);
            // Voice notes not written out yet all look the same (no text), so they are told apart by their id.
            if (m.fromCustomer()) lastInbound.add(m.body() == null ? String.valueOf(m.id()) : m.body().trim());
        }
        if (lastInbound.size() == 5 && lastInbound.stream().distinct().count() == 1) {
            runs.record(in, Outcome.SPAM);
            return true;
        }
        return false;
    }

    /** Tells the office at 80% and 100% of its month, once each. */
    void warnIfNearlyUsed(UUID officeId) {
        try {
            PlanLimits.Usage u = plans.usageThisMonth();
            String month = u.periodStart().toString().substring(0, 7);
            if (u.percent() >= 100) {
                String tail = u.plan().handsOverAtLimit()
                        ? "المحادثات الجديدة تتحول لك مباشرة حتى بداية الشهر، أو رقِّ الباقة ليكمل حداء الرد."
                        : "المحادثة الإضافية تُحتسب بـ" + u.plan().overagePerConversationSar.stripTrailingZeros().toPlainString() + " ريال.";
                alerts.raise(officeId, "USAGE", null, "وصلت حد المحادثات في باقتك هذا الشهر (" + u.included() + "). " + tail,
                        "usage-100-" + month);
            } else if (u.percent() >= 80) {
                alerts.raise(officeId, "USAGE", null, "استهلكت 80% من محادثات باقتك هذا الشهر.", "usage-80-" + month);
            }
        } catch (RuntimeException ex) {
            log.warn("Usage alert failed: {}", ex.getMessage());
        }
    }
}
